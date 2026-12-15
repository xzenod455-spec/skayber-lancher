package git.artdeell.mojo.fragments;

import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Adapter;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

/** Full-screen keyboard that replaces the key drop-down lists in the button editor. */
final class SkayberKeyboard {
    private static final Map<Spinner, Boolean> HOOKED = new WeakHashMap<>();

    /** Each key is "label|alias|alias..."; an alias is a key name with no spaces or underscores. */
    private static final String[][] MAIN = {
        {"Esc|ESCAPE|ESC", "F1|F1", "F2|F2", "F3|F3", "F4|F4", "F5|F5", "F6|F6", "F7|F7", "F8|F8", "F9|F9", "F10|F10", "F11|F11", "F12|F12"},
        {"`|GRAVE|GRAVEACCENT", "1|1", "2|2", "3|3", "4|4", "5|5", "6|6", "7|7", "8|8", "9|9", "0|0", "-|MINUS", "=|EQUALS|EQUAL", "⌫|DEL|BACKSPACE"},
        {"Tab|TAB", "Q|Q", "W|W", "E|E", "R|R", "T|T", "Y|Y", "U|U", "I|I", "O|O", "P|P", "[|LEFTBRACKET", "]|RIGHTBRACKET", "\\|BACKSLASH"},
        {"Caps|CAPSLOCK", "A|A", "S|S", "D|D", "F|F", "G|G", "H|H", "J|J", "K|K", "L|L", ";|SEMICOLON", "'|APOSTROPHE", "Enter|ENTER"},
        {"Shift|SHIFTLEFT|LEFTSHIFT", "Z|Z", "X|X", "C|C", "V|V", "B|B", "N|N", "M|M", ",|COMMA", ".|PERIOD", "/|SLASH", "R Shift|SHIFTRIGHT|RIGHTSHIFT"},
        {"Ctrl|CTRLLEFT|LEFTCONTROL", "Alt|ALTLEFT|LEFTALT", "Space|SPACE", "R Alt|ALTRIGHT|RIGHTALT", "R Ctrl|CTRLRIGHT|RIGHTCONTROL"}
    };
    private static final String[][] EXTRA = {
        {"PrtSc|SYSRQ|PRINTSCREEN", "Scroll|SCROLLLOCK", "Pause|BREAK|PAUSE", "Insert|INSERT", "Home|MOVEHOME|HOME", "PgUp|PAGEUP"},
        {"Delete|FORWARDDEL|DELETE", "End|MOVEEND|END", "PgDn|PAGEDOWN", "↑|DPADUP|UP", "↓|DPADDOWN|DOWN", "←|DPADLEFT|LEFT", "→|DPADRIGHT|RIGHT"},
        {"Num|NUMLOCK", "/|NUMPADDIVIDE|KPDIVIDE", "*|NUMPADMULTIPLY|KPMULTIPLY", "-|NUMPADSUBTRACT|KPSUBTRACT", "+|NUMPADADD|KPADD"},
        {"7|NUMPAD7|KP7", "8|NUMPAD8|KP8", "9|NUMPAD9|KP9", "4|NUMPAD4|KP4", "5|NUMPAD5|KP5", "6|NUMPAD6|KP6"},
        {"1|NUMPAD1|KP1", "2|NUMPAD2|KP2", "3|NUMPAD3|KP3", "0|NUMPAD0|KP0", ".|NUMPADDOT|KPDECIMAL", "Enter|NUMPADENTER|KPENTER"}
    };

