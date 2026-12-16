package git.artdeell.mojo.creators;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.ViewOutlineProvider;
import android.widget.ImageView;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import git.artdeell.mojo.R;

/** Loads the creators list and channel pictures. */
public final class CreatorsApi {
    private static final ExecutorService POOL = Executors.newFixedThreadPool(4);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final LruCache<String, Bitmap> IMAGES = new LruCache<>(60);

    private CreatorsApi() {}

    public interface Callback {
        void onDone(JSONObject result);
    }

    /** Online list if reachable, otherwise the copy shipped inside the APK. Calls back on the main thread. */
    public static void loadChannels(Context ctx, Callback cb) {
        final Context app = ctx.getApplicationContext();
        final String url = app.getString(R.string.creators_list_url).trim();
        POOL.execute(() -> {
            JSONObject result = null;
            if (url.startsWith("https://")) {
                HttpURLConnection c = null;
                try {
                    c = (HttpURLConnection) new URL(url).openConnection();
                    c.setConnectTimeout(8000);
                    c.setReadTimeout(12000);
                    if (c.getResponseCode() == 200) result = new JSONObject(readAll(c.getInputStream()));
                } catch (Exception ignored) {
                } finally {
                    if (c != null) c.disconnect();
                }
            }
            if (result == null) {
                try {
                    result = new JSONObject(readAll(app.getAssets().open("creators.json")));
                } catch (Exception e) {
                    result = new JSONObject();
                }
            }
            // channels accepted from the review screen
            String db = CreatorsFirebase.db(app);
            if (!db.isEmpty()) {
                try {
                    String body = CreatorsFirebase.http("GET", db + "/channels.json", null);
                    if (body != null && !body.trim().equals("null")) {
                        JSONObject accepted = new JSONObject(body);
                        org.json.JSONArray list = result.optJSONArray("channels");
                        if (list == null) result.put("channels", list = new org.json.JSONArray());
                        java.util.Iterator<String> keys = accepted.keys();
                        while (keys.hasNext()) list.put(accepted.getJSONObject(keys.next()));
                    }
                } catch (Exception ignored) {}
            }
            final JSONObject r = result;
            MAIN.post(() -> cb.onDone(r));
        });
    }

    private static String readAll(InputStream in) throws Exception {
        try (InputStream is = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = is.read(buf)) > 0) {
                out.write(buf, 0, n);
                if (out.size() > 4 * 1024 * 1024) break;
            }
            return out.toString("UTF-8");
        }
    }

    private static final java.util.Map<String, String> AVATAR_URLS = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.regex.Pattern OG_IMAGE =
            java.util.regex.Pattern.compile("<meta property=\"og:image\" content=\"([^\"]+)\"");
    private static final java.util.regex.Pattern JSON_AVATAR =
            java.util.regex.Pattern.compile("\"avatar\":\\{\"thumbnails\":\\[\\{\"url\":\"([^\"]+)\"");

    /** Uses the stored picture if there is one, otherwise finds it from the YouTube channel page. */
    public static void loadChannelAvatar(ImageView view, String avatar, String channelUrl, float density) {
        if (avatar != null && avatar.startsWith("https://")) {
            loadAvatar(view, avatar, density);
            return;
        }
        loadAvatar(view, null, density);
        if (channelUrl == null || !channelUrl.startsWith("https://www.youtube.com/")) return;
        String known = AVATAR_URLS.get(channelUrl);
        if (known != null) {
            loadAvatar(view, known, density);
            return;
        }
        POOL.execute(() -> {
            String found = findChannelAvatar(channelUrl);
            if (found == null) return;
            AVATAR_URLS.put(channelUrl, found);
            MAIN.post(() -> loadAvatar(view, found, density));
        });
    }

    private static String findChannelAvatar(String channelUrl) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(channelUrl).openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(12000);
            c.setRequestProperty("Cookie", "SOCS=CAI");
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36");
            c.setRequestProperty("Accept-Language", "en");
            String html;
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0 && out.size() < 1500000) out.write(buf, 0, n);
                html = out.toString("UTF-8");
            }
            java.util.regex.Matcher m = OG_IMAGE.matcher(html);
            if (!m.find()) {
                m = JSON_AVATAR.matcher(html);
                if (!m.find()) return null;
            }
            String img = m.group(1).replace("&amp;", "&").replace("\\u0026", "&");
            img = img.replaceAll("=s\\d+", "=s176");
            return img.startsWith("https://") ? img : null;
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    /** Loads a round channel picture into the view (https only, cached). */
    public static void loadAvatar(ImageView view, String url, float density) {
        GradientDrawable oval = new GradientDrawable();
        oval.setShape(GradientDrawable.OVAL);
        oval.setColor(0xFF3A1414);
        view.setBackground(oval);
        view.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
        view.setClipToOutline(true);
        view.setScaleType(ImageView.ScaleType.CENTER_CROP);
        view.setImageDrawable(null);
        view.setTag(url);
        if (url == null || !url.startsWith("https://")) return;
        Bitmap cached = IMAGES.get(url);
        if (cached != null) {
            view.setImageBitmap(cached);
            return;
        }
        POOL.execute(() -> {
            Bitmap bmp = null;
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                c.setConnectTimeout(8000);
                c.setReadTimeout(12000);
                try (InputStream in = c.getInputStream()) {
                    bmp = BitmapFactory.decodeStream(in);
                } finally {
                    c.disconnect();
                }
            } catch (Exception ignored) {}
            if (bmp == null) return;
            final Bitmap result = bmp;
            IMAGES.put(url, result);
            MAIN.post(() -> {
                if (url.equals(view.getTag())) view.setImageBitmap(result);
            });
        });
    }
}
