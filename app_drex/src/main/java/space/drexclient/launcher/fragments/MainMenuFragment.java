package space.drexclient.launcher.fragments;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.kdt.mcgui.ProgressLayout;

import java.io.File;
import java.io.IOException;
import java.util.Locale;

import space.drexclient.launcher.CustomControlsActivity;
import space.drexclient.launcher.DrexApplication;
import space.drexclient.launcher.LauncherActivity;
import space.drexclient.launcher.R;
import space.drexclient.launcher.Tools;
import space.drexclient.launcher.contracts.OpenDocumentWithExtension;
import space.drexclient.launcher.extra.ExtraConstants;
import space.drexclient.launcher.extra.ExtraCore;
import space.drexclient.launcher.instances.DisplayInstance;
import space.drexclient.launcher.instances.Instance;
import space.drexclient.launcher.instances.InstanceIconProvider;
import space.drexclient.launcher.instances.Instances;
import space.drexclient.launcher.tasks.mojson.MoJsonExtras;
import space.drexclient.launcher.ui.Vault;
import space.drexclient.launcher.utils.FileUtils;

public class MainMenuFragment extends Fragment {
    public static final String TAG = "MainMenuFragment";
    private static final int[] COVERS = {R.drawable.vault_cover_world, R.drawable.vault_cover_hills,
            R.drawable.vault_cover_explore};
    private boolean library = false;
    private String filter = "All";
    private Instances profiles;
    private int selected;
    private LinearLayout content;
    private String error;
    private int loadSequence;
    private final ActivityResultLauncher<Object> installer = registerForActivityResult(
            new OpenDocumentWithExtension("jar"), uri -> {
                if (uri != null) Tools.launchModInstaller(requireContext(), uri);
            });

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent,
                             @Nullable Bundle saved) {
        if (saved != null) {
            library = saved.getBoolean("library", false);
            filter = saved.getString("filter", "All");
        }
        ScrollView page = new ScrollView(requireContext());
        page.setFillViewport(true);
        content = Vault.column(requireContext());
        Vault.padding(content, 16, 13, 16, 12);
        page.addView(content);
        render();
        return page;
    }

    @Override
    public void onResume() {
        super.onResume();
        ExtraCore.setValue(ExtraConstants.REFRESH_ACCOUNT_SPINNER, true);
        refresh();
    }

    @Override
    public void onDestroyView() {
        content = null;
        super.onDestroyView();
    }

    private void refresh() {
        int sequence = ++loadSequence;
        DrexApplication.sExecutorService.execute(() -> {
            Instances loaded = null;
            try {
                loaded = Instances.loadDisplay();
            } catch (IOException ignored) { }
            Instances result = loaded;
            Tools.runOnUiThread(() -> {
                if (content == null || sequence != loadSequence) return;
                profiles = result;
                error = result == null ? "Could not read profiles." : null;
                if (result != null) selected = result.selectedIndex;
                render();
            });
        });
    }

    public void showLibrary(boolean open) {
        library = open;
        render();
        if (getActivity() instanceof LauncherActivity) {
            ((LauncherActivity) getActivity()).highlightVaultNav(this);
        }
    }

    public boolean isLibrary() { return library; }

    public boolean closeLibrary() {
        if (!library || content == null) return false;
        showLibrary(false);
        return true;
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("library", library);
        state.putString("filter", filter);
    }

    private void versions() {
        Tools.swapFragment(requireActivity(), ProfileTypeSelectFragment.class, ProfileTypeSelectFragment.TAG, null);
    }

    private void settings() {
        Tools.swapFragment(requireActivity(), InstanceEditorFragment.class, InstanceEditorFragment.TAG, null);
    }

    private void select(int index) {
        selected = index;
        Instances.setSelectedInstance(profiles.list.get(index));
        render();
    }

    static String label(DisplayInstance profile) {
        String name = Tools.validOrNullString(profile.name);
        return name == null ? "Minecraft " + version(profile) : name;
    }

    private static String version(DisplayInstance profile) {
        if (profile.versionId == null) return "Select a version";
        String normalized = MoJsonExtras.normalizeVersionId(profile.versionId);
        return (normalized == null ? profile.versionId : normalized).replace('_', ' ');
    }

    private static String loader(DisplayInstance profile) {
        String id = profile.versionId == null ? "" : profile.versionId.toLowerCase(Locale.ROOT);
        for (String name : new String[]{"NeoForge", "Fabric", "Quilt", "Forge", "OptiFine"}) {
            if (id.contains(name.toLowerCase(Locale.ROOT))) return name;
        }
        return "Vanilla";
    }

    private void render() {
        if (content == null) return;
        Context context = content.getContext();
        content.removeAllViews();
        LinearLayout heading = Vault.row(context);
        heading.addView(Vault.header(context, "MINECRAFT JAVA", library ? "Your library." : "Play Minecraft."),
                new LinearLayout.LayoutParams(0, -2, 1));
        heading.addView(Vault.button(context, "+ New profile", false, v -> versions()));
        content.addView(heading);
        if (profiles == null) {
            content.addView(Vault.text(context, error == null ? "Loading profiles…" : error, 14, Vault.MUTED, false));
            if (error != null) content.addView(Vault.button(context, "Retry", false, v -> refresh()));
            return;
        }
        DisplayInstance profile = profiles.list.get(selected);
        if (library) {
            LinearLayout filters = Vault.row(context);
            for (String name : new String[]{"All", "Fabric", "Vanilla"}) {
                View button = Vault.button(context, name, false, v -> {
                    filter = name;
                    render();
                });
                button.setBackground(Vault.ripple(context, filter.equals(name), false));
                LinearLayout.LayoutParams slot = new LinearLayout.LayoutParams(-2, Vault.dp(context, 36));
                slot.setMarginEnd(Vault.dp(context, 5));
                filters.addView(button, slot);
            }
            append(filters, 7);
            gallery(context);
        } else {
            View space = new View(context);
            int availableHeight = getResources().getConfiguration().screenHeightDp;
            content.addView(space, new LinearLayout.LayoutParams(-1, Vault.dp(context,
                    Math.max(26, Math.min(180, availableHeight - 205)))));
        }
        LinearLayout actions = Vault.row(context);
        actions.setBackground(Vault.surface(context, 0xea261623, 0x997d4459, 14));
        Vault.padding(actions, 10, 6, 7, 6);
        LinearLayout info = Vault.column(context);
        info.addView(Vault.line(context, label(profile), 14, Vault.WHITE, true));
        info.addView(Vault.line(context, loader(profile) + "  ·  " + version(profile), 11, Vault.MUTED, false));
        actions.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
        actions.addView(Vault.button(context, "Profile settings", false, v -> settings()));
        LinearLayout.LayoutParams play = new LinearLayout.LayoutParams(-2, -2);
        play.setMarginStart(Vault.dp(context, 6));
        actions.addView(Vault.button(context, "▶  Play", true,
                v -> ExtraCore.setValue(ExtraConstants.LAUNCH_GAME, true)), play);
        append(actions, 9);
        if (!library) addProfileTools(context);
    }

    private void gallery(Context context) {
        int columns = getResources().getConfiguration().screenWidthDp >= 620 ? 3 : 2;
        int matches = 0;
        LinearLayout row = null;
        for (int index = 0; index < profiles.list.size(); index++) {
            DisplayInstance profile = profiles.list.get(index);
            if (!filter.equals("All") && !filter.equals(loader(profile))) continue;
            if (matches % columns == 0) {
                row = Vault.row(context);
                row.setGravity(Gravity.TOP);
                row.setWeightSum(columns);
                append(row, 7);
            }
            LinearLayout.LayoutParams cell = new LinearLayout.LayoutParams(0, -2, 1);
            cell.setMarginEnd(Vault.dp(context, 6));
            row.addView(card(context, profile, index), cell);
            matches++;
        }
        if (matches == 0) append(Vault.text(context, "No " + filter + " profiles.", 14, Vault.MUTED, false), 8);
    }

    private View card(Context context, DisplayInstance profile, int index) {
        LinearLayout card = Vault.column(context);
        card.setBackground(Vault.ripple(context, selected == index, false));
        card.setClipToOutline(true);
        card.setFocusable(true);
        card.setSelected(selected == index);
        card.setOnClickListener(v -> select(index));
        FrameLayout image = new FrameLayout(context);
        image.addView(Vault.image(context, COVERS[index % COVERS.length], ImageView.ScaleType.CENTER_CROP),
                new FrameLayout.LayoutParams(-1, -1));
        TextView type = Vault.text(context, loader(profile), 11, Vault.WHITE, true);
        type.setBackground(Vault.surface(context, 0xdd1a1119, Vault.BORDER, 5));
        Vault.padding(type, 7, 3, 7, 3);
        FrameLayout.LayoutParams tag = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        tag.setMargins(Vault.dp(context, 7), Vault.dp(context, 7), 0, 0);
        image.addView(type, tag);
        card.addView(image, -1, Vault.dp(context, 75));

        LinearLayout detail = Vault.row(context);
        Vault.padding(detail, 7, 6, 7, 7);
        ImageView icon = new ImageView(context);
        icon.setImageDrawable(InstanceIconProvider.fetchIcon(getResources(), profile));
        detail.addView(icon, Vault.dp(context, 24), Vault.dp(context, 24));
        LinearLayout labels = Vault.column(context);
        Vault.padding(labels, 6, 0, 2, 0);
        labels.addView(Vault.line(context, label(profile), 13, Vault.WHITE, true));
        labels.addView(Vault.line(context, version(profile), 10, Vault.MUTED, false));
        detail.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        if (selected == index) detail.addView(Vault.text(context, "✓", 14, Vault.RED, true));
        card.addView(detail);
        return card;
    }

    private void addProfileTools(Context context) {
        LinearLayout tools = Vault.row(context);
        tools.setWeightSum(4);
        addTool(tools, "Controls", v -> startActivity(new Intent(context, CustomControlsActivity.class)));
        addTool(tools, "Files", v -> {
            Instance profile = Instances.loadSelectedInstance();
            if (profile == null) return;
            File directory = profile.getGameDirectory();
            if (FileUtils.ensureDirectorySilently(directory)) Tools.openPath(context, directory, false);
            else Toast.makeText(context, R.string.gamedir_open_failed, Toast.LENGTH_LONG).show();
        });
        addTool(tools, "Run installer JAR", v -> {
            if (ProgressLayout.ensureNoOngoingTasks(context)) installer.launch(null);
        });
        addTool(tools, "Share logs", v -> Tools.shareLog(context));
        append(tools, 7);
    }

    private void addTool(LinearLayout parent, String title, View.OnClickListener action) {
        LinearLayout.LayoutParams slot = new LinearLayout.LayoutParams(0, -2, 1);
        slot.setMarginEnd(Vault.dp(parent.getContext(), 4));
        parent.addView(Vault.button(parent.getContext(), title, false, action), slot);
    }

    private void append(View view, int top) {
        LinearLayout.LayoutParams slot = new LinearLayout.LayoutParams(-1, -2);
        slot.topMargin = Vault.dp(view.getContext(), top);
        content.addView(view, slot);
    }
}
