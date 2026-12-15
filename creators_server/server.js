'use strict';
/**
 * Skayber creators server (no dependencies, Node.js 18+).
 *
 *   node server.js
 *
 * Env:
 *   PORT                     default 3000
 *   DATA_FILE                default ./data.json
 *   TRUST_PROXY=1            read the client IP from X-Forwarded-For (needed behind Render/Railway/nginx)
 *   ADMIN_PASSWORD_SHA256    comma-separated sha256 hashes of accepted admin passwords
 *                            (a default hash is built in; override it on your host)
 */
const http = require('http');
const fs = require('fs');
const path = require('path');
const crypto = require('crypto');

const PORT = parseInt(process.env.PORT || '3000', 10);
const DATA_FILE = process.env.DATA_FILE || path.join(__dirname, 'data.json');
const TRUST_PROXY = process.env.TRUST_PROXY === '1';

const DEFAULT_HASHES = [
  '8bf9ce72d6912409f66c75326734f6dd2fd42de670d8d8aaaed6e70555d4163b',
  '560912167edd0f23b6058ddabdd3fd9e653ff9fd9ebe790c8ae8248148e86f18',
];
const ADMIN_HASHES = (process.env.ADMIN_PASSWORD_SHA256
  ? process.env.ADMIN_PASSWORD_SHA256.split(',').map(s => s.trim().toLowerCase()).filter(Boolean)
  : DEFAULT_HASHES).map(h => Buffer.from(h, 'hex'));

const MAX_BODY = 8 * 1024;
const MAX_PENDING_PER_IP = 3;
const SUBMITS_PER_HOUR = 5;
const TOKEN_TTL_MS = 60 * 60 * 1000;

// ---------- storage ----------
let db = { pending: [], approved: [], bans: [] };
try {
  db = Object.assign(db, JSON.parse(fs.readFileSync(DATA_FILE, 'utf8')));
} catch (e) { /* first run */ }

let saving = false, dirty = false;
function save() {
  dirty = true;
  if (saving) return;
  saving = true;
  dirty = false;
  const tmp = DATA_FILE + '.tmp';
  fs.writeFile(tmp, JSON.stringify(db, null, 1), err => {
    if (!err) fs.rename(tmp, DATA_FILE, () => {});
    saving = false;
    if (dirty) save();
  });
}

// ---------- helpers ----------
const sessions = new Map();          // token -> expiry
const loginFails = new Map();        // ip -> {count, until}
const submitLog = new Map();         // ip -> [timestamps]

function clientIp(req) {
  if (TRUST_PROXY) {
    const xf = req.headers['x-forwarded-for'];
    if (xf) return String(xf).split(',')[0].trim();
  }
  return (req.socket.remoteAddress || '').replace(/^::ffff:/, '');
}

function send(res, code, obj) {
  const body = JSON.stringify(obj);
  res.writeHead(code, {
    'Content-Type': 'application/json; charset=utf-8',
    'Content-Length': Buffer.byteLength(body),
    'Cache-Control': 'no-store',
  });
  res.end(body);
}

function readJson(req) {
  return new Promise((resolve, reject) => {
    let size = 0;
    const chunks = [];
    req.on('data', c => {
      size += c.length;
      if (size > MAX_BODY) { reject(new Error('too_large')); req.destroy(); return; }
      chunks.push(c);
    });
    req.on('end', () => {
      try { resolve(JSON.parse(Buffer.concat(chunks).toString('utf8') || '{}')); }
      catch (e) { reject(new Error('bad_json')); }
    });
    req.on('error', reject);
  });
}

function cleanText(s, max) {
  return String(s == null ? '' : s).replace(/[\u0000-\u001f\u007f<>]/g, '').trim().slice(0, max);
}

function isBanned(ip) { return db.bans.some(b => b.ip === ip); }

function checkPassword(pw) {
  const h = crypto.createHash('sha256').update(String(pw), 'utf8').digest();
  let ok = false;
  for (const a of ADMIN_HASHES) {
    if (a.length === h.length && crypto.timingSafeEqual(a, h)) ok = true;
  }
  return ok;
}

