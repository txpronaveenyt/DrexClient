package space.drexclient.launcher.performance;

import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import space.drexclient.launcher.Tools;
import space.drexclient.launcher.instances.Instance;

public final class PerformanceReport {
    private static final String TAG = "DrexPerformance";
    private static final String FILE_NAME = "drex-performance.json";

    private PerformanceReport() {}

    public static JSONObject read(Instance profile) {
        File file = profile.getProfileFile(FILE_NAME);
        if (!file.isFile() || file.length() > 8192) return new JSONObject();
        try {
            return new JSONObject(Tools.read(file.getAbsolutePath()));
        } catch (IOException | JSONException e) {
            Log.w(TAG, "Could not read the last session", e);
            return new JSONObject();
        }
    }

    static boolean save(Instance profile, JSONObject stats) {
        File file = profile.getProfileFile(FILE_NAME);
        File temporary = null;
        try {
            temporary = File.createTempFile(".performance-", ".tmp", file.getParentFile());
            try (FileOutputStream out = new FileOutputStream(temporary)) {
                out.write(stats.toString().getBytes(StandardCharsets.UTF_8));
            }
            android.system.Os.rename(temporary.getAbsolutePath(), file.getAbsolutePath());
            return true;
        } catch (IOException | android.system.ErrnoException e) {
            Log.w(TAG, "Could not save the last session", e);
            return false;
        } finally {
            if (temporary != null && temporary.exists()) temporary.delete();
        }
    }
}
