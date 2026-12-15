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
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import git.artdeell.mojo.R;

/** Talks to the Skayber creators server and loads channel pictures. */
public final class CreatorsApi {
    public interface Callback {
        /** Exactly one of result / error is non-null. Always called on the main thread. */
        void onDone(JSONObject result, String error);
    }

    private static final ExecutorService POOL = Executors.newFixedThreadPool(4);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final LruCache<String, Bitmap> IMAGES = new LruCache<>(60);

    private CreatorsApi() {}

    private static String baseUrl(Context ctx) {
        String url = ctx.getString(R.string.creators_server_url).trim();
        while (url.endsWith("/")) url = url.substring(0, url.length() - 1);
        return url;
    }

    public static void call(Context ctx, String method, String path, JSONObject body, String token, Callback cb) {
        final String base = baseUrl(ctx);
        POOL.execute(() -> {
            JSONObject result = null;
            String error = null;
            try {
                if (!base.startsWith("https://") || base.contains("YOUR-SERVER")) {
                    error = "server_not_configured";
                } else {
                    result = request(method, base + path, body, token);
                    if (result.has("error")) {
                        error = result.optString("error", "server_error");
                        result = null;
                    }
                }
            } catch (Exception e) {
                error = "network";
            }
            final JSONObject r = result;
            final String err = error;
            MAIN.post(() -> cb.onDone(r, err));
        });
    }

    private static JSONObject request(String method, String url, JSONObject body, String token) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setRequestMethod(method);
            c.setConnectTimeout(10000);
            c.setReadTimeout(20000);
            c.setRequestProperty("Accept", "application/json");
            if (token != null) c.setRequestProperty("Authorization", "Bearer " + token);
            if (body != null) {
                byte[] data = body.toString().getBytes(StandardCharsets.UTF_8);
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                c.setFixedLengthStreamingMode(data.length);
                try (OutputStream os = c.getOutputStream()) { os.write(data); }
            }
            int code = c.getResponseCode();
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            String text = in == null ? "" : readAll(in);
            if (text.isEmpty()) {
                JSONObject o = new JSONObject();
                if (code >= 400) o.put("error", "server_error");
                return o;
            }
            return new JSONObject(text);
        } finally {
            c.disconnect();
        }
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

    /** Arabic text for an error code returned by call(). */
    public static String message(String code) {
        if (code == null) return "";
        switch (code) {
            case "banned": return "تم حظر جهازك من إرسال الطلبات";
            case "rate_limited": return "أرسلت طلبات كثيرة، حاول لاحقاً";
            case "too_many_pending": return "لديك طلبات قيد المراجعة بالفعل";
            case "bad_name": return "اكتب اسم القناة";
            case "bad_url": return "الرابط يجب أن يكون رابط قناة يوتيوب، مثال: https://www.youtube.com/@name";
            case "already_added": return "هذه القناة مضافة بالفعل";
            case "already_pending": return "هذه القناة قيد المراجعة بالفعل";
            case "channel_not_found": return "لم يتم العثور على هذه القناة";
            case "wrong_password": return "كلمة المرور غير صحيحة";
            case "locked": return "محاولات كثيرة، انتظر 15 دقيقة";
            case "unauthorized": return "انتهت الجلسة، ادخل من جديد";
            case "server_not_configured": return "لم يتم ضبط عنوان السيرفر بعد";
            case "network": return "تعذر الاتصال بالسيرفر";
            default: return "حدث خطأ، حاول مرة أخرى";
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
