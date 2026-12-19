package space.drexclient.launcher.assistant;

import android.app.ActivityManager;
import android.content.Context;
import android.os.Build;
import android.os.StatFs;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

import space.drexclient.launcher.BuildConfig;
import space.drexclient.launcher.instances.Instance;
import space.drexclient.launcher.modding.VaultModCatalog;
import space.drexclient.launcher.prefs.LauncherPreferences;

public final class DrexAssistant {
    private static final long MIB = 1024 * 1024;
    private DrexAssistant() {}

    public static final class Device {
        public final int availableRam, totalRam, storage, threads;
        public final String processor;

        private Device(int availableRam, int totalRam, int storage, int threads, String processor) {
            this.availableRam = availableRam;
            this.totalRam = totalRam;
            this.storage = storage;
            this.threads = threads;
            this.processor = processor;
        }

        JSONObject json() throws Exception {
            return new JSONObject().put("availableRamMiB", availableRam).put("totalRamMiB", totalRam)
                    .put("freeStorageMiB", storage).put("cpuThreads", threads).put("processor", processor)
                    .put("androidApi", Build.VERSION.SDK_INT)
                    .put("javaAllocationMiB", LauncherPreferences.PREF_RAM_ALLOCATION);
        }
    }

    public static Device device(Context context, Instance profile) {
        ActivityManager manager = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
        if (manager != null) manager.getMemoryInfo(memory);
        int storage = 0;
        try {
            java.io.File directory = profile == null ? context.getFilesDir() : profile.getGameDirectory();
            if (!directory.isDirectory()) directory = context.getFilesDir();
            storage = (int) Math.min(32_000_000, new StatFs(directory.getPath()).getAvailableBytes() / MIB);
        } catch (IllegalArgumentException ignored) { }
        String processor = Build.VERSION.SDK_INT >= 31 ? Build.SOC_MODEL : Build.HARDWARE;
        if (processor == null || processor.trim().isEmpty() || "unknown".equalsIgnoreCase(processor))
            processor = Build.SUPPORTED_ABIS.length == 0 ? "Unknown" : Build.SUPPORTED_ABIS[0];
        return new Device((int) (memory.availMem / MIB), (int) (memory.totalMem / MIB), storage,
                Runtime.getRuntime().availableProcessors(), processor);
    }

    public static JSONObject ask(JSONArray messages, VaultModCatalog.Profile profile, Device device) throws Exception {
        JSONObject context = new JSONObject().put("version", profile.version).put("loader", profile.loader);
        if (device != null) context.put("device", device.json());
        byte[] data = new JSONObject().put("messages", messages).put("context", context)
                .toString().getBytes(StandardCharsets.UTF_8);
        URL endpoint = new URL(BuildConfig.DREX_ASSISTANT_URL);
        HttpURLConnection connection = (HttpURLConnection) endpoint.openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(8000);
        connection.setReadTimeout(38000);
        connection.setRequestMethod("POST");
        connection.setDoOutput(true);
        connection.setFixedLengthStreamingMode(data.length);
        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        connection.setRequestProperty("Accept", "application/json");
        try {
            try (OutputStream output = connection.getOutputStream()) {
                output.write(data);
            }
            int status = connection.getResponseCode();
            if (status == 404 || status == 503) throw new IOException("Drex Assistant is not active on the server yet.");
            if (status == 429) throw new IOException("Assistant usage limit reached. Try again later.");
            if (status != 200) throw new IOException("Assistant could not answer right now. Try again.");
            try (InputStream input = connection.getInputStream(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[4096];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    if (output.size() + count > 65536) throw new IOException("Assistant response is too large.");
                    output.write(buffer, 0, count);
                }
                return new JSONObject(new String(output.toByteArray(), StandardCharsets.UTF_8));
            }
        } finally {
            connection.disconnect();
        }
    }
}
