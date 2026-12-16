package git.artdeell.mojo.creators;

import org.json.JSONObject;

import git.artdeell.mojo.R;

/** The verification badges. The database stores only the type name under /verified/{pid}. */
final class Badges {
    static final String CREATOR = "creator";
    static final String PURPLE = "purple";
    static final String WHITE = "white";
    static final String[] TYPES = {CREATOR, PURPLE, WHITE};

    private Badges() {}

    static String label(String type) {
        if (PURPLE.equals(type)) return "بنفسجي ملكي";
        if (WHITE.equals(type)) return "أبيض ملكي";
        return "أحمر (صانع محتوى)";
    }

    static int icon(String type) {
        if (PURPLE.equals(type)) return R.drawable.skayber_badge_purple;
        if (WHITE.equals(type)) return R.drawable.skayber_badge_white;
        return R.drawable.skayber_verified_badge;
    }

    /** The type name when it is one of the three badges, otherwise null. */
    static String norm(String v) {
        if (CREATOR.equals(v) || PURPLE.equals(v) || WHITE.equals(v)) return v;
        return null;
    }

    /** Type for this account, or null when it is not verified. Old entries (true) count as creator. */
    static String typeOf(JSONObject verified, String pid) {
        if (pid == null || pid.isEmpty() || !verified.has(pid)) return null;
        String v = String.valueOf(verified.opt(pid));
        if (PURPLE.equals(v)) return PURPLE;
        if (WHITE.equals(v)) return WHITE;
        return CREATOR;
    }
}
