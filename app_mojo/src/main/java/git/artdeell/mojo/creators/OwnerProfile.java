package git.artdeell.mojo.creators;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.text.InputType;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

import git.artdeell.mojo.LauncherActivity;

/**
 * The owner's name and profile picture. Whoever enters the owner code must set both before the panel opens.
 * The picture is a small 128x128 JPEG kept as text under /staffProfiles/{device id}.
 */
public final class OwnerProfile {
    private static final String PREFS = "skayber_owner";

    interface Picked { void got(Bitmap b); }

    private static Picked pending;

    private OwnerProfile() {}

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static String name(Context c) { return sp(c).getString("name", ""); }

    static String avatar(Context c) { return sp(c).getString("avatar", ""); }

    static boolean ready(Context c) { return !name(c).isEmpty() && !avatar(c).isEmpty(); }

    static String id(Context c) { return DeviceGuard.deviceId(c); }

    /** Called by the launcher activity when the person picked an image. */
    public static void onPicked(final Activity a, final Uri uri) {
        final Picked p = pending;
        pending = null;
        if (p == null || uri == null) return;
        new Thread(() -> {
            Bitmap out = null;
            try {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                try (InputStream in = a.getContentResolver().openInputStream(uri)) {
                    BitmapFactory.decodeStream(in, null, o);
                }
                int s = 1;
                int m = Math.min(o.outWidth, o.outHeight);
                while (m / (s * 2) >= 256) s *= 2;
                BitmapFactory.Options o2 = new BitmapFactory.Options();
                o2.inSampleSize = s;
                Bitmap src;
                try (InputStream in = a.getContentResolver().openInputStream(uri)) {
                    src = BitmapFactory.decodeStream(in, null, o2);
                }
                if (src != null) {
                    int side = Math.min(src.getWidth(), src.getHeight());
                    Bitmap sq = Bitmap.createBitmap(src, (src.getWidth() - side) / 2, (src.getHeight() - side) / 2, side, side);
                    out = Bitmap.createScaledBitmap(sq, 128, 128, true);
                }
            } catch (Exception ignored) {}
            final Bitmap res = out;
            a.runOnUiThread(() -> {
                if (res == null) Toast.makeText(a, "تعذر قراءة الصورة", Toast.LENGTH_SHORT).show();
                else p.got(res);
            });
        }).start();
    }

    static String encode(Bitmap b) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.JPEG, 80, o);
        return Base64.encodeToString(o.toByteArray(), Base64.NO_WRAP);
    }

    static Bitmap decode(String b64) {
        try {
            byte[] d = Base64.decode(b64, Base64.DEFAULT);
            return BitmapFactory.decodeByteArray(d, 0, d.length);
        } catch (Exception e) {
            return null;
        }
    }

    /** A round picture view. b may be null (empty dark circle). */
    static ImageView avatarView(Context c, Bitmap b) {
        ImageView v = new ImageView(c);
        v.setScaleType(ImageView.ScaleType.CENTER_CROP);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(0xFF2A1212);
        v.setBackground(bg);
        v.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
        v.setClipToOutline(true);
        if (b != null) v.setImageBitmap(b);
        return v;
    }

    /** Runs done once the owner has a name and a picture. Shows the setup screen first when one is missing. */
    static void ensure(Activity a, String token, Runnable done) {
        if (ready(a)) { done.run(); return; }
        setup(a, token, done);
    }

    /** done may be null. */
    static void setup(final Activity a, final String token, final Runnable done) {
        final String db = CreatorsFirebase.db(a);
        final float d = CreatorsUi.density(a);
        final Dialog dlg = CreatorsUi.baseDialog(a, false);
        dlg.setCancelable(false);
        dlg.setCanceledOnTouchOutside(false);
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        card.setPadding(CreatorsUi.dp(a, 16), CreatorsUi.dp(a, 14), CreatorsUi.dp(a, 16), CreatorsUi.dp(a, 14));
        card.setBackground(CreatorsUi.rounded(CreatorsUi.BG, 22 * d, CreatorsUi.BORDER, d));
        card.addView(CreatorsUi.text(a, "ملف المالك", 18, Color.WHITE, true));
        card.addView(CreatorsUi.text(a, "اختر اسمك وصورتك. يظهران مع أخبارك.", 12, CreatorsUi.GRAY, false),
                CreatorsUi.matchWrap(a, 4));

        final Bitmap[] chosen = {avatar(a).isEmpty() ? null : decode(avatar(a))};
        final ImageView preview = avatarView(a, chosen[0]);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(CreatorsUi.dp(a, 96), CreatorsUi.dp(a, 96));
        plp.gravity = Gravity.CENTER_HORIZONTAL;
        plp.topMargin = CreatorsUi.dp(a, 12);
        card.addView(preview, plp);

        TextView pick = CreatorsUi.pill(a, "اختر صورة", CreatorsUi.TILE);
        card.addView(pick, CreatorsUi.matchWrap(a, 10));
        pick.setOnClickListener(v -> {
            if (!(a instanceof LauncherActivity)) {
                Toast.makeText(a, "تعذر فتح المعرض", Toast.LENGTH_SHORT).show();
                return;
            }
            pending = b -> { chosen[0] = b; preview.setImageBitmap(b); };
            ((LauncherActivity) a).pickImage();
        });

        final EditText nameIn = CreatorsUi.input(a, "الاسم (3 إلى 20 حرف)", InputType.TYPE_CLASS_TEXT);
        nameIn.setText(name(a));
        card.addView(nameIn, CreatorsUi.matchWrap(a, 8));

        TextView save = CreatorsUi.pill(a, "حفظ ودخول", CreatorsUi.RED);
        card.addView(save, CreatorsUi.matchWrap(a, 12));
        TextView cancel = CreatorsUi.pill(a, "إلغاء", 0xFF3A2A2A);
        card.addView(cancel, CreatorsUi.matchWrap(a, 8));
        cancel.setOnClickListener(v -> dlg.dismiss());

        save.setOnClickListener(v -> {
            final String n = ChatUi.cleanName(nameIn.getText().toString());
            if (n == null) {
                Toast.makeText(a, "الاسم من 3 إلى 20 حرف (حروف وأرقام ومسافة فقط)", Toast.LENGTH_LONG).show();
                return;
            }
            if (chosen[0] == null) {
                Toast.makeText(a, "اختر صورة بروفايل أولا", Toast.LENGTH_SHORT).show();
                return;
            }
            final String img = encode(chosen[0]);
            String body;
            try {
                body = new JSONObject().put("name", n).put("avatar", img)
                        .put("ts", new JSONObject().put(".sv", "timestamp")).toString();
            } catch (Exception e) { return; }
            save.setEnabled(false);
            CreatorsFirebase.async("PUT", db + "/staffProfiles/" + id(a) + ".json?auth=" + token, body, res -> {
                save.setEnabled(true);
                if (res == null) {
                    Toast.makeText(a, "تعذر الحفظ (تأكد أن القواعد الجديدة منشورة)", Toast.LENGTH_LONG).show();
                    return;
                }
                sp(a).edit().putString("name", n).putString("avatar", img).apply();
                dlg.dismiss();
                if (done != null) done.run();
            });
        });
        CreatorsUi.showCard(a, dlg, card, 340, 0);
    }
}
