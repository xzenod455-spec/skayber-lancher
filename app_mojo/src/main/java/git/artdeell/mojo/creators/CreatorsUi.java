package git.artdeell.mojo.creators;

import android.app.Activity;
import android.app.AlertDialog;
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
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

import git.artdeell.mojo.R;
import git.artdeell.mojo.Tools;

/** "Content creators" screens: public list, channel request form and the hidden moderation panel. */
public final class CreatorsUi {
    /** How long the small button must be held to open the moderation login (milliseconds). */
    private static final long ADMIN_HOLD_MS = 15000;

    private static final int BG = 0xFF120D0D;
    private static final int BORDER = 0xFF5A1414;
    private static final int TILE = 0xFF2A1212;
    private static final int TILE_BORDER = 0xFF7A1C1C;
    private static final int RED = 0xFFE53935;
    private static final int GREEN = 0xFF2E7D32;
    private static final int GRAY = 0xFFB0A0A0;

    private static final List<String> YT_HOSTS = Arrays.asList("youtube.com", "www.youtube.com", "m.youtube.com");
    private static final Pattern HANDLE = Pattern.compile("^@[\\w.\\-]{3,60}$");
    private static final Pattern CHANNEL_ID = Pattern.compile("^UC[\\w-]{22}$");
    private static final Pattern LEGACY_NAME = Pattern.compile("^[\\w.\\-]{1,60}$");

    private CreatorsUi() {}

    // ------------------------------------------------------------------ helpers

    private static float density(Context c) { return c.getResources().getDisplayMetrics().density; }

    private static int dp(Context c, float v) { return Math.round(v * density(c)); }

