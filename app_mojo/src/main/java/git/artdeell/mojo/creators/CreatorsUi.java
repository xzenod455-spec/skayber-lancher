package git.artdeell.mojo.creators;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

import git.artdeell.mojo.R;
import git.artdeell.mojo.Tools;

/** "Content creators" screens: public list and channel request form. */
public final class CreatorsUi {
    static final int BG = 0xFF120D0D;
    static final int BORDER = 0xFF5A1414;
    static final int TILE = 0xFF2A1212;
    static final int TILE_BORDER = 0xFF7A1C1C;
    static final int RED = 0xFFE53935;
    static final int GREEN = 0xFF2E7D32;
    static final int GRAY = 0xFFB0A0A0;

    private static final List<String> YT_HOSTS = Arrays.asList("youtube.com", "www.youtube.com", "m.youtube.com");
    private static final Pattern HANDLE = Pattern.compile("^@[\\w.\\-]{3,60}$");
    private static final Pattern CHANNEL_ID = Pattern.compile("^UC[\\w-]{22}$");
    private static final Pattern LEGACY_NAME = Pattern.compile("^[\\w.\\-]{1,60}$");

    private CreatorsUi() {}

    // ------------------------------------------------------------------ helpers

    static float density(Context c) { return c.getResources().getDisplayMetrics().density; }

    static int dp(Context c, float v) { return Math.round(v * density(c)); }

