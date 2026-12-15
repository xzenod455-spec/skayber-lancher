package git.artdeell.mojo.fragments;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;

import androidx.appcompat.widget.SwitchCompat;

import java.util.ArrayList;
import java.util.List;

/** Splits the button editor into four sections by showing one group of rows at a time. */
final class SkayberEditorTabs {
    private static final String BAR = "skayber_tabs";
    private static final String[] TITLES = {"الاسم", "الشكل", "الإعدادات", "الأزرار"};

    static void attach(ViewGroup panel) {
        int spinners = 0;
        for (int i = 0; i < panel.getChildCount(); i++) {
            View c = panel.getChildAt(i);
            if (BAR.equals(c.getTag())) return;
            if (c instanceof Spinner) spinners++;
        }
        // only the editor panel has four key lists, and it must be on screen to be measured
        if (spinners < 4 || !panel.isShown() || panel.getHeight() == 0) return;

        int nameEnd = -1, sizeEnd = 0, keyStart = Integer.MAX_VALUE, keyEnd = 0, switchEnd = 0;
        for (int i = 0; i < panel.getChildCount(); i++) {
            View c = panel.getChildAt(i);
            if (c.getVisibility() != View.VISIBLE) continue;
            if (c instanceof Spinner) {
                keyStart = Math.min(keyStart, c.getTop());
                keyEnd = Math.max(keyEnd, c.getBottom());
            }
            if (c instanceof CompoundButton) switchEnd = Math.max(switchEnd, c.getBottom());
        }
        for (int i = 0; i < panel.getChildCount(); i++) {
            View c = panel.getChildAt(i);
            if (c.getVisibility() != View.VISIBLE || !(c instanceof EditText) || c.getTop() >= keyStart) continue;
            if (nameEnd < 0 || c.getBottom() < nameEnd) nameEnd = c.getBottom();
            sizeEnd = Math.max(sizeEnd, c.getBottom());
        }
        if (nameEnd < 0) return;

        final List<View> rows = new ArrayList<>();
        final List<Integer> section = new ArrayList<>();
        for (int i = 0; i < panel.getChildCount(); i++) {
            View c = panel.getChildAt(i);
            int y = (c.getTop() + c.getBottom()) / 2;
            int s = y <= nameEnd ? 0 : y <= sizeEnd ? 1 : y <= keyEnd ? 3
                    : (c instanceof CompoundButton || y <= switchEnd) ? 2 : 1;
            rows.add(c);
            section.add(s);
        }

        float d = panel.getResources().getDisplayMetrics().density;
        final int height = Math.round(40 * d);
        LinearLayout bar = new LinearLayout(panel.getContext());
        bar.setTag(BAR);
        final TextView[] tabs = new TextView[TITLES.length];
        final List<View> hidden = new ArrayList<>();
        for (int i = 0; i < TITLES.length; i++) {
            final int index = i;
            TextView t = new TextView(panel.getContext());
            t.setText(TITLES[i]);
            t.setTextColor(Color.WHITE);
            t.setTextSize(12);
            t.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, height, 1f);
            lp.setMargins(Math.round(2 * d), 0, Math.round(2 * d), 0);
            bar.addView(t, lp);
            tabs[i] = t;
            t.setOnClickListener(v -> select(rows, section, hidden, tabs, index, d));
        }
        panel.setClipToPadding(false);
        panel.setPadding(panel.getPaddingLeft(), panel.getPaddingTop() + height + Math.round(8 * d),
                panel.getPaddingRight(), panel.getPaddingBottom());
        panel.addView(bar, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height));
        bar.setTranslationY(-(height + Math.round(8 * d)));
        panel.setBackground(box(0xFF100A0A, 22 * d, 0xFF7A1C1C, d));
        int side = Math.round(12 * d);
        panel.setPadding(side, panel.getPaddingTop(), side, side);
        for (View row : rows) style(row, d);
        select(rows, section, hidden, tabs, 0, d);
    }

    private static GradientDrawable box(int color, float radius, int stroke, float d) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radius);
        g.setStroke(Math.max(1, Math.round(d)), stroke);
        return g;
    }

    /** Rounded black-and-red look for each control, whatever row it sits in. */
    private static void style(View v, float d) {
        int h = Math.round(12 * d), w = Math.round(6 * d);
        ColorStateList tint = new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}}, new int[]{0xFFE53935, 0xFF8A7A7A});
        if (v instanceof CompoundButton) {
            v.setBackground(box(0xFF1D1010, 16 * d, 0xFF4A1818, d));
            v.setPadding(h, h, h, h);
            if (v instanceof Switch) {
                ((Switch) v).setThumbTintList(tint);
                ((Switch) v).setTrackTintList(tint);
            } else if (v instanceof SwitchCompat) {
                ((SwitchCompat) v).setThumbTintList(tint);
                ((SwitchCompat) v).setTrackTintList(tint);
            } else {
                ((CompoundButton) v).setButtonTintList(tint);
            }
        } else if (v instanceof EditText || v instanceof Spinner) {
            v.setBackground(box(0xFF241111, 14 * d, 0xFF8E2424, d));
            v.setPadding(w, h, w, h);
        } else if (v instanceof SeekBar) {
            ((SeekBar) v).setThumbTintList(ColorStateList.valueOf(0xFFE53935));
            ((SeekBar) v).setProgressTintList(ColorStateList.valueOf(0xFFE53935));
        } else if (v instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) v;
            for (int i = 0; i < group.getChildCount(); i++) style(group.getChildAt(i), d);
        } else if (v instanceof TextView) {
            ((TextView) v).setTextColor(0xFFFF6B6B);
        }
    }

    private static void select(List<View> rows, List<Integer> section, List<View> hidden,
                               TextView[] tabs, int index, float d) {
        // bring back only what we hid, so rows the app hides itself stay hidden
        for (View v : hidden) v.setVisibility(View.VISIBLE);
        hidden.clear();
        for (int i = 0; i < rows.size(); i++) {
            View v = rows.get(i);
            if (section.get(i) != index && v.getVisibility() == View.VISIBLE) {
                v.setVisibility(View.GONE);
                hidden.add(v);
            }
        }
        for (int i = 0; i < tabs.length; i++) {
            GradientDrawable g = new GradientDrawable();
            g.setColor(i == index ? 0xFFE53935 : 0xFF2A1212);
            g.setCornerRadius(20 * d);
            tabs[i].setBackground(g);
        }
    }
}
