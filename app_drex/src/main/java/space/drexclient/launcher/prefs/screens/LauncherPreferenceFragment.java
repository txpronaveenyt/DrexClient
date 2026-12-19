package space.drexclient.launcher.prefs.screens;


import android.Manifest;
import android.app.Activity;
import android.content.SharedPreferences;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.SwitchCompat;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceGroup;
import androidx.preference.SeekBarPreference;

import space.drexclient.launcher.LauncherActivity;
import space.drexclient.launcher.R;
import space.drexclient.launcher.DiscordPresence;
import space.drexclient.launcher.Tools;
import space.drexclient.launcher.prefs.BackButtonPreference;
import space.drexclient.launcher.ui.Vault;
import space.drexclient.launcher.prefs.LauncherPreferences;
import android.widget.Toast;

/**
 * Preference for the main screen, any sub-screen should inherit this class for consistent behavior,
 * overriding only onCreatePreferences
 */
public class LauncherPreferenceFragment extends PreferenceFragmentCompat implements SharedPreferences.OnSharedPreferenceChangeListener {
    protected Runnable mVisibilityUpdater = () -> {};

    private enum Section {
        DISPLAY("Graphics", "Renderer and viewport", R.drawable.ic_px_image, LauncherPreferenceVideoFragment.class),
        INPUT("Controls", "Touch, mouse and gamepad", R.drawable.ic_px_gamepad, LauncherPreferenceControlFragment.class),
        MEMORY("Java runtime", "Memory, Java and JVM options", R.drawable.ic_px_java, LauncherPreferenceJavaFragment.class),
        SYSTEM("Game files", "Updates and integrity checks", R.drawable.ic_px_alt_sliders, LauncherPreferenceMiscellaneousFragment.class),
        LABS("Labs", "Experimental performance options", R.drawable.ic_px_experiment, LauncherPreferenceExperimentalFragment.class);

        final String name;
        final String summary;
        final int icon;
        final Class<? extends LauncherPreferenceFragment> screen;

        Section(String name, String summary, int icon, Class<? extends LauncherPreferenceFragment> screen) {
            this.name = name;
            this.summary = summary;
            this.icon = icon;
            this.screen = screen;
        }

        String value() {
            switch (this) {
                case DISPLAY:
                    return Math.round(LauncherPreferences.PREF_SCALE_FACTOR * 100) + "% resolution";
                case INPUT:
                    return LauncherPreferences.PREF_BUTTONSIZE + "% touch scale";
                case MEMORY:
                    return LauncherPreferences.PREF_RAM_ALLOCATION + " MB allocated";
                default:
                    return summary;
            }
        }
    }

