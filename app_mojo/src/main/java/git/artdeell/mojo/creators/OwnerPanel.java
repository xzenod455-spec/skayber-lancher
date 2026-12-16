package git.artdeell.mojo.creators;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.net.Uri;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

/** Full control panel for the owner: chat settings, people (ban / verify / reset) and channels. */
final class OwnerPanel {
    private OwnerPanel() {}

    static void show(Activity a, String token) {
        final String db = CreatorsFirebase.db(a);
        if (db.isEmpty()) {
            Toast.makeText(a, "غير مفعّل بعد", Toast.LENGTH_LONG).show();
            return;
        }
        OwnerProfile.ensure(a, token, () -> new Panel(a, db, token).open());
    }


    // ------------------------------------------------------------ shared helpers (also used by the chat)

    private static final long HOUR = 3600L * 1000L;
    private static final long[] BAN_MS = {HOUR, 6 * HOUR, 24 * HOUR, 72 * HOUR, 7 * 24 * HOUR, 30 * 24 * HOUR, Long.MAX_VALUE};
    private static final String[] BAN_LABELS = {"ساعة", "6 ساعات", "يوم", "3 أيام", "أسبوع", "30 يوم", "دائم"};

    /** What /banned/{pid} holds: true (forever) or a number (ban ends at that time). 0 = not banned. */
    static long parseUntil(String raw) {
        if (raw == null) return 0;
        String t = raw.trim();
        if (t.equals("true")) return Long.MAX_VALUE;
        try { return Long.parseLong(t); } catch (Exception e) { return 0; }
    }

    static long untilOf(Object v) {
        if (v == null) return 0;
        if (v instanceof Boolean) return ((Boolean) v) ? Long.MAX_VALUE : 0;
        if (v instanceof Number) return ((Number) v).longValue();
        return parseUntil(v.toString());
    }

