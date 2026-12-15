package git.artdeell.mojo.fragments;

import android.app.Activity;
import android.app.Application;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ListAdapter;
import android.widget.ListView;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import git.artdeell.mojo.CustomControlsActivity;
import git.artdeell.mojo.R;
import git.artdeell.mojo.game.GameActivity;

/** Gives the controls editor menu rounded black-and-red rows with icons. */
public final class SkayberControlsStyle implements Application.ActivityLifecycleCallbacks {
    private static boolean sInstalled = false;
    private final java.util.Map<View, Boolean> mWatched = new java.util.WeakHashMap<>();

    public static void install(Application app) {
        if (sInstalled) return;
        sInstalled = true;
        app.registerActivityLifecycleCallbacks(new SkayberControlsStyle());
    }

    @Override
    public void onActivityResumed(Activity activity) {
        // the game runs in its own process, so the editor needs the same look there too
        if (!(activity instanceof CustomControlsActivity) && !(activity instanceof GameActivity)) return;
        View root = activity.getWindow().getDecorView();
        root.post(() -> walk(root));
        // the button editor panel is created later, so watch for its key lists
        if (!mWatched.containsKey(root)) {
            mWatched.put(root, true);
            root.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
                SkayberKeyboard.hook(root);
                walk(root);
            });
        }
    }

    private static void walk(View view) {
        if (view instanceof ListView) {
            style((ListView) view);
        } else if (view instanceof ViewGroup) {
            SkayberEditorTabs.attach((ViewGroup) view);
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) walk(group.getChildAt(i));
        }
    }

    /** Rounded black-and-red rows with icons; safe to call again on an already styled list. */
    public static void style(ListView list) {
        ListAdapter original = list.getAdapter();
        if (original == null || original instanceof Styled) return;
        float d = list.getResources().getDisplayMetrics().density;
        list.setBackgroundColor(0xF20E0909);
        list.setDivider(null);
        list.setDividerHeight(0);
        list.setPadding(0, Math.round(6 * d), 0, Math.round(6 * d));
        list.setClipToPadding(false);
        list.setSelector(android.R.color.transparent);
        // wrapping keeps the positions, so the existing click handling still works
        list.setAdapter(new Styled(original));
    }

    private static int iconFor(String label) {
        if (label.contains("درج") || label.contains("drawer")) return R.drawable.skayber_ic_layers;
        if (label.contains("عصا") || label.contains("joystick")) return R.drawable.skayber_ic_gamepad;
        if (label.contains("زر") && !label.contains("افتراضي")) return R.drawable.skayber_ic_grid;
        if (label.contains("تحميل") || label.contains("Load")) return R.drawable.skayber_ic_download;
        if (label.contains("حفظ") || label.contains("Save")) return R.drawable.skayber_ic_file;
        if (label.contains("استخرج") || label.contains("xport")) return R.drawable.skayber_ic_folder;
        return R.drawable.skayber_ic_gear;
    }

    private static final class Styled extends BaseAdapter {
        private final ListAdapter mBase;

        Styled(ListAdapter base) {
            mBase = base;
        }

        @Override public int getCount() { return mBase.getCount(); }
        @Override public Object getItem(int position) { return mBase.getItem(position); }
        @Override public long getItemId(int position) { return mBase.getItemId(position); }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View row = mBase.getView(position, convertView, parent);
            if (!(row instanceof TextView)) return row;
            TextView text = (TextView) row;
            float d = text.getResources().getDisplayMetrics().density;

            GradientDrawable shape = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                    new int[]{0xFF1A1010, 0xFF3A0D0D});
            shape.setCornerRadius(14 * d);
            shape.setStroke(Math.round(d), 0xFF8E2020);
            RippleDrawable ripple = new RippleDrawable(ColorStateList.valueOf(0x66E53935), shape, null);
            text.setBackground(new InsetDrawable(ripple, Math.round(8 * d), Math.round(3 * d),
                    Math.round(8 * d), Math.round(3 * d)));
            text.setPadding(Math.round(22 * d), Math.round(8 * d), Math.round(22 * d), Math.round(8 * d));
            text.setTextColor(Color.WHITE);
            text.setTextSize(15);

            Drawable icon = ContextCompat.getDrawable(text.getContext(), iconFor(text.getText().toString()));
            if (icon != null) {
                int size = Math.round(22 * d);
                icon.setBounds(0, 0, size, size);
                text.setCompoundDrawablesRelative(icon, null, null, null);
                text.setCompoundDrawablePadding(Math.round(12 * d));
            }
            return text;
        }
    }

    @Override public void onActivityCreated(Activity activity, Bundle state) {}
    @Override public void onActivityStarted(Activity activity) {}
    @Override public void onActivityPaused(Activity activity) {}
    @Override public void onActivityStopped(Activity activity) {}
    @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) {}
    @Override public void onActivityDestroyed(Activity activity) {}
}