    static void hook(View view) {
        if (view instanceof Spinner) {
            Spinner spinner = (Spinner) view;
            if (!HOOKED.containsKey(spinner) && isKeyList(spinner.getAdapter())) {
                HOOKED.put(spinner, true);
                spinner.setOnTouchListener((v, event) -> {
                    if (event.getAction() == MotionEvent.ACTION_UP) show(spinner);
                    return true;
                });
            }
        } else if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) hook(group.getChildAt(i));
        }
    }

    private static boolean isKeyList(Adapter adapter) {
        if (adapter == null) return false;
        for (int i = 0; i < adapter.getCount(); i++) {
            if ("UNKNOWN".equals(normalize(String.valueOf(adapter.getItem(i))))) return true;
        }
        return false;
    }

    private static String normalize(String name) {
        return name.toUpperCase(Locale.ROOT).replace("GLFW_KEY_", "").replace("KEYCODE_", "")
                .replace("_", "").replace(" ", "");
    }

    private static void show(Spinner spinner) {
        Context ctx = spinner.getContext();
        Adapter adapter = spinner.getAdapter();
        float d = ctx.getResources().getDisplayMetrics().density;
        String[] names = new String[adapter.getCount()];
        for (int i = 0; i < names.length; i++) names[i] = normalize(String.valueOf(adapter.getItem(i)));
        boolean[] used = new boolean[names.length];

        Dialog dialog = new Dialog(ctx, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        root.setBackgroundColor(0xFF0E0909);
        int pad = Math.round(8 * d);
        root.setPadding(pad, pad, pad, pad);

        LinearLayout first = page(dialog, spinner, MAIN, names, used);
        LinearLayout second = page(dialog, spinner, EXTRA, names, used);

        // everything the keyboard does not show (mouse, special actions, unknown) stays reachable
        LinearLayout rest = new LinearLayout(ctx);
        rest.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row = null;
        int inRow = 0;
        for (int i = 0; i < names.length; i++) {
            if (used[i]) continue;
            if (row == null || inRow == 4) {
                row = new LinearLayout(ctx);
                rest.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.round(48 * d)));
                inRow = 0;
            }
            row.addView(key(dialog, spinner, String.valueOf(adapter.getItem(i)), i), cell(d, 1f));
            inRow++;
        }
        while (row != null && inRow++ < 4) row.addView(new View(ctx), cell(d, 1f));
        ScrollView third = new ScrollView(ctx);
        third.addView(rest);

        final View[] pages = {first, second, third};
        final TextView[] tabs = new TextView[3];
        String[] titles = {"①", "②", "خاصة"};
        LinearLayout bar = new LinearLayout(ctx);
        FrameLayout holder = new FrameLayout(ctx);
        for (int i = 0; i < 3; i++) {
            final int index = i;
            tabs[i] = button(ctx, titles[i]);
            tabs[i].setOnClickListener(v -> select(pages, tabs, index, d));
            bar.addView(tabs[i], cell(d, 1f));
            holder.addView(pages[i], new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        TextView close = button(ctx, "✕");
        close.setBackground(background(0xFFE53935, d));
        close.setOnClickListener(v -> dialog.dismiss());
        bar.addView(close, cell(d, 0.5f));
        root.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.round(46 * d)));
        root.addView(holder, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        select(pages, tabs, 0, d);

        dialog.setContentView(root);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.BLACK));
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        }
        dialog.show();
    }

    private static LinearLayout page(Dialog dialog, Spinner spinner, String[][] rows, String[] names, boolean[] used) {
        Context ctx = spinner.getContext();
        float d = ctx.getResources().getDisplayMetrics().density;
        LinearLayout page = new LinearLayout(ctx);
        page.setOrientation(LinearLayout.VERTICAL);
        for (String[] definitions : rows) {
            LinearLayout row = new LinearLayout(ctx);
            for (String definition : definitions) {
                // "\\|" splits on the bar; the label comes first, then the aliases
                String[] parts = definition.split("\\|");
                int index = -1;
                for (int a = 1; a < parts.length && index < 0; a++) {
                    for (int i = 0; i < names.length; i++) {
                        if (names[i].equals(parts[a])) { index = i; break; }
                    }
                }
                TextView key = key(dialog, spinner, parts[0], index);
                if (index >= 0) used[index] = true;
                row.addView(key, cell(d, parts[0].equals("Space") ? 5f : parts[0].length() > 1 ? 1.4f : 1f));
            }
            page.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        }
        return page;
    }

    private static TextView key(Dialog dialog, Spinner spinner, String label, int index) {
        TextView key = button(spinner.getContext(), label);
        if (index < 0) {
            key.setAlpha(0.3f);
        } else {
            if (spinner.getSelectedItemPosition() == index) {
                key.setBackground(background(0xFFE53935, spinner.getResources().getDisplayMetrics().density));
            }
            key.setOnClickListener(v -> {
                spinner.setSelection(index);
                dialog.dismiss();
            });
        }
        return key;
    }

    private static void select(View[] pages, TextView[] tabs, int index, float d) {
        for (int i = 0; i < pages.length; i++) {
            pages[i].setVisibility(i == index ? View.VISIBLE : View.GONE);
            tabs[i].setBackground(background(i == index ? 0xFF8E2020 : 0xFF1C1212, d));
        }
    }

    private static TextView button(Context ctx, String label) {
        TextView t = new TextView(ctx);
        t.setText(label);
        t.setTextColor(Color.WHITE);
        t.setTextSize(13);
        t.setMaxLines(1);
        t.setGravity(Gravity.CENTER);
        t.setBackground(background(0xFF2A1414, ctx.getResources().getDisplayMetrics().density));
        return t;
    }

    private static RippleDrawable background(int color, float d) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(10 * d);
        g.setStroke(Math.round(d), 0xFF5A1C1C);
        return new RippleDrawable(ColorStateList.valueOf(0x66FFFFFF), g, null);
    }

    private static LinearLayout.LayoutParams cell(float d, float weight) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight);
        int m = Math.round(2 * d);
        lp.setMargins(m, m, m, m);
        return lp;
    }
}
