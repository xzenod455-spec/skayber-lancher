package git.artdeell.mojo.fragments;

import static git.artdeell.mojo.Tools.openPath;
import static git.artdeell.mojo.Tools.shareLog;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.Window;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.VideoView;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceScreen;

import com.kdt.mcgui.ProgressLayout;
import com.kdt.mcgui.mcVersionSpinner;

import git.artdeell.mojo.CustomControlsActivity;
import git.artdeell.mojo.R;

import git.artdeell.mojo.Tools;
import git.artdeell.mojo.contracts.OpenDocumentWithExtension;
import git.artdeell.mojo.extra.ExtraConstants;
import git.artdeell.mojo.extra.ExtraCore;
import git.artdeell.mojo.instances.Instance;
import git.artdeell.mojo.instances.Instances;
import git.artdeell.mojo.utils.FileUtils;

import java.io.File;

public class MainMenuFragment extends Fragment {
    public static final String TAG = "MainMenuFragment";

    private static boolean sIntroPlayed = false;
    private static FragmentManager.FragmentLifecycleCallbacks sToolsCallbacks;
    private mcVersionSpinner mVersionSpinner;
    private Dialog mIntroDialog;
    private final Handler mIntroHandler = new Handler(Looper.getMainLooper());

    private final ActivityResultLauncher<Object> mModInstallerLauncher =
            registerForActivityResult(new OpenDocumentWithExtension("jar"), (data)->{
                if(data != null) Tools.launchModInstaller(requireContext(), data);
            });

    public MainMenuFragment(){
        super(R.layout.fragment_launcher);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        View mDiscordButton = view.findViewById(R.id.social_media_button);
        View mCustomControlButton = view.findViewById(R.id.custom_control_button);
        View mInstallJarButton = view.findViewById(R.id.install_jar_button);
        View mShareLogsButton = view.findViewById(R.id.share_logs_button);
        View mOpenDirectoryButton = view.findViewById(R.id.open_files_button);

        View mEditProfileButton = view.findViewById(R.id.edit_profile_button);
        Button mPlayButton = view.findViewById(R.id.play_button);
        mPlayButton.setBackgroundResource(R.drawable.bg_play_button);
        mVersionSpinner = view.findViewById(R.id.mc_version_spinner);

        mDiscordButton.setOnClickListener(v -> Tools.openURL(requireActivity(), getString(R.string.social_media_invite)));
        mCustomControlButton.setOnClickListener(v -> startActivity(new Intent(requireContext(), CustomControlsActivity.class)));
        mInstallJarButton.setOnClickListener(v -> runInstallerWithConfirmation());
        // Tap: Skayber version manager (mods / resource packs / worlds). Long-press: the classic profile editor.
        mEditProfileButton.setOnClickListener(v ->
                Tools.swapFragment(requireActivity(), VersionManagerFragment.class, VersionManagerFragment.TAG, null));
        mEditProfileButton.setOnLongClickListener(v -> {
            mVersionSpinner.openProfileEditor(requireActivity());
            return true;
        });

        mPlayButton.setOnClickListener(v -> ExtraCore.setValue(ExtraConstants.LAUNCH_GAME, true));

        mShareLogsButton.setOnClickListener((v) -> shareLog(requireContext()));

        mOpenDirectoryButton.setOnClickListener((v)-> openGameDirectory(v.getContext()));


        // Long-press on the controls button keeps opening the gamepad mapper
        mCustomControlButton.setOnLongClickListener((v)->{
            Tools.swapFragment(requireActivity(), GamepadMapperFragment.class, GamepadMapperFragment.TAG, null);
            return true;
        });

        // these actions live in Settings now
        for (View old : new View[]{mCustomControlButton, mInstallJarButton, mOpenDirectoryButton, mShareLogsButton}) {
            old.setVisibility(View.GONE);
        }
        addToolsToSettings();

        playIntroOnce();
    }

    /** Adds the tool actions to the main settings screen whenever it is shown. */
    private void addToolsToSettings() {
        FragmentManager fm = requireActivity().getSupportFragmentManager();
        if(sToolsCallbacks != null) fm.unregisterFragmentLifecycleCallbacks(sToolsCallbacks);
        sToolsCallbacks = new FragmentManager.FragmentLifecycleCallbacks() {
            @Override
            public void onFragmentViewCreated(@NonNull FragmentManager manager, @NonNull Fragment f,
                                              @NonNull View v, @Nullable Bundle state) {
                if(f instanceof PreferenceFragmentCompat) {
                    // posted: the settings screen may still be filling itself in
                    v.post(() -> {
                        if(f.isAdded()) addTools((PreferenceFragmentCompat) f);
                    });
                }
            }
        };
        fm.registerFragmentLifecycleCallbacks(sToolsCallbacks, true);
    }

