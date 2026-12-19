package space.drexclient.launcher.game;

import android.app.Activity;
import android.os.Build;

import com.discord.socialsdk.DiscordSocialSdkInit;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

final class DiscordSocial {
    static final int READY = 3;
    static final int STATUS_MASK = 15;
    static final int AUTHORIZING = 64;
    static final int RESTORING = 256;
    private static final int CONNECT_FULL = 0;
    private static final int CONNECT_FRIENDS = 20;

    private DiscordSocial() { }

    static void prepare(Activity activity) {
        System.loadLibrary("drex_presence");
        DiscordSocialSdkInit.setEngineActivity(activity);
    }

    static void authorize(Activity activity, boolean launcher, boolean full) throws IOException {
        send(full ? CONNECT_FULL : CONNECT_FRIENDS, 0, DiscordAuthorization.begin(activity, launcher));
    }

    static boolean supported() {
        return Build.VERSION.SDK_INT >= 24;
    }

    static boolean ready(int state) {
        return state >= 0 && (state & STATUS_MASK) == READY;
    }

    static boolean authorizing(int state) {
        return state >= 0 && (state & AUTHORIZING) != 0;
    }

    static void send(int action, long id, String text) {
        command(action, id, text.getBytes(StandardCharsets.UTF_8));
    }

    static String[] poll() {
        byte[][] data = next();
        if (data == null) return null;
        String[] row = new String[data.length];
        for (int i = 0; i < row.length; i++) row[i] = new String(data[i], StandardCharsets.UTF_8);
        return row;
    }

    static String statusName(String value) {
        switch (value) {
            case "0": return "Online";
            case "2": return "Blocked";
            case "3": return "Idle";
            case "4": return "Do not disturb";
            case "6": return "Streaming";
            case "1": case "5": return "Offline";
            default: return "Unknown";
        }
    }

    private static native void command(int action, long id, byte[] data);
    private static native byte[][] next();
    static native int state();
    static native void pump();
}
