package git.artdeell.mojo.fragments;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import git.artdeell.mojo.Tools;
import git.artdeell.mojo.R;
import git.artdeell.mojo.instances.Instance;
import git.artdeell.mojo.instances.Instances;

/**
 * Skayber version manager: overview + mods / resource packs / worlds,
 * with direct download (Modrinth, CurseForge) and import from files.
 */
public class VersionManagerFragment extends Fragment {
    public static final String TAG = "VersionManagerFragment";

    private static final int RED = 0xFFE53935;
    private static final int TXT = 0xFFFFFFFF;
    private static final int SUB = 0xFFB5B5B5;
    private static final int CARD = 0xB3101010;

    private static final int KIND_MODS = 0, KIND_PACKS = 1, KIND_WORLDS = 2;
    private static final String[] SUBDIR = {"mods", "resourcepacks", "saves"};
    private static final String[] KIND_TITLE = {"المودات", "الريسورس باكات", "العوالم"};
    private static final String[] LOADERS = {"fabric", "forge", "neoforge", "quilt"};
    private static final String[] LOADER_NAMES = {"Fabric", "Forge", "NeoForge", "Quilt"};

    private static class Item {
        String id = "", title = "", author = "", desc = "", web = "";
        long downloads;
        boolean cf; // true: CurseForge, false: Modrinth
    }

    private Context ctx;
    private File gameDir;
    private String instanceName = "";
    private SharedPreferences prefs;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private ExecutorService io;

    private FrameLayout content;
    private final List<LinearLayout> railItems = new ArrayList<>();
    private int tab = -1;

    private EditText searchBox, versionBox;
    private TextView loaderBtn, statusView;
    private LinearLayout listBox;
    private int loaderIdx = 0;
    private boolean useCf = false;
    private volatile int missedDeps = 0;
    private static final int[] CF_CLASS = {6, 12, 17};   // mods, resource packs, worlds
    private static final int[] CF_LOADER = {4, 1, 6, 5}; // same order as LOADERS
    private int offset = 0;
    private boolean loading = false, busy = false;

