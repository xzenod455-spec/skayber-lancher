package git.artdeell.mojo.fragments;

import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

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
        select(rows, section, hidden, tabs, 0, d);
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