    private static GradientDrawable rounded(int color, float radiusPx, int stroke, float d) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radiusPx);
        if (stroke != 0) g.setStroke(Math.max(1, Math.round(d)), stroke);
        return g;
    }

    private static TextView text(Context c, String s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private static TextView pill(Context c, String label, int fill) {
        float d = density(c);
        TextView t = text(c, label, 13, Color.WHITE, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, 14), dp(c, 8), dp(c, 14), dp(c, 8));
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x66FFFFFF), rounded(fill, 20 * d, 0, d), null));
        t.setClickable(true);
        return t;
    }

    private static EditText input(Context c, String hint, int inputType) {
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

    private static Dialog baseDialog(Activity a, boolean fullscreen) {
        Dialog dialog = fullscreen
                ? new Dialog(a, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
                : new Dialog(a);
        if (!fullscreen) dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        return dialog;
    }

    private static void showCard(Activity a, Dialog dialog, View card, int widthDp, int heightPx) {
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

    private static LinearLayout.LayoutParams matchWrap(Context c, int top) {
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
        final Dialog dialog = baseDialog(a, false);

        FrameLayout card = new FrameLayout(a);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        card.setBackground(rounded(BG, 22 * d, BORDER, d));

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
        TextView close = text(a, "✕", 20, GRAY, true);
        close.setPadding(dp(a, 12), dp(a, 4), dp(a, 12), dp(a, 4));
        close.setOnClickListener(v -> dialog.dismiss());
        header.addView(close);
        column.addView(header);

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
        bindAddButton(a, add);

        int height = Math.min(Math.round(a.getResources().getDisplayMetrics().heightPixels * 0.9f), dp(a, 520));
        showCard(a, dialog, card, 460, height);

        CreatorsApi.call(a, "GET", "/api/channels", null, null, (res, err) -> {
            if (!dialog.isShowing()) return;
            list.removeAllViews();
            if (err != null) {
                TextView e = text(a, CreatorsApi.message(err), 14, GRAY, false);
                e.setGravity(Gravity.CENTER);
                e.setPadding(0, dp(a, 24), 0, 0);
                list.addView(e);
                return;
            }
            JSONArray arr = res.optJSONArray("channels");
            if (arr == null || arr.length() == 0) {
                TextView e = text(a, "لا توجد قنوات بعد. اضغط زر الإضافة لطلب إضافة قناتك.", 14, GRAY, false);
                e.setGravity(Gravity.CENTER);
                e.setPadding(dp(a, 12), dp(a, 24), dp(a, 12), 0);
                list.addView(e);
                return;
            }
            for (int i = 0; i < arr.length(); i++) {
                JSONObject ch = arr.optJSONObject(i);
                if (ch != null) list.addView(channelRow(a, ch, false, true), matchWrap(a, 6));
            }
        });
    }

    private static View channelRow(Activity a, JSONObject ch, boolean compact, boolean badge) {
        float d = density(a);
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(a, 10), dp(a, 8), dp(a, 10), dp(a, 8));
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(0x66E53935),
                rounded(TILE, 16 * d, TILE_BORDER, d), null));

        ImageView avatar = new ImageView(a);
        row.addView(avatar, new LinearLayout.LayoutParams(dp(a, compact ? 40 : 50), dp(a, compact ? 40 : 50)));
        CreatorsApi.loadAvatar(avatar, ch.optString("avatar", ""), d);

        LinearLayout texts = new LinearLayout(a);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMarginStart(dp(a, 10));
        row.addView(texts, tlp);

        final String url = ch.optString("url", "");
        TextView name = text(a, ch.optString("name", ""), 15, Color.WHITE, true);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        if (badge) {
            // verified badge right after the creator's name
            LinearLayout nameRow = new LinearLayout(a);
            nameRow.setGravity(Gravity.CENTER_VERTICAL);
            nameRow.addView(name, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            ImageView check = new ImageView(a);
            check.setImageResource(R.drawable.skayber_verified_badge);
            check.setContentDescription("قناة موثقة");
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(a, 18), dp(a, 18));
            clp.setMarginStart(dp(a, 5));
            nameRow.addView(check, clp);
            texts.addView(nameRow);
        } else {
            texts.addView(name);
        }
        String shown = url.replace("https://www.youtube.com/", "");
        TextView link = text(a, shown, 11, GRAY, false);
        link.setSingleLine(true);
        link.setEllipsize(android.text.TextUtils.TruncateAt.END);
        link.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        link.setTextDirection(View.TEXT_DIRECTION_LTR);
        texts.addView(link);

        if (!compact) row.setOnClickListener(v -> {
            if (url.startsWith("https://www.youtube.com/")) Tools.openURL(a, url);
        });
        return row;
    }

    /**
     * Tap: open the request form. Holding the button for ADMIN_HOLD_MS: open the moderation login.
     */
    private static void bindAddButton(Activity a, View button) {
        final Handler handler = new Handler(Looper.getMainLooper());
        final boolean[] adminOpened = {false};
        final Runnable openAdmin = () -> {
            adminOpened[0] = true;
            button.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            showAdminLogin(a);
        };
        button.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    adminOpened[0] = false;
                    handler.postDelayed(openAdmin, ADMIN_HOLD_MS);
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (e.getX() < 0 || e.getY() < 0 || e.getX() > v.getWidth() || e.getY() > v.getHeight())
                        handler.removeCallbacks(openAdmin);
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    handler.removeCallbacks(openAdmin);
                    break;
                default:
                    break;
            }
            return false; // let the normal click work
        });
        button.setOnClickListener(v -> {
            if (adminOpened[0]) return;
            showRequestForm(a);
        });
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
        TextView hint = text(a, "سيتم مراجعة طلبك وإذا تم قبوله ستظهر قناتك للجميع.", 12, GRAY, false);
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
                Toast.makeText(a, CreatorsApi.message("bad_name"), Toast.LENGTH_SHORT).show();
                return;
            }
            if (normalized == null) {
                Toast.makeText(a, CreatorsApi.message("bad_url"), Toast.LENGTH_LONG).show();
                return;
            }
            send.setEnabled(false);
            send.setAlpha(0.5f);
            try {
                JSONObject body = new JSONObject();
                body.put("name", n);
                body.put("url", normalized);
                CreatorsApi.call(a, "POST", "/api/submit", body, null, (res, err) -> {
                    if (err == null) {
                        Toast.makeText(a, "تم إرسال الطلب، بانتظار المراجعة", Toast.LENGTH_LONG).show();
                        dialog.dismiss();
                    } else {
                        send.setEnabled(true);
                        send.setAlpha(1f);
                        Toast.makeText(a, CreatorsApi.message(err), Toast.LENGTH_LONG).show();
                    }
                });
            } catch (JSONException e) {
                send.setEnabled(true);
                send.setAlpha(1f);
            }
        });

        showCard(a, dialog, card, 420, 0);
    }

    // ------------------------------------------------------------------ moderation

    private static void showAdminLogin(Activity a) {
        final float d = density(a);
        final Dialog dialog = baseDialog(a, false);

        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        card.setPadding(dp(a, 16), dp(a, 14), dp(a, 16), dp(a, 14));
        card.setBackground(rounded(BG, 22 * d, BORDER, d));

        card.addView(text(a, "صفحة المراجعة", 18, Color.WHITE, true));
        EditText pw = input(a, "كلمة المرور",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        pw.setTextDirection(View.TEXT_DIRECTION_LTR);
        card.addView(pw, matchWrap(a, 12));

        LinearLayout buttons = new LinearLayout(a);
        TextView enter = pill(a, "دخول", RED);
        TextView cancel = pill(a, "إلغاء", 0xFF3A2A2A);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        blp.setMargins(dp(a, 4), 0, dp(a, 4), 0);
        buttons.addView(enter, blp);
        buttons.addView(cancel, new LinearLayout.LayoutParams(blp));
        card.addView(buttons, matchWrap(a, 14));

        cancel.setOnClickListener(v -> dialog.dismiss());
        enter.setOnClickListener(v -> {
            String password = pw.getText().toString();
            if (password.isEmpty()) return;
            enter.setEnabled(false);
            enter.setAlpha(0.5f);
            try {
                JSONObject body = new JSONObject();
                body.put("password", password);
                CreatorsApi.call(a, "POST", "/api/admin/login", body, null, (res, err) -> {
                    if (err == null) {
                        String token = res.optString("token", "");
                        dialog.dismiss();
                        showAdminPanel(a, token);
                    } else {
                        enter.setEnabled(true);
                        enter.setAlpha(1f);
                        pw.setText("");
                        Toast.makeText(a, CreatorsApi.message(err), Toast.LENGTH_LONG).show();
                    }
                });
            } catch (JSONException e) {
                enter.setEnabled(true);
                enter.setAlpha(1f);
            }
        });

        showCard(a, dialog, card, 380, 0);
    }

    private static final class Panel {
        Activity activity;
        Dialog dialog;
        String token;
        LinearLayout list;
        TextView[] tabs = new TextView[3];
        int tab = 0;
        JSONObject state;
    }

    private static void showAdminPanel(Activity a, String token) {
        final float d = density(a);
        final Panel p = new Panel();
        p.activity = a;
        p.token = token;
        p.dialog = baseDialog(a, true);

        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setBackgroundColor(0xFF0B0707);
        root.setPadding(dp(a, 12), dp(a, 8), dp(a, 12), dp(a, 8));

        LinearLayout header = new LinearLayout(a);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text(a, "مراجعة صناع المحتوى", 18, Color.WHITE, true);
        header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView refresh = pill(a, "تحديث", 0xFF3A2A2A);
        TextView exit = pill(a, "خروج", RED);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.setMarginStart(dp(a, 8));
        header.addView(refresh, hlp);
        header.addView(exit, new LinearLayout.LayoutParams(hlp));
        root.addView(header);

        LinearLayout tabBar = new LinearLayout(a);
        String[] names = {"الطلبات", "المعتمدة", "المحظورون"};
        for (int i = 0; i < 3; i++) {
            final int index = i;
            TextView t = text(a, names[i], 14, Color.WHITE, true);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(a, 9), 0, dp(a, 9));
            t.setOnClickListener(v -> { p.tab = index; render(p); });
            p.tabs[i] = t;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(dp(a, 3), dp(a, 8), dp(a, 3), 0);
            tabBar.addView(t, lp);
        }
        root.addView(tabBar);

        ScrollView scroll = new ScrollView(a);
        p.list = new LinearLayout(a);
        p.list.setOrientation(LinearLayout.VERTICAL);
        p.list.setPadding(0, dp(a, 6), 0, dp(a, 16));
        scroll.addView(p.list);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        exit.setOnClickListener(v -> p.dialog.dismiss());
        refresh.setOnClickListener(v -> loadState(p));
        p.dialog.setContentView(root);
        p.dialog.show();
        loadState(p);
    }

    private static void loadState(Panel p) {
        final Activity a = p.activity;
        CreatorsApi.call(a, "GET", "/api/admin/state", null, p.token, (res, err) -> {
            if (!p.dialog.isShowing()) return;
            if (err != null) {
                Toast.makeText(a, CreatorsApi.message(err), Toast.LENGTH_LONG).show();
                if (err.equals("unauthorized")) p.dialog.dismiss();
                return;
            }
            p.state = res;
            render(p);
        });
    }

    private static void render(Panel p) {
        final Activity a = p.activity;
        final float d = density(a);
        if (p.state == null) return;
        JSONArray pending = p.state.optJSONArray("pending");
        JSONArray approved = p.state.optJSONArray("approved");
        JSONArray bans = p.state.optJSONArray("bans");
        JSONArray[] sets = {pending, approved, bans};
        String[] names = {"الطلبات", "المعتمدة", "المحظورون"};
        for (int i = 0; i < 3; i++) {
            int count = sets[i] == null ? 0 : sets[i].length();
            p.tabs[i].setText(names[i] + " (" + count + ")");
            p.tabs[i].setBackground(rounded(i == p.tab ? RED : TILE, 14 * d, i == p.tab ? 0 : TILE_BORDER, d));
        }

        p.list.removeAllViews();
        JSONArray current = sets[p.tab];
        if (current == null || current.length() == 0) {
            TextView empty = text(a, "لا يوجد شيء هنا", 14, GRAY, false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, dp(a, 30), 0, 0);
            p.list.addView(empty);
            return;
        }
        for (int i = 0; i < current.length(); i++) {
            JSONObject item = current.optJSONObject(i);
            if (item == null) continue;
            if (p.tab == 2) p.list.addView(banRow(p, item), matchWrap(a, 6));
            else p.list.addView(adminRow(p, item, p.tab == 0), matchWrap(a, 6));
        }
    }

    private static View adminRow(Panel p, JSONObject item, boolean isPending) {
        final Activity a = p.activity;
        final float d = density(a);
        final String id = item.optString("id");
        final String ip = item.optString("ip", "");

        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(a, 10), dp(a, 8), dp(a, 10), dp(a, 8));
        box.setBackground(rounded(TILE, 16 * d, TILE_BORDER, d));

        // picture + name; shows what the server read from YouTube (title and picture)
        String shownName = item.optString("title", "");
        if (shownName.isEmpty()) shownName = item.optString("name", "");
        JSONObject view = new JSONObject();
        try {
            view.put("avatar", item.optString("avatar", ""));
            view.put("name", shownName);
            view.put("url", item.optString("url", ""));
        } catch (JSONException ignored) {}
        box.addView(channelRow(a, view, true, !isPending));

        final String url = item.optString("url", "");
        TextView link = text(a, url, 12, 0xFF64B5F6, false);
        link.setTextDirection(View.TEXT_DIRECTION_LTR);
        link.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        link.setOnClickListener(v -> Tools.openURL(a, url));
        box.addView(link, matchWrap(a, 6));

        String sent = item.optString("name", "");
        if (!sent.isEmpty() && !sent.equals(shownName))
            box.addView(text(a, "الاسم المكتوب: " + sent, 12, GRAY, false), matchWrap(a, 2));
        TextView ipView = text(a, "IP: " + ip, 12, GRAY, false);
        ipView.setTextDirection(View.TEXT_DIRECTION_LTR);
        box.addView(ipView, matchWrap(a, 2));

        LinearLayout actions = new LinearLayout(a);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        alp.setMargins(dp(a, 3), 0, dp(a, 3), 0);
        if (isPending) {
            TextView accept = pill(a, "قبول", GREEN);
            TextView reject = pill(a, "رفض", 0xFF5A3A3A);
            TextView ban = pill(a, "حظر IP", 0xFF8E1B1B);
            actions.addView(accept, alp);
            actions.addView(reject, new LinearLayout.LayoutParams(alp));
            actions.addView(ban, new LinearLayout.LayoutParams(alp));
            accept.setOnClickListener(v -> adminAction(p, "/api/admin/approve", "id", id));
            reject.setOnClickListener(v -> adminAction(p, "/api/admin/reject", "id", id));
            ban.setOnClickListener(v -> confirmBan(p, id, ip));
        } else {
            TextView remove = pill(a, "حذف من القائمة", 0xFF5A3A3A);
            TextView ban = pill(a, "حظر IP", 0xFF8E1B1B);
            actions.addView(remove, alp);
            actions.addView(ban, new LinearLayout.LayoutParams(alp));
            remove.setOnClickListener(v -> adminAction(p, "/api/admin/remove", "id", id));
            ban.setOnClickListener(v -> confirmBan(p, id, ip));
        }
        box.addView(actions, matchWrap(a, 8));
        return box;
    }

    private static View banRow(Panel p, JSONObject item) {
        final Activity a = p.activity;
        final float d = density(a);
        final String ip = item.optString("ip", "");

        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(a, 12), dp(a, 8), dp(a, 12), dp(a, 8));
        row.setBackground(rounded(TILE, 16 * d, TILE_BORDER, d));
        TextView t = text(a, ip, 15, Color.WHITE, true);
        t.setTextDirection(View.TEXT_DIRECTION_LTR);
        row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView unban = pill(a, "إلغاء الحظر", GREEN);
        unban.setOnClickListener(v -> adminAction(p, "/api/admin/unban", "ip", ip));
        row.addView(unban);
        return row;
    }

    private static void confirmBan(Panel p, String id, String ip) {
        new AlertDialog.Builder(p.activity)
                .setTitle("حظر الجهاز")
                .setMessage("سيتم منع هذا الـ IP من إرسال أي طلبات، وحذف طلباته المعلّقة.\n" + ip)
                .setPositiveButton("حظر", (dlg, w) -> adminAction(p, "/api/admin/ban", "id", id))
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private static void adminAction(Panel p, String path, String key, String value) {
        try {
            JSONObject body = new JSONObject();
            body.put(key, value);
            CreatorsApi.call(p.activity, "POST", path, body, p.token, (res, err) -> {
                if (err != null) {
                    Toast.makeText(p.activity, CreatorsApi.message(err), Toast.LENGTH_LONG).show();
                    if (err.equals("unauthorized")) { p.dialog.dismiss(); return; }
                }
                loadState(p);
            });
        } catch (JSONException ignored) {}
    }
}
