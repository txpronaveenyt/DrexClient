package space.drexclient.launcher.fragments;

import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;

import org.json.JSONObject;

import java.io.IOException;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import space.drexclient.launcher.assistant.DrexAssistant;
import space.drexclient.launcher.game.renderer.GameRenderer;
import space.drexclient.launcher.game.renderer.RenderSpec;
import space.drexclient.launcher.instances.Instance;
import space.drexclient.launcher.instances.Instances;
import space.drexclient.launcher.performance.PerformanceReport;
import space.drexclient.launcher.prefs.LauncherPreferences;
import space.drexclient.launcher.ui.Vault;
import space.drexclient.launcher.utils.GpuUtils;

public final class DevicePerformanceFragment extends Fragment {
    private Runnable refreshPerformance;

    @Override
    public void onResume() {
        super.onResume();
        if (refreshPerformance != null) refreshPerformance.run();
    }

    @Override
    public void onDestroyView() {
        refreshPerformance = null;
        super.onDestroyView();
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup parent, Bundle state) {
        Context context = inflater.getContext();
        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        LinearLayout page = Vault.column(context);
        Vault.padding(page, 16, 12, 16, 16);
        scroll.addView(page, -1, -2);
        page.addView(Vault.text(context, "Device performance", 25, Vault.WHITE, true));

        List<Instance> profiles;
        try {
            profiles = Instances.loadAllInstances();
        } catch (IOException e) {
            page.addView(Vault.text(context, "Could not load profiles", 14, Vault.MUTED, false));
            return scroll;
        }
        if (profiles.isEmpty()) {
            page.addView(Vault.text(context, "Create a profile in Library to track its performance.", 14, Vault.MUTED, false));
            return scroll;
        }

        Instance selected = Instances.loadSelectedInstance();
        List<String> names = new ArrayList<>();
        int selection = 0;
        for (int i = 0; i < profiles.size(); i++) {
            Instance profile = profiles.get(i);
            names.add(profile.name == null ? profile.versionId : profile.name + "  ·  " + profile.versionId);
            if (selected != null && selected.getProfileFile("").equals(profile.getProfileFile(""))) selection = i;
        }
        LinearLayout picker = card(page);
        picker.addView(Vault.text(context, "Profile", 12, Vault.MUTED, true));
        Spinner spinner = new Spinner(context, Spinner.MODE_DROPDOWN);
        spinner.setContentDescription("Performance profile");
        ArrayAdapter<String> adapter = new ArrayAdapter<>(context, android.R.layout.simple_spinner_item, names);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        spinner.setMinimumHeight(Vault.dp(context, 42));
        picker.addView(spinner, -1, -2);

        LinearLayout content = Vault.column(context);
        page.addView(content, -1, -2);
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> view, View item, int position, long id) {
                render(content, profiles.get(position));
            }
            @Override public void onNothingSelected(AdapterView<?> view) { }
        });
        spinner.setSelection(selection);
        refreshPerformance = () -> {
            int position = spinner.getSelectedItemPosition();
            if (position >= 0 && position < profiles.size()) render(content, profiles.get(position));
        };
        return scroll;
    }

    private void render(LinearLayout parent, Instance profile) {
        parent.removeAllViews();
        Context context = parent.getContext();
        JSONObject stats = PerformanceReport.read(profile);
        boolean recorded = stats.optLong("activeMs") > 0;
        int scale = Math.round(LauncherPreferences.PREF_SCALE_FACTOR * 100);
        boolean sameSetup = profile.versionId.equals(stats.optString("profileVersion"))
                && profile.getLaunchRenderer().equals(stats.optString("configuredRenderer"))
                && scale == stats.optInt("resolution")
                && LauncherPreferences.PREF_RAM_ALLOCATION == stats.optInt("allocation")
                && !stats.optBoolean("mixed");

        LinearLayout estimate = card(parent);
        estimate.addView(Vault.text(context, "Expected FPS", 14, Vault.MUTED, true));
        boolean calibrated = recorded && sameSetup && stats.optLong("activeMs") >= 10000;
        estimate.addView(Vault.text(context,
                calibrated ? "Around " + number(stats, "fps", " FPS") : "Needs a gameplay sample",
                25, Vault.RED, true));
        String estimateHelp = "Play this profile for at least 10 seconds with the same renderer and resolution.";
        if (calibrated) estimateHelp = "Based on the last session. Worlds, mods, shaders and FPS caps affect performance.";
        estimate.addView(Vault.text(context, estimateHelp, 12, Vault.MUTED, false));

        LinearLayout session = card(parent);
        session.addView(Vault.text(context, "Last gameplay session", 16, Vault.WHITE, true));
        if (recorded) {
            String when = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                    .format(new Date(stats.optLong("startedAt")));
            session.addView(Vault.text(context, when + "  ·  " + duration(stats.optLong("activeMs"))
                    + " active", 12, Vault.MUTED, false));
            metricRow(session, "Average FPS", number(stats, "fps", " FPS"),
                    "Highest FPS", number(stats, "peakFps", " FPS"));
            metricRow(session, "Lowest FPS", number(stats, "lowFps", " FPS"),
                    "Avg frame time", number(stats, "frameMs", " ms"));
            metricRow(session, "Avg game RAM", number(stats, "ram", " MiB"),
                    "Peak game RAM", number(stats, "peakRam", " MiB"));
            metricRow(session, "Avg game CPU", number(stats, "cpu", "%"),
                    "Peak game CPU", number(stats, "peakCpu", "%"));
            String settings = stats.optString("version") + "  ·  " + stats.optString("renderer")
                    + "  ·  " + stats.optInt("resolution") + "% resolution";
            if (stats.optBoolean("mixed")) settings += "  ·  Settings changed during play";
            session.addView(Vault.text(context, settings, 12, Vault.MUTED, false));
            TextView caption = Vault.text(context,
                    "FPS peaks use roughly one-second samples. RAM is game process PSS. CPU is the game's share of all cores.",
                    12, Vault.MUTED, false);
            Vault.padding(caption, 0, 6, 0, 0);
            session.addView(caption);
        } else {
            session.addView(Vault.text(context, "Open a world or join a server to record your first session.",
                    13, Vault.MUTED, false));
        }

        DrexAssistant.Device device = DrexAssistant.device(context, profile);
        LinearLayout hardware = card(parent);
        hardware.addView(Vault.text(context, "This device", 16, Vault.WHITE, true));
        hardware.addView(Vault.text(context, Build.MANUFACTURER + " " + Build.MODEL + "  ·  Android "
                + Build.VERSION.RELEASE, 12, Vault.MUTED, false));
        metricRow(hardware, "Processor", device.processor + " · " + device.threads + " cores",
                "Available RAM", device.availableRam + " / " + device.totalRam + " MiB");
        metricRow(hardware, "Free storage", String.format(Locale.getDefault(), "%.1f GiB", device.storage / 1024.0),
                "Allocated Java RAM", LauncherPreferences.PREF_RAM_ALLOCATION + " MiB");
        RenderSpec renderer = GameRenderer.getKnownRenderer(profile.getLaunchRenderer());
        metricRow(hardware, "Profile renderer", renderer == null ? profile.getLaunchRenderer() : renderer.name(),
                "Game resolution", scale + "%");
        WindowManager window = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        String refreshRate = window == null ? "—"
                : Math.round(window.getDefaultDisplay().getRefreshRate()) + " Hz";
        metricRow(hardware, "Graphics device", GpuUtils.getGlInfo().renderer,
                "Display refresh rate", refreshRate);
    }

    private static LinearLayout card(LinearLayout parent) {
        Context context = parent.getContext();
        LinearLayout card = Vault.column(context);
        card.setBackground(Vault.surface(context, Vault.SURFACE, Vault.BORDER, 12));
        Vault.padding(card, 12, 10, 12, 10);
        LinearLayout.LayoutParams bounds = new LinearLayout.LayoutParams(-1, -2);
        bounds.topMargin = Vault.dp(context, 9);
        parent.addView(card, bounds);
        return card;
    }

    private static void metricRow(LinearLayout section, String first, String firstValue,
                                  String second, String secondValue) {
        LinearLayout row = Vault.row(section.getContext());
        Vault.padding(row, 0, 8, 0, 7);
        metric(row, first, firstValue);
        metric(row, second, secondValue);
        section.addView(row, -1, -2);
    }

    private static void metric(LinearLayout row, String label, String value) {
        Context context = row.getContext();
        LinearLayout item = Vault.column(context);
        Vault.padding(item, 0, 0, 8, 0);
        item.addView(Vault.text(context, label, 11, Vault.MUTED, false));
        item.addView(Vault.text(context, value, 17, Vault.WHITE, true));
        row.addView(item, new LinearLayout.LayoutParams(0, -2, 1));
    }

    private static String number(JSONObject report, String key, String suffix) {
        double value = report.optDouble(key, Double.NaN);
        return Double.isNaN(value) || Double.isInfinite(value) ? "—"
                : String.format(Locale.getDefault(), "%.1f%s", value, suffix);
    }

    private static String duration(long ms) {
        long seconds = ms / 1000;
        return seconds < 60 ? seconds + " s" : (seconds / 60) + " min " + (seconds % 60) + " s";
    }
}
