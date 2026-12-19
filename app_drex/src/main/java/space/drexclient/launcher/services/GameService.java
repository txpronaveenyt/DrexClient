package space.drexclient.launcher.services;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.Process;
import android.os.RemoteException;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import space.drexclient.launcher.game.GameActivity;

import space.drexclient.launcher.R;
import space.drexclient.launcher.Tools;
import space.drexclient.launcher.utils.NotificationUtils;

public class GameService extends Service {
    public static final String EXTRA_GAME_PROCESS = "game_process";
    public static final int MSG_TERMINATE = 1;
    private final Binder mReadyBinder = new Binder();
    private final Handler mMainHandler = new Handler(Looper.getMainLooper());
    private Messenger mGameProcess;
    private IBinder.DeathRecipient mGameDeath;

    @Override
    public void onCreate() {
        Tools.buildNotificationChannel(getApplicationContext());
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if(intent != null && intent.getBooleanExtra("kill", false)) {
            terminateGame();
            return START_NOT_STICKY;
        }
        boolean gameIsAlive = intent == null || watchGameProcess(intent.getParcelableExtra(EXTRA_GAME_PROCESS));
        Intent killIntent = new Intent(getApplicationContext(), GameService.class);
        killIntent.putExtra("kill", true);
        PendingIntent pendingKillIntent = PendingIntent.getService(this, NotificationUtils.PENDINGINTENT_CODE_KILL_GAME_SERVICE
                , killIntent, Build.VERSION.SDK_INT >=23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent contentIntent = PendingIntent.getActivity(this, 0,
                new Intent(this, GameActivity.class).setFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
                 PendingIntent.FLAG_IMMUTABLE);

        NotificationCompat.Builder notificationBuilder = new NotificationCompat.Builder(this, "channel_id")
                .setContentTitle(getString(R.string.drex_name))
                .setContentText(getString(R.string.notification_game_runs))
                .setContentIntent(contentIntent)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel,  getString(R.string.notification_terminate), pendingKillIntent)
                .setSmallIcon(R.drawable.notif_icon)
                .setNotificationSilent();

        Notification notification = notificationBuilder.build();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NotificationUtils.NOTIFICATION_ID_GAME_SERVICE, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MANIFEST);
        } else {
            startForeground(NotificationUtils.NOTIFICATION_ID_GAME_SERVICE, notification);
        }
        if (!gameIsAlive) stopSelf(startId);
        return START_NOT_STICKY; // non-sticky so android wont try restarting the game after the user uses the "Quit" button
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        terminateGame();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return mReadyBinder;
    }

    private boolean watchGameProcess(@Nullable Messenger process) {
        if (process == null || process.equals(mGameProcess)) return true;
        clearGameProcess();
        IBinder binder = process.getBinder();
        IBinder.DeathRecipient death = () -> mMainHandler.post(() -> {
            if (process.equals(mGameProcess)) stopSelf();
        });
        try {
            binder.linkToDeath(death, 0);
        } catch (RemoteException alreadyGone) {
            return false;
        }
        mGameProcess = process;
        mGameDeath = death;
        return true;
    }

    private void clearGameProcess() {
        if (mGameProcess != null) mGameProcess.getBinder().unlinkToDeath(mGameDeath, 0);
        mGameProcess = null;
        mGameDeath = null;
    }

    private void terminateGame() {
        stopSelf();
        if (mGameProcess == null) {
            Process.killProcess(Process.myPid());
            return;
        }
        try {
            mGameProcess.send(Message.obtain(null, MSG_TERMINATE));
        } catch (RemoteException alreadyGone) {
            // The game process has already exited.
        }
    }

    @Override
    public void onDestroy() {
        clearGameProcess();
        super.onDestroy();
    }
}
