package git.artdeell.mojo.creators;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

import git.artdeell.mojo.R;

/** Public chat: everyone can read, only signed-in people (Google / Discord + a chosen name) can write. */
public final class ChatUi {
    private static final int MAX_TEXT = 300;
    private static final int POLL_MS = 3000;

    private ChatUi() {}

    /** Same rules as the database: letters, digits, space, _ and -, 3 to 20 characters. */
    static String cleanName(String raw) {
        if (raw == null) return null;
        String s = raw.trim().replaceAll("\\s+", " ");
        if (s.length() < 3 || s.length() > 20) return null;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (!(Character.isLetterOrDigit(ch) || ch == ' ' || ch == '_' || ch == '-')) return null;
        }
        return s;
    }

    /** Database key that reserves a name (case-insensitive). */
    static String nameKey(String name) {
        return name.toLowerCase(Locale.ROOT).replace(' ', '_');
    }

    public static void show(Activity a) {
        final String db = CreatorsFirebase.db(a);
        if (db.isEmpty()) {
            Toast.makeText(a, "الدردشة غير مفعّلة بعد", Toast.LENGTH_LONG).show();
            return;
        }
        new Screen(a, db).open();
    }

    private static final class Screen {
        final Activity a;
        final String db;
        final float d;
        final Handler main = new Handler(Looper.getMainLooper());
        final SimpleDateFormat clock = new SimpleDateFormat("HH:mm", Locale.US);

        Dialog dialog;
        LinearLayout list;
        ScrollView scroll;
        TextView pinnedView;
        TextView gear;
        LinearLayout bottom;

        String ownerToken;
        JSONObject verified = new JSONObject();
        boolean locked;
        boolean banned;
        long bannedUntil;
        boolean inFlight;
        int tickCount;
        String lastSig = "";
        boolean firstLoad = true;

        Screen(Activity a, String db) {
            this.a = a;
            this.db = db;
            this.d = CreatorsUi.density(a);
        }

        int dp(float v) { return CreatorsUi.dp(a, v); }

        // ------------------------------------------------------------ screen

        void open() {
            dialog = new Dialog(a, android.R.style.Theme_Black_NoTitleBar);
            FrameLayout card = new FrameLayout(a);
            card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            card.setBackgroundColor(CreatorsUi.BG);

            LinearLayout column = new LinearLayout(a);
            column.setOrientation(LinearLayout.VERTICAL);
            column.setPadding(dp(12), dp(10), dp(12), dp(8));
            card.addView(column, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            LinearLayout header = new LinearLayout(a);
            header.setGravity(Gravity.CENTER_VERTICAL);
            ImageView logo = new ImageView(a);
            logo.setImageResource(R.drawable.skayber_ic_chat);
            header.addView(logo, new LinearLayout.LayoutParams(dp(32), dp(32)));
            TextView title = CreatorsUi.text(a, "الدردشة", 18, Color.WHITE, true);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            tlp.setMarginStart(dp(8));
            header.addView(title, tlp);
            gear = CreatorsUi.text(a, "⚙", 20, CreatorsUi.GRAY, true);
            gear.setPadding(dp(12), dp(4), dp(12), dp(4));
            gear.setOnClickListener(v -> onGear());
            header.addView(gear);
            TextView close = CreatorsUi.text(a, "✕", 20, CreatorsUi.GRAY, true);
            close.setPadding(dp(12), dp(4), dp(12), dp(4));
            close.setOnClickListener(v -> dialog.dismiss());
            header.addView(close);
            column.addView(header);

            pinnedView = CreatorsUi.text(a, "", 13, Color.WHITE, false);
            pinnedView.setPadding(dp(10), dp(6), dp(10), dp(6));
            pinnedView.setBackground(CreatorsUi.rounded(0xFF3A1818, 12 * d, CreatorsUi.TILE_BORDER, d));
            pinnedView.setVisibility(View.GONE);
            column.addView(pinnedView, CreatorsUi.matchWrap(a, 6));

            scroll = new ScrollView(a);
            list = new LinearLayout(a);
            list.setOrientation(LinearLayout.VERTICAL);
            list.setPadding(0, dp(6), 0, dp(6));
            scroll.addView(list);
            column.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

            bottom = new LinearLayout(a);
            bottom.setOrientation(LinearLayout.VERTICAL);
            column.addView(bottom, CreatorsUi.matchWrap(a, 4));

            dialog.setContentView(card);
            dialog.show();
            Window w = dialog.getWindow();
            if (w != null) w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);

            TextView wait = CreatorsUi.text(a, "جاري التحميل...", 14, CreatorsUi.GRAY, false);
            wait.setGravity(Gravity.CENTER);
            list.addView(wait);
            renderBottom();
            main.post(tick);
        }

        final Runnable tick = new Runnable() {
            @Override public void run() {
                if (!dialog.isShowing()) return;
                fetch();
                main.postDelayed(this, POLL_MS);
            }
        };

        void ui(Runnable r) { a.runOnUiThread(r); }

        void toast(String s) { ui(() -> Toast.makeText(a, s, Toast.LENGTH_LONG).show()); }

        // ------------------------------------------------------------ polling

        void fetch() {
            if (inFlight) return;
            inFlight = true;
            final boolean extras = (tickCount++ % 5) == 0;
            final String pid = ChatSession.pid(a);
            new Thread(() -> {
                CreatorsFirebase.Resp msgs = CreatorsFirebase.request("GET",
                        db + "/chat/messages.json?orderBy=%22%24key%22&limitToLast=60", null, null, null);
                CreatorsFirebase.Resp ver = null, set = null, ban = null;
                if (extras) {
                    ver = CreatorsFirebase.request("GET", db + "/verified.json", null, null, null);
                    set = CreatorsFirebase.request("GET", db + "/settings.json", null, null, null);
                    if (!pid.isEmpty()) {
                        ban = CreatorsFirebase.request("GET", db + "/banned/" + Uri.encode(pid) + ".json", null, null, null);
                    }
                }
                final CreatorsFirebase.Resp fm = msgs, fv = ver, fs = set, fb = ban;
                ui(() -> {
                    inFlight = false;
                    if (!dialog.isShowing()) return;
                    apply(fm, fv, fs, fb);
                });
            }).start();
        }

        void apply(CreatorsFirebase.Resp msgs, CreatorsFirebase.Resp ver, CreatorsFirebase.Resp set, CreatorsFirebase.Resp ban) {
            boolean force = false;
            if (ver != null && ver.code == 200) {
                try {
                    JSONObject v = ver.body.trim().equals("null") ? new JSONObject() : new JSONObject(ver.body);
                    if (!v.toString().equals(verified.toString())) { verified = v; force = true; }
                } catch (Exception ignored) {}
            }
            if (set != null && set.code == 200) {
                try {
                    JSONObject s = set.body.trim().equals("null") ? new JSONObject() : new JSONObject(set.body);
                    String pin = s.optString("pinned", "");
                    boolean nowLocked = s.optBoolean("chatLocked", false);
                    if (pin.isEmpty()) pinnedView.setVisibility(View.GONE);
                    else { pinnedView.setText("📌 " + pin); pinnedView.setVisibility(View.VISIBLE); }
                    if (nowLocked != locked) { locked = nowLocked; renderBottom(); }
                } catch (Exception ignored) {}
            }
            if (ban != null && ban.code == 200) bannedUntil = OwnerPanel.parseUntil(ban.body.trim());
            boolean nowBanned = bannedUntil > System.currentTimeMillis();
            if (nowBanned != banned) { banned = nowBanned; renderBottom(); }
            if (msgs.code != 200) {
                if (firstLoad) {
                    list.removeAllViews();
                    list.addView(CreatorsUi.text(a, "تعذر تحميل الرسائل", 14, CreatorsUi.GRAY, false));
                }
                return;
            }
            JSONObject all = null;
            try { if (!msgs.body.trim().equals("null")) all = new JSONObject(msgs.body); } catch (Exception ignored) {}
            List<String> keys = new ArrayList<>();
            if (all != null) {
                Iterator<String> it = all.keys();
                while (it.hasNext()) keys.add(it.next());
                Collections.sort(keys);
            }
            String sig = (keys.isEmpty() ? "" : keys.get(keys.size() - 1)) + "|" + keys.size();
            if (!force && sig.equals(lastSig) && !firstLoad) return;
            lastSig = sig;

            boolean nearBottom = firstLoad
                    || scroll.getScrollY() + scroll.getHeight() >= list.getHeight() - dp(90);
            firstLoad = false;
            list.removeAllViews();
            if (keys.isEmpty()) {
                TextView e = CreatorsUi.text(a, "لا توجد رسائل بعد. كن أول من يكتب!", 14, CreatorsUi.GRAY, false);
                e.setGravity(Gravity.CENTER);
                e.setPadding(0, dp(24), 0, 0);
                list.addView(e);
            }
            for (String key : keys) {
                JSONObject m = all.optJSONObject(key);
                if (m != null) list.addView(messageRow(key, m), CreatorsUi.matchWrap(a, 5));
            }
            if (nearBottom) scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
        }

        View messageRow(final String key, final JSONObject m) {
            final String pid = m.optString("pid", "");
            final boolean mine = !pid.isEmpty() && pid.equals(ChatSession.pid(a));
            LinearLayout box = new LinearLayout(a);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(dp(10), dp(6), dp(10), dp(7));
            box.setBackground(CreatorsUi.rounded(mine ? 0xFF3A1818 : CreatorsUi.TILE, 14 * d, CreatorsUi.TILE_BORDER, d));

            LinearLayout top = new LinearLayout(a);
            top.setGravity(Gravity.CENTER_VERTICAL);
            TextView name = CreatorsUi.text(a, m.optString("name", "?"), 13, mine ? 0xFFFF8A80 : Color.WHITE, true);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            top.addView(name, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            String badge = Badges.typeOf(verified, pid);
            if (badge != null) {
                ImageView check = new ImageView(a);
                check.setImageResource(Badges.icon(badge));
                check.setContentDescription("موثّق");
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(18), dp(18));
                clp.setMarginStart(dp(4));
                top.addView(check, clp);
            }
            View spacer = new View(a);
            top.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
            long ts = m.optLong("ts", 0);
            if (ts > 0) top.addView(CreatorsUi.text(a, clock.format(new Date(ts)), 11, CreatorsUi.GRAY, false));
            box.addView(top);
            box.addView(CreatorsUi.text(a, m.optString("text", ""), 14, Color.WHITE, false));

            box.setOnLongClickListener(v -> {
                if (ownerToken == null) return false;
                modMenu(key, m);
                return true;
            });
            return box;
        }

        // ------------------------------------------------------------ bottom bar

        void renderBottom() {
            bottom.removeAllViews();
            if (banned) {
                bottom.addView(notice("تم حظرك من الدردشة (" + OwnerPanel.describe(bannedUntil) + ")"));
                return;
            }
            if (locked && ownerToken == null) {
                bottom.addView(notice("الدردشة مقفلة حاليا"));
                return;
            }
            if (!ChatSession.signedIn(a)) {
                bottom.addView(CreatorsUi.text(a, "سجّل الدخول حتى تراسل", 13, CreatorsUi.GRAY, false));
                LinearLayout row = new LinearLayout(a);
                TextView google = CreatorsUi.pill(a, "الدخول بجوجل", CreatorsUi.RED);
                TextView discord = CreatorsUi.pill(a, "الدخول بديسكورد", 0xFF5865F2);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                lp.setMargins(dp(4), dp(6), dp(4), 0);
                row.addView(google, lp);
                row.addView(discord, new LinearLayout.LayoutParams(lp));
                bottom.addView(row);
                google.setOnClickListener(v -> ChatAuth.google(a, this::onProvider));
                discord.setOnClickListener(v -> ChatAuth.discord(a, this::onProvider));
                return;
            }
            LinearLayout row = new LinearLayout(a);
            row.setGravity(Gravity.CENTER_VERTICAL);
            final EditText input = CreatorsUi.input(a, "اكتب رسالة...", InputType.TYPE_CLASS_TEXT
                    | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            input.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_ACTION_SEND);
            input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(MAX_TEXT)});
            row.addView(input, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView send = CreatorsUi.pill(a, "إرسال", CreatorsUi.RED);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.setMarginStart(dp(6));
            row.addView(send, slp);
            bottom.addView(row);
            TextView me = CreatorsUi.text(a, "تكتب باسم " + ChatSession.name(a) + "  •  تسجيل خروج", 11, CreatorsUi.GRAY, false);
            me.setPadding(dp(4), dp(4), dp(4), 0);
            me.setOnClickListener(v -> {
                ChatSession.signOut(a);
                renderBottom();
            });
            bottom.addView(me);
            send.setOnClickListener(v -> {
                String t = input.getText().toString();
                input.setText("");
                send(t);
            });
            input.setOnEditorActionListener((v, actionId, event) -> {
                if (actionId == EditorInfo.IME_ACTION_SEND) { send.performClick(); return true; }
                return false;
            });
        }

        TextView notice(String s) {
            TextView t = CreatorsUi.text(a, s, 14, CreatorsUi.GRAY, false);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(10), 0, dp(10));
            return t;
        }

        // ------------------------------------------------------------ sending

        void send(String raw) {
            final String text = raw.trim();
            if (text.isEmpty()) return;
            final String t = text.length() > MAX_TEXT ? text.substring(0, MAX_TEXT) : text;
            final String pid = ChatSession.pid(a);
            final String name = ChatSession.name(a);
            new Thread(() -> {
                String token = ChatSession.token(a);
                if (token == null) { toast("تعذر الاتصال بالسيرفر"); return; }
                String body;
                try {
                    body = new JSONObject().put("uid", ChatSession.uid(a)).put("pid", pid)
                            .put("name", name).put("text", t)
                            .put("ts", new JSONObject().put(".sv", "timestamp")).toString();
                } catch (Exception e) { return; }
                CreatorsFirebase.Resp r = CreatorsFirebase.request("POST",
                        db + "/chat/messages.json?auth=" + token, "application/json", body, null);
                if (r.code == 200) {
                    ui(() -> { tickCount = 0; if (!inFlight) fetch(); });
                } else {
                    toast(r.code == 401 ? "ما تقدر ترسل الآن (محظور أو الدردشة مقفلة)" : "تعذر الإرسال");
                }
            }).start();
        }

        // ------------------------------------------------------------ login + name

        void onProvider(String pid, String provider, String suggested) {
            new Thread(() -> {
                String token = ChatSession.token(a);
                if (token == null) {
                    toast("تعذر الاتصال. تأكد أن Anonymous مفعّل في Firebase Authentication");
                    return;
                }
                CreatorsFirebase.Resp r = CreatorsFirebase.request("GET",
                        db + "/profiles/" + Uri.encode(pid) + ".json?auth=" + token, null, null, null);
                if (r.code != 200) { toast("تعذر الدخول"); return; }
                String saved = "";
                try {
                    if (!r.body.trim().equals("null")) saved = new JSONObject(r.body).optString("name", "");
                } catch (Exception ignored) {}
                if (!saved.isEmpty()) {
                    ChatSession.save(a, pid, provider, saved);
                    final String welcome = saved;
                    ui(() -> {
                        Toast.makeText(a, "أهلا " + welcome, Toast.LENGTH_SHORT).show();
                        renderBottom();
                    });
                    return;
                }
                ui(() -> askName(pid, provider, suggested));
            }).start();
        }

        void askName(final String pid, final String provider, String suggested) {
            final Dialog nd = CreatorsUi.baseDialog(a, false);
            LinearLayout card = new LinearLayout(a);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            card.setPadding(dp(16), dp(14), dp(16), dp(14));
            card.setBackground(CreatorsUi.rounded(CreatorsUi.BG, 22 * d, CreatorsUi.BORDER, d));
            card.addView(CreatorsUi.text(a, "اختر اسمك في الدردشة", 18, Color.WHITE, true));
            card.addView(CreatorsUi.text(a, "من 3 إلى 20 حرف. لا يمكن تغييره لاحقا.", 12, CreatorsUi.GRAY, false),
                    CreatorsUi.matchWrap(a, 4));
            final EditText nameInput = CreatorsUi.input(a, "الاسم", InputType.TYPE_CLASS_TEXT);
            String pre = suggested == null ? "" : suggested.replaceAll("[^\\p{L}\\p{N} _-]", "").trim();
            if (pre.length() > 20) pre = pre.substring(0, 20);
            nameInput.setText(pre);
            card.addView(nameInput, CreatorsUi.matchWrap(a, 10));
            TextView ok = CreatorsUi.pill(a, "تأكيد", CreatorsUi.RED);
            card.addView(ok, CreatorsUi.matchWrap(a, 10));
            ok.setOnClickListener(v -> {
                final String name = cleanName(nameInput.getText().toString());
                if (name == null) {
                    Toast.makeText(a, "الاسم من 3 إلى 20 حرف (حروف وأرقام ومسافة فقط)", Toast.LENGTH_LONG).show();
                    return;
                }
                ok.setEnabled(false);
                claimName(pid, provider, name, success -> {
                    ok.setEnabled(true);
                    if (success && nd.isShowing()) nd.dismiss();
                });
            });
            CreatorsUi.showCard(a, nd, card, 360, 0);
        }

        interface Done { void done(boolean success); }

        void claimName(final String pid, final String provider, final String name, final Done cb) {
            new Thread(() -> {
                String token = ChatSession.token(a);
                if (token == null) { toast("تعذر الاتصال بالسيرفر"); ui(() -> cb.done(false)); return; }
                final String nameUrl = db + "/names/" + Uri.encode(nameKey(name)) + ".json?auth=" + token;
                CreatorsFirebase.Resp cur = CreatorsFirebase.request("GET", nameUrl, null, null, null);
                String owner = cur.body.trim();
                boolean mine = owner.equals("\"" + pid + "\"");
                if (cur.code != 200 || (!owner.equals("null") && !mine)) {
                    toast(cur.code != 200 ? "تعذر الاتصال بالسيرفر" : "هذا الاسم محجوز، اختر اسما آخر");
                    ui(() -> cb.done(false));
                    return;
                }
                if (!mine) {
                    CreatorsFirebase.Resp put = CreatorsFirebase.request("PUT", nameUrl, "application/json",
                            JSONObject.quote(pid), null);
                    if (put.code != 200) { toast("تعذر حجز الاسم"); ui(() -> cb.done(false)); return; }
                }
                String profile;
                try {
                    profile = new JSONObject().put("name", name).put("provider", provider)
                            .put("ts", new JSONObject().put(".sv", "timestamp")).toString();
                } catch (Exception e) { ui(() -> cb.done(false)); return; }
                CreatorsFirebase.Resp pr = CreatorsFirebase.request("PUT",
                        db + "/profiles/" + Uri.encode(pid) + ".json?auth=" + token, "application/json", profile, null);
                if (pr.code != 200) { toast("تعذر حفظ الحساب"); ui(() -> cb.done(false)); return; }
                ChatSession.save(a, pid, provider, name);
                ui(() -> {
                    Toast.makeText(a, "أهلا " + name, Toast.LENGTH_SHORT).show();
                    renderBottom();
                    cb.done(true);
                });
            }).start();
        }

        // ------------------------------------------------------------ owner tools

        void onGear() {
            if (ownerToken != null) {
                OwnerPanel.show(a, ownerToken);
                return;
            }
            CreatorsUi.askStaff(a, (owner, token) -> {
                if (!owner) {
                    Toast.makeText(a, "هذا رمز المراجعة وليس رمز المالك", Toast.LENGTH_SHORT).show();
                    return;
                }
                ownerToken = token;
                gear.setTextColor(CreatorsUi.RED);
                renderBottom();
                Toast.makeText(a, "وضع المالك: اضغط مطولا على أي رسالة", Toast.LENGTH_LONG).show();
                OwnerPanel.show(a, token);
            });
        }

        void modMenu(final String key, final JSONObject m) {
            final String pid = m.optString("pid", "");
            final String token = ownerToken;
            final Dialog md = CreatorsUi.baseDialog(a, false);
            LinearLayout card = new LinearLayout(a);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            card.setPadding(dp(16), dp(14), dp(16), dp(14));
            card.setBackground(CreatorsUi.rounded(CreatorsUi.BG, 22 * d, CreatorsUi.BORDER, d));
            card.addView(CreatorsUi.text(a, m.optString("name", "?"), 16, Color.WHITE, true));

            TextView del = CreatorsUi.pill(a, "حذف الرسالة", CreatorsUi.RED);
            card.addView(del, CreatorsUi.matchWrap(a, 10));
            del.setOnClickListener(v -> {
                md.dismiss();
                CreatorsFirebase.async("DELETE", db + "/chat/messages/" + key + ".json?auth=" + token, null, res -> {
                    Toast.makeText(a, res != null ? "تم الحذف" : "فشلت العملية", Toast.LENGTH_SHORT).show();
                    tickCount = 0;
                    lastSig = "";
                    if (!inFlight) fetch();
                });
            });
            if (!pid.isEmpty()) {
                TextView ban = CreatorsUi.pill(a, "حظر المستخدم", 0xFF7A1C1C);
                card.addView(ban, CreatorsUi.matchWrap(a, 8));
                ban.setOnClickListener(v -> {
                    md.dismiss();
                    OwnerPanel.showBanDialog(a, token, pid, m.optString("name", "?"), null);
                });
                TextView ver = CreatorsUi.pill(a, "التوثيق", CreatorsUi.GREEN);
                card.addView(ver, CreatorsUi.matchWrap(a, 8));
                ver.setOnClickListener(v -> {
                    md.dismiss();
                    OwnerPanel.showVerifyDialog(a, token, pid, m.optString("name", "?"),
                            Badges.typeOf(verified, pid), () -> {
                                tickCount = 0;
                                if (!inFlight) fetch();
                            });
                });
            }
            TextView cancel = CreatorsUi.pill(a, "إغلاق", 0xFF3A2A2A);
            card.addView(cancel, CreatorsUi.matchWrap(a, 8));
            cancel.setOnClickListener(v -> md.dismiss());
            CreatorsUi.showCard(a, md, card, 320, 0);
        }
    }
}