    private final ActivityResultLauncher<String[]> importLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenMultipleDocuments(), uris -> {
                if (uris != null && !uris.isEmpty()) importUris(uris);
            });

    // ------------------------------------------------------------------ UI helpers

    private int dp(float v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }

    private GradientDrawable shape(int color, float radiusDp, int strokeColor) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        if (strokeColor != 0) g.setStroke(dp(1), strokeColor);
        return g;
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(ctx);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(t.getTypeface(), Typeface.BOLD);
        return t;
    }

    private TextView button(String label, boolean filled) {
        TextView b = text(label, 13, TXT, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(16), dp(9), dp(16), dp(9));
        GradientDrawable base = filled ? shape(RED, 20, 0) : shape(0x22FFFFFF, 20, 0x55FFFFFF);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x44FFFFFF), base, null));
        b.setClickable(true);
        return b;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(ctx);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(14), dp(12), dp(14), dp(12));
        c.setBackground(shape(CARD, 16, 0x22FFFFFF));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(10);
        c.setLayoutParams(lp);
        return c;
    }

    private void toast(String s) {
        Toast.makeText(ctx, s, Toast.LENGTH_SHORT).show();
    }

    private void setStatus(String s) {
        if (statusView != null) statusView.setText(s);
    }

    private void runUi(Runnable r) {
        ui.post(() -> {
            if (isAdded() && getView() != null) r.run();
        });
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");
        } catch (Exception e) {
            return s;
        }
    }

    private static String msg(Throwable e) {
        String m = e.getMessage();
        return (m == null || m.isEmpty()) ? e.getClass().getSimpleName() : m;
    }

    // ------------------------------------------------------------------ lifecycle

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        ctx = requireContext();
        prefs = ctx.getSharedPreferences("skayber_vm", Context.MODE_PRIVATE);
        io = Executors.newSingleThreadExecutor();

        Instance inst = Instances.loadSelectedInstance();
        if (inst != null) {
            gameDir = inst.getGameDirectory();
            if (gameDir != null) instanceName = gameDir.getName();
            detectFromInstance(inst);
        }

        // root is LTR so the rail always sits on the right; content follows the app language
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        root.setPadding(dp(10), dp(6), dp(6), dp(6));

        content = new FrameLayout(ctx);
        content.setLayoutDirection(View.LAYOUT_DIRECTION_LOCALE);
        root.addView(content, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        LinearLayout rail = new LinearLayout(ctx);
        rail.setOrientation(LinearLayout.VERTICAL);
        rail.setGravity(Gravity.CENTER_HORIZONTAL);
        rail.setPadding(dp(6), dp(8), dp(6), dp(8));
        rail.setBackground(shape(CARD, 18, 0x22FFFFFF));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(dp(92), ViewGroup.LayoutParams.MATCH_PARENT);
        rlp.leftMargin = dp(8);
        root.addView(rail, rlp);

        addRailItem(rail, R.drawable.skayber_ic_back, "رجوع", -1);
        addRailItem(rail, R.drawable.skayber_ic_grid, "نظرة عامة", 0);
        addRailItem(rail, R.drawable.skayber_ic_box, "المودات", 1);
        addRailItem(rail, R.drawable.skayber_ic_layers, "ريسورس باك", 2);
        addRailItem(rail, R.drawable.skayber_ic_globe, "العوالم", 3);

        selectTab(0);
        return root;
    }

    @Override
    public void onDestroyView() {
        if (io != null) io.shutdownNow();
        ui.removeCallbacksAndMessages(null);
        railItems.clear();
        super.onDestroyView();
    }

    private void addRailItem(LinearLayout rail, int icon, String label, final int index) {
        LinearLayout it = new LinearLayout(ctx);
        it.setOrientation(LinearLayout.VERTICAL);
        it.setGravity(Gravity.CENTER);
        it.setPadding(dp(4), dp(8), dp(4), dp(8));
        ImageView iv = new ImageView(ctx);
        iv.setImageResource(icon);
        it.addView(iv, new LinearLayout.LayoutParams(dp(26), dp(26)));
        TextView tv = text(label, 10.5f, SUB, false);
        tv.setGravity(Gravity.CENTER);
        tv.setMaxLines(1);
        it.addView(tv);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(4);
        rail.addView(it, lp);
        if (index >= 0) railItems.add(it); else railItems.add(null);
        it.setOnClickListener(v -> {
            if (index < 0) requireActivity().onBackPressed();
            else selectTab(index);
        });
    }

    private void selectTab(int index) {
        tab = index;
        for (int i = 0; i < railItems.size(); i++) {
            LinearLayout it = railItems.get(i);
            if (it == null) continue;
            // railItems positions: 0=back(null) then tabs 0..3 stored at i = tab + 1
            boolean sel = (i - 1) == index;
            it.setBackground(sel ? shape(0x55E53935, 14, RED) : null);
            ((TextView) it.getChildAt(1)).setTextColor(sel ? TXT : SUB);
        }
        content.removeAllViews();
        searchBox = null; versionBox = null; loaderBtn = null; statusView = null; listBox = null;
        loading = false;
        if (gameDir == null) {
            TextView t = text("اختر إصداراً أولاً من الشاشة الرئيسية.", 15, TXT, true);
            t.setGravity(Gravity.CENTER);
            content.addView(t, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            return;
        }
        if (index == 0) buildOverview(); else buildBrowse(index - 1);
    }

    // ------------------------------------------------------------------ overview

    private int countIn(int kind) {
        File[] f = new File(gameDir, SUBDIR[kind]).listFiles();
        if (f == null) return 0;
        int n = 0;
        for (File x : f) {
            if (kind == KIND_MODS && !x.getName().toLowerCase(Locale.ROOT).endsWith(".jar")) continue;
            n++;
        }
        return n;
    }

    private void buildOverview() {
        ScrollView sv = new ScrollView(ctx);
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        sv.addView(col);

        LinearLayout head = card();
        head.addView(text("إدارة الإصدارات", 12, SUB, false));
        head.addView(text(instanceName, 20, TXT, true));
        head.addView(text(gameDir.getAbsolutePath(), 10.5f, SUB, false));
        col.addView(head);

        LinearLayout stats = card();
        stats.addView(text("المحتوى المثبّت", 14, TXT, true));
        stats.addView(text("المودات: " + countIn(KIND_MODS) + "   •   الريسورس باكات: "
                + countIn(KIND_PACKS) + "   •   العوالم: " + countIn(KIND_WORLDS), 13, SUB, false));
        col.addView(stats);

        LinearLayout quick = card();
        quick.addView(text("إجراءات سريعة", 14, TXT, true));
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(8), 0, 0);
        row.addView(openBtn("مجلد الإصدار", null));
        row.addView(openBtn("مجلد المودات", SUBDIR[0]));
        row.addView(openBtn("مجلد الريسورس", SUBDIR[1]));
        row.addView(openBtn("مجلد العوالم", SUBDIR[2]));
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(ctx);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(row);
        quick.addView(hs);
        col.addView(quick);

        LinearLayout tip = card();
        tip.addView(text("للإعدادات القديمة للإصدار (الاسم، جافا، المتغيرات): اضغط مطولاً على زر القلم بالشاشة الرئيسية.", 12, SUB, false));
        col.addView(tip);

        content.addView(sv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private TextView openBtn(String label, final String sub) {
        TextView b = button(label, false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(dp(8));
        b.setLayoutParams(lp);
        b.setOnClickListener(v -> {
            File d = sub == null ? gameDir : new File(gameDir, sub);
            d.mkdirs();
            try {
                Tools.openPath(ctx, d, false);
            } catch (Exception e) {
                toast("تعذر فتح المجلد");
            }
        });
        return b;
    }

    // ------------------------------------------------------------------ browse tabs

    private void buildBrowse(final int kind) {
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);

        // title + installed
        LinearLayout top = new LinearLayout(ctx);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text(KIND_TITLE[kind] + " - " + instanceName, 16, TXT, true);
        top.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView installed = button("المثبّتة", false);
        installed.setOnClickListener(v -> showInstalled(kind));
        top.addView(installed);
        col.addView(top);

        // search row
        LinearLayout sr = new LinearLayout(ctx);
        sr.setOrientation(LinearLayout.HORIZONTAL);
        sr.setGravity(Gravity.CENTER_VERTICAL);
        sr.setPadding(0, dp(8), 0, dp(4));
        searchBox = new EditText(ctx);
        searchBox.setHint("ابحث عن " + KIND_TITLE[kind]);
        searchBox.setHintTextColor(SUB);
        searchBox.setTextColor(TXT);
        searchBox.setTextSize(14);
        searchBox.setSingleLine(true);
        searchBox.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        searchBox.setPadding(dp(14), dp(8), dp(14), dp(8));
        searchBox.setBackground(shape(0x33FFFFFF, 20, 0x44FFFFFF));
        sr.addView(searchBox, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        searchBox.setOnEditorActionListener((v, actionId, ev) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) { doSearch(kind, false); return true; }
            return false;
        });
        TextView go = button("بحث", true);
        go.setOnClickListener(v -> doSearch(kind, false));
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        glp.setMarginStart(dp(8));
        sr.addView(go, glp);
        TextView imp = button("استيراد", false);
        imp.setOnClickListener(v -> importLauncher.launch(new String[]{"*/*"}));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ilp.setMarginStart(dp(8));
        sr.addView(imp, ilp);
        col.addView(sr);

        // filters row
        LinearLayout fr = new LinearLayout(ctx);
        fr.setOrientation(LinearLayout.HORIZONTAL);
        fr.setGravity(Gravity.CENTER_VERTICAL);
        fr.setPadding(0, 0, 0, dp(4));
        fr.addView(text("الإصدار:", 12, SUB, false));
        versionBox = new EditText(ctx);
        versionBox.setTextColor(TXT);
        versionBox.setTextSize(13);
        versionBox.setSingleLine(true);
        versionBox.setHint("1.21.11");
        versionBox.setHintTextColor(SUB);
        versionBox.setText(prefs.getString(key("ver"), ""));
        versionBox.setPadding(dp(12), dp(5), dp(12), dp(5));
        versionBox.setBackground(shape(0x33FFFFFF, 14, 0x44FFFFFF));
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(dp(110), ViewGroup.LayoutParams.WRAP_CONTENT);
        vlp.setMarginStart(dp(6));
        fr.addView(versionBox, vlp);
        if (kind == KIND_MODS) {
            loaderIdx = Math.max(0, Arrays.asList(LOADERS).indexOf(prefs.getString(key("loader"), "fabric")));
            loaderBtn = button(LOADER_NAMES[loaderIdx] + " ▾", false);
            loaderBtn.setOnClickListener(v -> {
                PopupMenu pm = new PopupMenu(ctx, v);
                for (int i = 0; i < LOADER_NAMES.length; i++) pm.getMenu().add(0, i, i, LOADER_NAMES[i]);
                pm.setOnMenuItemClickListener(mi -> {
                    loaderIdx = mi.getItemId();
                    loaderBtn.setText(LOADER_NAMES[loaderIdx] + " ▾");
                    return true;
                });
                pm.show();
            });
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            llp.setMarginStart(dp(8));
            fr.addView(loaderBtn, llp);
        }
        if (kind != KIND_WORLDS) {
            useCf = prefs.getBoolean("use_cf", false);
            final TextView src = button((useCf ? "CurseForge" : "Modrinth") + " ▾", true);
            src.setOnClickListener(v -> {
                if (loading) return;
                useCf = !useCf;
                prefs.edit().putBoolean("use_cf", useCf).apply();
                src.setText((useCf ? "CurseForge" : "Modrinth") + " ▾");
                listBox.removeAllViews();
                doSearch(kind, false);
            });
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.setMarginStart(dp(8));
            fr.addView(src, slp);
        }
        TextView key = button("مفتاح CF", false);
        key.setOnClickListener(v -> askCfKey(null));
        LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        klp.setMarginStart(dp(8));
        fr.addView(key, klp);
        col.addView(fr);

        statusView = text("", 12, SUB, false);
        col.addView(statusView);

        ScrollView sv = new ScrollView(ctx);
        listBox = new LinearLayout(ctx);
        listBox.setOrientation(LinearLayout.VERTICAL);
        sv.addView(listBox);
        col.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        content.addView(col, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        setStatus(kind == KIND_WORLDS
                ? "العوالم تنزل من CurseForge (تحتاج مفتاح مجاني مرة وحدة). أو استخدم زر استيراد."
                : "اكتب اسم وابحث، أو اضغط بحث لعرض الأكثر تنزيلاً.");
    }

    private String key(String k) {
        return k + ":" + (gameDir == null ? "" : gameDir.getAbsolutePath());
    }

    private String currentVersion() {
        return versionBox == null ? prefs.getString(key("ver"), "") : versionBox.getText().toString().trim();
    }

    private void doSearch(final int kind, final boolean append) {
        if (loading) return;
        final String q = searchBox.getText().toString().trim();
        final String ver = currentVersion();
        final String loader = LOADERS[loaderIdx];
        prefs.edit().putString(key("ver"), ver).putString(key("loader"), loader).apply();
        final boolean cf = kind == KIND_WORLDS || useCf;
        if (cf && prefs.getString("cf_key", "").isEmpty()) {
            askCfKey(() -> doSearch(kind, append));
            return;
        }
        final int off = append ? offset : 0;
        loading = true;
        setStatus("جاري البحث...");
        io.execute(() -> {
            try {
                final List<Item> items = cf ? cfSearch(kind, q, ver, loader, off) : mrSearch(kind, q, ver, loader, off);
                runUi(() -> {
                    loading = false;
                    if (!append) listBox.removeAllViews();
                    offset = off + items.size();
                    for (Item it : items) listBox.addView(itemRow(kind, it));
                    if (items.isEmpty() && !append) setStatus("ما لقيت نتائج. جرب تغيّر الإصدار أو الكلمة.");
                    else setStatus("");
                    if (items.size() >= 20) {
                        final TextView more = button("عرض المزيد", false);
                        more.setOnClickListener(v -> {
                            listBox.removeView(more);
                            doSearch(kind, true);
                        });
                        listBox.addView(more);
                    }
                });
            } catch (final Exception e) {
                runUi(() -> {
                    loading = false;
                    setStatus("فشل البحث: " + msg(e));
                });
            }
        });
    }

    private View itemRow(final int kind, final Item item) {
        LinearLayout row = card();
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout info = new LinearLayout(ctx);
        info.setOrientation(LinearLayout.VERTICAL);
        info.addView(text(item.title, 14.5f, TXT, true));
        String meta = (item.author.isEmpty() ? "" : item.author + "  •  ") + formatCount(item.downloads) + " تنزيل";
        info.addView(text(meta, 11, RED, false));
        TextView d = text(item.desc, 11.5f, SUB, false);
        d.setMaxLines(2);
        info.addView(d);
        row.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView btn = button("تنزيل", true);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.setMarginStart(dp(10));
        row.addView(btn, blp);
        btn.setOnClickListener(v -> install(kind, item, btn));
        return row;
    }

    private static String formatCount(long n) {
        if (n >= 1000000) return String.format(Locale.US, "%.1fM", n / 1000000.0);
        if (n >= 1000) return String.format(Locale.US, "%.1fK", n / 1000.0);
        return String.valueOf(n);
    }

    // ------------------------------------------------------------------ install

    private void install(final int kind, final Item item, final TextView btn) {
        if (busy) { toast("انتظر لين يخلص التنزيل الحالي"); return; }
        final String ver = currentVersion();
        final String loader = LOADERS[loaderIdx];
        busy = true;
        missedDeps = 0;
        btn.setText("...");
        setStatus("جاري التنزيل: " + item.title);
        io.execute(() -> {
            try {
                File dir = new File(gameDir, SUBDIR[kind]);
                dir.mkdirs();
                final String done;
                if (item.cf) done = cfInstall(item, dir, kind, ver, loader, 0, new HashSet<String>());
                else done = mrInstall(item, dir, kind, ver, loader, 0, new HashSet<String>());
                runUi(() -> {
                    busy = false;
                    btn.setText("تم ✓");
                    setStatus("تم تنزيل: " + done
                            + (missedDeps > 0 ? " (انتبه: " + missedDeps + " مكتبة مطلوبة ما نزلت)" : ""));
                    toast("تم تنزيل " + done);
                });
            } catch (final Exception e) {
                runUi(() -> {
                    busy = false;
                    btn.setText("تنزيل");
                    setStatus("فشل: " + msg(e));
                    if (e instanceof BlockedException && !item.web.isEmpty()) {
                        try {
                            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(item.web)));
                        } catch (Exception ignored) {
                            toast("تعذر فتح الرابط");
                        }
                    }
                });
            }
        });
    }

    // ------------------------------------------------------------------ Modrinth

    private List<Item> mrSearch(int kind, String q, String ver, String loader, int off) throws Exception {
        StringBuilder facets = new StringBuilder("[[\"project_type:")
                .append(kind == KIND_MODS ? "mod" : "resourcepack").append("\"]");
        if (!ver.isEmpty()) facets.append(",[\"versions:").append(ver).append("\"]");
        if (kind == KIND_MODS && !loader.isEmpty()) facets.append(",[\"categories:").append(loader).append("\"]");
        facets.append("]");
        String url = "https://api.modrinth.com/v2/search?query=" + enc(q) + "&limit=20&offset=" + off
                + "&index=" + (q.isEmpty() ? "downloads" : "relevance") + "&facets=" + enc(facets.toString());
        JSONArray hits = new JSONObject(httpGet(url, null)).getJSONArray("hits");
        List<Item> out = new ArrayList<>();
        for (int i = 0; i < hits.length(); i++) {
            JSONObject h = hits.getJSONObject(i);
            Item it = new Item();
            it.id = h.getString("project_id");
            it.title = h.optString("title");
            it.author = h.optString("author");
            it.desc = h.optString("description");
            it.downloads = h.optLong("downloads");
            out.add(it);
        }
        return out;
    }

    private String mrInstall(Item item, File dir, int kind, String ver, String loader,
                             int depth, Set<String> done) throws Exception {
        if (!done.add(item.id)) return item.title;
        StringBuilder u = new StringBuilder("https://api.modrinth.com/v2/project/" + item.id + "/version?");
        if (!ver.isEmpty()) u.append("game_versions=").append(enc("[\"" + ver + "\"]")).append("&");
        if (kind == KIND_MODS && !loader.isEmpty()) u.append("loaders=").append(enc("[\"" + loader + "\"]"));
        JSONArray versions = new JSONArray(httpGet(u.toString(), null));
        if (versions.length() == 0) {
            throw new IOException("ما لقيت نسخة من \"" + item.title + "\" تناسب الإصدار "
                    + (ver.isEmpty() ? "" : ver));
        }
        JSONObject v = versions.getJSONObject(0);
        JSONArray files = v.getJSONArray("files");
        JSONObject f = files.getJSONObject(0);
        for (int i = 0; i < files.length(); i++) {
            if (files.getJSONObject(i).optBoolean("primary")) { f = files.getJSONObject(i); break; }
        }
        final String label = item.title;
        download(f.getString("url"), new File(dir, new File(f.getString("filename")).getName()), label);

        if (kind == KIND_MODS && depth < 2) {
            JSONArray deps = v.optJSONArray("dependencies");
            if (deps != null) {
                for (int i = 0; i < deps.length(); i++) {
                    JSONObject d = deps.getJSONObject(i);
                    if (!"required".equals(d.optString("dependency_type")) || d.isNull("project_id")) continue;
                    Item di = new Item();
                    di.id = d.getString("project_id");
                    di.title = "مكتبة مطلوبة";
                    try {
                        mrInstall(di, dir, kind, ver, loader, depth + 1, done);
                    } catch (Exception ignored) {
                        // a missing dependency should not fail the main mod
                        missedDeps++;
                    }
                }
            }
        }
        return item.title;
    }

    // ------------------------------------------------------------------ CurseForge (worlds)

    private void askCfKey(@Nullable final Runnable then) {
        final EditText et = new EditText(ctx);
        et.setSingleLine(true);
        et.setInputType(InputType.TYPE_CLASS_TEXT);
        et.setText(prefs.getString("cf_key", ""));
        et.setHint("API key");
        new AlertDialog.Builder(ctx, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("مفتاح CurseForge")
                .setMessage("مجاني: console.curseforge.com ثم API Keys. تلصقه مرة وحدة.")
                .setView(et)
                .setPositiveButton("حفظ", (d, w) -> {
                    prefs.edit().putString("cf_key", et.getText().toString().trim()).apply();
                    if (then != null && !et.getText().toString().trim().isEmpty()) then.run();
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private static class BlockedException extends IOException {
        BlockedException() {
            super("صاحب الملف مانع التنزيل من التطبيقات الخارجية. نزّله من الموقع واضغط استيراد");
        }
    }

    private List<Item> cfSearch(int kind, String q, String ver, String loader, int off) throws Exception {
        String url = "https://api.curseforge.com/v1/mods/search?gameId=432&classId=" + CF_CLASS[kind]
                + "&pageSize=20&sortField=2&sortOrder=desc&index=" + off
                + (q.isEmpty() ? "" : "&searchFilter=" + enc(q))
                + (ver.isEmpty() ? "" : "&gameVersion=" + enc(ver))
                + (kind == KIND_MODS ? "&modLoaderType=" + CF_LOADER[Arrays.asList(LOADERS).indexOf(loader)] : "");
        JSONArray data = new JSONObject(httpGet(url, prefs.getString("cf_key", ""))).getJSONArray("data");
        List<Item> out = new ArrayList<>();
        for (int i = 0; i < data.length(); i++) {
            JSONObject m = data.getJSONObject(i);
            Item it = new Item();
            it.cf = true;
            it.id = String.valueOf(m.optLong("id"));
            it.title = m.optString("name");
            it.desc = m.optString("summary");
            it.downloads = m.optLong("downloadCount");
            JSONArray au = m.optJSONArray("authors");
            if (au != null && au.length() > 0) it.author = au.getJSONObject(0).optString("name");
            JSONObject links = m.optJSONObject("links");
            if (links != null) it.web = links.optString("websiteUrl");
            out.add(it);
        }
        return out;
    }

    private String cfInstall(Item item, File dir, int kind, String ver, String loader,
                             int depth, Set<String> done) throws Exception {
        if (!done.add(item.id)) return item.title;
        String url = "https://api.curseforge.com/v1/mods/" + item.id + "/files?pageSize=1"
                + (ver.isEmpty() ? "" : "&gameVersion=" + enc(ver))
                + (kind == KIND_MODS ? "&modLoaderType=" + CF_LOADER[Arrays.asList(LOADERS).indexOf(loader)] : "");
        JSONArray data = new JSONObject(httpGet(url, prefs.getString("cf_key", ""))).getJSONArray("data");
        if (data.length() == 0) {
            throw new IOException("ما لقيت نسخة من \"" + item.title + "\" تناسب الإصدار " + ver);
        }
        JSONObject f = data.getJSONObject(0);
        if (f.isNull("downloadUrl")) throw new BlockedException();
        String link = f.getString("downloadUrl").replace(" ", "%20");
        if (kind == KIND_WORLDS) {
            File zip = new File(ctx.getCacheDir(), "w_" + System.nanoTime() + ".zip");
            try {
                download(link, zip, item.title);
                installWorldZip(zip, dir, item.title);
            } finally {
                zip.delete();
            }
            return item.title;
        }
        download(link, new File(dir, new File(f.getString("fileName")).getName()), item.title);

        JSONArray deps = f.optJSONArray("dependencies");
        if (kind == KIND_MODS && depth < 2 && deps != null) {
            for (int i = 0; i < deps.length(); i++) {
                JSONObject d = deps.getJSONObject(i);
                if (d.optInt("relationType") != 3) continue; // 3 = required
                Item di = new Item();
                di.id = String.valueOf(d.optLong("modId"));
                di.title = "مكتبة مطلوبة";
                try {
                    cfInstall(di, dir, kind, ver, loader, depth + 1, done);
                } catch (Exception e) {
                    missedDeps++;
                }
            }
        }
        return item.title;
    }

    // ------------------------------------------------------------------ world zip handling

    private void installWorldZip(File zip, File saves, String fallbackName) throws IOException {
        File tmp = new File(ctx.getCacheDir(), "wtmp_" + System.nanoTime());
        tmp.mkdirs();
        try {
            unzip(zip, tmp);
            List<File> worlds = new ArrayList<>();
            findWorlds(tmp, worlds, 0);
            if (worlds.isEmpty()) throw new IOException("ما لقيت عالم (level.dat) داخل الملف");
            for (File w : worlds) {
                String name = w.equals(tmp) ? fallbackName.replaceAll("[\\\\/:*?\"<>|]", "_") : w.getName();
                File dest = new File(saves, name);
                int n = 2;
                while (dest.exists()) dest = new File(saves, name + " (" + (n++) + ")");
                copyTree(w, dest);
            }
        } finally {
            deleteTree(tmp);
        }
    }

    private static void findWorlds(File dir, List<File> out, int depth) {
        if (new File(dir, "level.dat").isFile()) { out.add(dir); return; }
        if (depth > 4) return;
        File[] kids = dir.listFiles();
        if (kids == null) return;
        for (File k : kids) if (k.isDirectory()) findWorlds(k, out, depth + 1);
    }

    private static void unzip(File zip, File dest) throws IOException {
        String base = dest.getCanonicalPath() + File.separator;
        try (ZipInputStream zin = new ZipInputStream(new FileInputStream(zip))) {
            ZipEntry e;
            byte[] buf = new byte[16384];
            while ((e = zin.getNextEntry()) != null) {
                File out = new File(dest, e.getName());
                if (!out.getCanonicalPath().startsWith(base)) continue; // zip-slip guard
                if (e.isDirectory()) { out.mkdirs(); continue; }
                File parent = out.getParentFile();
                if (parent != null) parent.mkdirs();
                try (OutputStream os = new FileOutputStream(out)) {
                    int r;
                    while ((r = zin.read(buf)) > 0) os.write(buf, 0, r);
                }
            }
        }
    }

    private static void copyTree(File src, File dst) throws IOException {
        if (src.isDirectory()) {
            dst.mkdirs();
            File[] kids = src.listFiles();
            if (kids != null) for (File k : kids) copyTree(k, new File(dst, k.getName()));
        } else {
            try (InputStream in = new FileInputStream(src); OutputStream out = new FileOutputStream(dst)) {
                byte[] buf = new byte[16384];
                int r;
                while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
            }
        }
    }

    private static void deleteTree(File f) {
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteTree(k);
        f.delete();
    }

    // ------------------------------------------------------------------ import from files

    private String displayName(Uri uri) {
        String name = null;
        try (Cursor c = ctx.getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (i >= 0) name = c.getString(i);
            }
        } catch (Exception ignored) { }
        if (name == null) name = uri.getLastPathSegment();
        if (name == null) name = "file_" + System.nanoTime();
        return new File(name).getName();
    }

    private void importUris(final List<Uri> uris) {
        if (tab < 1 || gameDir == null) return;
        final int kind = tab - 1;
        setStatus("جاري الاستيراد...");
        io.execute(() -> {
            int ok = 0, skipped = 0;
            String err = null;
            File dir = new File(gameDir, SUBDIR[kind]);
            dir.mkdirs();
            for (Uri u : uris) {
                String name = displayName(u);
                String low = name.toLowerCase(Locale.ROOT);
                boolean fits = kind == KIND_MODS ? low.endsWith(".jar") : low.endsWith(".zip");
                if (!fits) { skipped++; continue; }
                try {
                    File target = kind == KIND_WORLDS
                            ? new File(ctx.getCacheDir(), "imp_" + System.nanoTime() + ".zip")
                            : new File(dir, name);
                    try (InputStream in = ctx.getContentResolver().openInputStream(u);
                         OutputStream out = new FileOutputStream(target)) {
                        if (in == null) throw new IOException("تعذر قراءة الملف");
                        byte[] buf = new byte[16384];
                        int r;
                        while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
                    }
                    if (kind == KIND_WORLDS) {
                        try {
                            installWorldZip(target, dir, name.substring(0, name.length() - 4));
                        } finally {
                            target.delete();
                        }
                    }
                    ok++;
                } catch (Exception e) {
                    err = msg(e);
                }
            }
            final String res = "تم استيراد " + ok + " ملف"
                    + (skipped > 0 ? " (تجاهلت " + skipped + " بصيغة غير مناسبة)" : "")
                    + (err != null ? " - خطأ: " + err : "");
            runUi(() -> {
                setStatus(res);
                toast(res);
            });
        });
    }

    // ------------------------------------------------------------------ installed list

    private void showInstalled(final int kind) {
        final File dir = new File(gameDir, SUBDIR[kind]);
        File[] files = dir.listFiles();
        final List<File> list = new ArrayList<>();
        if (files != null) {
            for (File f : files) {
                if (kind == KIND_MODS && !f.getName().toLowerCase(Locale.ROOT).endsWith(".jar")) continue;
                list.add(f);
            }
        }
        if (list.isEmpty()) { toast("ما في شي مثبّت"); return; }
        List<String> names = new ArrayList<>();
        for (File f : list) names.add(f.getName());
        new AlertDialog.Builder(ctx, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(KIND_TITLE[kind] + " المثبّتة - اضغط للحذف")
                .setAdapter(new ArrayAdapter<>(ctx, android.R.layout.simple_list_item_1, names), (d, which) -> {
                    final File f = list.get(which);
                    new AlertDialog.Builder(ctx, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                            .setMessage("حذف " + f.getName() + " ؟")
                            .setPositiveButton("حذف", (d2, w2) -> {
                                deleteTree(f);
                                toast("انحذف");
                            })
                            .setNegativeButton("إلغاء", null)
                            .show();
                })
                .setNegativeButton("إغلاق", null)
                .show();
    }

    // ------------------------------------------------------------------ network

    private HttpURLConnection open(String url, String apiKey) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setRequestProperty("User-Agent", "SkayberLauncher/1.0 (skayber lancher)");
        if (apiKey != null) c.setRequestProperty("x-api-key", apiKey);
        return c;
    }

    private String httpGet(String url, String apiKey) throws IOException {
        HttpURLConnection c = open(url, apiKey);
        c.setRequestProperty("Accept", "application/json");
        int code = c.getResponseCode();
        if (code == 401 || code == 403) throw new IOException(apiKey != null ? "مفتاح CurseForge غير صالح" : "الوصول مرفوض (" + code + ")");
        if (code != 200) throw new IOException("خطأ من الخادم (" + code + ")");
        try (InputStream in = c.getInputStream()) {
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int r;
            while ((r = in.read(buf)) > 0) bos.write(buf, 0, r);
            return bos.toString("UTF-8");
        } finally {
            c.disconnect();
        }
    }

    private void download(String url, File target, final String label) throws IOException {
        HttpURLConnection c = open(url, null);
        int code = c.getResponseCode();
        if (code != 200) throw new IOException("فشل التنزيل (" + code + ")");
        long total = c.getContentLength();
        File part = new File(target.getPath() + ".part");
        long last = 0;
        try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(part)) {
            byte[] buf = new byte[16384];
            long got = 0;
            int r;
            while ((r = in.read(buf)) > 0) {
                out.write(buf, 0, r);
                got += r;
                long now = System.currentTimeMillis();
                if (now - last > 400) {
                    last = now;
                    final String s = total > 0 ? "تنزيل " + label + ": " + (got * 100 / total) + "%" : "تنزيل " + label + "...";
                    runUi(() -> setStatus(s));
                }
            }
        } finally {
            c.disconnect();
        }
        if (target.exists()) target.delete();
        if (!part.renameTo(target)) {
            copyTree(part, target);
            part.delete();
        }
    }

    // ------------------------------------------------------------------ auto-detect version / loader

    private void detectFromInstance(Object inst) {
        if (prefs.contains(key("ver"))) return; // the user already chose
        try {
            StringBuilder all = new StringBuilder();
            for (Field f : inst.getClass().getDeclaredFields()) {
                if (f.getType() != String.class) continue;
                if (f.getName().toLowerCase(Locale.ROOT).contains("icon")) continue;
                f.setAccessible(true);
                Object v = f.get(inst);
                if (v != null && v.toString().length() < 200) all.append(' ').append(v);
            }
            all.append(' ').append(instanceName);
            String s = all.toString().toLowerCase(Locale.ROOT);
            String loader = s.contains("neoforge") ? "neoforge" : s.contains("fabric") ? "fabric"
                    : s.contains("quilt") ? "quilt" : s.contains("forge") ? "forge" : null;
            Matcher m = Pattern.compile("(?<![\\d.])(1\\.\\d{1,2}(?:\\.\\d{1,2})?|2\\d\\.\\d{1,2}(?:\\.\\d{1,2})?)(?![\\d.])").matcher(s);
            String ver = null;
            while (m.find()) ver = m.group(1);
            SharedPreferences.Editor ed = prefs.edit();
            if (ver != null) ed.putString(key("ver"), ver);
            if (loader != null) ed.putString(key("loader"), loader);
            ed.apply();
        } catch (Throwable ignored) {
            // detection is best-effort only
        }
    }
}