    private void addTools(PreferenceFragmentCompat settings) {
        PreferenceScreen screen = settings.getPreferenceScreen();
        if(screen == null || screen.findPreference("skayber_tools") != null) return;
        // only the main screen links to sub-screens
        boolean isMain = false;
        for(int i = 0; i < screen.getPreferenceCount(); i++) {
            if(screen.getPreference(i).getFragment() != null) isMain = true;
        }
        if(!isMain) return;

        PreferenceCategory tools = new PreferenceCategory(screen.getContext());
        tools.setKey("skayber_tools");
        tools.setTitle("أدوات سكايبر");
        screen.addPreference(tools);

        addTool(tools, "أزرار التحكم", R.drawable.skayber_ic_gamepad,
                () -> startActivity(new Intent(requireContext(), CustomControlsActivity.class)));
        addTool(tools, "ربط يد التحكم", R.drawable.skayber_ic_gamepad,
                () -> Tools.swapFragment(requireActivity(), GamepadMapperFragment.class, GamepadMapperFragment.TAG, null));
        addTool(tools, "تشغيل ملف jar", R.drawable.skayber_ic_java, this::runInstallerWithConfirmation);
        addTool(tools, "فتح مجلد اللعبة", R.drawable.skayber_ic_folder,
                () -> openGameDirectory(requireContext()));
        addTool(tools, "مشاركة السجلات", R.drawable.skayber_ic_file,
                () -> shareLog(requireContext()));
    }

    private void addTool(PreferenceCategory category, String title, int icon, Runnable action) {
        Preference p = new Preference(category.getContext());
        p.setTitle(title);
        p.setIcon(icon);
        p.setPersistent(false);
        p.setOnPreferenceClickListener(x -> {
            action.run();
            return true;
        });
        category.addPreference(p);
    }

    /** Intro video (animation + sound), shown once per app launch, then fades out. */
    private void playIntroOnce() {
        if(sIntroPlayed) return;
        sIntroPlayed = true;
        try {
            Context ctx = requireActivity();
            FrameLayout root = new FrameLayout(ctx);
            root.setBackgroundColor(Color.BLACK);

            VideoView video = new VideoView(ctx);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER);
            root.addView(video, lp);

            Dialog dialog = new Dialog(ctx, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
            dialog.setCancelable(false);
            dialog.setContentView(root, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            Window w = dialog.getWindow();
            if(w != null) {
                w.setBackgroundDrawable(new ColorDrawable(Color.BLACK));
                w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
                w.setWindowAnimations(R.style.SkayberIntroWindow);
            }

            video.setOnCompletionListener(mp -> dismissIntro());
            video.setOnErrorListener((mp, what, extra) -> { dismissIntro(); return true; });
            video.setVideoURI(Uri.parse("android.resource://" + ctx.getPackageName() + "/" + R.raw.skayber_intro_video));

            dialog.show();
            mIntroDialog = dialog;
            video.start();

            // safety: never keep the user stuck on the intro
            mIntroHandler.postDelayed(this::dismissIntro, 8000);
        } catch (Exception e) {
            dismissIntro();
        }
    }

    private void dismissIntro() {
        mIntroHandler.removeCallbacksAndMessages(null);
        try { if(mIntroDialog != null && mIntroDialog.isShowing()) mIntroDialog.dismiss(); } catch (Exception ignored) {}
        mIntroDialog = null;
    }

    @Override
    public void onDestroyView() {
        dismissIntro();
        super.onDestroyView();
    }

    private void openGameDirectory(Context context) {
        Instance instance = Instances.loadSelectedInstance();
        if(instance == null) {
            Toast.makeText(context, R.string.no_instance, Toast.LENGTH_LONG).show();
            return;
        }
        File gameDirectory = instance.getGameDirectory();
        if(FileUtils.ensureDirectorySilently(gameDirectory)) {
            openPath(context, gameDirectory, false);
        }else {
            Toast.makeText(context, R.string.gamedir_open_failed, Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        ExtraCore.setValue(ExtraConstants.REFRESH_ACCOUNT_SPINNER, true);
    }

    private void runInstallerWithConfirmation() {
        if(!ProgressLayout.ensureNoOngoingTasks(requireContext())) return;
        mModInstallerLauncher.launch(null);
    }
}
