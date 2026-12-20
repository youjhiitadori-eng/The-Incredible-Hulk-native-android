package com.hulk.launcher;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.system.Os;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.function.IntConsumer;

public class MainActivity extends Activity {

    static {
        System.loadLibrary("launcher");
    }

    // ---- JNI (launcher.cpp) ----
    private native String nativeInfo();
    private native int chmodRecursive(String path);
    private native String[] buildEnv(String filesDir, String nativeDir);

    private static final String WHATSAPP = "https://wa.me/6282128556103";
    private static final String SAWERIA = "https://saweria.co/why01";
    private static final String GAME_EXE = "Hulk.exe";
    private static final int REQ_STORAGE = 7;

    private static final int[] RES = {360, 480, 540, 720, 900, 1080};
    private static final int[] FPS = {20, 24, 30, 60};
    private static final String[] ASPECT = {"16:9", "Stretch"};
    private static final int[] HZ = {0, 60, 90, 120}; // 0 = Auto

    private SharedPreferences prefs;
    private TextView txtStatus, txtLog;
    private Button btnStart;
    private View logOverlay;
    private GameControlsView controls;
    private TextView txtWine;
    private volatile boolean wineReady = false;
    private volatile boolean extracting = false;
    private static final String BUNDLE = "wine_bundle.tar.xz";
    private ScrollView scroll;
    private File filesDir;
    private volatile Process proc;
    private volatile boolean running = false;
    private boolean askedPermission = false;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_main);
        prefs = getSharedPreferences("launcher", MODE_PRIVATE);
        filesDir = getFilesDir();

        txtStatus = findViewById(R.id.txtStatus);
        txtLog = findViewById(R.id.txtLog);
        scroll = findViewById(R.id.scroll);
        logOverlay = findViewById(R.id.logOverlay);
        btnStart = findViewById(R.id.btnStart);
        controls = findViewById(R.id.controls);
        // teks status Wine dibuat lewat kode (tidak perlu ubah layout XML)
        txtWine = new TextView(this);
        txtWine.setTextSize(11);
        txtWine.setGravity(Gravity.CENTER);
        txtWine.setText("Wine: checking...");
        txtWine.setTextColor(Color.parseColor("#B8C2BA"));
        ViewGroup wineParent = (ViewGroup) txtStatus.getParent();
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        wlp.topMargin = dp(4);
        wineParent.addView(txtWine, wineParent.indexOfChild(txtStatus) + 1, wlp);
        controls.setSink(new GameControlsView.InputSink() {
            @Override public void onMove(float x, float y) { /* TODO: kirim ke X server (W/A/S/D) */ }
            @Override public void onLook(float dx, float dy) { /* TODO: mouse relatif */ }
            @Override public void onButton(int id, boolean down) {
                log("[input] " + GameControlsView.name(id) + (down ? " down" : " up"));
            }
        });

        // --- tombol kiri ---
        findViewById(R.id.btnSelect).setOnClickListener(v -> {
            if (!hasStoragePermission()) { promptPermission(); return; }
            File start = Environment.getExternalStorageDirectory();
            String saved = prefs.getString("game_path", null);
            if (saved != null && new File(saved).isDirectory()) start = new File(saved);
            showFolderPicker(start);
        });
        findViewById(R.id.btnTouch).setOnClickListener(v -> showTouchDialog());
        btnStart.setOnClickListener(v -> startGame());
        findViewById(R.id.btnCloseLog).setOnClickListener(v -> closeLog());
        findViewById(R.id.linkWa).setOnClickListener(v -> openUrl(WHATSAPP));
        findViewById(R.id.linkSaweria).setOnClickListener(v -> openUrl(SAWERIA));

        // --- opsi kanan ---
        buildChips(findViewById(R.id.rowRes), labels(RES, "p"),
                indexOf(RES, prefs.getInt("res", 480)), i -> prefs.edit().putInt("res", RES[i]).apply());
        buildChips(findViewById(R.id.rowFps), labels(FPS, ""),
                indexOf(FPS, prefs.getInt("fps", 30)), i -> prefs.edit().putInt("fps", FPS[i]).apply());
        buildChips(findViewById(R.id.rowAspect), ASPECT,
                prefs.getInt("aspect", 0), i -> prefs.edit().putInt("aspect", i).apply());
        String[] hzLabels = {"Auto", "60 Hz", "90 Hz", "120 Hz"};
        buildChips(findViewById(R.id.rowHz), hzLabels,
                indexOf(HZ, prefs.getInt("hz", 0)), i -> {
                    prefs.edit().putInt("hz", HZ[i]).apply();
                    applyRefreshRate();
                });
        Switch sw = findViewById(R.id.swFxaa);
        sw.setChecked(prefs.getBoolean("fxaa", false));
        sw.setOnCheckedChangeListener((c, on) -> prefs.edit().putBoolean("fxaa", on).apply());

        applyRefreshRate();
        log(nativeInfo());
        prepareWine(); // ekstrak Wine otomatis saat app pertama dibuka
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!hasStoragePermission() && !askedPermission) {
            askedPermission = true;
            promptPermission();
        }
        updateStatus();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
    }

    @Override
    public void onBackPressed() {
        if (logOverlay.getVisibility() == View.VISIBLE) closeLog();
        else super.onBackPressed();
    }

    // ============================================================ storage permission
    private boolean hasStoragePermission() {
        if (Build.VERSION.SDK_INT >= 30) return Environment.isExternalStorageManager();
        return checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
                && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    private void promptPermission() {
        new AlertDialog.Builder(this)
                .setTitle("Storage permission required")
                .setMessage("To find and run your game folder, this app needs access to all files. "
                        + "Please allow it on the next screen.")
                .setPositiveButton("Allow", (d, w) -> requestStoragePermission())
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void requestStoragePermission() {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception e) {
                startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
            }
        } else {
            requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_STORAGE);
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        super.onRequestPermissionsResult(code, p, r);
        updateStatus();
    }

    // ============================================================ folder picker
    private void showFolderPicker(File dir) {
        File[] subs = dir.listFiles(File::isDirectory);
        List<File> list = new ArrayList<>();
        if (subs != null) {
            list.addAll(Arrays.asList(subs));
            list.sort(Comparator.comparing(f -> f.getName().toLowerCase()));
        }
        File root = Environment.getExternalStorageDirectory();
        boolean canUp = dir.getParentFile() != null && !dir.equals(root);

        List<String> names = new ArrayList<>();
        if (canUp) names.add(".. (up)");
        for (File f : list) names.add(f.getName() + "/");

        new AlertDialog.Builder(this)
                .setTitle(dir.getAbsolutePath())
                .setItems(names.toArray(new String[0]), (d, i) -> {
                    if (canUp && i == 0) showFolderPicker(dir.getParentFile());
                    else showFolderPicker(list.get(canUp ? i - 1 : i));
                })
                .setPositiveButton("Select this folder", (d, w) -> {
                    if (findExe(dir) == null) {
                        Toast.makeText(this, GAME_EXE + " not found in this folder", Toast.LENGTH_LONG).show();
                        showFolderPicker(dir);
                    } else {
                        prefs.edit().putString("game_path", dir.getAbsolutePath()).apply();
                        updateStatus();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private File findExe(File dir) {
        File[] fs = dir == null ? null : dir.listFiles();
        if (fs == null) return null;
        for (File f : fs) if (f.isFile() && f.getName().equalsIgnoreCase(GAME_EXE)) return f;
        return null;
    }

    private File selectedExe() {
        String p = prefs.getString("game_path", null);
        return p == null ? null : findExe(new File(p));
    }

    private void updateStatus() {
        boolean perm = hasStoragePermission();
        boolean ok = selectedExe() != null;
        boolean fallback = hasAsset("hulk.exe");
        if (!perm) {
            txtStatus.setText("Storage permission required");
            txtStatus.setTextColor(Color.parseColor("#FFB74D"));
        } else if (ok) {
            txtStatus.setText("Game folder selected");
            txtStatus.setTextColor(Color.parseColor("#4CD964"));
        } else if (fallback) {
            txtStatus.setText("Using built-in game file");
            txtStatus.setTextColor(Color.parseColor("#4CD964"));
        } else {
            txtStatus.setText("No game folder selected");
            txtStatus.setTextColor(Color.parseColor("#B8C2BA"));
        }
        btnStart.setEnabled(perm && (ok || fallback) && wineReady);
    }

    // ============================================================ touch controls dialog
    private void showTouchDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = dp(20);
        box.setPadding(p, p, p, p);

        Switch sw = new Switch(this);
        sw.setText("Enable on-screen controls");
        sw.setChecked(prefs.getBoolean("touch", true));
        box.addView(sw);

        TextView t = new TextView(this);
        t.setText("Opacity");
        t.setPadding(0, dp(16), 0, 0);
        box.addView(t);

        SeekBar sb = new SeekBar(this);
        sb.setMax(80);
        sb.setProgress(prefs.getInt("touch_opacity", 60) - 20);
        box.addView(sb);

        new AlertDialog.Builder(this)
                .setTitle("Touch Controls")
                .setView(box)
                .setPositiveButton("Save", (d, w) -> prefs.edit()
                        .putBoolean("touch", sw.isChecked())
                        .putInt("touch_opacity", sb.getProgress() + 20).apply())
                .setNegativeButton("Cancel", null)
                .show();
    }

    // ============================================================ refresh rate
    private void applyRefreshRate() {
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.preferredRefreshRate = prefs.getInt("hz", 0); // 0 = system decides
        getWindow().setAttributes(lp);
    }

    // ============================================================ start game
    private void startGame() {
        if (running) return;
        if (!hasStoragePermission()) { promptPermission(); return; }
        running = true;
        txtLog.setText("");
        logOverlay.setVisibility(View.VISIBLE);
        if (prefs.getBoolean("touch", true)) {
            controls.setOpacity(prefs.getInt("touch_opacity", 60));
            controls.setVisibility(View.VISIBLE);
        } else {
            controls.setVisibility(View.GONE);
        }
        new Thread(() -> {
            try {
                if (!wineReady) {
                    log("Wine belum siap (" + (extracting ? "masih diekstrak" : "bundle tidak ada di APK") + ").");
                    return;
                }
                File exe = selectedExe();
                if (exe == null && hasAsset("hulk.exe")) exe = extractAssetExe();
                if (exe == null) { log("Game not found. Select your game folder first."); return; }
                runGame(exe);
            } catch (Throwable t) {
                log("ERROR: " + t);
            } finally {
                running = false;
            }
        }).start();
    }

    private void closeLog() {
        Process p = proc;
        if (p != null) p.destroy();
        logOverlay.setVisibility(View.GONE);
        controls.setVisibility(View.GONE);
    }

    private void runGame(File exe) throws Exception {
        String nativeDir = getApplicationInfo().nativeLibraryDir;
        File box64 = new File(nativeDir, "libbox64.so");
        File wine = new File(filesDir, "rootfs/wine/bin/wine");
        if (!box64.exists()) { log("libbox64.so not found"); return; }
        if (!wine.exists()) {
            log("Wine not found at " + wine + "\nBuild the APK with a wine_bundle.tar.xz (see README).");
            return;
        }

        int h = prefs.getInt("res", 480);
        int w = computeWidth(h);
        int fps = prefs.getInt("fps", 30);
        boolean fxaa = prefs.getBoolean("fxaa", false);

        List<String> env = new ArrayList<>(Arrays.asList(buildEnv(filesDir.getAbsolutePath(), nativeDir)));
        env.add("DXVK_FRAME_RATE=" + fps);
        env.add("HULK_RES=" + w + "x" + h);
        env.add("HULK_FPS=" + fps);
        env.add("HULK_FXAA=" + (fxaa ? 1 : 0));
        env.add("HULK_TOUCH=" + (prefs.getBoolean("touch", true) ? 1 : 0));
        env.add("HULK_TOUCH_OPACITY=" + prefs.getInt("touch_opacity", 60));

        String[] cmd = {
                box64.getAbsolutePath(), wine.getAbsolutePath(),
                "explorer", "/desktop=HulkGame," + w + "x" + h,
                exe.getAbsolutePath()
        };
        log("Starting " + w + "x" + h + " @" + fps + "fps");
        log(String.join(" ", cmd));

        Process p = Runtime.getRuntime().exec(cmd, env.toArray(new String[0]), exe.getParentFile());
        proc = p;
        pump(p.getInputStream());
        pump(p.getErrorStream());
        int code = p.waitFor();
        proc = null;
        log("Process finished, exit code = " + code);
    }

    private int computeWidth(int h) {
        float ratio;
        if (prefs.getInt("aspect", 0) == 0) {
            ratio = 16f / 9f;
        } else {
            DisplayMetrics dm = getResources().getDisplayMetrics();
            ratio = Math.max(dm.widthPixels, dm.heightPixels) / (float) Math.min(dm.widthPixels, dm.heightPixels);
        }
        return Math.round(h * ratio / 2f) * 2;
    }

    private void pump(InputStream in) {
        new Thread(() -> {
            try (BufferedReader r = new BufferedReader(new InputStreamReader(in))) {
                String line;
                while ((line = r.readLine()) != null) log(line);
            } catch (IOException ignored) { }
        }).start();
    }

    // ============================================================ first-run extraction
    // ============================================================ Wine (ekstrak sekali di awal)
    private boolean wineInstalled() {
        return new File(filesDir, "rootfs/.extracted").exists()
                && new File(filesDir, "rootfs/wine/bin/wine").exists();
    }

    private void setWineText(String t, String color) {
        runOnUiThread(() -> {
            txtWine.setText(t);
            txtWine.setTextColor(Color.parseColor(color));
        });
    }

    private void prepareWine() {
        wineReady = wineInstalled();
        if (wineReady) {
            setWineText("Wine: ready", "#4CD964");
            updateStatus();
            return;
        }
        if (!hasAsset(BUNDLE)) {
            setWineText("Wine: not found in this APK (rebuild with the Wine bundle)", "#FF6B6B");
            updateStatus();
            return;
        }
        if (extracting) return;
        extracting = true;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setWineText("Wine: preparing 0% (first run only, keep the app open)", "#FFB74D");
        new Thread(() -> {
            try {
                File root = new File(filesDir, "rootfs");
                deleteRecursive(root);
                long total = 0;
                try (android.content.res.AssetFileDescriptor afd = getAssets().openFd(BUNDLE)) {
                    total = afd.getLength();
                }
                CountingStream cs = new CountingStream(getAssets().open(BUNDLE), total,
                        pct -> setWineText("Wine: preparing " + pct + "% (first run only, keep the app open)", "#FFB74D"));
                extractTarXz(cs, root);
                chmodRecursive(root.getAbsolutePath());
                new File(root, ".extracted").createNewFile();
                wineReady = wineInstalled();
                if (wineReady) setWineText("Wine: ready", "#4CD964");
                else setWineText("Wine extracted, but wine/bin/wine is missing (wrong bundle layout)", "#FF6B6B");
            } catch (Throwable t) {
                wineReady = false;
                setWineText("Wine extraction failed: " + t.getMessage(), "#FF6B6B");
                log("Wine extraction failed: " + t);
            } finally {
                extracting = false;
                runOnUiThread(() -> {
                    getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                    updateStatus();
                });
            }
        }).start();
    }

    private static void deleteRecursive(File f) {
        boolean link = java.nio.file.Files.isSymbolicLink(f.toPath());
        if (!f.exists() && !link) return;
        if (f.isDirectory() && !link) {
            File[] kids = f.listFiles();
            if (kids != null) for (File k : kids) deleteRecursive(k);
        }
        f.delete();
    }

    private static class CountingStream extends java.io.FilterInputStream {
        private final long total;
        private final IntConsumer cb;
        private long count;
        private int last = -1;

        CountingStream(InputStream in, long total, IntConsumer cb) {
            super(in);
            this.total = total;
            this.cb = cb;
        }

        @Override public int read() throws IOException {
            int b = super.read();
            if (b >= 0) tick(1);
            return b;
        }

        @Override public int read(byte[] buf, int off, int len) throws IOException {
            int n = super.read(buf, off, len);
            if (n > 0) tick(n);
            return n;
        }

        private void tick(int n) {
            count += n;
            if (total > 0) {
                int p = (int) Math.min(99, count * 100 / total);
                if (p != last) { last = p; cb.accept(p); }
            }
        }
    }

    private File extractAssetExe() throws IOException {
        File dir = new File(filesDir, "game");
        File exe = new File(dir, GAME_EXE);
        if (!exe.exists()) {
            log("Extracting hulk.exe ...");
            dir.mkdirs();
            copyStream(getAssets().open("hulk.exe"), new FileOutputStream(exe));
        }
        return exe;
    }

    private void extractTarXz(InputStream raw, File dest) throws IOException {
        dest.mkdirs();
        try (TarArchiveInputStream tar = new TarArchiveInputStream(
                new XZCompressorInputStream(new BufferedInputStream(raw)))) {
            TarArchiveEntry e;
            while ((e = tar.getNextTarEntry()) != null) {
                File out = new File(dest, e.getName());
                if (!out.getCanonicalPath().startsWith(dest.getCanonicalPath()))
                    throw new IOException("Bad entry: " + e.getName());
                if (e.isDirectory()) {
                    out.mkdirs();
                } else if (e.isSymbolicLink()) {
                    out.getParentFile().mkdirs();
                    try { Os.symlink(e.getLinkName(), out.getAbsolutePath()); } catch (Exception ignored) { }
                } else {
                    out.getParentFile().mkdirs();
                    try (OutputStream o = new FileOutputStream(out)) {
                        byte[] buf = new byte[1 << 16];
                        int n;
                        while ((n = tar.read(buf)) > 0) o.write(buf, 0, n);
                    }
                }
            }
        }
    }

    // ============================================================ UI helpers
    private void buildChips(LinearLayout row, String[] labels, int sel, IntConsumer cb) {
        row.removeAllViews();
        for (int i = 0; i < labels.length; i++) {
            TextView t = new TextView(this);
            t.setText(labels[i]);
            t.setTextColor(Color.WHITE);
            t.setTextSize(14);
            t.setGravity(Gravity.CENTER);
            t.setBackgroundResource(R.drawable.chip_bg);
            t.setSelected(i == sel);
            t.setPadding(dp(16), dp(8), dp(16), dp(8));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(dp(8));
            final int idx = i;
            t.setOnClickListener(v -> {
                for (int k = 0; k < row.getChildCount(); k++) row.getChildAt(k).setSelected(k == idx);
                cb.accept(idx);
            });
            row.addView(t, lp);
        }
    }

    private static String[] labels(int[] v, String suffix) {
        String[] s = new String[v.length];
        for (int i = 0; i < v.length; i++) s[i] = v[i] + suffix;
        return s;
    }

    private static int indexOf(int[] a, int v) {
        for (int i = 0; i < a.length; i++) if (a[i] == v) return i;
        return 0;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void openUrl(String url) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }
        catch (Exception e) { Toast.makeText(this, url, Toast.LENGTH_LONG).show(); }
    }

    private boolean hasAsset(String name) {
        try { getAssets().open(name).close(); return true; } catch (IOException e) { return false; }
    }

    private static void copyStream(InputStream in, OutputStream out) throws IOException {
        try (InputStream i = in; OutputStream o = out) {
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = i.read(buf)) > 0) o.write(buf, 0, n);
        }
    }

    private void log(String s) {
        runOnUiThread(() -> {
            txtLog.append(s + "\n");
            scroll.post(() -> scroll.fullScroll(ScrollView.FOCUS_DOWN));
        });
    }
}
