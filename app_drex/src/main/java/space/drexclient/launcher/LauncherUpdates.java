package space.drexclient.launcher;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.FileProvider;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import space.drexclient.launcher.ui.Vault;

final class LauncherUpdates {
    private static final String REPOSITORY = "/txpronaveenyt/DrexClient/releases";
    private static final String LATEST = "https://api.github.com/repos/txpronaveenyt/DrexClient/releases/latest";
    private static final long CHECK_INTERVAL_MS = 5 * 60 * 1000L;
    private static final int MAX_RESPONSE = 512 * 1024;
    private static final Pattern VERSION = Pattern.compile(
            "^(?:(?:DrexClient|release)[ _-]+)?v?([0-9]{1,9}(?:\\.[0-9]{1,9}){1,7})(?:[-+][A-Za-z0-9_.-]+)?$",
            Pattern.CASE_INSENSITIVE);

    private final LauncherActivity launcher;
    private final ActivityResultLauncher<Intent> permissionSettings;
    private final ActivityResultLauncher<Intent> installer;
    private boolean resumed;
    private boolean inFlight;
    private volatile boolean disposed;
    private long lastCheck = -1;
    private Release pending;
    private AlertDialog prompt;
    private TextView updateStatus;
    private ProgressBar progress;
    private File verifiedApk;
    private boolean installPending;

