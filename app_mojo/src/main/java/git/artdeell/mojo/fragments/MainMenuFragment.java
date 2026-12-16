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
import android.widget.LinearLayout;
import java.util.ArrayList;
import java.util.List;
import android.widget.TextView;
import android.content.res.ColorStateList;
import android.graphics.drawable.RippleDrawable;
import androidx.core.content.res.ResourcesCompat;
import com.kdt.mcgui.MineButton;
import java.util.Locale;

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
    private Dialog mAccountChooser;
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
        view.findViewById(R.id.creators_button).setOnClickListener(v ->
                git.artdeell.mojo.creators.CreatorsUi.showList(requireActivity()));
        View chatButton = view.findViewById(R.id.chat_button);
        if (chatButton != null) chatButton.setOnClickListener(v ->
                git.artdeell.mojo.creators.ChatUi.show(requireActivity()));
        git.artdeell.mojo.creators.DeviceGuard.check(requireActivity());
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
        SkayberControlsStyle.install(requireActivity().getApplication());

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
                // other screens (account sign-in and so on) get Skayber buttons
                if(!(f instanceof MainMenuFragment)) {
                    if(isAccountScreen(v)) v.setVisibility(View.INVISIBLE);
                    else v.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
                        @Override public boolean onPreDraw() {
                            v.getViewTreeObserver().removeOnPreDrawListener(this);
                            if(isAccountScreen(v)) {
                                v.setVisibility(View.INVISIBLE);
                                return false; // skip this frame, the old screen never shows
                            }
                            return true;
                        }
                    });
                }
                if(!(f instanceof MainMenuFragment)) v.post(() -> {
                    if(f.getView() == v && !showAccountChooser(f, v)) styleButtons(v);
                });
                if(f instanceof PreferenceFragmentCompat) {
                    // posted: the settings screen may still be filling itself in
                    v.post(() -> {
                        if(f.isAdded()) addTools((PreferenceFragmentCompat) f);
                    });
                }
            }

            @Override
            public void onFragmentViewDestroyed(@NonNull FragmentManager manager, @NonNull Fragment f) {
                dismissAccountChooser();
            }
        };
        fm.registerFragmentLifecycleCallbacks(sToolsCallbacks, true);
    }

    private static void findButtons(View view, List<TextView> out) {
        if(view instanceof MineButton) out.add((TextView) view);
        else if(view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for(int i = 0; i < group.getChildCount(); i++) findButtons(group.getChildAt(i), out);
        }
    }

    private static boolean isAccountScreen(View root) {
        List<TextView> buttons = new ArrayList<>();
        findButtons(root, buttons);
        boolean microsoft = false, local = false;
        for(TextView b : buttons) {
            String label = b.getText().toString().toLowerCase(Locale.ROOT);
            if(label.contains("microsoft") || label.contains("مايكروسوفت")) microsoft = true;
            else if(label.contains("local") || label.contains("محلي")) local = true;
        }
        boolean account = microsoft && local;
        if(account) {
            // even for a single frame the old buttons must not show: make them invisible-by-color
            for(TextView b : buttons) {
                b.setBackgroundColor(android.graphics.Color.TRANSPARENT);
                b.setTextColor(android.graphics.Color.TRANSPARENT);
                b.setShadowLayer(0, 0, 0, 0);
            }
        }
        return account;
    }

    /** Shows the account type screen as a card with tiles. Returns false on any other screen. */
    private boolean showAccountChooser(Fragment screen, View root) {
        List<TextView> buttons = new ArrayList<>();
        findButtons(root, buttons);
        TextView microsoft = null, ely = null, local = null;
        for(TextView b : buttons) {
            String label = b.getText().toString().toLowerCase(Locale.ROOT);
            if(label.contains("microsoft") || label.contains("مايكروسوفت")) microsoft = b;
            else if(label.contains("ely.by")) ely = b;
            else if(label.contains("local") || label.contains("محلي")) local = b;
        }
        if(microsoft == null || local == null) return false;
        try {
            Context ctx = screen.requireContext();
            float d = ctx.getResources().getDisplayMetrics().density;
            dismissAccountChooser();
            Dialog dialog = new Dialog(ctx);
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

            LinearLayout card = new LinearLayout(ctx);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            int pad = Math.round(10 * d);
            card.setPadding(pad, pad, pad, pad);
            card.setBackground(rounded(0xFF120D0D, 22 * d, 0xFF5A1414, d));

            LinearLayout first = new LinearLayout(ctx);
            first.addView(tile(ctx, "مايكروسوفت  ⇥", microsoft, root), cell(d));
            if(ely != null) first.addView(tile(ctx, "Ely.by  ⇥", ely, root), cell(d));
            else first.addView(new View(ctx), cell(d));
            card.addView(first);

            LinearLayout second = new LinearLayout(ctx);
            second.addView(tile(ctx, "غير متصل  ⇥", local, root), cell(d));
            second.addView(new View(ctx), cell(d));
            card.addView(second);

            TextView close = label(ctx, "إغلاق");
            close.setBackground(new RippleDrawable(ColorStateList.valueOf(0x66FFFFFF),
                    rounded(0xFFE53935, 24 * d, 0, d), null));
            close.setOnClickListener(x -> dialog.cancel());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Math.round(44 * d));
            lp.setMargins(pad / 2, pad / 2, pad / 2, pad / 2);
            card.addView(close, lp);

            dialog.setContentView(card);
            dialog.setOnCancelListener(x -> {
                if(screen.getActivity() != null) screen.getActivity().onBackPressed();
            });
            dialog.show();
            Window w = dialog.getWindow();
            if(w != null) {
                w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                int width = Math.min(Math.round(460 * d), ctx.getResources().getDisplayMetrics().widthPixels);
                w.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
            }
            root.setVisibility(View.INVISIBLE);
            mAccountChooser = dialog;
            return true;
        } catch (Exception e) {
            root.setVisibility(View.VISIBLE);
            return false;
        }
    }

    private TextView tile(Context ctx, String title, TextView original, View root) {
        float d = ctx.getResources().getDisplayMetrics().density;
        TextView tile = label(ctx, title);
        tile.setBackground(new RippleDrawable(ColorStateList.valueOf(0x66E53935),
                rounded(0xFF2A1212, 16 * d, 0xFF7A1C1C, d), null));
        tile.setOnClickListener(x -> {
            dismissAccountChooser();
            original.performClick();
            // if the tap did not leave this screen, never leave it blank
            root.postDelayed(() -> root.setVisibility(View.VISIBLE), 800);
        });
        return tile;
    }

    private static TextView label(Context ctx, String text) {
        TextView t = new TextView(ctx);
        t.setText(text);
        t.setTextColor(Color.WHITE);
        t.setTextSize(15);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private static LinearLayout.LayoutParams cell(float d) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Math.round(62 * d), 1f);
        int m = Math.round(5 * d);
        lp.setMargins(m, m, m, m);
        return lp;
    }

    private static GradientDrawable rounded(int color, float radius, int stroke, float density) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radius);
        if(stroke != 0) g.setStroke(Math.round(density), stroke);
        return g;
    }

    private void dismissAccountChooser() {
        try { if(mAccountChooser != null) mAccountChooser.dismiss(); } catch (Exception ignored) {}
        mAccountChooser = null;
    }

    /** Replaces the old blue block buttons with rounded black-and-red ones. */
    private static void styleButtons(View view) {
        if(view instanceof MineButton) {
            TextView button = (TextView) view;
            float density = view.getResources().getDisplayMetrics().density;
            GradientDrawable shape = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                    new int[]{0xFF141010, 0xFF3A0B0B});
            shape.setCornerRadius(18 * density);
            shape.setStroke(Math.round(1.5f * density), 0xFFE53935);
            button.setBackgroundTintList(null);
            button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x66E53935), shape, null));
            button.setTextColor(Color.WHITE);
            button.setAllCaps(false);
            try {
                button.setTypeface(ResourcesCompat.getFont(view.getContext(), R.font.rubik));
            } catch (Exception ignored) {}
            String label = button.getText().toString().toLowerCase(Locale.ROOT);
            if(label.contains("microsoft")) button.setText("حساب مايكروسوفت");
            else if(label.contains("ely.by")) button.setText("حساب Ely.by");
            else if(label.contains("local account")) button.setText("حساب محلي (بدون إنترنت)");
        } else if(view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for(int i = 0; i < group.getChildCount(); i++) styleButtons(group.getChildAt(i));
        }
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
