package space.drexclient.launcher;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;

final class LauncherUpdateApk {
    static final long MAX_APK_SIZE = 1024L * 1024 * 1024;
    static final String CACHE_DIRECTORY = "launcher-updates";
    private static final long CACHE_LIFETIME_MS = 48L * 60 * 60 * 1000;

    private LauncherUpdateApk() {}

    interface Observer {
        boolean cancelled();
        void progress(int percent);
    }

    static File download(Context context, LauncherUpdates.Release release, Observer observer) throws IOException {
        File directory = new File(context.getCacheDir(), CACHE_DIRECTORY);
        if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("Could not open the update cache.");
        removeExpired(directory);

        File target = File.createTempFile("drex-update-", ".apk", directory);
        boolean verified = false;
        HttpURLConnection connection = null;
        try {
            MessageDigest sha256 = sha256();
            connection = open(new URL(release.link));
            long total = 0;
            int percent = -1;
            try (InputStream input = connection.getInputStream(); FileOutputStream output = new FileOutputStream(target)) {
                byte[] buffer = new byte[32768];
                for (int count; (count = input.read(buffer)) != -1;) {
                    if (observer.cancelled()) throw new IOException("Download cancelled.");
                    total += count;
                    if (total > release.size || total > MAX_APK_SIZE) throw new IOException("The APK download is larger than expected.");
                    output.write(buffer, 0, count);
                    sha256.update(buffer, 0, count);
                    int progress = (int) (total * 100 / release.size);
                    if (progress != percent) {
                        percent = progress;
                        observer.progress(progress);
                    }
                }
            }
            if (total != release.size) throw new IOException("The APK download is incomplete.");
            if (!release.sha256.isEmpty() && !release.sha256.equalsIgnoreCase(hex(sha256.digest())))
                throw new IOException("The APK checksum does not match GitHub.");
            verifyUpgrade(context, target);
            if (observer.cancelled()) throw new IOException("Download cancelled.");
            verified = true;
            return target;
        } finally {
            if (connection != null) connection.disconnect();
            if (!verified) target.delete();
        }
    }

    private static HttpURLConnection open(URL url) throws IOException {
        for (int redirects = 0; redirects < 5; redirects++) {
            if (!trustedDownloadHost(url)) throw new IOException("GitHub returned an unexpected download address.");
            HttpURLConnection connection = (HttpURLConnection) url.openConnection();
            connection.setConnectTimeout(12000);
            connection.setReadTimeout(20000);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestProperty("User-Agent", "DrexClient/" + BuildConfig.VERSION_NAME);
            connection.setRequestProperty("Accept", "application/octet-stream");
            try {
                int status = connection.getResponseCode();
                if (status == HttpURLConnection.HTTP_OK) return connection;
                String redirect = connection.getHeaderField("Location");
                if (status < 300 || status >= 400 || redirect == null)
                    throw new IOException("GitHub download failed (HTTP " + status + ").");
                url = new URL(url, redirect);
            } catch (IOException failure) {
                connection.disconnect();
                throw failure;
            }
            connection.disconnect();
        }
        throw new IOException("GitHub sent too many download redirects.");
    }

    static boolean trustedDownloadHost(URL url) {
        if (!"https".equals(url.getProtocol()) || url.getUserInfo() != null
                || (url.getPort() != -1 && url.getPort() != 443)) return false;
        switch (url.getHost().toLowerCase(Locale.ROOT)) {
            case "github.com":
            case "release-assets.githubusercontent.com":
            case "objects.githubusercontent.com":
            case "github-releases.githubusercontent.com":
                return true;
            default:
                return false;
        }
    }

    @SuppressWarnings("deprecation")
    static void verifyUpgrade(Context context, File file) throws IOException {
        PackageManager packages = context.getPackageManager();
        int flags = Build.VERSION.SDK_INT >= 28
                ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
        PackageInfo candidate = packages.getPackageArchiveInfo(file.getAbsolutePath(), flags);
        if (candidate == null || !context.getPackageName().equals(candidate.packageName))
            throw new IOException("This APK is for a different app or could not be read.");
        PackageInfo installed;
        try {
            installed = packages.getPackageInfo(context.getPackageName(), flags);
        } catch (PackageManager.NameNotFoundException e) {
            throw new IOException("Could not check the installed DrexClient package.", e);
        }
        long currentCode = Build.VERSION.SDK_INT >= 28 ? installed.getLongVersionCode() : installed.versionCode;
        long updateCode = Build.VERSION.SDK_INT >= 28 ? candidate.getLongVersionCode() : candidate.versionCode;
        if (updateCode <= currentCode) throw new IOException("The APK version code must be higher than the installed version.");
        Signature[] currentSigners = signers(installed);
        Signature[] updateSigners = signers(candidate);
        if (currentSigners.length == 0 || updateSigners.length == 0
                || !new HashSet<>(Arrays.asList(currentSigners)).equals(new HashSet<>(Arrays.asList(updateSigners))))
            throw new IOException("The APK signing key differs from the installed DrexClient.");
    }

    @SuppressWarnings("deprecation")
    private static Signature[] signers(PackageInfo app) {
        Signature[] signatures = Build.VERSION.SDK_INT >= 28
                ? app.signingInfo == null ? null : app.signingInfo.getApkContentsSigners()
                : app.signatures;
        return signatures == null ? new Signature[0] : signatures;
    }

    private static MessageDigest sha256() throws IOException {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException("SHA-256 is unavailable.", e);
        }
    }

    private static String hex(byte[] bytes) {
        StringBuilder hash = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) {
            hash.append(Character.forDigit((value & 255) >>> 4, 16));
            hash.append(Character.forDigit(value & 15, 16));
        }
        return hash.toString();
    }

    private static void removeExpired(File directory) {
        long cutoff = System.currentTimeMillis() - CACHE_LIFETIME_MS;
        File[] old = directory.listFiles((folder, name) -> name.startsWith("drex-update-") && name.endsWith(".apk"));
        if (old != null) for (File file : old) if (file.lastModified() < cutoff) file.delete();
    }
}
