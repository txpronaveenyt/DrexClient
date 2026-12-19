package space.drexclient.launcher.modding;

import android.content.Context;
import android.text.InputType;
import android.widget.EditText;
import androidx.appcompat.app.AlertDialog;
import space.drexclient.launcher.R;

public final class CurseForgeAccess {
    private static volatile String sessionKey = "";
    private CurseForgeAccess() {}

    public static String key(Context context) {
        if (!sessionKey.isEmpty()) return sessionKey;
        String configured = context.getString(R.string.curseforge_api_key).trim();
        return "DUMMY".equals(configured) ? "" : configured;
    }

    public static void request(Context context, Runnable onSaved) {
        EditText input = new EditText(context);
        input.setHint("CurseForge API key");
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        new AlertDialog.Builder(context)
                .setTitle("Connect CurseForge")
                .setMessage("Use your approved CurseForge for Studios key. Drex uses this key for this app session.")
                .setView(input)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton("Connect", (dialog, button) -> {
                    String value = input.getText().toString().trim();
                    if (!value.isEmpty() && value.length() <= 512 && value.matches("[!-~]+")) {
                        sessionKey = value;
                        onSaved.run();
                    }
                }).show();
    }
}
