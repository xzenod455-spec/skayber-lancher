package git.artdeell.mojo.creators;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import org.json.JSONObject;

/**
 * Who is chatting. The Google / Discord account decides the name (pid), and a Firebase anonymous
 * account only provides the token that the database rules need.
 */
final class ChatSession {
    private static final String PREFS = "skayber_chat";
    private static final String FORM = "application/x-www-form-urlencoded";

    private static String idToken;
    private static long expiresAt;

    private ChatSession() {}

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static String pid(Context c) { return sp(c).getString("pid", ""); }

    static String name(Context c) { return sp(c).getString("name", ""); }

    static String provider(Context c) { return sp(c).getString("provider", ""); }

    static String uid(Context c) { return sp(c).getString("uid", ""); }

    static boolean signedIn(Context c) { return !pid(c).isEmpty() && !name(c).isEmpty(); }

    static void save(Context c, String pid, String provider, String name) {
        sp(c).edit().putString("pid", pid).putString("provider", provider).putString("name", name).apply();
        DeviceGuard.registerAsync(c);
    }

    /** The badge this person chose to show next to the name ("" = none). */
    static String badge(Context c) { return sp(c).getString("badge", ""); }

    static void setBadge(Context c, String b) { sp(c).edit().putString("badge", b == null ? "" : b).apply(); }

    static void signOut(Context c) {
        sp(c).edit().remove("pid").remove("provider").remove("name").apply();
    }

    /** Blocking. A valid Firebase token for this device, or null when Firebase can't be reached. */
    static synchronized String token(Context c) {
        long now = System.currentTimeMillis();
        if (idToken != null && now < expiresAt - 60000) return idToken;
        String key = CreatorsFirebase.key(c);
        if (key.isEmpty()) return null;
        SharedPreferences prefs = sp(c);
        String refresh = prefs.getString("refresh", "");
        try {
            if (!refresh.isEmpty()) {
                CreatorsFirebase.Resp r = CreatorsFirebase.request("POST",
                        "https://securetoken.googleapis.com/v1/token?key=" + key, FORM,
                        "grant_type=refresh_token&refresh_token=" + Uri.encode(refresh), null);
                if (r.code == -1) return null;
                if (r.code == 200) {
                    JSONObject j = new JSONObject(r.body);
                    idToken = j.getString("id_token");
                    expiresAt = now + Long.parseLong(j.optString("expires_in", "3600")) * 1000L;
                    prefs.edit().putString("refresh", j.optString("refresh_token", refresh))
                            .putString("uid", j.optString("user_id", prefs.getString("uid", ""))).apply();
                    return idToken;
                }
            }
            CreatorsFirebase.Resp r = CreatorsFirebase.request("POST",
                    "https://identitytoolkit.googleapis.com/v1/accounts:signUp?key=" + key,
                    "application/json", "{\"returnSecureToken\":true}", null);
            if (r.code == 200) {
                JSONObject j = new JSONObject(r.body);
                idToken = j.getString("idToken");
                expiresAt = now + Long.parseLong(j.optString("expiresIn", "3600")) * 1000L;
                prefs.edit().putString("refresh", j.getString("refreshToken"))
                        .putString("uid", j.getString("localId")).apply();
                return idToken;
            }
        } catch (Exception ignored) {}
        idToken = null;
        return null;
    }
}
