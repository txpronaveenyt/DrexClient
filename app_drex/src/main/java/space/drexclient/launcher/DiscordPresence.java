package space.drexclient.launcher;

import android.app.Activity;
import android.content.Context;
import android.os.Build;
import android.os.FileObserver;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import com.discord.socialsdk.DiscordSocialSdkInit;
import java.io.File;
import java.io.IOException;

/** Each launcher/game process drives the SDK on its main thread. */
public final class DiscordPresence {
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final String FLAG = "discord-presence-disabled";
    private static Activity owner;
    private static FileObserver observer;
    private static String details;
    private static String gameIgn = "";
    private static long started, lastAttempt;
    private static boolean loaded, active;

    private DiscordPresence() {}
    private static native void publish(String details, long start, String invite, boolean playing, String ign);
    private static native int pump();
    private static native void clear();

    public static boolean enabled(Context context) {
        return !new File(context.getFilesDir(), FLAG).isFile();
    }

    public static boolean setEnabled(Activity activity, boolean enable) {
        File flag = new File(activity.getFilesDir(), FLAG);
        try {
            if (!enable) flag.createNewFile();
            else if (flag.exists() && !flag.delete()) return false;
        } catch (IOException e) {
            Log.w("DrexPresence", "Cannot save preference", e);
            return false;
        }
        refresh();
        return true;
    }

    private static final String SESSION_START = "space.drexclient.rpc.sessionStart";
    private static long sessionStart;

    private static synchronized long session(Activity activity) {
        if (sessionStart == 0) {
            long now = System.currentTimeMillis();
            long inherited = activity.getIntent().getLongExtra(SESSION_START, now);
            sessionStart = inherited > 0 && inherited <= now ? inherited : now;
            activity.getIntent().putExtra(SESSION_START, sessionStart);
        }
        return sessionStart;
    }

    public static synchronized void carrySession(android.content.Intent intent) {
        if (sessionStart > 0) intent.putExtra(SESSION_START, sessionStart);
    }

    public static void home(Activity activity) {
        enter(activity, "Browsing DrexClient Home Page", session(activity), "");
    }

    public static void game(Activity activity, String version, String ign) {
        long start = session(activity);
        main.post(() -> {
            if (!activity.isDestroyed() && !activity.isFinishing()) {
                enter(activity, "Playing Minecraft " + version, start, ign);
            }
        });
    }

    private static void enter(Activity activity, String text, long start, String ign) {
        if (active && (owner != activity || start != started || !text.equals(details))) stop();
        owner = activity;
        details = text;
        gameIgn = ign != null && ign.matches("[A-Za-z0-9_]{1,16}") ? ign : "";
        started = start;
        if (observer == null) {
            observer = new FileObserver(activity.getFilesDir().getPath(), FileObserver.CREATE | FileObserver.DELETE) {
                @Override public void onEvent(int event, String path) {
                    if (FLAG.equals(path)) main.post(DiscordPresence::refresh);
                }
            };
            observer.startWatching();
        }
        refresh();
    }

    public static void leave(Activity activity) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post(() -> leave(activity));
            return;
        }
        if (owner != activity) return;
        owner = null;
        if (observer != null) observer.stopWatching();
        observer = null;
        stop();
    }

    private static void refresh() {
        if (owner == null || !enabled(owner) || Build.VERSION.SDK_INT < 24) {
            stop();
        } else if (!active) {
            try {
                DiscordSocialSdkInit.setEngineActivity(owner);
                if (!loaded) {
                    System.loadLibrary("drex_presence");
                    loaded = true;
                }
                active = true;
                send();
                main.post(tick);
            } catch (RuntimeException | LinkageError e) {
                Log.w("DrexPresence", "SDK unavailable", e);
                stop();
            }
        }
    }

    public static void updateParty(){if(active)send();}

    private static void send() {
        lastAttempt = SystemClock.elapsedRealtime();
        publish(details, started, owner.getString(R.string.drex_discord_url), details.startsWith("Playing Minecraft "), gameIgn);
    }

    private static final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!active) return;
            try {
                int result = pump();
                if (result <= 0 && SystemClock.elapsedRealtime() - lastAttempt >= 30000) send();
                main.postDelayed(this, result == 0 ? 100 : 1000);
            } catch (RuntimeException | LinkageError e) {
                Log.w("DrexPresence", "RPC interrupted", e);
                stop();
            }
        }
    };

    private static void stop() {
        main.removeCallbacks(tick);
        if (!active) return;
        active = false;
        try { clear(); }
        catch (RuntimeException | LinkageError e) { Log.w("DrexPresence", "RPC clear failed", e); }
    }
}
