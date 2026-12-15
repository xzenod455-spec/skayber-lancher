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

    private static final int KIND_MODS = 0, KIND_PACKS = 1, KIND_WORLDS = 2, KIND_SHADERS = 3;
    private static final String[] SUBDIR = {"mods", "resourcepacks", "saves", "shaderpacks"};
    private static final String[] KIND_TITLE = {"المودات", "الريسورس باكات", "العوالم", "الشادر"};
    private static final String[] LOADERS = {"fabric", "forge", "neoforge", "quilt"};
    private static final String[] LOADER_NAMES = {"Fabric", "Forge", "NeoForge", "Quilt"};

    private static class Item {
        String id = "", title = "", author = "", desc = "", web = "", icon = "";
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
    private Runnable refreshInstalled;
    private final ExecutorService imgIo = Executors.newFixedThreadPool(3);
    private int loaderIdx = 0;
    private boolean useCf = false;
    private volatile int missedDeps = 0;
    private static final int[] CF_CLASS = {6, 12, 17, 6552}; // mods, resource packs, worlds, shaders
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
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(dp(92), ViewGroup.LayoutParams.MATCH_PARENT);
        rlp.leftMargin = dp(8);
        rail.setBackground(shape(CARD, 18, 0x22FFFFFF));
        root.addView(rail, rlp);

        addRailItem(rail, R.drawable.skayber_ic_back, "رجوع", -1);
        addRailItem(rail, R.drawable.skayber_ic_grid, "نظرة عامة", 0);
        addRailItem(rail, R.drawable.skayber_ic_box, "المودات", 1);
        addRailItem(rail, R.drawable.skayber_ic_layers, "ريسورس باك", 2);
        addRailItem(rail, R.drawable.skayber_ic_globe, "العوالم", 3);
        addRailItem(rail, R.drawable.skayber_ic_bolt, "الشادر", 4);

        selectTab(0);
        return root;
    }

    @Override
    public void onDestroyView() {
        if (io != null) io.shutdownNow();
        imgIo.shutdownNow();
        ui.removeCallbacksAndMessages(null);
        railItems.clear();
        super.onDestroyView();
    }

    private void addRailItem(LinearLayout rail, int icon, String label, final int index) {
        LinearLayout it = new LinearLayout(ctx);
        it.setOrientation(LinearLayout.VERTICAL);
        it.setGravity(Gravity.CENTER);
        it.setPadding(dp(2), 0, dp(2), 0);
        ImageView iv = new ImageView(ctx);
        iv.setImageResource(icon);
        it.addView(iv, new LinearLayout.LayoutParams(dp(20), dp(20)));
        TextView tv = text(label, 10f, SUB, false);
        tv.setIncludeFontPadding(false);
        tv.setGravity(Gravity.CENTER);
        tv.setMaxLines(1);
        it.addView(tv);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        lp.bottomMargin = dp(2);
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
        searchBox = null; versionBox = null; loaderBtn = null; statusView = null; listBox = null; refreshInstalled = null;
        loading = false;
        if (gameDir == null) {
            TextView t = text("اختر إصداراً أولاً من الشاشة الرئيسية.", 15, TXT, true);
            t.setGravity(Gravity.CENTER);
            content.addView(t, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            return;
        }
        if (index == 0) buildOverview(); else buildInstalled(index - 1);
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
        quick.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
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
                0, dp(42), 1f);
        lp.setMarginEnd(dp(8));
        b.setPadding(dp(4), 0, dp(4), 0);
        b.setMaxLines(1);
        b.setTextSize(12);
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
        content.removeAllViews();
        refreshInstalled = null;
        LinearLayout page = new LinearLayout(ctx);
        page.setOrientation(LinearLayout.HORIZONTAL);

        // filter column
        LinearLayout side = new LinearLayout(ctx);
        side.setOrientation(LinearLayout.VERTICAL);
        TextView back = button("المثبّتة", false);
        back.setOnClickListener(v -> { loading = false; buildInstalled(kind); });
        addSide(side, back);
        searchBox = field("اسم البحث", "");
        searchBox.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        searchBox.setOnEditorActionListener((v, actionId, ev) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) { doSearch(kind, false); return true; }
            return false;
        });
        addSide(side, searchBox);
        versionBox = field("إصدار اللعبة", prefs.getString(key("ver"), ""));
        addSide(side, versionBox);
        TextView go = button("بحث", true);
        go.setOnClickListener(v -> doSearch(kind, false));
        addSide(side, go);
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
            addSide(side, loaderBtn);
        }
        if (kind != KIND_WORLDS) {
            useCf = prefs.getBoolean("use_cf", false);
            final TextView src = button((useCf ? "CurseForge" : "Modrinth") + " ▾", false);
            src.setOnClickListener(v -> {
                if (loading) return;
                useCf = !useCf;
                prefs.edit().putBoolean("use_cf", useCf).apply();
                src.setText((useCf ? "CurseForge" : "Modrinth") + " ▾");
                listBox.removeAllViews();
                doSearch(kind, false);
            });
            addSide(side, src);
        }
        TextView keyBtn = button("مفتاح CF", false);
        keyBtn.setOnClickListener(v -> askCfKey(null));
        addSide(side, keyBtn);
        ScrollView sideScroll = new ScrollView(ctx);
        sideScroll.addView(side);
        page.addView(sideScroll, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.3f));

        // results column
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(text("تنزيل - " + KIND_TITLE[kind], 15, TXT, true));
        statusView = text("", 12, SUB, false);
        col.addView(statusView);
        ScrollView sv = new ScrollView(ctx);
        listBox = new LinearLayout(ctx);
        listBox.setOrientation(LinearLayout.VERTICAL);
        sv.addView(listBox);
        col.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.7f);
        clp.setMarginStart(dp(8));
        page.addView(col, clp);

        content.addView(page, new FrameLayout.LayoutParams(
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
        final LinearLayout target = listBox;
        setStatus("جاري البحث...");
        io.execute(() -> {
            try {
                final List<Item> items = cf ? cfSearch(kind, q, ver, loader, off) : mrSearch(kind, q, ver, loader, off);
                runUi(() -> {
                    if (target != listBox) return;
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
                    if (target != listBox) return;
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
        String meta = (item.cf ? "CurseForge  •  " : "Modrinth  •  ") + (item.author.isEmpty() ? "" : item.author + "  •  ") + formatCount(item.downloads) + " تنزيل";
        info.addView(text(meta, 11, RED, false));
        TextView d = text(item.desc, 11.5f, SUB, false);
        d.setMaxLines(2);
        info.addView(d);
        ImageView pic = new ImageView(ctx);
        pic.setImageResource(R.drawable.skayber_ic_box);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(dp(44), dp(44));
        plp.setMarginEnd(dp(10));
        row.addView(pic, plp);
        loadIcon(pic, item.icon);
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
                .append(kind == KIND_MODS ? "mod" : kind == KIND_SHADERS ? "shader" : "resourcepack").append("\"]");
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
            it.icon = h.optString("icon_url");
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
            JSONObject logo = m.optJSONObject("logo");
            if (logo != null) it.icon = logo.optString("thumbnailUrl");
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
        if (tab < 1 || tab > 4 || gameDir == null) return;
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
                if (refreshInstalled != null) refreshInstalled.run();
                setStatus(res);
                toast(res);
            });
        });
    }

    // ------------------------------------------------------------------ installed list

    private EditText field(String hint, String value) {
        EditText e = new EditText(ctx);
        e.setHint(hint);
        e.setText(value);
        e.setHintTextColor(SUB);
        e.setTextColor(TXT);
        e.setTextSize(13);
        e.setSingleLine(true);
        e.setPadding(dp(14), dp(8), dp(14), dp(8));
        e.setBackground(shape(CARD, 14, 0x66E53935));
        return e;
    }

    private void addSide(LinearLayout side, View v) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(6);
        side.addView(v, lp);
    }

    private void addTool(LinearLayout bar, String label, View.OnClickListener l) {
        TextView b = button(label, false);
        b.setPadding(dp(10), dp(7), dp(10), dp(7));
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(dp(6));
        bar.addView(b, lp);
    }

    private void buildInstalled(final int kind) {
        content.removeAllViews();
        searchBox = null; versionBox = null; loaderBtn = null;
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(text(KIND_TITLE[kind] + " - " + instanceName, 15, TXT, true));

        LinearLayout bar = new LinearLayout(ctx);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(8), dp(6), dp(8), dp(6));
        bar.setBackground(shape(CARD, 18, 0x66E53935));
        addTool(bar, "↻", v -> { if (refreshInstalled != null) refreshInstalled.run(); });
        addTool(bar, "⬇ تنزيل", v -> buildBrowse(kind));
        addTool(bar, "+ استيراد", v -> importLauncher.launch(new String[]{"*/*"}));
        if (kind == KIND_MODS) addTool(bar, "⚡ أداء", v -> installPerformanceMods());
        final EditText filter = field("بحث", "");
        bar.addView(filter, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        col.addView(bar);

        statusView = text("", 12, SUB, false);
        col.addView(statusView);
        ScrollView sv = new ScrollView(ctx);
        final LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        sv.addView(list);
        col.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        listBox = list;

        refreshInstalled = () -> {
            list.removeAllViews();
            String q = filter.getText().toString().trim().toLowerCase(Locale.ROOT);
            File[] files = new File(gameDir, SUBDIR[kind]).listFiles();
            if (files != null) {
                Arrays.sort(files);
                for (File f : files) {
                    String n = f.getName().toLowerCase(Locale.ROOT);
                    if (kind == KIND_MODS && !n.endsWith(".jar") && !n.endsWith(".jar.disabled")) continue;
                    if ((kind == KIND_PACKS || kind == KIND_SHADERS) && !f.isDirectory() && !n.endsWith(".zip")) continue;
                    if (n.contains(q)) list.addView(fileRow(kind, f));
                }
            }
            setStatus(list.getChildCount() == 0 ? "ما في شي هنا. اضغط تنزيل أو استيراد." : "");
        };
        filter.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a, int b, int d) { }
            @Override public void onTextChanged(CharSequence c, int a, int b, int d) { }
            @Override public void afterTextChanged(android.text.Editable e) {
                if (refreshInstalled != null) refreshInstalled.run();
            }
        });
        content.addView(col, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        refreshInstalled.run();
    }

    private View fileRow(final int kind, final File f) {
        LinearLayout row = card();
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        final boolean off = f.getName().endsWith(".disabled");
        LinearLayout info = new LinearLayout(ctx);
        info.setOrientation(LinearLayout.VERTICAL);
        info.addView(text(f.getName().replace(".disabled", ""), 13.5f, off ? SUB : TXT, true));
        if (f.isFile()) info.addView(text(formatCount(f.length()) + "B", 11, RED, false));
        row.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (kind == KIND_MODS) {
            android.widget.CheckBox box = new android.widget.CheckBox(ctx);
            box.setButtonTintList(ColorStateList.valueOf(RED));
            box.setChecked(!off);
            box.setOnClickListener(v -> {
                String path = f.getPath();
                File to = new File(off ? path.substring(0, path.length() - ".disabled".length()) : path + ".disabled");
                if (to.exists() || !f.renameTo(to)) toast("تعذر تغيير حالة المود");
                if (refreshInstalled != null) refreshInstalled.run();
            });
            row.addView(box);
        }
        TextView del = button("حذف", false);
        del.setOnClickListener(v -> new AlertDialog.Builder(ctx, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setMessage("حذف " + f.getName() + " ؟")
                .setPositiveButton("حذف", (d, w) -> {
                    deleteTree(f);
                    if (refreshInstalled != null) refreshInstalled.run();
                })
                .setNegativeButton("إلغاء", null)
                .show());
        row.addView(del);
        return row;
    }

    /** One tap: downloads the lightweight performance mods that fit the chosen version and loader. */
    private void installPerformanceMods() {
        if (busy) { toast("انتظر لين يخلص التنزيل الحالي"); return; }
        final String ver = prefs.getString(key("ver"), "").trim();
        final String loader = prefs.getString(key("loader"), "fabric");
        if (ver.isEmpty()) {
            toast("اضغط تنزيل، اكتب الإصدار مثل 1.20.1، وابحث مرة وحدة. بعدها جرّب هذا الزر.");
            return;
        }
        final String[] slugs;
        if (loader.equals("fabric") || loader.equals("quilt")) {
            slugs = new String[]{"sodium", "lithium", "ferritecore", "modernfix", "immediatelyfast"};
        } else if (loader.equals("neoforge") || loader.equals("forge")) {
            slugs = new String[]{"embeddium", "ferritecore", "modernfix"};
        } else {
            toast("هذا اللودر ما بيه مودات أداء جاهزة. غيّره إلى Fabric أو Forge.");
            return;
        }
        busy = true;
        missedDeps = 0;
        setStatus("جاري تنزيل مودات الأداء...");
        io.execute(() -> {
            File dir = new File(gameDir, SUBDIR[KIND_MODS]);
            dir.mkdirs();
            int ok = 0;
            StringBuilder names = new StringBuilder();
            Set<String> seen = new HashSet<>();
            for (String slug : slugs) {
                try {
                    Item it = new Item();
                    it.id = slug;
                    it.title = slug;
                    mrInstall(it, dir, KIND_MODS, ver, loader, 0, seen);
                    ok++;
                    names.append(slug).append(" ");
                } catch (Exception ignored) {
                    // not every mod exists for every version; skip it
                }
            }
            final int total = ok;
            final String list = names.toString().trim();
            runUi(() -> {
                busy = false;
                if (refreshInstalled != null) refreshInstalled.run();
                setStatus(total == 0 ? "ما لقيت مودات أداء تناسب " + ver + " و" + loader
                        : "تم تنزيل " + total + ": " + list);
                toast(total == 0 ? "ما لقيت شي مناسب" : "تم تنزيل " + total + " مودات أداء");
            });
        });
    }

    private void loadIcon(final ImageView target, final String url) {
        if (url.isEmpty() || url.equals("null")) return;
        imgIo.execute(() -> {
            try (InputStream in = open(url, null).getInputStream()) {
                final android.graphics.Bitmap bm = android.graphics.BitmapFactory.decodeStream(in);
                if (bm == null) return;
                final android.graphics.Bitmap small = android.graphics.Bitmap.createScaledBitmap(bm, 128, 128, true);
                ui.post(() -> target.setImageBitmap(small));
            } catch (Throwable ignored) {
                // the placeholder stays
            }
        });
    }

    // ------------------------------------------------------------------ network

    private HttpURLConnection open(String url, String apiKey) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setRequestProperty("User-Agent", "SkayberLauncher/1.0 (skayber Launcher)");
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
        if (!prefs.getString(key("ver"), "").isEmpty()) return; // the user already chose
        try {
            StringBuilder all = new StringBuilder();
            List<Field> fields = new ArrayList<>();
            for (Class<?> c = inst.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                fields.addAll(Arrays.asList(c.getDeclaredFields()));
            }
            for (Field f : fields) {
                if (f.getType() != String.class || java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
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
            if (loader != null && !prefs.contains(key("loader"))) ed.putString(key("loader"), loader);
            ed.apply();
        } catch (Throwable ignored) {
            // detection is best-effort only
        }
    }
}
