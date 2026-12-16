package git.artdeell.mojo.creators;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Build;
import android.provider.Settings;
import git.artdeell.mojo.BuildConfig;
import git.artdeell.mojo.Tools;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;
import org.json.JSONTokener;

import java.security.MessageDigest;
import java.util.UUID;

/**
 * Device registration for user management. It only runs after the person agrees on a notice screen.
 * It stores the device model, Android version, a hashed device id and the last time the app opened,
 * so the owner can ban a device. It also shows the owner's announcement once per change.
 */
public final class DeviceGuard {
    private static final String PREFS = "skayber_device";
    private static boolean started;

    private DeviceGuard() {}

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Call when the main menu opens. */
    public static void check(final Activity a) {
        if (started) return;
        final String db = CreatorsFirebase.db(a);
        if (db.isEmpty()) return;
        started = true;
        if (sp(a).getBoolean("consent", false)) { run(a, db); return; }
        askConsent(a, db);
    }

    /** A hash of the Android id, so the real id is never stored. Survives reinstalling the app. */
    static String deviceId(Context c) {
        SharedPreferences prefs = sp(c);
        String id = prefs.getString("id", "");
        if (!id.isEmpty()) return id;
        String raw = null;
        try { raw = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ANDROID_ID); } catch (Exception ignored) {}
        if (raw == null || raw.isEmpty() || raw.equals("9774d56d682e549c")) raw = UUID.randomUUID().toString();
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(("skayber:" + raw).getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 12; i++) sb.append(String.format("%02x", h[i]));
            id = sb.toString();
        } catch (Exception e) {
            id = UUID.randomUUID().toString().replace("-", "").substring(0, 24);
        }
        prefs.edit().putString("id", id).apply();
        return id;
    }

    /** Blocking. Writes this device's record. Never throws. */
    static void register(Context c, String db, String token) {
        try {
            SharedPreferences prefs = sp(c);
            long first = prefs.getLong("first", 0);
            if (first == 0) {
                first = System.currentTimeMillis();
                prefs.edit().putLong("first", first).apply();
            }
            JSONObject o = new JSONObject()
                    .put("uid", ChatSession.uid(c))
                    .put("brand", Build.MANUFACTURER)
                    .put("model", Build.MODEL)
                    .put("sdk", Build.VERSION.SDK_INT)
                    .put("release", Build.VERSION.RELEASE)
                    .put("first", first)
                    .put("ts", new JSONObject().put(".sv", "timestamp"));
            if (ChatSession.signedIn(c)) o.put("pid", ChatSession.pid(c)).put("name", ChatSession.name(c));
            CreatorsFirebase.request("PUT", db + "/devices/" + deviceId(c) + ".json?auth=" + token,
                    "application/json", o.toString(), null);
        } catch (Exception ignored) {}
    }

    /** Updates the record (for example after signing in, to link the account). Only after consent. */
    static void registerAsync(final Context c) {
        final String db = CreatorsFirebase.db(c);
        if (db.isEmpty() || !sp(c).getBoolean("consent", false)) return;
        new Thread(() -> {
            String token = ChatSession.token(c);
            if (token != null) register(c, db, token);
        }).start();
    }

    private static void run(final Activity a, final String db) {
        new Thread(() -> {
            String token = ChatSession.token(a);
            if (token == null) return;
            CreatorsFirebase.Resp r = CreatorsFirebase.request("GET",
                    db + "/bannedDevices/" + deviceId(a) + ".json?auth=" + token, null, null, null);
            if (r.code == 200) {
                final long until = OwnerPanel.parseUntil(r.body.trim());
                if (until > System.currentTimeMillis()) {
                    a.runOnUiThread(() -> showBanned(a, until));
                    return;
                }
            }
            register(a, db, token);
            CreatorsFirebase.Resp settingsResp = CreatorsFirebase.request("GET",
                    db + "/settings.json?auth=" + token, null, null, null);
            if (settingsResp.code != 200 || settingsResp.body.trim().equals("null")) return;
            JSONObject settings;
            try { settings = new JSONObject(settingsResp.body); } catch (Exception e) { return; }

            String latest = settings.optString("latestVersion", "").trim();
            String updateUrl = settings.optString("updateUrl", "").trim();
            if (!latest.isEmpty() && updateUrl.startsWith("http")
                    && !latest.equals(BuildConfig.VERSION_NAME)) {
                a.runOnUiThread(() -> showUpdate(a, latest, updateUrl));
            }

            String msg = settings.optString("announcement", "");
            if (!msg.isEmpty() && !msg.equals(sp(a).getString("ann", ""))) {
                a.runOnUiThread(() -> showAnnouncement(a, msg));
            }
        }).start();
    }

    private static LinearLayout card(Activity a) {
        float d = CreatorsUi.density(a);
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        card.setPadding(CreatorsUi.dp(a, 16), CreatorsUi.dp(a, 14), CreatorsUi.dp(a, 16), CreatorsUi.dp(a, 14));
        card.setBackground(CreatorsUi.rounded(CreatorsUi.BG, 22 * d, CreatorsUi.BORDER, d));
        return card;
    }

    private static void askConsent(final Activity a, final String db) {
        final Dialog dlg = CreatorsUi.baseDialog(a, false);
        dlg.setCancelable(false);
        dlg.setCanceledOnTouchOutside(false);
        LinearLayout card = card(a);
        card.addView(CreatorsUi.text(a, "الأذونات", 18, Color.WHITE, true));
        card.addView(CreatorsUi.text(a,
                "السماح للتطبيق أن يصلك الأخبار والإشعارات 🔔",
                13, CreatorsUi.GRAY, false), CreatorsUi.matchWrap(a, 8));
        card.addView(CreatorsUi.text(a,
                "يسجّل التطبيق أيضًا معرّفًا مشفّرًا لجهازك (موديل الجهاز ونسخة أندرويد) لمنع المخالفين وإدارة الحسابات.",
                13, 0xFFE53935, true), CreatorsUi.matchWrap(a, 6));
        card.addView(CreatorsUi.text(a,
                "لا يسجّل رقم هاتفك ولا موقعك ولا ملفاتك ولا رسائلك.",
                12, CreatorsUi.GRAY, false), CreatorsUi.matchWrap(a, 4));
        card.addView(CreatorsUi.text(a,
                "لحماية خصوصيتك وعدم اختراقها، وهذه هي صدق شركتنا. ثقتكم بينا تهمنا ®️",
                12, CreatorsUi.GRAY, false), CreatorsUi.matchWrap(a, 10));
        TextView ok = CreatorsUi.pill(a, "موافق", CreatorsUi.RED);
        TextView no = CreatorsUi.pill(a, "رفض والخروج", 0xFF3A2A2A);
        card.addView(ok, CreatorsUi.matchWrap(a, 14));
        card.addView(no, CreatorsUi.matchWrap(a, 8));
        ok.setOnClickListener(v -> {
            sp(a).edit().putBoolean("consent", true).apply();
            dlg.dismiss();
            run(a, db);
        });
        no.setOnClickListener(v -> {
            dlg.dismiss();
            a.finishAffinity();
        });
        CreatorsUi.showCard(a, dlg, card, 340, 0);
    }

    private static void showBanned(final Activity a, long until) {
        final Dialog dlg = CreatorsUi.baseDialog(a, false);
        dlg.setCancelable(false);
        dlg.setCanceledOnTouchOutside(false);
        LinearLayout card = card(a);
        card.addView(CreatorsUi.text(a, "تم حظر جهازك من التطبيق", 18, Color.WHITE, true));
        card.addView(CreatorsUi.text(a, OwnerPanel.describe(until), 14, CreatorsUi.GRAY, false), CreatorsUi.matchWrap(a, 8));
        TextView exit = CreatorsUi.pill(a, "خروج", CreatorsUi.RED);
        card.addView(exit, CreatorsUi.matchWrap(a, 14));
        exit.setOnClickListener(v -> { dlg.dismiss(); a.finishAffinity(); });
        CreatorsUi.showCard(a, dlg, card, 340, 0);
    }

    /** The owner sets latestVersion / updateUrl under /settings; shown once per version, opens the link to update. */
    private static void showUpdate(final Activity a, final String latest, final String url) {
        String seen = sp(a).getString("updateSeen", "");
        if (seen.equals(latest)) return;
        final Dialog dlg = CreatorsUi.baseDialog(a, false);
        LinearLayout card = card(a);
        card.addView(CreatorsUi.text(a, "تحديث جديد متاح", 18, Color.WHITE, true));
        card.addView(CreatorsUi.text(a, "النسخة الحالية " + BuildConfig.VERSION_NAME + "، والمتاحة " + latest
                + ". حدّث التطبيق لتحسين الأداء وإصلاح المشاكل.", 13, CreatorsUi.GRAY, false), CreatorsUi.matchWrap(a, 8));
        TextView update = CreatorsUi.pill(a, "تحديث الآن", CreatorsUi.RED);
        TextView later = CreatorsUi.pill(a, "لاحقا", 0xFF3A2A2A);
        card.addView(update, CreatorsUi.matchWrap(a, 14));
        card.addView(later, CreatorsUi.matchWrap(a, 8));
        update.setOnClickListener(v -> {
            sp(a).edit().putString("updateSeen", latest).apply();
            dlg.dismiss();
            Tools.openURL(a, url);
        });
        later.setOnClickListener(v -> {
            sp(a).edit().putString("updateSeen", latest).apply();
            dlg.dismiss();
        });
        CreatorsUi.showCard(a, dlg, card, 340, 0);
    }

    private static void showAnnouncement(final Activity a, final String msg) {
        final Dialog dlg = CreatorsUi.baseDialog(a, false);
        LinearLayout card = card(a);
        card.addView(CreatorsUi.text(a, "إعلان", 18, Color.WHITE, true));
        TextView body = CreatorsUi.text(a, msg, 14, Color.WHITE, false);
        android.text.util.Linkify.addLinks(body, android.text.util.Linkify.WEB_URLS);
        body.setLinkTextColor(0xFFFF8A80);
        card.addView(body, CreatorsUi.matchWrap(a, 8));
        TextView ok = CreatorsUi.pill(a, "تمام", CreatorsUi.RED);
        card.addView(ok, CreatorsUi.matchWrap(a, 14));
        ok.setOnClickListener(v -> {
            sp(a).edit().putString("ann", msg).apply();
            dlg.dismiss();
        });
        CreatorsUi.showCard(a, dlg, card, 340, 0);
    }
}