function isAdmin(req) {
  const m = /^Bearer\s+([a-f0-9]{64})$/.exec(req.headers['authorization'] || '');
  if (!m) return false;
  const exp = sessions.get(m[1]);
  if (!exp) return false;
  if (exp < Date.now()) { sessions.delete(m[1]); return false; }
  return true;
}

/** Accepts only real-looking YouTube channel links. Returns a normalized URL or null. */
function normalizeChannelUrl(raw) {
  let u;
  try { u = new URL(String(raw).trim()); } catch (e) { return null; }
  if (u.protocol !== 'https:' && u.protocol !== 'http:') return null;
  const host = u.hostname.toLowerCase();
  if (!['youtube.com', 'www.youtube.com', 'm.youtube.com'].includes(host)) return null;
  const seg = u.pathname.split('/').filter(Boolean);
  if (!seg.length) return null;
  if (/^@[\w.\-]{3,60}$/.test(seg[0])) return 'https://www.youtube.com/' + seg[0];
  if (seg[0] === 'channel' && /^UC[\w-]{22}$/.test(seg[1] || '')) return 'https://www.youtube.com/channel/' + seg[1];
  if ((seg[0] === 'c' || seg[0] === 'user') && /^[\w.\-]{1,60}$/.test(seg[1] || ''))
    return 'https://www.youtube.com/' + seg[0] + '/' + seg[1];
  return null;
}

function decodeEntities(s) {
  return s.replace(/&(#x?[0-9a-f]+|amp|lt|gt|quot|apos);/gi, (m, e) => {
    const l = e.toLowerCase();
    if (l === 'amp') return '&';
    if (l === 'lt') return '<';
    if (l === 'gt') return '>';
    if (l === 'quot') return '"';
    if (l === 'apos') return "'";
    const code = l[1] === 'x' ? parseInt(l.slice(2), 16) : parseInt(l.slice(1), 10);
    return Number.isFinite(code) ? String.fromCodePoint(code) : m;
  });
}

function metaContent(html, prop) {
  const re = new RegExp('<meta[^>]+property=["\']' + prop + '["\'][^>]*content=["\']([^"\']*)["\']', 'i');
  const m = re.exec(html);
  return m ? decodeEntities(m[1]) : '';
}