    @Override
    public View onCreateView(@NonNull android.view.LayoutInflater inflater,
                             @Nullable ViewGroup parent, @Nullable Bundle state) {
        Context c = requireContext();
        Section selected = null;
        for (Section section : Section.values()) {
            if (section.screen == getClass()) selected = section;
        }

        configureRows(getPreferenceScreen(), selected == null);
        View preferences = super.onCreateView(inflater, parent, state);
        LinearLayout page = Vault.column(c);
        page.setBackgroundColor(Vault.BACKGROUND);
        Vault.padding(page, 13, 10, 13, 8);

        LinearLayout header = Vault.row(c);
        if (selected != null) {
            Button back = Vault.button(c, "‹", false, v -> Tools.removeCurrentFragment(requireActivity()));
            back.setContentDescription("Back to settings");
            header.addView(back, new LinearLayout.LayoutParams(Vault.dp(c, 42), Vault.dp(c, 37)));
        }
        TextView title = Vault.text(c, selected == null ? "Drex Settings" : selected.name, 26, Vault.WHITE, true);
        if (selected != null) Vault.padding(title, 10, 0, 0, 0);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        if (selected == null) {
            header.addView(Vault.button(c, "Device performance", false, v ->
                    Tools.swapFragment(requireActivity(),
                            space.drexclient.launcher.fragments.DevicePerformanceFragment.class,
                            "drexDevice", null)));
        }
        page.addView(header);

        boolean wide = getResources().getConfiguration().screenWidthDp >= 550;
        LinearLayout workspace = wide ? Vault.row(c) : Vault.column(c);
        workspace.setGravity(android.view.Gravity.TOP);
        Vault.padding(workspace, 0, 9, 0, 0);
        page.addView(workspace, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout rail = wide ? Vault.column(c) : Vault.row(c);
        Vault.padding(rail, 0, 0, wide ? 8 : 0, wide ? 0 : 6);
        if (wide) {
            android.widget.ScrollView scroll = new android.widget.ScrollView(c);
            scroll.setFillViewport(true);
            scroll.addView(rail);
            workspace.addView(scroll, new LinearLayout.LayoutParams(Vault.dp(c, 170), -1));
        } else {
            android.widget.HorizontalScrollView scroll = new android.widget.HorizontalScrollView(c);
            scroll.setHorizontalScrollBarEnabled(false);
            scroll.addView(rail);
            workspace.addView(scroll, new LinearLayout.LayoutParams(-1, -2));
        }
        for (Section section : Section.values()) {
            boolean active = selected == section;
            LinearLayout card = Vault.row(c);
            card.setBackground(Vault.ripple(c, active, false));
            Vault.padding(card, 8, 5, 8, 5);
            android.widget.ImageView icon = Vault.image(c, section.icon, android.widget.ImageView.ScaleType.FIT_CENTER);
            icon.setColorFilter(active ? Vault.RED : Vault.MUTED);
            card.addView(icon, new LinearLayout.LayoutParams(Vault.dp(c, 21), Vault.dp(c, 21)));
            LinearLayout copy = Vault.column(c);
            Vault.padding(copy, 8, 0, 0, 0);
            copy.addView(Vault.text(c, section.name, 13, Vault.WHITE, true));
            if (wide) copy.addView(Vault.text(c, section.value(), 10, Vault.MUTED, false));
            card.addView(copy);
            card.setSelected(active);
            card.setFocusable(true);
            card.setContentDescription(section.name + ", " + section.summary);
            card.setOnClickListener(v -> {
                if (active) return;
                LauncherActivity host = getLauncherActivity();
                if (getClass() != LauncherPreferenceFragment.class) {
                    getParentFragmentManager().popBackStackImmediate();
                }
                Tools.swapFragment(host, section.screen, section.screen.getName(), null);
            });
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(wide ? -1 : -2,
                    Vault.dp(c, wide ? 46 : 40));
            if (wide) size.bottomMargin = Vault.dp(c, 5);
            else size.setMarginEnd(Vault.dp(c, 5));
            rail.addView(card, size);
        }

        LinearLayout details = Vault.column(c);
        details.setBackground(Vault.surface(c, 0xff1b141c, Vault.BORDER, 13));
        Vault.padding(details, 10, 7, 10, 4);
        workspace.addView(details, wide ? new LinearLayout.LayoutParams(0, -1, 1) :
                new LinearLayout.LayoutParams(-1, 0, 1));
        if (selected == null) {
            details.addView(Vault.text(c, "Launcher preferences", 16, Vault.WHITE, true));
            details.addView(discordPresenceRow(c), -1, -2);
        } else {
            TextView caption = Vault.text(c, selected.summary, 12, Vault.MUTED, false);
            Vault.padding(caption, 3, 1, 3, 5);
            details.addView(caption);
        }
        FrameLayout settingsList = new FrameLayout(c);
        settingsList.addView(preferences, new FrameLayout.LayoutParams(-1, -1));
        details.addView(settingsList, new LinearLayout.LayoutParams(-1, 0, 1));
        return page;
    }

    private View discordPresenceRow(Context context) {
        LinearLayout card = Vault.row(context);
        card.setBackground(Vault.surface(context, 0xff2b1927, 0xff69404f, 13));
        Vault.padding(card, 9, 6, 8, 6);
        LinearLayout.LayoutParams positions = new LinearLayout.LayoutParams(-1, -2);
        positions.topMargin = Vault.dp(context, 6);
        positions.bottomMargin = Vault.dp(context, 5);
        card.setLayoutParams(positions);

        ImageView icon = Vault.image(context, R.drawable.ic_discord, ImageView.ScaleType.FIT_CENTER);
        icon.setBackground(Vault.surface(context, 0xff3b2135, 0xff70475d, 8));
        Vault.padding(icon, 6, 6, 6, 6);
        card.addView(icon, new LinearLayout.LayoutParams(Vault.dp(context, 32), Vault.dp(context, 32)));
        LinearLayout copy = Vault.column(context);
        Vault.padding(copy, 8, 0, 8, 0);
        copy.addView(Vault.text(context, "Discord Rich Presence", 13, Vault.WHITE, true));
        TextView status = Vault.text(context, "", 11, Vault.MUTED, false);
        copy.addView(status);
        card.addView(copy, new LinearLayout.LayoutParams(0, -2, 1));

        SwitchCompat toggle = new SwitchCompat(context);
        toggle.setContentDescription("Discord Rich Presence");
        toggle.setShowText(false);
        toggle.setSplitTrack(false);
        toggle.setSwitchMinWidth(Vault.dp(context, 50));
        toggle.setThumbTintList(null);
        toggle.setTrackTintList(null);
        toggle.setThumbDrawable(presenceDrawables(context, true));
        toggle.setTrackDrawable(presenceDrawables(context, false));
        card.addView(toggle, new LinearLayout.LayoutParams(Vault.dp(context, 54), Vault.dp(context, 44)));

        Runnable sync = () -> {
            boolean enabled = DiscordPresence.enabled(context);
            toggle.setChecked(enabled);
            status.setText(enabled ? "On · Activity is visible on Discord" : "Off · Activity is hidden");
            status.setTextColor(enabled ? 0xffff9ab6 : Vault.MUTED);
        };
        sync.run();
        toggle.setOnClickListener(view -> {
            boolean requested = toggle.isChecked();
            sync.run();
            if (!requested) {
                changePresence(context, false, sync);
                return;
            }
            new AlertDialog.Builder(context)
                    .setTitle("Enable Discord Rich Presence?")
                    .setMessage("Discord Rich Presence may use 100–200 MB of extra RAM while it runs.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Enable", (dialog, button) -> changePresence(context, true, sync))
                    .show();
        });
        card.setOnClickListener(view -> toggle.performClick());
        return card;
    }

    private static StateListDrawable presenceDrawables(Context context, boolean thumb) {
        StateListDrawable states = new StateListDrawable();
        for (boolean active : new boolean[]{true, false}) {
            int fill = thumb ? (active ? 0xffffedf4 : 0xffccaaba) : (active ? 0xffbb325d : 0xff4a3443);
            int border = thumb ? (active ? 0xffff86ab : 0xff825e72) : (active ? 0xffff729a : 0xff755264);
            GradientDrawable shape = Vault.surface(context, fill, border, thumb ? 11 : 13);
            shape.setSize(Vault.dp(context, thumb ? 23 : 50), Vault.dp(context, thumb ? 23 : 24));
            states.addState(active ? new int[]{android.R.attr.state_checked} : new int[0], shape);
        }
        return states;
    }

    private void changePresence(Context context, boolean enabled, Runnable sync) {
        if (!DiscordPresence.setEnabled(requireActivity(), enabled)) {
            Toast.makeText(context, "Could not save Discord preference", Toast.LENGTH_SHORT).show();
        }
        sync.run();
    }

    private void configureRows(PreferenceGroup group, boolean root) {
        for (int i = 0; i < group.getPreferenceCount(); i++) {
            Preference pref = group.getPreference(i);
            if (pref instanceof BackButtonPreference || (root && pref.getFragment() != null)) {
                pref.setVisible(false);
            } else if (pref instanceof PreferenceCategory) {
                if (root) pref.setTitle("Community");
                configureRows((PreferenceGroup) pref, root);
            } else if (!(pref instanceof PreferenceGroup) && !(pref instanceof SeekBarPreference)) {
                pref.setLayoutResource(R.layout.drex_pref_item);
            }
        }
    }

    @Override
    public void onCreatePreferences(Bundle b, String str) {
        mVisibilityUpdater = this::updateVisibility;
        addPreferencesFromResource(R.xml.pref_main);
        setupNotificationRequestPreference();
    }

    private void updateVisibility(){
        requirePreference("notification_permission_request").setVisible(!getLauncherActivity().checkForPermission(33, Manifest.permission.POST_NOTIFICATIONS));
    }

    private void setupNotificationRequestPreference() {
        Preference mRequestNotificationPermissionPreference = requirePreference("notification_permission_request");
        Activity activity = getActivity();
        if(activity instanceof LauncherActivity) {
            mRequestNotificationPermissionPreference.setOnPreferenceClickListener(preference -> {
                ((LauncherActivity) activity).askForPermission(33, Manifest.permission.POST_NOTIFICATIONS);
                return true;
            });
        }else{
            mRequestNotificationPermissionPreference.setVisible(false);
        }
        updateVisibility();
    }

    @Override
    public void onResume() {
        super.onResume();
        SharedPreferences sharedPreferences = getPreferenceManager().getSharedPreferences();
        if(sharedPreferences != null) sharedPreferences.registerOnSharedPreferenceChangeListener(this);
        mVisibilityUpdater.run();
    }

    @Override
    public void onPause() {
        SharedPreferences sharedPreferences = getPreferenceManager().getSharedPreferences();
        if(sharedPreferences != null) sharedPreferences.unregisterOnSharedPreferenceChangeListener(this);
        super.onPause();
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences p, String s) {
        LauncherPreferences.loadPreferences(getContext());
    }

    protected Preference requirePreference(CharSequence key) {
        Preference preference = findPreference(key);
        if(preference != null) return preference;
        throw new IllegalStateException("Preference "+key+" is null");
    }
    @SuppressWarnings("unchecked")
    protected <T extends Preference> T requirePreference(CharSequence key, Class<T> preferenceClass) {
        Preference preference = requirePreference(key);
        if(preferenceClass.isInstance(preference)) return (T)preference;
        throw new IllegalStateException("Preference "+key+" is not an instance of "+preferenceClass.getSimpleName());
    }
    protected LauncherActivity getLauncherActivity(){
        return ((LauncherActivity) getActivity());
    }
}
