package git.artdeell.mojo.prefs.screens;


import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

import git.artdeell.mojo.LauncherActivity;
import git.artdeell.mojo.MojoApplication;
import git.artdeell.mojo.Tools;
import git.artdeell.mojo.R;
import git.artdeell.mojo.prefs.LauncherPreferences;

/**
 * Preference for the main screen, any sub-screen should inherit this class for consistent behavior,
 * overriding only onCreatePreferences
 */
public class LauncherPreferenceFragment extends PreferenceFragmentCompat implements SharedPreferences.OnSharedPreferenceChangeListener {
    protected Runnable mVisibilityUpdater = () -> {};

    private final ActivityResultLauncher<String> mBackgroundPicker =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if(uri != null) saveBackground(uri);
            });

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        view.setBackgroundColor(getResources().getColor(R.color.background_app));
        super.onViewCreated(view, savedInstanceState);
    }

    @Override
    public void onCreatePreferences(Bundle b, String str) {
        mVisibilityUpdater = this::updateVisibility;
        addPreferencesFromResource(R.xml.pref_main);
        setupNotificationRequestPreference();
        setupBackgroundPreferences();
    }

    private void setupBackgroundPreferences() {
        Preference change = findPreference("launcher_bg_change");
        if(change != null) change.setOnPreferenceClickListener(pref -> {
            mBackgroundPicker.launch("image/*");
            return true;
        });
        Preference reset = findPreference("launcher_bg_reset");
        if(reset != null) reset.setOnPreferenceClickListener(pref -> {
            Context context = requireContext();
            //noinspection ResultOfMethodCallIgnored
            new File(context.getFilesDir(), LauncherActivity.BACKGROUND_FILE).delete();
            refreshActivityBackground();
            Toast.makeText(context, R.string.launcher_bg_reset_done, Toast.LENGTH_SHORT).show();
            return true;
        });
    }

    private void refreshActivityBackground() {
        Activity activity = getActivity();
        if(activity instanceof LauncherActivity) ((LauncherActivity) activity).applyBackground();
    }

    /** Downscales the picked image and stores it privately, so it keeps working later and stays light */
    private void saveBackground(Uri uri) {
        final Context appContext = requireContext().getApplicationContext();
        MojoApplication.sExecutorService.execute(() -> {
            boolean saved = false;
            try {
                BitmapFactory.Options bounds = new BitmapFactory.Options();
                bounds.inJustDecodeBounds = true;
                try (InputStream in = appContext.getContentResolver().openInputStream(uri)) {
                    BitmapFactory.decodeStream(in, null, bounds);
                }
                int sample = 1;
                while(Math.max(bounds.outWidth, bounds.outHeight) / sample > 1920) sample *= 2;

                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inSampleSize = sample;
                options.inPreferredConfig = Bitmap.Config.RGB_565;
                Bitmap bitmap;
                try (InputStream in = appContext.getContentResolver().openInputStream(uri)) {
                    bitmap = BitmapFactory.decodeStream(in, null, options);
                }
                if(bitmap != null) {
                    File out = new File(appContext.getFilesDir(), LauncherActivity.BACKGROUND_FILE);
                    try (FileOutputStream stream = new FileOutputStream(out)) {
                        saved = bitmap.compress(Bitmap.CompressFormat.JPEG, 88, stream);
                    }
                    bitmap.recycle();
                }
            } catch (Exception ignored) {
                saved = false;
            }
            final boolean success = saved;
            Tools.runOnUiThread(() -> {
                Toast.makeText(appContext, success ? R.string.launcher_bg_saved : R.string.launcher_bg_failed, Toast.LENGTH_SHORT).show();
                if(success) refreshActivityBackground();
            });
        });
    }

    private void updateVisibility(){
        requirePreference("notification_permission_request").setVisible(!getLauncherActivity().checkForPermission(33, Manifest.permission.POST_NOTIFICATIONS));
    }

    private void setupNotificationRequestPreference() {
        Preference mRequestNotificationPermissionPreference = requirePreference("notification_permission_request");
        Activity activity = getActivity();
        if(activity instanceof LauncherActivity) {
            mRequestNotificationPermissionPreference.setOnPreferenceClickListener(preference -> {
                ((LauncherActivity) activity).askForPermission(33, Manifest.permission.POST_NOTIFICATIONS);
                return true;
            });
        }else{
            mRequestNotificationPermissionPreference.setVisible(false);
        }
        updateVisibility();
    }

    @Override
    public void onResume() {
        super.onResume();
        SharedPreferences sharedPreferences = getPreferenceManager().getSharedPreferences();
        if(sharedPreferences != null) sharedPreferences.registerOnSharedPreferenceChangeListener(this);
        mVisibilityUpdater.run();
    }

    @Override
    public void onPause() {
        SharedPreferences sharedPreferences = getPreferenceManager().getSharedPreferences();
        if(sharedPreferences != null) sharedPreferences.unregisterOnSharedPreferenceChangeListener(this);
        super.onPause();
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences p, String s) {
        LauncherPreferences.loadPreferences(getContext());
    }

    protected Preference requirePreference(CharSequence key) {
        Preference preference = findPreference(key);
        if(preference != null) return preference;
        throw new IllegalStateException("Preference "+key+" is null");
    }
    @SuppressWarnings("unchecked")
    protected <T extends Preference> T requirePreference(CharSequence key, Class<T> preferenceClass) {
        Preference preference = requirePreference(key);
        if(preferenceClass.isInstance(preference)) return (T)preference;
        throw new IllegalStateException("Preference "+key+" is not an instance of "+preferenceClass.getSimpleName());
    }
    protected LauncherActivity getLauncherActivity(){
        return ((LauncherActivity) getActivity());
    }
}