    static GradientDrawable rounded(int color, float radiusPx, int stroke, float d) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radiusPx);
        if (stroke != 0) g.setStroke(Math.max(1, Math.round(d)), stroke);
        return g;
    }

    static TextView text(Context c, String s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    static TextView pill(Context c, String label, int fill) {
        float d = density(c);
        TextView t = text(c, label, 13, Color.WHITE, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, 14), dp(c, 8), dp(c, 14), dp(c, 8));
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x66FFFFFF), rounded(fill, 20 * d, 0, d), null));
        t.setClickable(true);
        return t;
    }

    static EditText input(Context c, String hint, int inputType) {
        float d = density(c);
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setHintTextColor(0xFF8A7A7A);
        e.setTextColor(Color.WHITE);
        e.setTextSize(15);
        e.setInputType(inputType);
        e.setSingleLine(true);
        e.setPadding(dp(c, 14), dp(c, 10), dp(c, 14), dp(c, 10));
        e.setBackground(rounded(TILE, 14 * d, TILE_BORDER, d));
        return e;
    }

    static Dialog baseDialog(Activity a, boolean fullscreen) {
        Dialog dialog = fullscreen
                ? new Dialog(a, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
                : new Dialog(a);
        if (!fullscreen) dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        return dialog;
    }

    static void showCard(Activity a, Dialog dialog, View card, int widthDp, int heightPx) {
        dialog.setContentView(card);
        dialog.show();
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int screenW = a.getResources().getDisplayMetrics().widthPixels;
            w.setLayout(Math.min(dp(a, widthDp), screenW - dp(a, 16)),
                    heightPx > 0 ? heightPx : ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    static LinearLayout.LayoutParams matchWrap(Context c, int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(c, top);
        return lp;
    }

    /** Returns a normalized channel link, or null if it is not a YouTube channel link. */
    static String normalizeChannelUrl(String raw) {
        try {
            Uri u = Uri.parse(raw.trim());
            String scheme = u.getScheme();
            if (scheme == null || !(scheme.equals("https") || scheme.equals("http"))) return null;
            String host = u.getHost();
            if (host == null || !YT_HOSTS.contains(host.toLowerCase())) return null;
            List<String> seg = u.getPathSegments();
            if (seg.isEmpty()) return null;
            String first = seg.get(0);
            if (HANDLE.matcher(first).matches()) return "https://www.youtube.com/" + first;
            if (seg.size() >= 2) {
                String second = seg.get(1);
                if (first.equals("channel") && CHANNEL_ID.matcher(second).matches())
                    return "https://www.youtube.com/channel/" + second;
                if ((first.equals("c") || first.equals("user")) && LEGACY_NAME.matcher(second).matches())
                    return "https://www.youtube.com/" + first + "/" + second;
            }
        } catch (Exception ignored) {}
        return null;
    }

    // ------------------------------------------------------------------ public list

    public static void showList(Activity a) {
        final float d = density(a);
        final Dialog dialog = baseDialog(a, true);

        FrameLayout card = new FrameLayout(a);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        card.setBackgroundColor(BG);

        LinearLayout column = new LinearLayout(a);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(a, 12), dp(a, 10), dp(a, 12), dp(a, 10));
        card.addView(column, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout header = new LinearLayout(a);
        header.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(a);
        logo.setImageResource(R.drawable.ic_youtube);
        header.addView(logo, new LinearLayout.LayoutParams(dp(a, 34), dp(a, 34)));
        TextView title = text(a, "صناع المحتوى", 18, Color.WHITE, true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMarginStart(dp(a, 8));
        header.addView(title, tlp);
        TextView review = pill(a, "مراجعة الطلبات", TILE);
        review.setOnClickListener(v -> askCode(a));
        header.addView(review);
        TextView close = text(a, "✕", 20, GRAY, true);
        close.setPadding(dp(a, 12), dp(a, 4), dp(a, 12), dp(a, 4));
        close.setOnClickListener(v -> dialog.dismiss());
        header.addView(close);
        column.addView(header);

        LinearLayout tabs = new LinearLayout(a);
        TextView videosTab = pill(a, "الفيديوهات", TILE);
        TextView channelsTab = pill(a, "القنوات", RED);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        plp.setMargins(dp(a, 4), dp(a, 8), dp(a, 4), 0);
        tabs.addView(videosTab, plp);
        tabs.addView(channelsTab, new LinearLayout.LayoutParams(plp));
        column.addView(tabs);

        ScrollView scroll = new ScrollView(a);
        LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, dp(a, 6), 0, dp(a, 70)); // room for the corner button
        scroll.addView(list);
        column.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView status = text(a, "جاري التحميل...", 14, GRAY, false);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, dp(a, 24), 0, 0);
        list.addView(status);

        // small round button, bottom-left corner
        FrameLayout add = new FrameLayout(a);
        add.setBackground(new RippleDrawable(ColorStateList.valueOf(0x66FFFFFF), rounded(RED, 40 * d, 0, d), null));
        ImageView plus = new ImageView(a);
        plus.setImageResource(R.drawable.skayber_ic_add_channel);
        add.addView(plus, new FrameLayout.LayoutParams(dp(a, 24), dp(a, 24), Gravity.CENTER));
        add.setElevation(dp(a, 4));
        add.setContentDescription("طلب إضافة قناة");
        FrameLayout.LayoutParams alp = new FrameLayout.LayoutParams(dp(a, 46), dp(a, 46),
                Gravity.BOTTOM | Gravity.LEFT);
        alp.setMargins(dp(a, 10), 0, 0, dp(a, 10));
        card.addView(add, alp);
        add.setOnClickListener(v -> showRequestForm(a));

        dialog.setContentView(card);
        dialog.show();

        CreatorsApi.loadChannels(a, res -> {
            if (!dialog.isShowing()) return;
            final JSONArray channels = res.optJSONArray("channels");
            videosTab.setOnClickListener(v -> {
                videosTab.setBackground(rounded(RED, 20 * d, 0, d));
                channelsTab.setBackground(rounded(TILE, 20 * d, 0, d));
                showVideos(a, dialog, list, channels);
            });
            channelsTab.setOnClickListener(v -> {
                channelsTab.setBackground(rounded(RED, 20 * d, 0, d));
                videosTab.setBackground(rounded(TILE, 20 * d, 0, d));
                showChannels(a, list, channels);
            });
            showChannels(a, list, channels);
        });
    }

    private static void showVideos(Activity a, Dialog dialog, LinearLayout list, JSONArray channels) {
        list.removeAllViews();
        TextView wait = text(a, "جاري التحميل...", 14, GRAY, false);
        list.addView(wait);
        CreatorsVideos.load(channels, videos -> {
            // ignore the answer if the user already left this tab
            if (!dialog.isShowing() || wait.getParent() != list) return;
            list.removeAllViews();
            if (videos.isEmpty()) list.addView(text(a, "لا توجد فيديوهات جديدة", 14, GRAY, false));
            for (CreatorsVideos.Video video : videos) {
                LinearLayout row = new LinearLayout(a);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(a, 8), dp(a, 8), dp(a, 8), dp(a, 8));
                row.setBackground(rounded(TILE, 16 * density(a), TILE_BORDER, density(a)));
                ImageView thumb = new ImageView(a);
                row.addView(thumb, new LinearLayout.LayoutParams(dp(a, 112), dp(a, 63)));
                CreatorsApi.loadAvatar(thumb, "https://i.ytimg.com/vi/" + video.id + "/mqdefault.jpg", density(a));
                thumb.setClipToOutline(false);
                thumb.setBackground(null);
                LinearLayout texts = new LinearLayout(a);
                texts.setOrientation(LinearLayout.VERTICAL);
                texts.setPadding(dp(a, 8), 0, dp(a, 8), 0);
                texts.addView(text(a, video.title, 13, Color.WHITE, true));
                texts.addView(text(a, video.author, 11, GRAY, false));
                row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                row.setOnClickListener(v -> Tools.openURL(a, "https://www.youtube.com/watch?v=" + video.id));
                list.addView(row, matchWrap(a, 6));
            }
        });
    }

    private static void showChannels(Activity a, LinearLayout list, JSONArray res) {
            list.removeAllViews();
            JSONArray arr = res;
            if (arr == null || arr.length() == 0) {
                TextView e = text(a, "لا توجد قنوات بعد. اضغط زر الإضافة لطلب إضافة قناتك.", 14, GRAY, false);
                e.setGravity(Gravity.CENTER);
                e.setPadding(dp(a, 12), dp(a, 24), dp(a, 12), 0);
                list.addView(e);
                return;
            }
            for (int i = 0; i < arr.length(); i++) {
                JSONObject ch = arr.optJSONObject(i);
                if (ch != null) list.addView(channelRow(a, ch), matchWrap(a, 6));
            }
    }

    private static View channelRow(Activity a, JSONObject ch) {
        float d = density(a);
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(a, 10), dp(a, 8), dp(a, 10), dp(a, 8));
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(0x66E53935),
                rounded(TILE, 16 * d, TILE_BORDER, d), null));

        ImageView avatar = new ImageView(a);
        row.addView(avatar, new LinearLayout.LayoutParams(dp(a, 50), dp(a, 50)));
        CreatorsApi.loadChannelAvatar(avatar, ch.optString("avatar", ""), ch.optString("url", ""), d);

        LinearLayout texts = new LinearLayout(a);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMarginStart(dp(a, 10));
        row.addView(texts, tlp);

        final String url = ch.optString("url", "");
        TextView name = text(a, ch.optString("name", ""), 15, Color.WHITE, true);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        // verified badge right after the creator's name
        LinearLayout nameRow = new LinearLayout(a);
        nameRow.setGravity(Gravity.CENTER_VERTICAL);
        nameRow.addView(name, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        ImageView check = new ImageView(a);
        check.setImageResource(R.drawable.skayber_verified_badge);
        check.setContentDescription("قناة موثقة");
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(a, 24), dp(a, 24));
        clp.setMarginStart(dp(a, 5));
        nameRow.addView(check, clp);
        texts.addView(nameRow);
        String shown = url.replace("https://www.youtube.com/", "");
        TextView link = text(a, shown, 11, GRAY, false);
        link.setSingleLine(true);
        link.setEllipsize(android.text.TextUtils.TruncateAt.END);
        link.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        link.setTextDirection(View.TEXT_DIRECTION_LTR);
        texts.addView(link);

        row.setOnClickListener(v -> {
            if (url.startsWith("https://www.youtube.com/")) Tools.openURL(a, url);
        });
        return row;
    }

    // ------------------------------------------------------------------ review (admin)

    interface StaffCb { void onStaff(boolean owner, String token); }

    private static void askCode(Activity a) {
        askStaff(a, (owner, token) -> {
            if (owner) OwnerPanel.show(a, token);
            else showReview(a, token);
        });
    }

    /** Asks for the staff code: the owner code opens the owner panel, the review code the request review. */
    static void askStaff(Activity a, StaffCb cb) {
        if (CreatorsFirebase.db(a).isEmpty()) {
            Toast.makeText(a, "الطلبات غير مفعّلة بعد", Toast.LENGTH_LONG).show();
            return;
        }
        final float d = density(a);
        final Dialog dialog = baseDialog(a, false);
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        card.setPadding(dp(a, 16), dp(a, 14), dp(a, 16), dp(a, 14));
        card.setBackground(rounded(BG, 22 * d, BORDER, d));
        card.addView(text(a, "اكتب رمز المراجعة", 18, Color.WHITE, true));
        EditText code = input(a, "الرمز", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        card.addView(code, matchWrap(a, 10));
        TextView ok = pill(a, "دخول", RED);
        card.addView(ok, matchWrap(a, 10));
        ok.setOnClickListener(v -> {
            final String typed = code.getText().toString().trim();
            if (typed.isEmpty()) return;
            ok.setEnabled(false);
            CreatorsFirebase.signInOwner(a, typed, ownerToken -> {
                if (ownerToken != null) {
                    ok.setEnabled(true);
                    if (dialog.isShowing()) dialog.dismiss();
                    cb.onStaff(true, ownerToken);
                    return;
                }
                CreatorsFirebase.signIn(a, typed, token -> {
                    ok.setEnabled(true);
                    if (!dialog.isShowing()) return;
                    if (token == null) {
                        Toast.makeText(a, "الرمز غلط أو ماكو اتصال", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    dialog.dismiss();
                    cb.onStaff(false, token);
                });
            });
        });
        showCard(a, dialog, card, 360, 0);
    }

    static void showReview(Activity a, String token) {
        final float d = density(a);
        final Dialog dialog = baseDialog(a, false);
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        card.setPadding(dp(a, 14), dp(a, 12), dp(a, 14), dp(a, 12));
        card.setBackground(rounded(BG, 22 * d, BORDER, d));
        card.addView(text(a, "طلبات القنوات", 18, Color.WHITE, true));
        ScrollView scroll = new ScrollView(a);
        LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        card.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        TextView close = pill(a, "إغلاق", 0xFF3A2A2A);
        close.setOnClickListener(v -> dialog.dismiss());
        card.addView(close, matchWrap(a, 8));
        list.addView(text(a, "جاري التحميل...", 14, GRAY, false));
        showCard(a, dialog, card, 480, Math.round(a.getResources().getDisplayMetrics().heightPixels * 0.9f));

        final String db = CreatorsFirebase.db(a);
        CreatorsFirebase.async("GET", db + "/requests.json?auth=" + token, null, res -> {
            if (!dialog.isShowing()) return;
            list.removeAllViews();
            if (res == null) {
                list.addView(text(a, "تعذر تحميل الطلبات", 14, GRAY, false));
                return;
            }
            JSONObject all = null;
            try { if (!res.trim().equals("null")) all = new JSONObject(res); } catch (Exception ignored) {}
            if (all == null || all.length() == 0) {
                list.addView(text(a, "ماكو طلبات", 14, GRAY, false));
                return;
            }
            java.util.Iterator<String> keys = all.keys();
            while (keys.hasNext()) {
                String id = keys.next();
                JSONObject r = all.optJSONObject(id);
                if (r != null) list.addView(requestRow(a, db, token, id, r), matchWrap(a, 8));
            }
        });
    }

    private static View requestRow(Activity a, String db, String token, String id, JSONObject r) {
        float d = density(a);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(a, 10), dp(a, 8), dp(a, 10), dp(a, 8));
        box.setBackground(rounded(TILE, 16 * d, TILE_BORDER, d));
        String name = r.optString("name");
        String url = normalizeChannelUrl(r.optString("url"));
        box.addView(text(a, name, 15, Color.WHITE, true));
        box.addView(text(a, url == null ? "رابط غير صالح" : url, 12, GRAY, false));
        final String pid = r.optString("pid", "");
        if (!pid.isEmpty()) box.addView(text(a, "حساب الدردشة: " + r.optString("chatName", pid), 12, GRAY, false));
        final String device = r.optString("device", "");
        final TextView deviceLine = text(a, device.isEmpty() ? "بدون تسجيل دخول، ولا معرّف جهاز" : "جاري معرفة الجهاز...", 12, GRAY, false);
        box.addView(deviceLine);
        if (!device.isEmpty()) {
            CreatorsFirebase.async("GET", db + "/devices/" + device + ".json?auth=" + token, null, dv -> {
                if (dv == null || dv.trim().equals("null")) {
                    deviceLine.setText("جهاز: " + device.substring(0, Math.min(8, device.length())) + "… (لا سجل له بعد)");
                    return;
                }
                try {
                    JSONObject o = new JSONObject(dv);
                    String label = (o.optString("brand") + " " + o.optString("model")).trim();
                    deviceLine.setText("جهاز: " + (label.isEmpty() ? device : label)
                            + (o.optString("name", "").isEmpty() ? "" : "  •  حساب الدردشة: " + o.optString("name")));
                } catch (Exception ignored) {}
            });
        }
        if (url != null) box.setOnClickListener(v -> Tools.openURL(a, url));

        LinearLayout buttons = new LinearLayout(a);
        TextView accept = pill(a, "قبول", GREEN);
        TextView reject = pill(a, "رفض", RED);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(a, 4), 0, dp(a, 4), 0);
        buttons.addView(accept, lp);
        buttons.addView(reject, new LinearLayout.LayoutParams(lp));
        box.addView(buttons, matchWrap(a, 8));
        if (!device.isEmpty()) {
            TextView banDevice = pill(a, "حظر هذا الجهاز", 0xFF7A1C1C);
            box.addView(banDevice, matchWrap(a, 6));
            banDevice.setOnClickListener(v -> OwnerPanel.showBanDialog(a, token, "bannedDevices", device, name, null));
        }

        final String auth = ".json?auth=" + token;
        Runnable remove = () -> CreatorsFirebase.async("DELETE", db + "/requests/" + id + auth, null, res -> {
            if (res != null) box.setVisibility(View.GONE);
            else Toast.makeText(a, "فشلت العملية", Toast.LENGTH_SHORT).show();
        });
        reject.setOnClickListener(v -> remove.run());
        accept.setOnClickListener(v -> {
            if (url == null) return;
            String body;
            try {
                JSONObject ch = new JSONObject().put("name", name).put("url", url);
                if (!pid.isEmpty()) ch.put("pid", pid);
                body = ch.toString();
            } catch (Exception e) { return; }
            CreatorsFirebase.async("PUT", db + "/channels/" + id + auth, body, res -> {
                if (res == null) {
                    Toast.makeText(a, "فشل القبول", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (pid.isEmpty()) { remove.run(); return; }
                // the creator's chat account gets the verified badge
                CreatorsFirebase.async("PUT", db + "/verified/" + Uri.encode(pid) + auth, "\"creator\"", done -> remove.run());
            });
        });
        return box;
    }

    // ------------------------------------------------------------------ request form

    private static void showRequestForm(Activity a) {
        final float d = density(a);
        final Dialog dialog = baseDialog(a, false);

        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        card.setPadding(dp(a, 16), dp(a, 14), dp(a, 16), dp(a, 14));
        card.setBackground(rounded(BG, 22 * d, BORDER, d));

        card.addView(text(a, "طلب إضافة قناة", 18, Color.WHITE, true));
        TextView hint = text(a, "يوصل طلبك للمشرف حتى يراجعه.", 12, GRAY, false);
        card.addView(hint, matchWrap(a, 4));

        EditText name = input(a, "اسم القناة", InputType.TYPE_CLASS_TEXT);
        card.addView(name, matchWrap(a, 12));

        EditText link = input(a, "رابط القناة  https://youtube.com/@...",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        link.setTextDirection(View.TEXT_DIRECTION_LTR);
        card.addView(link, matchWrap(a, 8));

        LinearLayout buttons = new LinearLayout(a);
        buttons.setGravity(Gravity.CENTER);
        TextView send = pill(a, "إرسال", RED);
        TextView cancel = pill(a, "إلغاء", 0xFF3A2A2A);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        blp.setMargins(dp(a, 4), 0, dp(a, 4), 0);
        buttons.addView(send, blp);
        buttons.addView(cancel, new LinearLayout.LayoutParams(blp));
        card.addView(buttons, matchWrap(a, 14));

        cancel.setOnClickListener(v -> dialog.dismiss());
        send.setOnClickListener(v -> {
            String n = name.getText().toString().trim();
            String normalized = normalizeChannelUrl(link.getText().toString());
            if (n.length() < 2) {
                Toast.makeText(a, "اكتب اسم القناة", Toast.LENGTH_SHORT).show();
                return;
            }
            if (normalized == null) {
                Toast.makeText(a, "الرابط يجب أن يكون رابط قناة يوتيوب، مثال: https://www.youtube.com/@name", Toast.LENGTH_LONG).show();
                return;
            }
            String db = CreatorsFirebase.db(a);
            if (db.isEmpty()) {
                Toast.makeText(a, "الطلبات غير مفعّلة بعد", Toast.LENGTH_LONG).show();
                return;
            }
            String body;
            try {
                JSONObject req = new JSONObject().put("name", n).put("url", normalized)
                        .put("device", DeviceGuard.deviceId(a));
                if (ChatSession.signedIn(a)) {
                    req.put("pid", ChatSession.pid(a)).put("chatName", ChatSession.name(a));
                }
                body = req.toString();
            } catch (Exception e) { return; }
            send.setEnabled(false);
            CreatorsFirebase.async("POST", db + "/requests.json", body, res -> {
                send.setEnabled(true);
                Toast.makeText(a, res != null ? "تم إرسال الطلب" : "فشل الإرسال، حاول مرة ثانية",
                        Toast.LENGTH_LONG).show();
                if (res != null) dialog.dismiss();
            });
        });

        showCard(a, dialog, card, 420, 0);
    }
}
