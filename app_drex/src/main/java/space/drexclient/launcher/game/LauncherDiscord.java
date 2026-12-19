package space.drexclient.launcher.game;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import space.drexclient.launcher.DiscordPresence;

/** Drives the launcher Friends page with the same encrypted credential as the game Hub. */
public final class LauncherDiscord {
    public static final class Friend {
        public final String name;
        public final String username;
        public final String status;
        public final String activity;

        Friend(String[] row) {
            name = row[2];
            username = row[5];
            status = DiscordSocial.statusName(row[3]);
            activity = row[4];
        }
    }

    private final Activity activity;
    private final DiscordSessionStore store;
    private DiscordSessionStore.Lease lease;
    private boolean suspended;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Map<String, Friend> friends = new LinkedHashMap<>();
    private Map<String, Friend> pendingFriends = new LinkedHashMap<>();
    private final Runnable tick = this::update;
    private Runnable observer;
    private Runnable nextGame;
    private boolean running;
    private boolean loaded;
    private int state = -1;
    private long refreshAt;
    private long handoffDeadline;
    private String account = "";
    private String notice = "";

    public LauncherDiscord(Activity activity) {
        this.activity = activity;
        store = new DiscordSessionStore(activity);
    }

    public boolean supported() { return DiscordSocial.supported(); }
    public boolean isReady() { return DiscordSocial.ready(state); }
    public boolean isBusy() { return DiscordSocial.authorizing(state) || (state >= 0 && (state & 15) != 0 && !isReady()); }
    public boolean isAwaitingApproval() { return DiscordSocial.authorizing(state) && !isRestoring(); }
    public boolean isRestoring() { return DiscordSocial.authorizing(state) && (state & DiscordSocial.RESTORING) != 0; }
    public boolean hasSavedAccount() { return store.hasSavedSession(); }
    public String account() { return account; }
    public String notice() { return notice; }
    public List<Friend> friends() { return new ArrayList<>(friends.values()); }

    public void attach(Runnable listener) {
        observer = listener;
        if (!suspended && !running && supported() && hasSavedAccount()) reconnect();
        else notifyPage();
    }

    public void detach() {
        observer = null;
        if (!DiscordSocial.authorizing(state)) stop();
    }

    public void reconnect() {
        if (isBusy() || isReady() || !supported()) return;
        if (!prepare()) return;
        DiscordSessionStore.Session saved = store.read();
        if (saved == null) {
            stop();
            notice = "Connect Discord to save a new sign-in.";
            notifyPage();
            return;
        }
        request(22, saved.full ? 1 : 0, saved.refresh);
    }

    public void authorize() {
        if (isBusy() || isReady() || !supported() || !prepare()) return;
        try {
            notice = "";
            DiscordSocial.authorize(activity, true, true);
            updateState();
            schedule();
        } catch (IOException | RuntimeException failure) {
            notice = "Could not open Discord authorization.";
        }
        notifyPage();
    }

    public void cancel() {
        if (!DiscordSocial.authorizing(state) || isRestoring()) return;
        DiscordAuthorization.clear(activity, true);
        request(21, 0, "");
    }

    public void suspend() {
        suspended = true;
        if (nextGame == null && !DiscordSocial.authorizing(state)) stop();
    }

    public void resume() {
        suspended = false;
        if (observer != null && !running && supported() && hasSavedAccount()) reconnect();
        else notifyPage();
    }

    public void disconnect() {
        if (!claimSession()) return;
        store.clear();
        notice = "";
        stop();
        notifyPage();
    }

    public void refresh() {
        if (isReady()) request(1, 0, "");
    }

    public void handoff(Runnable startGame) {
        if (!DiscordSocial.authorizing(state)) {
            stop();
            startGame.run();
        } else {
            nextGame = startGame;
            handoffDeadline = SystemClock.elapsedRealtime() + 20000;
            schedule();
        }
    }

    public void close() {
        observer = null;
        nextGame = null;
        stop();
    }

