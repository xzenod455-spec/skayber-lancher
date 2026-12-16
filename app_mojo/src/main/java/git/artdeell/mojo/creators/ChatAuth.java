package git.artdeell.mojo.creators;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import git.artdeell.mojo.R;
import git.artdeell.mojo.Tools;

/** Sign in with Discord (OAuth in a web view) or Google (device code), only to learn who the person is. */
final class ChatAuth {
    private static final String FORM = "application/x-www-form-urlencoded";

    interface Result { void done(String pid, String provider, String suggestedName); }

    private ChatAuth() {}

    static boolean discordReady(Context c) { return !c.getString(R.string.discord_client_id).trim().isEmpty(); }

    static boolean googleReady(Context c) {
        return !c.getString(R.string.google_client_id).trim().isEmpty()
                && !c.getString(R.string.google_client_secret).trim().isEmpty();
    }

    private static void toast(Activity a, String s) {
        a.runOnUiThread(() -> Toast.makeText(a, s, Toast.LENGTH_LONG).show());
    }

    // ------------------------------------------------------------------ Discord

    static void discord(final Activity a, final Result cb) {
        final String clientId = a.getString(R.string.discord_client_id).trim();
        final String redirect = a.getString(R.string.discord_redirect_uri).trim();
        if (clientId.isEmpty()) {
            toast(a, "الدخول بديسكورد غير مفعّل بعد");
            return;
        }
        final Dialog dialog = new Dialog(a, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        FrameLayout root = new FrameLayout(a);
        root.setBackgroundColor(Color.BLACK);
        final WebView web = new WebView(a);
        WebSettings ws = web.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        root.addView(web, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        TextView close = CreatorsUi.text(a, "✕", 22, Color.WHITE, true);
        close.setPadding(CreatorsUi.dp(a, 14), CreatorsUi.dp(a, 8), CreatorsUi.dp(a, 14), CreatorsUi.dp(a, 8));
        close.setBackgroundColor(0xAA000000);
        close.setOnClickListener(v -> dialog.dismiss());
        root.addView(close, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END));

        final boolean[] handled = {false};
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) { return intercept(url); }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return intercept(request.getUrl().toString());
            }