/** Reads the channel name and picture from the public channel page. */
async function fetchChannelInfo(url) {
  const ctl = new AbortController();
  const timer = setTimeout(() => ctl.abort(), 8000);
  try {
    const r = await fetch(url, {
      signal: ctl.signal,
      redirect: 'follow',
      headers: {
        'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124 Safari/537.36',
        'Accept-Language': 'en-US,en;q=0.9',
        'Cookie': 'CONSENT=YES+1; SOCS=CAI',
      },
    });
    if (r.status === 404) return { missing: true };
    if (!r.ok) return {};
    const html = (await r.text()).slice(0, 1500000);
    const title = cleanText(metaContent(html, 'og:title'), 80);
    let image = metaContent(html, 'og:image');
    if (!/^https:\/\/(yt3\.(googleusercontent|ggpht)\.com|[\w-]+\.ggpht\.com)\//.test(image)) image = '';
    return { title, image };
  } catch (e) {
    return {};
  } finally {
    clearTimeout(timer);
  }
}

function newId() { return crypto.randomBytes(8).toString('hex'); }

// ---------- routes ----------
async function handle(req, res) {
  const url = new URL(req.url, 'http://x');
  const ip = clientIp(req);
  const route = req.method + ' ' + url.pathname;

  if (route === 'GET /' || route === 'GET /health') return send(res, 200, { ok: true });

  // public list of approved channels
  if (route === 'GET /api/channels') {
    return send(res, 200, {
      channels: db.approved.map(c => ({ id: c.id, name: c.title || c.name, url: c.url, avatar: c.avatar || '' })),
    });
  }

  // a creator asks to be added
  if (route === 'POST /api/submit') {
    if (isBanned(ip)) return send(res, 403, { error: 'banned' });
    const now = Date.now();
    const log = (submitLog.get(ip) || []).filter(t => now - t < 3600000);
    if (log.length >= SUBMITS_PER_HOUR) return send(res, 429, { error: 'rate_limited' });
    if (db.pending.filter(p => p.ip === ip).length >= MAX_PENDING_PER_IP)
      return send(res, 429, { error: 'too_many_pending' });

    const body = await readJson(req);
    const name = cleanText(body.name, 60);
    const link = normalizeChannelUrl(body.url);
    if (name.length < 2) return send(res, 400, { error: 'bad_name' });
    if (!link) return send(res, 400, { error: 'bad_url' });
    const lower = link.toLowerCase();
    if (db.approved.some(c => c.url.toLowerCase() === lower)) return send(res, 409, { error: 'already_added' });
    if (db.pending.some(p => p.url.toLowerCase() === lower)) return send(res, 409, { error: 'already_pending' });

    log.push(now);
    submitLog.set(ip, log);

    const info = await fetchChannelInfo(link);
    if (info.missing) return send(res, 400, { error: 'channel_not_found' });

    db.pending.push({
      id: newId(), name, url: link, title: info.title || '', avatar: info.image || '',
      ip, createdAt: now,
    });
    save();
    return send(res, 200, { ok: true });
  }

  // admin login
  if (route === 'POST /api/admin/login') {
    const now = Date.now();
    const f = loginFails.get(ip);
    if (f && f.until > now) return send(res, 429, { error: 'locked' });
    const body = await readJson(req);
    if (!checkPassword(body.password)) {
      const c = (f && f.until > now - 900000 ? f.count : 0) + 1;
      loginFails.set(ip, { count: c, until: c >= 5 ? now + 900000 : 0 });
      return send(res, 401, { error: 'wrong_password' });
    }
    loginFails.delete(ip);
    const token = crypto.randomBytes(32).toString('hex');
    sessions.set(token, now + TOKEN_TTL_MS);
    return send(res, 200, { token });
  }

  if (url.pathname.startsWith('/api/admin/')) {
    if (!isAdmin(req)) return send(res, 401, { error: 'unauthorized' });

    if (route === 'GET /api/admin/state') {
      return send(res, 200, { pending: db.pending, approved: db.approved, bans: db.bans });
    }

    if (req.method === 'POST') {
      const body = await readJson(req);
      const id = String(body.id || '');

      if (url.pathname === '/api/admin/approve') {
        const i = db.pending.findIndex(p => p.id === id);
        if (i < 0) return send(res, 404, { error: 'not_found' });
        const [p] = db.pending.splice(i, 1);
        db.approved.push({ id: p.id, name: p.name, title: p.title, url: p.url, avatar: p.avatar, ip: p.ip, approvedAt: Date.now() });
        save();
        return send(res, 200, { ok: true });
      }
      if (url.pathname === '/api/admin/reject') {
        const i = db.pending.findIndex(p => p.id === id);
        if (i < 0) return send(res, 404, { error: 'not_found' });
        db.pending.splice(i, 1);
        save();
        return send(res, 200, { ok: true });
      }
      if (url.pathname === '/api/admin/remove') {
        const i = db.approved.findIndex(p => p.id === id);
        if (i < 0) return send(res, 404, { error: 'not_found' });
        db.approved.splice(i, 1);
        save();
        return send(res, 200, { ok: true });
      }
      if (url.pathname === '/api/admin/ban') {
        // ban the IP that sent a pending / approved entry (or a raw IP)
        let target = cleanText(body.ip, 64);
        if (!target) {
          const e = db.pending.find(p => p.id === id) || db.approved.find(p => p.id === id);
          if (e) target = e.ip;
        }
        if (!target) return send(res, 404, { error: 'not_found' });
        if (!isBanned(target)) db.bans.push({ ip: target, at: Date.now(), note: cleanText(body.note, 80) });
        db.pending = db.pending.filter(p => p.ip !== target);
        save();
        return send(res, 200, { ok: true });
      }
      if (url.pathname === '/api/admin/unban') {
        const target = cleanText(body.ip, 64);
        db.bans = db.bans.filter(b => b.ip !== target);
        save();
        return send(res, 200, { ok: true });
      }
    }
  }

  return send(res, 404, { error: 'not_found' });
}

http.createServer((req, res) => {
  handle(req, res).catch(err => {
    if (err && (err.message === 'bad_json' || err.message === 'too_large')) return send(res, 400, { error: err.message });
    console.error(err);
    if (!res.headersSent) send(res, 500, { error: 'server_error' });
  });
}).listen(PORT, () => console.log('Skayber creators server on :' + PORT));
