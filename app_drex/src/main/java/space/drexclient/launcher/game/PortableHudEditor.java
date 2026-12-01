package space.drexclient.launcher.game;

import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.Date;
import java.util.Properties;

import git.artdeell.drexexec.DrexExec;
import space.drexclient.launcher.CallbackBridge;
import space.drexclient.launcher.instances.Instance;

final class PortableHudEditor {
    private final GameActivity activity;
    private final SharedPreferences prefs;
    private final TextView readout;
    private final FrameLayout root;
    private final String prefix;
    private long previousTime, previousFrames;
    private boolean visibleInGame;
    private static final int[] CORNERS = {Gravity.TOP | Gravity.START, Gravity.TOP | Gravity.END,
            Gravity.BOTTOM | Gravity.START, Gravity.BOTTOM | Gravity.END};

    PortableHudEditor(GameActivity activity, Instance instance) {
        this.activity = activity;
        prefix = instance.getGameDirectory().getAbsolutePath() + "/";
        prefs = activity.getSharedPreferences("drex-portable-hud", 0);
        Properties modules = new Properties();
        File file = new File(instance.getGameDirectory(), "config/drexclient/menu/modules.properties");
        int key = 344;
        if (file.isFile()) {
            try (FileInputStream in = new FileInputStream(file)) {
                modules.load(in);
                key = Integer.parseInt(modules.getProperty("key", "344"));
            } catch (IOException | IllegalArgumentException ignored) { }
        }
        GameActivity.setSavedEditorKey(key);
        readout = new TextView(activity);
        readout.setTextColor(0xfffafafa);
        readout.setBackgroundColor(0xbb211c23);
        readout.setPadding(dp(6), dp(3), dp(6), dp(3));
        readout.setTextSize(13);
        readout.setVisibility(View.GONE);
        readout.setSingleLine(true);
        readout.setEllipsize(android.text.TextUtils.TruncateAt.END);
        root = activity.findViewById(android.R.id.content);
        root.addView(readout, layout());
        root.addOnLayoutChangeListener((view,l,t,r,b,ol,ot,or,ob) -> {
            if (r-l != or-ol || b-t != ob-ot) readout.post(() -> readout.setLayoutParams(layout()));
        });
    }

    private int dp(int value) {
        return Math.round(activity.getResources().getDisplayMetrics().density * value);
    }

    private FrameLayout.LayoutParams layout() {
        int position = prefs.getInt(prefix + "corner", 0);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(-2, -2,
                CORNERS[position >= 0 && position < CORNERS.length ? position : 0]);
        int margin = dp(6);
        android.graphics.Rect cut = GameView.cutoutOverlap(root);
        params.setMargins(margin+cut.left,margin+cut.top,margin+cut.right,margin+cut.bottom);
        readout.setMaxWidth(Math.max(1, root.getWidth()-params.leftMargin-params.rightMargin));
        return params;
    }

    void setInGame(boolean active) {
        visibleInGame = active;
        readout.removeCallbacks(refresh);
        readout.setVisibility(View.GONE);
        if (active && (enabled("FPS") || enabled("Clock"))) {
            previousTime = SystemClock.elapsedRealtime();
            previousFrames = DrexExec.presentedFrames();
            readout.postDelayed(refresh, 500);
        }
    }

    private boolean enabled(String name) {
        return prefs.getBoolean(prefix + name, false);
    }

    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            if (!visibleInGame) return;
            long now = SystemClock.elapsedRealtime();
            long frames = DrexExec.presentedFrames();
            if (CallbackBridge.engineHudActive()) {
                readout.setVisibility(View.GONE);
            } else {
                StringBuilder text = new StringBuilder();
                if (enabled("FPS")) text.append(Math.round((frames - previousFrames) * 1000.0 /
                        Math.max(1, now - previousTime))).append(" FPS");
                if (enabled("Clock")) {
                    if (text.length() != 0) text.append("  •  ");
                    text.append(android.text.format.DateFormat.getTimeFormat(activity).format(new Date()));
                }
                readout.setText(text);
                readout.setVisibility(View.VISIBLE);
            }
            previousFrames = frames;
            previousTime = now;
            readout.postDelayed(this, 500);
        }
    };

    AlertDialog createDialog() {
        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(20), dp(6), dp(20), dp(6));
        CheckBox fps = option(panel, "FPS");
        CheckBox clock = option(panel, "Clock");
        Spinner corner = new Spinner(activity);
        ArrayAdapter<String> positions = new ArrayAdapter<>(activity, android.R.layout.simple_spinner_dropdown_item,
                new String[]{"Top left", "Top right", "Bottom left", "Bottom right"});
        corner.setContentDescription("HUD position");
        corner.setAdapter(positions);
        corner.setSelection(prefs.getInt(prefix + "corner", 0));
        panel.addView(corner);
        return new AlertDialog.Builder(activity).setTitle("Drex Settings • HUD")
                .setView(panel).setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton("Save", (d, w) -> {
                    prefs.edit().putBoolean(prefix + "FPS", fps.isChecked())
                            .putBoolean(prefix + "Clock", clock.isChecked())
                            .putInt(prefix + "corner", corner.getSelectedItemPosition()).apply();
                    readout.setLayoutParams(layout());
                    setInGame(visibleInGame);
                }).create();
    }

    private CheckBox option(ViewGroup parent, String name) {
        CheckBox box = new CheckBox(activity);
        box.setText(name);
        box.setChecked(enabled(name));
        parent.addView(box);
        return box;
    }
}