    LauncherUpdates(LauncherActivity launcher) {
        this.launcher = launcher;
        permissionSettings = launcher.registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(), result -> {
                    if (verifiedApk == null || disposed) return;
                    if (mayInstall()) {
                        installPending = true;
                        installIfReady();
                    } else {
                        showFailure("Allow app installs from DrexClient in Android settings to continue.");
                    }
                });
        installer = launcher.registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(), result -> {
                    if (disposed || verifiedApk == null) return;
                    if (result.getResultCode() == Activity.RESULT_OK) launcher.finishAffinity();
                    else showFailure("Installation did not finish. Tap Update Now to reopen the installer.");
                });
    }

    void check() {
        if (!"sideload".equals(BuildConfig.BUILD_TYPE)) return;
        long now = SystemClock.elapsedRealtime();
        if (inFlight || pending != null || (lastCheck >= 0 && now - lastCheck < CHECK_INTERVAL_MS))
            return;
        lastCheck = now;
        inFlight = true;
        DrexApplication.sExecutorService.execute(() -> {
            Release update = null;
            try {
                update = newerRelease(fetch(), BuildConfig.VERSION_NAME, Build.SUPPORTED_ABIS);
            } catch (IOException | JSONException e) {
                Log.d("LauncherUpdates", "Could not check GitHub releases: " + e.getMessage());
            }
            Release result = update;
            launcher.runOnUiThread(() -> {
                inFlight = false;
                if (!disposed && !launcher.isFinishing() && !launcher.isDestroyed()) {
                    pending = result;
                    showIfReady();
                }
            });
        });
    }

    void resume() {
        resumed = true;
        showIfReady();
    }

    void pause() {
        resumed = false;
    }

    void showIfReady() {
        installIfReady();
        if (disposed || !resumed || pending == null || prompt != null || !launcher.hasWindowFocus()
                || launcher.isFinishing() || launcher.isDestroyed()) return;
        Release update = pending;
        LinearLayout content = Vault.column(launcher);
        Vault.padding(content, 24, 12, 24, 12);
        content.addView(Vault.text(launcher, "DrexClient " + update.version + " is available.", 16, Vault.WHITE, true));
        content.addView(Vault.text(launcher, "Installed version: " + BuildConfig.VERSION_NAME, 13, Vault.MUTED, false));
        updateStatus = Vault.text(launcher, "", 13, Vault.MUTED, false);
        Vault.padding(updateStatus, 0, 8, 0, 4);
        content.addView(updateStatus);
        updateStatus.setVisibility(View.GONE);
        progress = new ProgressBar(launcher, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setVisibility(View.GONE);
        content.addView(progress, ViewGroup.LayoutParams.MATCH_PARENT, Vault.dp(launcher, 10));
        prompt = new AlertDialog.Builder(launcher)
                .setTitle("Update available")
                .setView(content)
                .setPositiveButton("Update Now", null)
                .setNegativeButton("Close Launcher", (dialog, button) -> {
                    disposed = true;
                    launcher.finishAffinity();
                })
                .setCancelable(false)
                .create();
        prompt.setCanceledOnTouchOutside(false);
        prompt.show();
        prompt.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(Vault.RED);
        prompt.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(Vault.WHITE);
        prompt.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> beginUpdate(update));
    }

    private void beginUpdate(Release update) {
        prompt.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
        if (verifiedApk != null && verifiedApk.isFile()) {
            installPending = true;
            installIfReady();
            return;
        }
        progress.setProgress(0);
        progress.setVisibility(View.VISIBLE);
        setStatus("Preparing APK download…");
        Context context = launcher.getApplicationContext();
        DrexApplication.sExecutorService.execute(() -> {
            try {
                File apk = LauncherUpdateApk.download(context, update, new LauncherUpdateApk.Observer() {
                    @Override public boolean cancelled() { return disposed; }

                    @Override public void progress(int percent) {
                        launcher.runOnUiThread(() -> {
                            if (disposed || prompt == null) return;
                            progress.setProgress(percent);
                            setStatus(percent == 100 ? "Checking the APK signature…" : "Downloading APK… " + percent + "%");
                        });
                    }
                });
                launcher.runOnUiThread(() -> {
                    if (disposed || prompt == null) {
                        apk.delete();
                        return;
                    }
                    verifiedApk = apk;
                    progress.setVisibility(View.GONE);
                    setStatus("APK verified. Opening Android installer…");
                    installPending = true;
                    installIfReady();
                });
            } catch (IOException | RuntimeException failure) {
                launcher.runOnUiThread(() -> showFailure(failure.getMessage() == null
                        ? "Could not download the update." : failure.getMessage()));
            }
        });
    }

    private boolean mayInstall() {
        return Build.VERSION.SDK_INT < 26 || launcher.getPackageManager().canRequestPackageInstalls();
    }

    @SuppressWarnings("deprecation")
    private void installIfReady() {
        if (!resumed || disposed || !installPending || verifiedApk == null || prompt == null
                || launcher.isFinishing() || launcher.isDestroyed()) return;
        installPending = false;
        if (!verifiedApk.isFile()) {
            verifiedApk = null;
            showFailure("The cached APK was removed. Tap Update Now to download it again.");
            return;
        }
        try {
            if (!mayInstall()) {
                setStatus("Allow DrexClient to install this update in Android settings.");
                permissionSettings.launch(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + launcher.getPackageName())));
                return;
            }
            Uri uri = FileProvider.getUriForFile(launcher,
                    launcher.getPackageName() + ".launcher-updates", verifiedApk);
            Intent confirmation = new Intent(Intent.ACTION_INSTALL_PACKAGE, uri)
                    .putExtra(Intent.EXTRA_RETURN_RESULT, true)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            confirmation.setClipData(ClipData.newRawUri("DrexClient update", uri));
            setStatus("Confirm Install in Android to finish the update.");
            installer.launch(confirmation);
        } catch (ActivityNotFoundException | IllegalArgumentException | SecurityException e) {
            showFailure("Android could not open the installer. Check its app install settings and try again.");
        }
    }

    private void setStatus(String status) {
        updateStatus.setVisibility(View.VISIBLE);
        updateStatus.setText(status);
    }

    private void showFailure(String message) {
        if (disposed || prompt == null) return;
        installPending = false;
        progress.setVisibility(View.GONE);
        setStatus(message);
        prompt.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
    }

    void close() {
        disposed = true;
        if (prompt != null) {
            prompt.dismiss();
            prompt = null;
        }
    }

    private static JSONObject fetch() throws IOException, JSONException {
        HttpURLConnection connection = (HttpURLConnection) new URL(LATEST).openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(5000);
        connection.setRequestProperty("Accept", "application/vnd.github+json");
        connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
        connection.setRequestProperty("User-Agent", "DrexClient/" + BuildConfig.VERSION_NAME);
        try {
            int status = connection.getResponseCode();
            if (status != HttpURLConnection.HTTP_OK) throw new IOException("GitHub HTTP " + status);
            try (InputStream input = connection.getInputStream();
                 ByteArrayOutputStream body = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                for (int count; (count = input.read(buffer)) != -1;) {
                    if (body.size() + count > MAX_RESPONSE) throw new IOException("Release response too large");
                    body.write(buffer, 0, count);
                }
                return new JSONObject(new String(body.toByteArray(), StandardCharsets.UTF_8));
            }
        } finally {
            connection.disconnect();
        }
    }

    static Release newerRelease(JSONObject release, String installed, String[] deviceAbis) {
        if (release.optBoolean("draft") || release.optBoolean("prerelease")) return null;
        String remote = release.optString("tag_name");
        int[] available = versionParts(remote);
        int[] local = versionParts(installed);
        if (available == null || local == null || compare(available, local) <= 0) return null;

        JSONArray assets = release.optJSONArray("assets");
        Release selected = null;
        int best = 0;
        if (assets != null) {
            for (int i = 0; i < assets.length(); i++) {
                JSONObject asset = assets.optJSONObject(i);
                if (asset == null || !"uploaded".equals(asset.optString("state", "uploaded"))) continue;
                int score = apkScore(asset.optString("name"), deviceAbis);
                long size = asset.optLong("size", 0);
                String candidate = asset.optString("browser_download_url");
                String digest = asset.isNull("digest") ? "" : asset.optString("digest");
                if (score <= best || size <= 0 || size > LauncherUpdateApk.MAX_APK_SIZE
                        || !trustedLink(candidate, "/download/")
                        || (!digest.isEmpty() && !digest.matches("sha256:[A-Fa-f0-9]{64}"))) continue;
                best = score;
                selected = new Release(remote, candidate, size, digest.isEmpty() ? "" : digest.substring(7));
            }
        }
        return selected;
    }

    private static int apkScore(String asset, String[] deviceAbis) {
        String name = asset.toLowerCase(Locale.ROOT);
        if (!name.endsWith(".apk") || name.contains("debug") || name.contains("unsigned")) return 0;
        int score = 30;
        for (String arch : new String[]{"arm64-v8a", "armeabi-v7a", "x86_64", "x86"}) {
            if (!name.contains(arch)) continue;
            boolean supported = false;
            for (String abi : deviceAbis) {
                if (arch.equals(abi)) {
                    supported = true;
                    break;
                }
            }
            if (!supported) return 0;
            score = 20;
            break;
        }
        if (name.contains("noruntime")) score -= 5;
        return score;
    }

    private static boolean trustedLink(String value, String branch) {
        try {
            URI uri = URI.create(value);
            String path = uri.getPath();
            return "https".equals(uri.getScheme()) && "github.com".equalsIgnoreCase(uri.getHost())
                    && uri.getUserInfo() == null && uri.getPort() == -1 && path != null
                    && uri.getQuery() == null && uri.getFragment() == null
                    && !path.contains("/../") && !path.endsWith("/..")
                    && path.equals(uri.normalize().getPath())
                    && path.toLowerCase(Locale.ROOT).startsWith((REPOSITORY + branch).toLowerCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static int[] versionParts(String text) {
        Matcher match = VERSION.matcher(text.trim());
        if (!match.matches()) return null;
        String[] parts = match.group(1).split("\\.");
        int[] numbers = new int[parts.length];
        for (int i = 0; i < parts.length; i++) numbers[i] = Integer.parseInt(parts[i]);
        return numbers;
    }

    private static int compare(int[] first, int[] second) {
        for (int i = 0; i < Math.max(first.length, second.length); i++) {
            int a = i < first.length ? first[i] : 0;
            int b = i < second.length ? second[i] : 0;
            if (a != b) return Integer.compare(a, b);
        }
        return 0;
    }

    static final class Release {
        final String version;
        final String link;
        final long size;
        final String sha256;

        Release(String version, String link, long size, String sha256) {
            this.version = version;
            this.link = link;
            this.size = size;
            this.sha256 = sha256;
        }
    }
}
