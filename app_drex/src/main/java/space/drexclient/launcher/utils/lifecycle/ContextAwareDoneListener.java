package space.drexclient.launcher.utils.lifecycle;

import static space.drexclient.launcher.game.GameActivity.INTENT_LAUNCH_CLASSPATH;
import static space.drexclient.launcher.game.GameActivity.INTENT_LAUNCH_ACCOUNT;
import static space.drexclient.launcher.game.GameActivity.INTENT_LAUNCH_VERSION;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;

import space.drexclient.launcher.game.GameActivity;
import space.drexclient.launcher.R;
import space.drexclient.launcher.Tools;
import space.drexclient.launcher.progresskeeper.ProgressKeeper;
import space.drexclient.launcher.tasks.mojson.MoJsonExtras;
import space.drexclient.launcher.utils.NotificationUtils;

import java.io.File;

public class ContextAwareDoneListener implements MoJsonExtras.DoneListener, ContextExecutorTask {
    private final String mErrorString;
    private final String mNormalizedVersionid;
    private final String mAccountId;
    private final String server;
    private File[] classpath;

    public ContextAwareDoneListener(Context baseContext, String versionId, String accountId) {
        this(baseContext, versionId, accountId, null);
    }

    public ContextAwareDoneListener(Context baseContext, String versionId, String accountId, String server) {
        this.server = server;
        this.mErrorString = baseContext.getString(R.string.mc_download_failed);
        this.mNormalizedVersionid = versionId;
        this.mAccountId = accountId;
    }

    private Intent createGameStartIntent(Context context) {
        Intent mainIntent = new Intent(context, GameActivity.class);
        space.drexclient.launcher.DiscordPresence.carrySession(mainIntent);
        mainIntent.putExtra(INTENT_LAUNCH_VERSION, mNormalizedVersionid);
        mainIntent.putExtra(INTENT_LAUNCH_ACCOUNT, mAccountId);
        mainIntent.putExtra(INTENT_LAUNCH_CLASSPATH, classpath);
        if (server != null) mainIntent.putExtra(GameActivity.INTENT_LAUNCH_SERVER, server);
        mainIntent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return mainIntent;
    }

    @Override
    public void onDownloadDone(File[] classpath) {
        this.classpath = classpath;
        ProgressKeeper.waitUntilDone(()->ContextExecutor.execute(this));
    }

    @Override
    public void onDownloadFailed(Throwable throwable) {
        Tools.showErrorRemote(mErrorString, throwable);
    }

    @Override
    public void executeWithActivity(Activity activity) {
        if (activity instanceof space.drexclient.launcher.LauncherActivity) {
            ((space.drexclient.launcher.LauncherActivity) activity)
                    .finishDiscordHandoff(() -> startGame(activity));
        } else {
            startGame(activity);
        }
    }

    private void startGame(Activity activity) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        try {
            Intent gameStartIntent = createGameStartIntent(activity);
            activity.startActivity(gameStartIntent);
            activity.finish();
            android.os.Process.killProcess(android.os.Process.myPid()); //You should kill yourself, NOW!
        } catch (Throwable e) {
            Tools.showError(activity.getBaseContext(), e);
        }
    }

    @Override
    public void executeWithApplication(Context context) {
        Intent gameStartIntent = createGameStartIntent(context);
        // Since the game is a separate process anyway, it does not matter if it gets invoked
        // from somewhere other than the launcher activity.
        // The only problem may arise if the launcher starts doing something when the user starts the notification.
        // So, the notification is automatically removed once there are tasks ongoing in the ProgressKeeper
        NotificationUtils.sendBasicNotification(context,
                R.string.notif_download_finished,
                R.string.notif_download_finished_desc,
                gameStartIntent,
                NotificationUtils.PENDINGINTENT_CODE_GAME_START,
                NotificationUtils.NOTIFICATION_ID_GAME_START
        );
        // You should keep yourself safe, NOW!
        // otherwise android does weird things...
    }
}
