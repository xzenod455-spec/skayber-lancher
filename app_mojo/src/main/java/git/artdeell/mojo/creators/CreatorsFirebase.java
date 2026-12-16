package git.artdeell.mojo.creators;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

import git.artdeell.mojo.R;

/** Channel requests stored in Firebase Realtime Database (REST). */
final class CreatorsFirebase {
    private static final String ADMIN_EMAIL = "admin@skayber.app";
    private static final String OWNER_EMAIL = "owner@skayber.app";

    /** Result of {@link #request}: status code (-1 = no connection) and body (also for error answers). */
    static final class Resp {
        final int code;
        final String body;
        Resp(int code, String body) { this.code = code; this.body = body == null ? "" : body; }
    }

    static String key(Context c) { return c.getString(R.string.firebase_api_key).trim(); }

    /** Blocking request with explicit content type and optional bearer token. Never throws. */
    static Resp request(String method, String url, String contentType, String body, String bearer) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(10000);
            c.setReadTimeout(15000);
            c.setRequestMethod(method);
            c.setRequestProperty("User-Agent", "SkayberLauncher/1.0");
            c.setRequestProperty("Accept", "application/json");
            if (bearer != null) c.setRequestProperty("Authorization", "Bearer " + bearer);
            if (body != null) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", contentType);
                try (OutputStream out = c.getOutputStream()) { out.write(body.getBytes("UTF-8")); }
            }
            int code = c.getResponseCode();
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            String text = "";
            if (in != null) {
                try (InputStream is = in) {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    byte[] buf = new byte[4096];
                    int n;
                    while ((n = is.read(buf)) > 0 && out.size() < 4000000) out.write(buf, 0, n);
                    text = out.toString("UTF-8");
                }
            }
            return new Resp(code, text);
        } catch (Exception e) {
            return new Resp(-1, "");
        } finally {
            if (c != null) c.disconnect();
        }
    }

    interface Callback { void onDone(String body); }

    static String db(Context c) {
        String url = c.getString(R.string.firebase_db_url).trim();
        while (url.endsWith("/")) url = url.substring(0, url.length() - 1);
        return url.startsWith("https://") ? url : "";
    }

    /** Blocking. Returns the response body, or null on any failure. */
    static String http(String method, String url, String json) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(12000);
            c.setRequestMethod(method);
            if (json != null) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json");
                try (OutputStream out = c.getOutputStream()) { out.write(json.getBytes("UTF-8")); }
            }
            if (c.getResponseCode() != 200) return null;
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) > 0 && out.size() < 4000000) out.write(buf, 0, n);
                return out.toString("UTF-8");
            }
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    static void async(String method, String url, String json, Callback cb) {
        Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            String body = http(method, url, json);
            main.post(() -> cb.onDone(body));
        }).start();
    }

    /** The review code is the admin account password. Gives the token, or null. */
    static void signIn(Context c, String code, Callback cb) { signInAs(c, ADMIN_EMAIL, code, cb); }

    /** The owner code is the owner account password. Gives the token, or null. */
    static void signInOwner(Context c, String code, Callback cb) { signInAs(c, OWNER_EMAIL, code, cb); }

    private static void signInAs(Context c, String email, String code, Callback cb) {
        String body;
        try {
            body = new JSONObject().put("email", email).put("password", code)
                    .put("returnSecureToken", true).toString();
        } catch (Exception e) { cb.onDone(null); return; }
        async("POST", "https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key="
                + key(c), body, res -> {
            String token = null;
            try { if (res != null) token = new JSONObject(res).getString("idToken"); }
            catch (Exception ignored) {}
            cb.onDone(token);
        });
    }
}