    static String describe(long until) {
        if (until == Long.MAX_VALUE) return "حظر دائم";
        return "حتى " + new SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US).format(new Date(until));
    }

    private static Dialog sheet(Activity a, LinearLayout card, int widthDp) {
        Dialog dlg = CreatorsUi.baseDialog(a, false);
        CreatorsUi.showCard(a, dlg, card, widthDp, Math.round(a.getResources().getDisplayMetrics().heightPixels * 0.85f));
        return dlg;
    }

    private static LinearLayout sheetCard(Activity a, String title, String subtitle, LinearLayout body) {
        float d = CreatorsUi.density(a);
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        card.setPadding(CreatorsUi.dp(a, 16), CreatorsUi.dp(a, 14), CreatorsUi.dp(a, 16), CreatorsUi.dp(a, 14));
        card.setBackground(CreatorsUi.rounded(CreatorsUi.BG, 22 * d, CreatorsUi.BORDER, d));
        card.addView(CreatorsUi.text(a, title, 17, Color.WHITE, true));
        if (subtitle != null) card.addView(CreatorsUi.text(a, subtitle, 12, CreatorsUi.GRAY, false), CreatorsUi.matchWrap(a, 2));
        ScrollView sv = new ScrollView(a);
        sv.addView(body);
        card.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return card;
    }

    /** Pick how long to ban: an hour up to forever. done may be null. */
    static void showBanDialog(final Activity a, final String token, final String pid, String name, final Runnable done) {
        showBanDialog(a, token, "banned", pid, name, done);
    }

    /** node: "banned" for accounts, "bannedDevices" for devices. */
    static void showBanDialog(final Activity a, final String token, final String node, final String pid, String name, final Runnable done) {
        final String db = CreatorsFirebase.db(a);
        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        final Dialog[] holder = new Dialog[1];
        for (int i = 0; i < BAN_MS.length; i++) {
            final long ms = BAN_MS[i];
            TextView pill = CreatorsUi.pill(a, BAN_LABELS[i], ms == Long.MAX_VALUE ? CreatorsUi.RED : 0xFF7A1C1C);
            body.addView(pill, CreatorsUi.matchWrap(a, 6));
            pill.setOnClickListener(v -> {
                holder[0].dismiss();
                long until = ms == Long.MAX_VALUE ? Long.MAX_VALUE : System.currentTimeMillis() + ms;
                CreatorsFirebase.async("PUT", db + "/" + node + "/" + Uri.encode(pid) + ".json?auth=" + token,
                        until == Long.MAX_VALUE ? "true" : Long.toString(until), res -> {
                            Toast.makeText(a, res != null ? "تم الحظر" : "فشلت العملية", Toast.LENGTH_SHORT).show();
                            if (res != null && done != null) done.run();
                        });
            });
        }
        TextView cancel = CreatorsUi.pill(a, "إلغاء", 0xFF3A2A2A);
        body.addView(cancel, CreatorsUi.matchWrap(a, 10));
        holder[0] = sheet(a, sheetCard(a, "حظر " + name, "اختر مدة الحظر", body), 340);
        cancel.setOnClickListener(v -> holder[0].dismiss());
    }

    /** Pick the verification type for an account, or remove it. done may be null. */
    static void showVerifyDialog(final Activity a, final String token, final String pid, String name,
                                 String current, final Runnable done) {
        final String db = CreatorsFirebase.db(a);
        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        final Dialog[] holder = new Dialog[1];
        for (final String type : Badges.TYPES) {
            LinearLayout row = new LinearLayout(a);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(CreatorsUi.dp(a, 12), CreatorsUi.dp(a, 8), CreatorsUi.dp(a, 12), CreatorsUi.dp(a, 8));
            float d = CreatorsUi.density(a);
            row.setBackground(CreatorsUi.rounded(type.equals(current) ? 0xFF3A1818 : CreatorsUi.TILE, 16 * d,
                    type.equals(current) ? CreatorsUi.RED : CreatorsUi.TILE_BORDER, d));
            ImageView icon = new ImageView(a);
            icon.setImageResource(Badges.icon(type));
            row.addView(icon, new LinearLayout.LayoutParams(CreatorsUi.dp(a, 34), CreatorsUi.dp(a, 34)));
            TextView label = CreatorsUi.text(a, Badges.label(type) + (type.equals(current) ? "  (الحالي)" : ""), 15, Color.WHITE, true);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            llp.setMarginStart(CreatorsUi.dp(a, 10));
            row.addView(label, llp);
            body.addView(row, CreatorsUi.matchWrap(a, 6));
            row.setOnClickListener(v -> {
                holder[0].dismiss();
                CreatorsFirebase.async("PUT", db + "/verified/" + Uri.encode(pid) + ".json?auth=" + token,
                        JSONObject.quote(type), res -> {
                            Toast.makeText(a, res != null ? "تم التوثيق" : "فشلت العملية", Toast.LENGTH_SHORT).show();
                            if (res != null && done != null) done.run();
                        });
            });
        }
        if (current != null) {
            TextView remove = CreatorsUi.pill(a, "إلغاء التوثيق", 0xFF7A1C1C);
            body.addView(remove, CreatorsUi.matchWrap(a, 8));
            remove.setOnClickListener(v -> {
                holder[0].dismiss();
                CreatorsFirebase.async("DELETE", db + "/verified/" + Uri.encode(pid) + ".json?auth=" + token, null, res -> {
                    Toast.makeText(a, res != null ? "تم إلغاء التوثيق" : "فشلت العملية", Toast.LENGTH_SHORT).show();
                    if (res != null && done != null) done.run();
                });
            });
        }
        TextView cancel = CreatorsUi.pill(a, "إغلاق", 0xFF3A2A2A);
        body.addView(cancel, CreatorsUi.matchWrap(a, 10));
        holder[0] = sheet(a, sheetCard(a, "توثيق " + name, "اختر نوع التوثيق", body), 340);
        cancel.setOnClickListener(v -> holder[0].dismiss());
    }

    private static final class Panel {
        final Activity a;
        final String db;
        final String auth;
        final float d;
        Dialog dialog;
        LinearLayout content;
        TextView tabNews, tabUsers, tabChannels, tabDevices, tabSettings;
        final String token;

        Panel(Activity a, String db, String token) {
            this.a = a;
            this.db = db;
            this.auth = ".json?auth=" + token;
            this.token = token;
            this.d = CreatorsUi.density(a);
        }

        int dp(float v) { return CreatorsUi.dp(a, v); }

        void toast(String s) { Toast.makeText(a, s, Toast.LENGTH_SHORT).show(); }

        void open() {
            dialog = CreatorsUi.baseDialog(a, false);
            LinearLayout card = new LinearLayout(a);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            card.setPadding(dp(14), dp(12), dp(14), dp(12));
            card.setBackground(CreatorsUi.rounded(CreatorsUi.BG, 22 * d, CreatorsUi.BORDER, d));

            LinearLayout header = new LinearLayout(a);
            header.setGravity(Gravity.CENTER_VERTICAL);
            TextView title = CreatorsUi.text(a, "لوحة تحكم المالك", 18, Color.WHITE, true);
            header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView close = CreatorsUi.text(a, "✕", 20, CreatorsUi.GRAY, true);
            close.setPadding(dp(12), dp(4), dp(4), dp(4));
            close.setOnClickListener(v -> dialog.dismiss());
            header.addView(close);
            card.addView(header);

            HorizontalScrollView tabScroll = new HorizontalScrollView(a);
            tabScroll.setHorizontalScrollBarEnabled(false);
            LinearLayout tabs = new LinearLayout(a);
            tabNews = CreatorsUi.pill(a, "الأخبار", CreatorsUi.RED);
            tabUsers = CreatorsUi.pill(a, "المستخدمون", CreatorsUi.TILE);
            tabChannels = CreatorsUi.pill(a, "القنوات", CreatorsUi.TILE);
            tabDevices = CreatorsUi.pill(a, "الأجهزة", CreatorsUi.TILE);
            tabSettings = CreatorsUi.pill(a, "الإعدادات", CreatorsUi.TILE);
            TextView[] tabViews = {tabNews, tabUsers, tabChannels, tabDevices, tabSettings};
            for (TextView t : tabViews) {
                LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                tlp.setMargins(dp(3), dp(8), dp(3), 0);
                tabs.addView(t, tlp);
            }
            tabScroll.addView(tabs);
            card.addView(tabScroll);

            ScrollView scroll = new ScrollView(a);
            content = new LinearLayout(a);
            content.setOrientation(LinearLayout.VERTICAL);
            content.setPadding(0, dp(8), 0, dp(8));
            scroll.addView(content);
            card.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

            tabNews.setOnClickListener(v -> { select(tabNews); newsTab(); });
            tabUsers.setOnClickListener(v -> { select(tabUsers); usersTab(); });
            tabChannels.setOnClickListener(v -> { select(tabChannels); channelsTab(); });
            tabDevices.setOnClickListener(v -> { select(tabDevices); devicesTab(); });
            tabSettings.setOnClickListener(v -> { select(tabSettings); settingsTab(); });

            CreatorsUi.showCard(a, dialog, card, 520, Math.round(a.getResources().getDisplayMetrics().heightPixels * 0.92f));
            newsTab();
        }

        void select(TextView tab) {
            TextView[] all = {tabNews, tabUsers, tabChannels, tabDevices, tabSettings};
            for (TextView t : all) t.setBackground(CreatorsUi.rounded(t == tab ? CreatorsUi.RED : CreatorsUi.TILE, 20 * d, 0, d));
        }

        TextView note(String s) {
            TextView t = CreatorsUi.text(a, s, 14, CreatorsUi.GRAY, false);
            t.setPadding(dp(4), dp(10), dp(4), dp(4));
            return t;
        }

        void put(String path, String body, Runnable ok) {
            CreatorsFirebase.async(body == null ? "DELETE" : "PUT", db + path + auth, body, res -> {
                if (res == null) toast("فشلت العملية (تأكد أن الجلسة لم تنتهِ وأن القواعد منشورة)");
                else if (ok != null) ok.run();
            });
        }

        void confirm(String question, Runnable yes) {
            final Dialog cd = CreatorsUi.baseDialog(a, false);
            LinearLayout card = new LinearLayout(a);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            card.setPadding(dp(16), dp(14), dp(16), dp(14));
            card.setBackground(CreatorsUi.rounded(CreatorsUi.BG, 22 * d, CreatorsUi.BORDER, d));
            card.addView(CreatorsUi.text(a, question, 15, Color.WHITE, true));
            LinearLayout row = new LinearLayout(a);
            TextView ok = CreatorsUi.pill(a, "تأكيد", CreatorsUi.RED);
            TextView no = CreatorsUi.pill(a, "إلغاء", 0xFF3A2A2A);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(dp(4), 0, dp(4), 0);
            row.addView(ok, lp);
            row.addView(no, new LinearLayout.LayoutParams(lp));
            card.addView(row, CreatorsUi.matchWrap(a, 12));
            ok.setOnClickListener(v -> { cd.dismiss(); yes.run(); });
            no.setOnClickListener(v -> cd.dismiss());
            CreatorsUi.showCard(a, cd, card, 320, 0);
        }

        // ------------------------------------------------------------ news

        String postBadge = Badges.PURPLE;

        String badgeText() {
            return "الشارة: " + (postBadge == null ? "بدون" : Badges.label(postBadge));
        }

        void newsTab() {
            content.removeAllViews();
            content.addView(CreatorsUi.text(a, "نشر خبر جديد (بدون حد للطول، والروابط تعمل)", 13, Color.WHITE, true));
            final EditText nameIn = CreatorsUi.input(a, "الاسم الظاهر", InputType.TYPE_CLASS_TEXT);
            nameIn.setText(!OwnerProfile.name(a).isEmpty() ? OwnerProfile.name(a) : "إدارة skayber");
            content.addView(nameIn, CreatorsUi.matchWrap(a, 6));
            final EditText in = CreatorsUi.input(a, "اكتب الخبر...", InputType.TYPE_CLASS_TEXT
                    | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            in.setSingleLine(false);
            in.setMinLines(4);
            in.setGravity(Gravity.TOP | Gravity.START);
            content.addView(in, CreatorsUi.matchWrap(a, 6));
            final TextView badgePill = CreatorsUi.pill(a, badgeText(), CreatorsUi.TILE);
            content.addView(badgePill, CreatorsUi.matchWrap(a, 6));
            badgePill.setOnClickListener(v -> {
                if (postBadge == null) postBadge = Badges.CREATOR;
                else if (Badges.CREATOR.equals(postBadge)) postBadge = Badges.PURPLE;
                else if (Badges.PURPLE.equals(postBadge)) postBadge = Badges.WHITE;
                else postBadge = null;
                badgePill.setText(badgeText());
            });
            TextView post = CreatorsUi.pill(a, "نشر الخبر", CreatorsUi.RED);
            content.addView(post, CreatorsUi.matchWrap(a, 8));
            final LinearLayout list = new LinearLayout(a);
            list.setOrientation(LinearLayout.VERTICAL);
            post.setOnClickListener(v -> {
                String t = in.getText().toString().trim();
                String n = nameIn.getText().toString().trim();
                if (t.isEmpty()) { toast("اكتب الخبر أولا"); return; }
                if (n.isEmpty()) n = "إدارة skayber";
                if (n.length() > 40) n = n.substring(0, 40);
                String body;
                try {
                    JSONObject o = new JSONObject().put("name", n).put("text", t).put("by", OwnerProfile.id(a))
                            .put("ts", new JSONObject().put(".sv", "timestamp"));
                    if (postBadge != null) o.put("badge", postBadge);
                    body = o.toString();
                } catch (Exception e) { return; }
                CreatorsFirebase.async("POST", db + "/news" + auth, body, res -> {
                    if (res == null) { toast("فشل النشر (تأكد من القواعد المنشورة)"); return; }
                    in.setText("");
                    toast("تم نشر الخبر");
                    loadNews(list);
                });
            });
            content.addView(CreatorsUi.text(a, "الأخبار المنشورة", 13, Color.WHITE, true), CreatorsUi.matchWrap(a, 14));
            content.addView(list);
            loadNews(list);
        }

        void loadNews(final LinearLayout list) {
            list.removeAllViews();
            list.addView(note("جاري التحميل..."));
            CreatorsFirebase.async("GET", db + "/news.json?orderBy=%22%24key%22&limitToLast=40", null, res -> {
                if (!dialog.isShowing()) return;
                list.removeAllViews();
                JSONObject all = parse(res);
                List<String> keys = new ArrayList<>();
                Iterator<String> it = all.keys();
                while (it.hasNext()) keys.add(it.next());
                Collections.sort(keys, Collections.reverseOrder());
                if (keys.isEmpty()) { list.addView(note("لا توجد أخبار")); return; }
                SimpleDateFormat fmt = new SimpleDateFormat("MM/dd HH:mm", Locale.US);
                for (final String k : keys) {
                    JSONObject m = all.optJSONObject(k);
                    if (m == null) continue;
                    LinearLayout row = new LinearLayout(a);
                    row.setOrientation(LinearLayout.VERTICAL);
                    row.setPadding(dp(10), dp(8), dp(10), dp(8));
                    row.setBackground(CreatorsUi.rounded(CreatorsUi.TILE, 14 * d, CreatorsUi.TILE_BORDER, d));
                    long ts = m.optLong("ts", 0);
                    row.addView(CreatorsUi.text(a, m.optString("name", "?") + (ts > 0 ? "  •  " + fmt.format(new Date(ts)) : ""),
                            12, CreatorsUi.GRAY, false));
                    String txt = m.optString("text", "");
                    if (txt.length() > 160) txt = txt.substring(0, 160) + "...";
                    row.addView(CreatorsUi.text(a, txt, 14, Color.WHITE, false));
                    TextView del = CreatorsUi.pill(a, "حذف", 0xFF7A1C1C);
                    row.addView(del, CreatorsUi.matchWrap(a, 6));
                    del.setOnClickListener(v -> confirm("حذف هذا الخبر؟", () ->
                            put("/news/" + k, null, () -> { toast("تم الحذف"); loadNews(list); })));
                    list.addView(row, CreatorsUi.matchWrap(a, 6));
                }
            });
        }

        // ------------------------------------------------------------ devices

        JSONObject devices = new JSONObject();
        JSONObject bannedDevs = new JSONObject();
        String devQuery = "";

        void devicesTab() {
            content.removeAllViews();
            content.addView(note("جاري التحميل..."));
            CreatorsFirebase.async("GET", db + "/devices" + auth, null, dv ->
                    CreatorsFirebase.async("GET", db + "/bannedDevices" + auth, null, bd -> {
                        if (!dialog.isShowing()) return;
                        if (dv == null) {
                            content.removeAllViews();
                            content.addView(note("تعذر التحميل"));
                            return;
                        }
                        devices = parse(dv);
                        bannedDevs = parse(bd);
                        renderDevices();
                    }));
        }

        boolean devBanned(String id) { return untilOf(bannedDevs.opt(id)) > System.currentTimeMillis(); }

        void renderDevices() {
            content.removeAllViews();
            int nb = 0;
            Iterator<String> bi = bannedDevs.keys();
            while (bi.hasNext()) if (devBanned(bi.next())) nb++;
            content.addView(CreatorsUi.text(a, "الأجهزة المسجلة: " + devices.length() + "   المحظورة: " + nb,
                    12, CreatorsUi.GRAY, false));
            final EditText search = CreatorsUi.input(a, "بحث بالموديل أو اسم الحساب", InputType.TYPE_CLASS_TEXT);
            search.setText(devQuery);
            content.addView(search, CreatorsUi.matchWrap(a, 6));
            final LinearLayout rows = new LinearLayout(a);
            rows.setOrientation(LinearLayout.VERTICAL);
            content.addView(rows);
            search.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int st, int c, int af) {}
                @Override public void onTextChanged(CharSequence s, int st, int b, int c) {}
                @Override public void afterTextChanged(Editable s) {
                    devQuery = s.toString();
                    fillDevices(rows);
                }
            });
            fillDevices(rows);
        }

        void fillDevices(LinearLayout rows) {
            rows.removeAllViews();
            final String f = devQuery.trim().toLowerCase(Locale.ROOT);
            List<String> ids = new ArrayList<>();
            Iterator<String> it = devices.keys();
            while (it.hasNext()) {
                String id = it.next();
                JSONObject dv = devices.optJSONObject(id);
                if (dv == null) continue;
                String hay = (dv.optString("brand") + " " + dv.optString("model") + " " + dv.optString("name")).toLowerCase(Locale.ROOT);
                if (!f.isEmpty() && !hay.contains(f)) continue;
                ids.add(id);
            }
            Collections.sort(ids, new Comparator<String>() {
                @Override public int compare(String x, String y) {
                    long tx = devices.optJSONObject(x).optLong("ts", 0);
                    long ty = devices.optJSONObject(y).optLong("ts", 0);
                    return tx == ty ? x.compareTo(y) : (tx < ty ? 1 : -1);
                }
            });
            if (ids.isEmpty()) { rows.addView(note("لا توجد أجهزة")); return; }
            SimpleDateFormat fmt = new SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US);
            int shown = 0;
            for (final String id : ids) {
                if (++shown > 60) { rows.addView(note("اكتب في البحث لعرض المزيد")); break; }
                JSONObject dv = devices.optJSONObject(id);
                final String label = (dv.optString("brand") + " " + dv.optString("model")).trim();
                LinearLayout row = new LinearLayout(a);
                row.setOrientation(LinearLayout.VERTICAL);
                row.setPadding(dp(10), dp(8), dp(10), dp(8));
                row.setBackground(CreatorsUi.rounded(CreatorsUi.TILE, 14 * d, CreatorsUi.TILE_BORDER, d));
                row.addView(CreatorsUi.text(a, label.isEmpty() ? "جهاز" : label, 14, Color.WHITE, true));
                String sub = "Android " + dv.optString("release", "?") + " (API " + dv.optInt("sdk", 0) + ")";
                long ts = dv.optLong("ts", 0);
                if (ts > 0) sub += "  •  آخر ظهور " + fmt.format(new Date(ts));
                row.addView(CreatorsUi.text(a, sub, 11, CreatorsUi.GRAY, false));
                if (!dv.optString("name").isEmpty()) {
                    row.addView(CreatorsUi.text(a, "الحساب: " + dv.optString("name"), 12, 0xFFFF8A80, false));
                }
                if (devBanned(id)) {
                    row.addView(CreatorsUi.text(a, "محظور " + describe(untilOf(bannedDevs.opt(id))), 12, CreatorsUi.RED, true));
                }
                LinearLayout btns = new LinearLayout(a);
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                blp.setMargins(dp(2), dp(6), dp(2), 0);
                if (devBanned(id)) {
                    TextView un = CreatorsUi.pill(a, "فك الحظر", CreatorsUi.GREEN);
                    btns.addView(un, blp);
                    un.setOnClickListener(v -> put("/bannedDevices/" + id, null, () -> { toast("تم فك الحظر"); devicesTab(); }));
                } else {
                    TextView ban = CreatorsUi.pill(a, "حظر الجهاز", 0xFF7A1C1C);
                    btns.addView(ban, blp);
                    ban.setOnClickListener(v -> showBanDialog(a, token, "bannedDevices", id, label, () -> devicesTab()));
                }
                TextView rm = CreatorsUi.pill(a, "حذف السجل", 0xFF3A2A2A);
                btns.addView(rm, new LinearLayout.LayoutParams(blp));
                rm.setOnClickListener(v -> confirm("حذف سجل هذا الجهاز؟", () ->
                        put("/devices/" + id, null, () -> { toast("تم الحذف"); devicesTab(); })));
                row.addView(btns);
                rows.addView(row, CreatorsUi.matchWrap(a, 6));
            }
        }

        // ------------------------------------------------------------ settings

        void settingsTab() {
            content.removeAllViews();
            content.addView(note("جاري التحميل..."));
            CreatorsFirebase.async("GET", db + "/settings" + auth, null, res -> {
                if (!dialog.isShowing()) return;
                JSONObject s = parse(res);
                content.removeAllViews();

                TextView editProfile = CreatorsUi.pill(a, "تعديل اسمي وصورتي", CreatorsUi.TILE);
                content.addView(editProfile, CreatorsUi.matchWrap(a, 4));
                editProfile.setOnClickListener(v -> OwnerProfile.setup(a, token, null));

                content.addView(CreatorsUi.text(a, "إحصائيات", 13, Color.WHITE, true), CreatorsUi.matchWrap(a, 14));
                final TextView stats = CreatorsUi.text(a, "جاري الحساب...", 12, CreatorsUi.GRAY, false);
                content.addView(stats, CreatorsUi.matchWrap(a, 4));
                final String[] nodes = {"profiles", "devices", "news", "channels", "requests", "banned", "bannedDevices"};
                final String[] labels = {"الحسابات", "الأجهزة", "الأخبار", "القنوات", "الطلبات", "حظر حسابات", "حظر أجهزة"};
                final int[] cnt = new int[nodes.length];
                for (int i = 0; i < nodes.length; i++) {
                    final int idx = i;
                    CreatorsFirebase.async("GET", db + "/" + nodes[i] + ".json?shallow=true&auth=" + token, null, r -> {
                        cnt[idx] = parse(r).length();
                        StringBuilder sb = new StringBuilder();
                        for (int k = 0; k < nodes.length; k++) {
                            if (k > 0) sb.append("   ");
                            sb.append(labels[k]).append(": ").append(cnt[k]);
                        }
                        stats.setText(sb.toString());
                    });
                }

                content.addView(CreatorsUi.text(a, "رسالة مثبتة أعلى الأخبار (اتركها فارغة للحذف)", 13, Color.WHITE, true), CreatorsUi.matchWrap(a, 16));
                final EditText pin = CreatorsUi.input(a, "الرسالة المثبتة", InputType.TYPE_CLASS_TEXT);
                pin.setText(s.optString("pinned", ""));
                content.addView(pin, CreatorsUi.matchWrap(a, 6));
                TextView savePin = CreatorsUi.pill(a, "حفظ الرسالة المثبتة", CreatorsUi.RED);
                content.addView(savePin, CreatorsUi.matchWrap(a, 6));
                savePin.setOnClickListener(v -> {
                    String t = pin.getText().toString().trim();
                    if (t.length() > 200) t = t.substring(0, 200);
                    put("/settings/pinned", t.isEmpty() ? null : JSONObject.quote(t), () -> toast("تم الحفظ"));
                });

                content.addView(CreatorsUi.text(a, "تحديث التطبيق التلقائي: اكتب رقم النسخة الجديد (مثل v37_11) ورابط تنزيلها، "
                        + "وكل جهاز نسخته أقدم يشوف رسالة تحديث عند فتح التطبيق.", 13, Color.WHITE, true), CreatorsUi.matchWrap(a, 16));
                final EditText verIn = CreatorsUi.input(a, "رقم النسخة الجديد", InputType.TYPE_CLASS_TEXT);
                verIn.setText(s.optString("latestVersion", ""));
                content.addView(verIn, CreatorsUi.matchWrap(a, 6));
                final EditText urlIn = CreatorsUi.input(a, "رابط تنزيل النسخة", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
                urlIn.setTextDirection(View.TEXT_DIRECTION_LTR);
                urlIn.setText(s.optString("updateUrl", ""));
                content.addView(urlIn, CreatorsUi.matchWrap(a, 6));
                TextView saveUpdate = CreatorsUi.pill(a, "حفظ بيانات التحديث", CreatorsUi.RED);
                content.addView(saveUpdate, CreatorsUi.matchWrap(a, 6));
                saveUpdate.setOnClickListener(v -> {
                    String ver = verIn.getText().toString().trim();
                    String url = urlIn.getText().toString().trim();
                    if (ver.isEmpty() || !url.startsWith("http")) {
                        toast("اكتب رقم النسخة ورابطا يبدأ بـ http");
                        return;
                    }
                    put("/settings/latestVersion", JSONObject.quote(ver), () ->
                            put("/settings/updateUrl", JSONObject.quote(url), () -> toast("تم الحفظ")));
                });

                content.addView(CreatorsUi.text(a, "إعلان يظهر لكل مستخدم عند فتح التطبيق (مرة واحدة لكل تغيير)", 13, Color.WHITE, true), CreatorsUi.matchWrap(a, 16));
                final EditText ann = CreatorsUi.input(a, "نص الإعلان", InputType.TYPE_CLASS_TEXT);
                ann.setText(s.optString("announcement", ""));
                content.addView(ann, CreatorsUi.matchWrap(a, 6));
                TextView saveAnn = CreatorsUi.pill(a, "حفظ الإعلان", CreatorsUi.RED);
                content.addView(saveAnn, CreatorsUi.matchWrap(a, 6));
                saveAnn.setOnClickListener(v -> {
                    String t = ann.getText().toString().trim();
                    if (t.length() > 500) t = t.substring(0, 500);
                    put("/settings/announcement", t.isEmpty() ? null : JSONObject.quote(t), () -> toast("تم الحفظ"));
                });

                TextView clear = CreatorsUi.pill(a, "مسح كل الأخبار", 0xFF7A1C1C);
                content.addView(clear, CreatorsUi.matchWrap(a, 18));
                clear.setOnClickListener(v -> confirm("مسح كل الأخبار نهائيا؟", () ->
                        put("/news", null, () -> toast("تم مسح الأخبار"))));
                TextView clearDev = CreatorsUi.pill(a, "مسح سجل الأجهزة (الحظر يبقى)", 0xFF7A1C1C);
                content.addView(clearDev, CreatorsUi.matchWrap(a, 8));
                clearDev.setOnClickListener(v -> confirm("مسح سجل كل الأجهزة؟", () ->
                        put("/devices", null, () -> toast("تم المسح"))));
            });
        }

        // ------------------------------------------------------------ users

        JSONObject profiles = new JSONObject();
        JSONObject verified = new JSONObject();
        JSONObject banned = new JSONObject();
        int userFilter = 0; // 0 all, 1 not verified, 2 verified, 3 banned
        String userQuery = "";

        void usersTab() {
            content.removeAllViews();
            content.addView(note("جاري التحميل..."));
            CreatorsFirebase.async("GET", db + "/profiles" + auth, null, p ->
                    CreatorsFirebase.async("GET", db + "/verified" + auth, null, v ->
                            CreatorsFirebase.async("GET", db + "/banned" + auth, null, b -> {
                                if (!dialog.isShowing()) return;
                                if (p == null) {
                                    content.removeAllViews();
                                    content.addView(note("تعذر التحميل"));
                                    return;
                                }
                                profiles = parse(p);
                                verified = parse(v);
                                banned = parse(b);
                                renderUsers();
                            })));
        }

        JSONObject parse(String s) {
            try { if (s != null && !s.trim().equals("null")) return new JSONObject(s); } catch (Exception ignored) {}
            return new JSONObject();
        }

        boolean isBanned(String pid) { return untilOf(banned.opt(pid)) > System.currentTimeMillis(); }

        void renderUsers() {
            content.removeAllViews();
            int bannedNow = 0;
            Iterator<String> bi = banned.keys();
            while (bi.hasNext()) if (isBanned(bi.next())) bannedNow++;
            content.addView(CreatorsUi.text(a, "الحسابات: " + profiles.length() + "   موثّقون: " + verified.length()
                    + "   محظورون: " + bannedNow, 12, CreatorsUi.GRAY, false));

            LinearLayout chips = new LinearLayout(a);
            final String[] names = {"الكل", "غير موثّق", "موثّق", "محظور"};
            final TextView[] chip = new TextView[names.length];
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            clp.setMargins(dp(2), dp(6), dp(2), 0);
            final LinearLayout rows = new LinearLayout(a);
            rows.setOrientation(LinearLayout.VERTICAL);
            for (int i = 0; i < names.length; i++) {
                final int idx = i;
                chip[i] = CreatorsUi.pill(a, names[i], i == userFilter ? CreatorsUi.RED : CreatorsUi.TILE);
                chips.addView(chip[i], new LinearLayout.LayoutParams(clp));
                chip[i].setOnClickListener(v -> {
                    userFilter = idx;
                    for (int k = 0; k < chip.length; k++) {
                        chip[k].setBackground(CreatorsUi.rounded(k == idx ? CreatorsUi.RED : CreatorsUi.TILE, 20 * d, 0, d));
                    }
                    fillUsers(rows);
                });
            }
            content.addView(chips);

            final EditText search = CreatorsUi.input(a, "بحث بالاسم", InputType.TYPE_CLASS_TEXT);
            search.setText(userQuery);
            content.addView(search, CreatorsUi.matchWrap(a, 6));
            content.addView(rows);
            search.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int st, int c, int af) {}
                @Override public void onTextChanged(CharSequence s, int st, int b, int c) {}
                @Override public void afterTextChanged(Editable s) {
                    userQuery = s.toString();
                    fillUsers(rows);
                }
            });
            fillUsers(rows);
        }

        void fillUsers(LinearLayout rows) {
            rows.removeAllViews();
            final String f = userQuery.trim().toLowerCase(Locale.ROOT);
            List<String> pids = new ArrayList<>();
            Iterator<String> it = profiles.keys();
            while (it.hasNext()) {
                String pid = it.next();
                JSONObject pr = profiles.optJSONObject(pid);
                if (pr == null) continue;
                if (!f.isEmpty() && !pr.optString("name").toLowerCase(Locale.ROOT).contains(f)) continue;
                boolean ver = verified.has(pid);
                if (userFilter == 1 && ver) continue;
                if (userFilter == 2 && !ver) continue;
                if (userFilter == 3 && !isBanned(pid)) continue;
                pids.add(pid);
            }
            // newest accounts first, so new sign-ups are easy to find and verify
            Collections.sort(pids, new Comparator<String>() {
                @Override public int compare(String x, String y) {
                    long tx = profiles.optJSONObject(x).optLong("ts", 0);
                    long ty = profiles.optJSONObject(y).optLong("ts", 0);
                    return tx == ty ? x.compareTo(y) : (tx < ty ? 1 : -1);
                }
            });
            if (pids.isEmpty()) { rows.addView(note("لا يوجد مستخدمون")); return; }
            int shown = 0;
            for (final String pid : pids) {
                if (++shown > 60) { rows.addView(note("اكتب في البحث لعرض المزيد")); break; }
                rows.addView(userRow(pid, profiles.optJSONObject(pid)), CreatorsUi.matchWrap(a, 6));
            }
        }

        View userRow(final String pid, JSONObject pr) {
            final String name = pr.optString("name", "?");
            LinearLayout box = new LinearLayout(a);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(dp(10), dp(8), dp(10), dp(8));
            box.setBackground(CreatorsUi.rounded(CreatorsUi.TILE, 16 * d, CreatorsUi.TILE_BORDER, d));

            final String type = Badges.typeOf(verified, pid);
            LinearLayout top = new LinearLayout(a);
            top.setGravity(Gravity.CENTER_VERTICAL);
            top.addView(CreatorsUi.text(a, name, 15, Color.WHITE, true));
            if (type != null) {
                ImageView icon = new ImageView(a);
                icon.setImageResource(Badges.icon(type));
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(20), dp(20));
                ilp.setMarginStart(dp(5));
                top.addView(icon, ilp);
            }
            box.addView(top);
            long ts = pr.optLong("ts", 0);
            String info = ("discord".equals(pr.optString("provider")) ? "Discord" : "Google")
                    + (ts > 0 ? "  •  " + new SimpleDateFormat("yyyy/MM/dd", Locale.US).format(new Date(ts)) : "")
                    + (type != null ? "  •  " + Badges.label(type) : "");
            box.addView(CreatorsUi.text(a, info, 11, CreatorsUi.GRAY, false));
            final boolean isBan = isBanned(pid);
            if (isBan) box.addView(CreatorsUi.text(a, "⛔ " + describe(untilOf(banned.opt(pid))), 11, 0xFFFF8A80, false));

            LinearLayout row = new LinearLayout(a);
            TextView ver = CreatorsUi.pill(a, type == null ? "توثيق" : "نوع التوثيق", CreatorsUi.GREEN);
            TextView ban = CreatorsUi.pill(a, isBan ? "فك الحظر" : "حظر", 0xFF7A1C1C);
            TextView del = CreatorsUi.pill(a, "حذف الاسم", 0xFF3A2A2A);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(dp(3), 0, dp(3), 0);
            row.addView(ver, lp);
            row.addView(ban, new LinearLayout.LayoutParams(lp));
            row.addView(del, new LinearLayout.LayoutParams(lp));
            box.addView(row, CreatorsUi.matchWrap(a, 8));

            final String token = auth.substring(".json?auth=".length());
            ver.setOnClickListener(v -> showVerifyDialog(a, token, pid, name, type, this::usersTab));
            ban.setOnClickListener(v -> {
                if (isBan) put("/banned/" + Uri.encode(pid), null, () -> { toast("تم فك الحظر"); usersTab(); });
                else showBanDialog(a, token, pid, name, this::usersTab);
            });
            del.setOnClickListener(v -> confirm("حذف حساب " + name + " ليختار اسما جديدا؟", () ->
                    put("/names/" + Uri.encode(ChatUi.nameKey(name)), null, () ->
                            put("/profiles/" + Uri.encode(pid), null, () -> {
                                toast("تم الحذف");
                                usersTab();
                            }))));
            return box;
        }

        // ------------------------------------------------------------ channels

        void channelsTab() {
            content.removeAllViews();
            TextView review = CreatorsUi.pill(a, "مراجعة طلبات القنوات", CreatorsUi.RED);
            content.addView(review, CreatorsUi.matchWrap(a, 4));
            review.setOnClickListener(v -> CreatorsUi.showReview(a, auth.substring(".json?auth=".length())));
            content.addView(note("القنوات المقبولة"));
            CreatorsFirebase.async("GET", db + "/channels" + auth, null, res -> {
                if (!dialog.isShowing()) return;
                JSONObject all = parse(res);
                if (all.length() == 0) { content.addView(note("لا توجد قنوات")); return; }
                Iterator<String> it = all.keys();
                while (it.hasNext()) {
                    final String id = it.next();
                    JSONObject ch = all.optJSONObject(id);
                    if (ch == null) continue;
                    content.addView(channelRow(id, ch), CreatorsUi.matchWrap(a, 6));
                }
            });
        }

        View channelRow(final String id, JSONObject ch) {
            final String pid = ch.optString("pid", "");
            final LinearLayout box = new LinearLayout(a);
            box.setGravity(Gravity.CENTER_VERTICAL);
            box.setPadding(dp(10), dp(8), dp(10), dp(8));
            box.setBackground(CreatorsUi.rounded(CreatorsUi.TILE, 16 * d, CreatorsUi.TILE_BORDER, d));
            LinearLayout texts = new LinearLayout(a);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.addView(CreatorsUi.text(a, ch.optString("name", "?"), 15, Color.WHITE, true));
            TextView link = CreatorsUi.text(a, ch.optString("url", "").replace("https://www.youtube.com/", ""), 11, CreatorsUi.GRAY, false);
            link.setSingleLine(true);
            link.setEllipsize(android.text.TextUtils.TruncateAt.END);
            link.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            texts.addView(link);
            box.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView del = CreatorsUi.pill(a, "حذف", CreatorsUi.RED);
            box.addView(del);
            del.setOnClickListener(v -> confirm("حذف هذه القناة من القائمة؟", () ->
                    put("/channels/" + Uri.encode(id), null, () -> {
                        box.setVisibility(View.GONE);
                        if (!pid.isEmpty()) put("/verified/" + Uri.encode(pid), null, null);
                        toast("تم الحذف");
                    })));
            return box;
        }
    }
}
