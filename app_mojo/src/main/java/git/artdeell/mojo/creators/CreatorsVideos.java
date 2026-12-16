package git.artdeell.mojo.creators;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Latest uploads of the approved channels, read from YouTube's public feeds. */
final class CreatorsVideos {
    static final class Video {
        String id, title, date, author;
    }
    interface Callback { void onDone(List<Video> videos); }

    /** Only videos published within this many days are shown. */
    static final int MAX_AGE_DAYS = 7;

    private static final Pattern ID = Pattern.compile("(?:/channel/|channel_id=|\"externalId\":\")(UC[\\w-]{22})");

    static void load(JSONArray channels, Callback cb) {
        final Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            List<Video> all = new ArrayList<>();
            final long oldest = System.currentTimeMillis() - MAX_AGE_DAYS * 24L * 60 * 60 * 1000;
            for (int i = 0; channels != null && i < channels.length(); i++) {
                JSONObject ch = channels.optJSONObject(i);
                if (ch == null) continue;
                try {
                    String url = ch.optString("url");
                    Matcher m = ID.matcher(url);
                    if (!m.find()) {
                        m = ID.matcher(get(url));
                        if (!m.find()) continue;
                    }
                    String[] entries = get("https://www.youtube.com/feeds/videos.xml?channel_id=" + m.group(1)).split("<entry>");
                    for (int e = 1; e < entries.length; e++) {
                        Video v = new Video();
                        v.id = tag(entries[e], "yt:videoId");
                        v.title = tag(entries[e], "title").replace("&quot;", "\"").replace("&#39;", "'")
                                .replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&");
                        v.date = tag(entries[e], "published");
                        v.author = ch.optString("name");
                        if (!v.id.isEmpty() && publishedAfter(v.date, oldest)) all.add(v);
                    }
                } catch (Exception ignored) {} // one bad channel must not hide the others
            }
            Collections.sort(all, (x, y) -> y.date.compareTo(x.date));
            main.post(() -> cb.onDone(all));
        }).start();
    }

    /** Feed dates look like 2026-12-15T10:00:00+00:00 (always UTC). */
    private static boolean publishedAfter(String date, long oldest) {
        try {
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US);
            f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
            return f.parse(date.substring(0, 19)).getTime() >= oldest;
        } catch (Exception e) {
            return false;
        }
    }

    private static String tag(String xml, String name) {
        int a = xml.indexOf("<" + name + ">"), b = xml.indexOf("</" + name + ">");
        return a < 0 || b < a ? "" : xml.substring(a + name.length() + 2, b);
    }

    private static String get(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(12000);
        c.setRequestProperty("Cookie", "SOCS=CAI");
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0 && out.size() < 3000000) out.write(buf, 0, n);
            return out.toString("UTF-8");
        } finally {
            c.disconnect();
        }
    }
}
