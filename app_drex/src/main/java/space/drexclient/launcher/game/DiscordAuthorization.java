package space.drexclient.launcher.game;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;

import com.discord.socialsdk.AuthenticationActivity;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.UUID;

import android.util.AtomicFile;

/** Routes the Social SDK callback to the process that started the PKCE flow. */
public final class DiscordAuthorization extends Activity {
    private static final String SCHEME = "discord-1575432013152780359";
    private static final long MAX_AGE_MS = 10 * 60 * 1000;

    static String begin(Context context, boolean launcher) throws IOException {
        String state = UUID.randomUUID().toString();
        AtomicFile pending = pending(context, launcher);
        FileOutputStream output = pending.startWrite();
        try {
            DataOutputStream data = new DataOutputStream(output);
            data.writeLong(SystemClock.elapsedRealtime());
            data.writeUTF(state);
            data.flush();
            pending.finishWrite(output);
        } catch (IOException failure) {
            pending.failWrite(output);
            throw failure;
        }
        return state;
    }

    static void clear(Context context, boolean launcher) {
        pending(context, launcher).delete();
    }

    private static AtomicFile pending(Context context, boolean launcher) {
        return new AtomicFile(new File(context.getNoBackupFilesDir(),
                launcher ? "discord-launcher-auth" : "discord-game-auth"));
    }

    private boolean expected(String state, boolean launcher) {
        try (DataInputStream data = new DataInputStream(pending(this, launcher).openRead())) {
            long age = SystemClock.elapsedRealtime() - data.readLong();
            return age >= 0 && age <= MAX_AGE_MS && data.readUTF().equals(state);
        } catch (IOException invalid) {
            return false;
        }
    }

    public static Intent routeLauncherRequest(Context context, Intent original) {
        if (original.getComponent() == null || original.getData() == null
                || !context.getPackageName().equals(original.getComponent().getPackageName())
                || !AuthenticationActivity.class.getName().equals(original.getComponent().getClassName())) {
            return original;
        }
        return new Intent(original).setClass(context, LauncherAuthentication.class);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Uri uri = getIntent().getData();
        if (uri != null && uri.isHierarchical() && SCHEME.equals(uri.getScheme())
                && "/authorize/callback".equals(uri.getPath()) && uri.getAuthority() == null) {
            String nonce = uri.getQueryParameter("state");
            Class<? extends Activity> destination = null;
            if (nonce != null && nonce.length() == 36) {
                if (expected(nonce, true)) destination = LauncherAuthentication.class;
                else if (expected(nonce, false)) destination = AuthenticationActivity.class;
            }
            if (destination != null) {
                startActivity(new Intent(this, destination).setData(uri)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
            }
        }
        finish();
    }

    public static final class LauncherAuthentication extends AuthenticationActivity { }
}
