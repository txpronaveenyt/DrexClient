package space.drexclient.launcher.game;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import java.util.ArrayDeque;
import space.drexclient.launcher.R;
import space.drexclient.launcher.ui.Vault;

final class DiscordAlerts {
    static final String TAB = "space.drexclient.discord.tab";
    static final String TARGET = "space.drexclient.discord.target";
    private static final String CHANNEL = "drex_discord_events";
    private static final String TAG = "DrexDiscord";
    private final GameActivity game;
    private final FrameLayout root;
    private final ImageButton shortcut;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ArrayDeque<Alert> pending = new ArrayDeque<>();
    private LinearLayout card;
    private boolean foreground;
    private int nextId;
    private final Runnable dismiss = this::next;

    DiscordAlerts(GameActivity game) {
        this.game = game;
        root = game.findViewById(R.id.content_frame);
        shortcut = new ImageButton(game);
        shortcut.setImageResource(R.drawable.ic_discord);
        shortcut.setContentDescription("Open Discord Hub");
        shortcut.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE);
        shortcut.setColorFilter(Vault.WHITE);
        shortcut.setBackground(Vault.ripple(game, true, false));
        Vault.padding(shortcut, 10, 10, 10, 10);
        shortcut.setElevation(dp(13));
        shortcut.setVisibility(View.GONE);
        shortcut.setOnClickListener(v -> game.socialHub.open(1));
        root.addView(shortcut, new FrameLayout.LayoutParams(dp(44), dp(44), Gravity.TOP | Gravity.RIGHT));
        position();
        root.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> position());
    }

    private int dp(int value) { return Vault.dp(game, value); }

    void setForeground(boolean visible) {
        foreground = visible;
        if (visible) position();
        else clearCards();
    }

    void setShortcutVisible(boolean visible) {
        shortcut.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (visible) position();
    }

    private void position() {
        Rect cut = GameView.cutoutOverlap(root);
        FrameLayout.LayoutParams buttonParams = (FrameLayout.LayoutParams) shortcut.getLayoutParams();
        int top = cut.top + dp(8), right = cut.right + dp(8);
        if (buttonParams.topMargin != top || buttonParams.rightMargin != right) {
            buttonParams.topMargin = top;
            buttonParams.rightMargin = right;
            shortcut.setLayoutParams(buttonParams);
        }
        if (card != null) {
            FrameLayout.LayoutParams cardParams = (FrameLayout.LayoutParams) card.getLayoutParams();
            int cardTop = cut.top + dp(58);
            if (cardParams.topMargin != cardTop || cardParams.rightMargin != right) {
                cardParams.topMargin = cardTop;
                cardParams.rightMargin = right;
                card.setLayoutParams(cardParams);
            }
        }
    }

    void show(String title, String text, int tab, long target, boolean systemAllowed) {
        Alert alert = new Alert(title, text, tab, target);
        if (!foreground) {
            if (systemAllowed) system(alert);
            return;
        }
        if (pending.size() == 5) pending.removeFirst();
        pending.addLast(alert);
        if (card == null) next();
    }

    private void next() {
        main.removeCallbacks(dismiss);
        if (card != null) root.removeView(card);
        card = null;
        Alert alert = pending.pollFirst();
        if (alert == null || !foreground) return;
        card = Vault.column(game);
        card.setElevation(dp(14));
        Vault.padding(card, 12, 8, 12, 9);
        card.setBackground(Vault.ripple(game, true, false));
        TextView title = Vault.text(game, alert.title, 13, Vault.RED, true);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(title);
        TextView detail = Vault.text(game, alert.text, 12, Vault.WHITE, false);
        detail.setMaxLines(2);
        detail.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(detail);
        card.setOnClickListener(v -> {
            clearCards();
            game.socialHub.openTarget(alert.tab, alert.target);
        });
        root.addView(card, new FrameLayout.LayoutParams(dp(244), -2, Gravity.TOP | Gravity.RIGHT));
        position();
        main.postDelayed(dismiss, 4400);
    }

    void clearCards() {
        main.removeCallbacks(dismiss);
        pending.clear();
        if (card != null) root.removeView(card);
        card = null;
    }

    boolean hasNotificationPermission() {
        return Build.VERSION.SDK_INT < 33
                || game.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
    }

    private void system(Alert alert) {
        if (!hasNotificationPermission()) return;
        NotificationManagerCompat manager = NotificationManagerCompat.from(game);
        if (!manager.areNotificationsEnabled()) return;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(CHANNEL, "Discord in DrexClient",
                    NotificationManager.IMPORTANCE_DEFAULT);
            manager.createNotificationChannel(channel);
        }
        int id = nextId++ % 20;
        Intent launch = game.discordNotificationIntent(alert.tab, alert.target);
        PendingIntent intent = PendingIntent.getActivity(game, 9300 + id, launch,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder notification = new NotificationCompat.Builder(game, CHANNEL)
                .setSmallIcon(R.drawable.ic_discord)
                .setContentTitle(alert.title)
                .setContentText(alert.target != 0 && alert.tab == 1 ? "Open DrexClient to read the message" : alert.text)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setSilent(alert.tab == 0)
                .setAutoCancel(true)
                .setContentIntent(intent);
        try {
            manager.notify(TAG, id, notification.build());
        } catch (SecurityException ignored) {
            // Android can revoke the permission after the check.
        }
    }

    void clearSystem() {
        NotificationManagerCompat manager = NotificationManagerCompat.from(game);
        for (int id = 0; id < 20; id++) manager.cancel(TAG, id);
    }

    void close() {
        clearCards();
        clearSystem();
    }

    private static final class Alert {
        final String title, text;
        final int tab;
        final long target;
        Alert(String title, String text, int tab, long target) {
            this.title = title;
            this.text = text;
            this.tab = tab;
            this.target = target;
        }
    }
}