            private boolean intercept(String url) {
                if (url == null || !url.startsWith(redirect)) return false;
                if (handled[0]) return true;
                handled[0] = true;
                final String token = fragmentParam(url, "access_token");
                dialog.dismiss();
                if (token == null) return true;
                new Thread(() -> {
                    CreatorsFirebase.Resp r = CreatorsFirebase.request(
                            "GET", "https://discord.com/api/v10/users/@me", null, null, token);
                    try {
                        if (r.code != 200) throw new Exception("discord " + r.code);
                        JSONObject me = new JSONObject(r.body);
                        String id = me.getString("id");
                        String shown = me.optString("global_name", "");
                        if (shown.isEmpty() || shown.equals("null")) shown = me.optString("username", "");
                        final String suggested = shown;
                        a.runOnUiThread(() -> cb.done(hashId("discord_" + id), "discord", suggested));
                    } catch (Exception e) {
                        toast(a, "تعذر الدخول بديسكورد");
                    }
                }).start();
                return true;
            }
        });
        dialog.setOnDismissListener(x -> new Handler(Looper.getMainLooper()).post(() -> {
            root.removeAllViews();
            web.destroy();
        }));
        dialog.setContentView(root);
        dialog.show();
        web.loadUrl("https://discord.com/oauth2/authorize?client_id=" + Uri.encode(clientId)
                + "&response_type=token&scope=identify&prompt=consent&redirect_uri=" + Uri.encode(redirect));
    }

    /** The database only ever sees this hash, never the real Discord / Google id. */
    private static String hashId(String raw) {
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            byte[] h = md.digest(("skayber:" + raw).getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 16; i++) sb.append(String.format("%02x", h[i] & 0xff));
            return sb.toString();
        } catch (Exception e) {
            return "x" + Integer.toHexString(raw.hashCode());
        }
    }

    private static String fragmentParam(String url, String key) {
        try {
            String frag = Uri.parse(url).getFragment();
            if (frag == null) return null;
            for (String part : frag.split("&")) {
                int eq = part.indexOf('=');
                if (eq > 0 && part.substring(0, eq).equals(key)) return Uri.decode(part.substring(eq + 1));
            }
        } catch (Exception ignored) {}
        return null;
    }

    // ------------------------------------------------------------------ Google (device flow)

    static void google(final Activity a, final Result cb) {
        final String clientId = a.getString(R.string.google_client_id).trim();
        final String secret = a.getString(R.string.google_client_secret).trim();
        if (clientId.isEmpty() || secret.isEmpty()) {
            toast(a, "الدخول بجوجل غير مفعّل بعد");
            return;
        }
        final float d = CreatorsUi.density(a);
        final Dialog dialog = CreatorsUi.baseDialog(a, false);
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        card.setPadding(CreatorsUi.dp(a, 16), CreatorsUi.dp(a, 14), CreatorsUi.dp(a, 16), CreatorsUi.dp(a, 14));
        card.setBackground(CreatorsUi.rounded(CreatorsUi.BG, 22 * d, CreatorsUi.BORDER, d));
        card.addView(CreatorsUi.text(a, "الدخول بحساب جوجل", 18, Color.WHITE, true));
        final TextView info = CreatorsUi.text(a, "جاري التجهيز...", 14, CreatorsUi.GRAY, false);
        card.addView(info, CreatorsUi.matchWrap(a, 8));
        final TextView codeView = CreatorsUi.text(a, "", 30, Color.WHITE, true);
        codeView.setGravity(Gravity.CENTER);
        codeView.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        codeView.setTextDirection(View.TEXT_DIRECTION_LTR);
        card.addView(codeView, CreatorsUi.matchWrap(a, 8));
        final TextView open = CreatorsUi.pill(a, "فتح صفحة جوجل", CreatorsUi.RED);
        open.setVisibility(View.GONE);
        card.addView(open, CreatorsUi.matchWrap(a, 8));
        TextView cancel = CreatorsUi.pill(a, "إلغاء", 0xFF3A2A2A);
        card.addView(cancel, CreatorsUi.matchWrap(a, 8));
        cancel.setOnClickListener(v -> dialog.dismiss());

        final boolean[] stop = {false};
        dialog.setOnDismissListener(x -> stop[0] = true);
        CreatorsUi.showCard(a, dialog, card, 380, 0);

        new Thread(() -> {
            CreatorsFirebase.Resp r = CreatorsFirebase.request("POST", "https://oauth2.googleapis.com/device/code",
                    FORM, "client_id=" + Uri.encode(clientId) + "&scope=" + Uri.encode("openid email profile"), null);
            String deviceCode, userCode, pageUrl;
            int interval;
            long lifetime;
            try {
                if (r.code != 200) throw new Exception("device " + r.code);
                JSONObject j = new JSONObject(r.body);
                deviceCode = j.getString("device_code");
                userCode = j.getString("user_code");
                pageUrl = j.optString("verification_url", j.optString("verification_uri", "https://www.google.com/device"));
                interval = Math.max(3, j.optInt("interval", 5));
                lifetime = j.optLong("expires_in", 600);
            } catch (Exception e) {
                a.runOnUiThread(() -> dialog.dismiss());
                toast(a, "تعذر بدء الدخول بجوجل");
                return;
            }
            final String shownCode = userCode;
            final String shownUrl = pageUrl;
            a.runOnUiThread(() -> {
                info.setText("افتح صفحة جوجل وأدخل هذا الرمز، ثم ارجع هنا:");
                codeView.setText(shownCode);
                open.setVisibility(View.VISIBLE);
                open.setOnClickListener(v -> {
                    try {
                        ClipboardManager cm = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
                        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("code", shownCode));
                    } catch (Exception ignored) {}
                    Tools.openURL(a, shownUrl);
                });
            });

            long end = System.currentTimeMillis() + lifetime * 1000L;
            while (!stop[0] && System.currentTimeMillis() < end) {
                try { Thread.sleep(interval * 1000L); } catch (InterruptedException e) { return; }
                if (stop[0]) return;
                CreatorsFirebase.Resp t = CreatorsFirebase.request("POST", "https://oauth2.googleapis.com/token", FORM,
                        "client_id=" + Uri.encode(clientId) + "&client_secret=" + Uri.encode(secret)
                                + "&device_code=" + Uri.encode(deviceCode)
                                + "&grant_type=" + Uri.encode("urn:ietf:params:oauth:grant-type:device_code"), null);
                if (t.code == 200) {
                    try {
                        String idToken = new JSONObject(t.body).getString("id_token");
                        String[] parts = idToken.split("\\.");
                        String payload = new String(Base64.decode(parts[1],
                                Base64.URL_SAFE | Base64.NO_PADDING | Base64.NO_WRAP), "UTF-8");
                        JSONObject me = new JSONObject(payload);
                        final String id = me.getString("sub");
                        String shown = me.optString("name", "");
                        if (shown.isEmpty()) shown = me.optString("given_name", "");
                        final String suggested = shown;
                        a.runOnUiThread(() -> {
                            dialog.dismiss();
                            cb.done(hashId("google_" + id), "google", suggested);
                        });
                    } catch (Exception e) {
                        a.runOnUiThread(() -> dialog.dismiss());
                        toast(a, "تعذر الدخول بجوجل");
                    }
                    return;
                }
                String err = "";
                try { err = new JSONObject(t.body).optString("error", ""); } catch (Exception ignored) {}
                if (err.equals("slow_down")) interval += 5;
                else if (t.code == -1 || err.equals("authorization_pending")) continue;
                else break;
            }
            if (!stop[0]) {
                a.runOnUiThread(() -> dialog.dismiss());
                toast(a, "لم يكتمل الدخول بجوجل");
            }
        }).start();
    }
}