    private boolean claimSession() {
        if (lease != null) return true;
        try {
            lease = store.tryClaim();
            if (lease != null) return true;
            notice = "Discord is active in Minecraft. Return from the game to manage the connection here.";
        } catch (IOException unavailable) {
            notice = "Could not open Discord session storage.";
        }
        notifyPage();
        return false;
    }

    private boolean prepare() {
        if (!claimSession()) return false;
        try {
            DiscordSocial.prepare(activity);
            loaded = true;
            return true;
        } catch (LinkageError | RuntimeException unavailable) {
            stop();
            notice = "Discord Social SDK is unavailable.";
            notifyPage();
            return false;
        }
    }

    private void request(int action, long id, String text) {
        notice = "";
        DiscordSocial.send(action, id, text);
        updateState();
        schedule();
        notifyPage();
    }

    private void schedule() {
        running = true;
        main.removeCallbacks(tick);
        main.postDelayed(tick, 150);
    }

    private boolean updateState() {
        int before = state;
        state = DiscordSocial.state();
        if (DiscordSocial.authorizing(before) && !DiscordSocial.authorizing(state)) {
            DiscordAuthorization.clear(activity, true);
        }
        if (!DiscordSocial.ready(before) && isReady()) {
            refreshAt = 0;
            DiscordPresence.updateParty();
        }
        return state != before;
    }

    private void update() {
        if (!running || !loaded) return;
        DiscordSocial.pump();
        boolean changed = false;
        for (int i = 0; i < 2048; i++) {
            String[] event = DiscordSocial.poll();
            if (event == null) break;
            changed |= handle(event);
        }
        if (!pendingFriends.equals(friends)) {
            friends = pendingFriends;
            changed = true;
        }
        changed |= updateState();
        long now = SystemClock.elapsedRealtime();
        if (nextGame != null && (!DiscordSocial.authorizing(state) || now >= handoffDeadline)) {
            Runnable startGame = nextGame;
            nextGame = null;
            stop();
            startGame.run();
            return;
        }
        if ((observer == null || suspended) && !DiscordSocial.authorizing(state)) {
            stop();
            return;
        }
        if (changed) notifyPage();
        if (isReady() && refreshAt <= now) {
            DiscordSocial.send(1, 0, "");
            refreshAt = now + 12000;
        }
        main.postDelayed(tick, 150);
    }

    private boolean handle(String[] row) {
        switch (row[0]) {
            case "saveSession":
                try {
                    store.write(row[2], "full".equals(row[1]));
                } catch (GeneralSecurityException | IOException | RuntimeException failure) {
                    notice = "Discord connected. Android could not save the sign-in for Minecraft.";
                }
                return true;
            case "forgetSession":
                store.clear();
                return true;
            case "notice":
                notice = row[1];
                return true;
            case "account":
                if (account.equals(row[1])) return false;
                account = row[1];
                return true;
            case "clearFriends":
                pendingFriends = new LinkedHashMap<>();
                return false;
            case "friend":
                Friend previous = friends.get(row[1]);
                Friend current = new Friend(row);
                if (previous != null && previous.name.equals(current.name)
                        && previous.username.equals(current.username) && previous.status.equals(current.status)
                        && previous.activity.equals(current.activity)) current = previous;
                pendingFriends.put(row[1], current);
                return false;
            case "friendUpdate":
                refreshAt = Math.min(refreshAt, SystemClock.elapsedRealtime() + 1000);
                return false;
            default:
                return false;
        }
    }

    private void notifyPage() {
        if (observer != null) observer.run();
    }

    private void stop() {
        main.removeCallbacks(tick);
        if (loaded) DiscordSocial.send(99, 0, "");
        DiscordAuthorization.clear(activity, true);
        running = false;
        loaded = false;
        if (lease != null) {
            lease.close();
            lease = null;
        }
        state = -1;
        account = "";
        pendingFriends = new LinkedHashMap<>();
        friends = new LinkedHashMap<>();
    }
}
