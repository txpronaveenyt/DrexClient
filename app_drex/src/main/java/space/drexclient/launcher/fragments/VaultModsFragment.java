package space.drexclient.launcher.fragments;

import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;

import com.kdt.mcgui.ProgressLayout;

import java.io.IOException;
import java.util.Collections;
import java.util.List;

import space.drexclient.launcher.DrexApplication;
import space.drexclient.launcher.R;
import space.drexclient.launcher.Tools;
import space.drexclient.launcher.instances.Instance;
import space.drexclient.launcher.instances.Instances;
import space.drexclient.launcher.modding.VaultModCatalog;
import space.drexclient.launcher.modding.CurseForgeAccess;
import space.drexclient.launcher.modding.CurseForgeMods;
import space.drexclient.launcher.modding.modpacks.models.ModItem;
import space.drexclient.launcher.modding.modpacks.models.SearchResult;
import space.drexclient.launcher.modding.VaultModCatalog.Profile;
import space.drexclient.launcher.modding.VaultModCatalog.Project;
import space.drexclient.launcher.ui.Vault;

public final class VaultModsFragment extends Fragment {
    private LinearLayout cards;
    private TextView status;
    private EditText search;
    private Instance instance;
    private Profile profile;
    private int revision;
    private boolean curse;
    private Button modrinthSource,curseSource,keyButton;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent,
                             @Nullable Bundle saved) {
        Context context = requireContext();
        instance = Instances.loadSelectedInstance();
        profile = VaultModCatalog.profile(instance);
        LinearLayout root = Vault.column(context);
        root.setBackgroundColor(Vault.BACKGROUND);
        Vault.padding(root, 16, 12, 16, 9);
        LinearLayout heading = Vault.row(context);
        heading.addView(Vault.header(context, profile.version.isEmpty() ? "CONTENT LIBRARY"
                        : profile.version + "  /  " + profile.loader.toUpperCase(java.util.Locale.ROOT), "Mods"),
                new LinearLayout.LayoutParams(0, -2, 1));
        heading.addView(Vault.button(context, "Modpacks", false, v ->
                Tools.swapFragment(requireActivity(), VaultModpacksFragment.class, "drexModpacks", null)));
        heading.addView(Vault.button(context, "SpigotMC", false, v ->
                Tools.swapFragment(requireActivity(), VaultPluginsFragment.class, "drexSpigot", null)));
        root.addView(heading);
        LinearLayout platforms=Vault.row(context);
        Vault.padding(platforms,0,5,0,5);
        modrinthSource=Vault.button(context,"Modrinth",false,v->{curse=false;find();});
        curseSource=Vault.button(context,"CurseForge",false,v->{curse=true;find();});
        platforms.addView(modrinthSource);
        platforms.addView(curseSource);
        keyButton=Vault.button(context,"API key",false,v->CurseForgeAccess.request(context,this::find));
        keyButton.setVisibility(View.GONE);
        platforms.addView(keyButton);
        if(instance!=null) {
            TextView target=Vault.line(context,MainMenuFragment.label(instance),12,Vault.MUTED,false);
            Vault.padding(target,9,0,0,0);
            platforms.addView(target,new LinearLayout.LayoutParams(0,-2,1));
        }
        root.addView(platforms);
        LinearLayout filters = Vault.row(context);
        search = new EditText(context);
        search.setSingleLine(true);
        search.setHint("Search Modrinth");
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setTextColor(Vault.WHITE);
        search.setHintTextColor(Vault.MUTED);
        search.setTextSize(14);
        search.setBackground(Vault.surface(context, Vault.SURFACE, Vault.BORDER, 9));
        Vault.padding(search, 10, 6, 10, 6);
        LinearLayout.LayoutParams entry = new LinearLayout.LayoutParams(0, Vault.dp(context, 42), 1);
        entry.setMarginEnd(Vault.dp(context, 6));
        filters.addView(search, entry);
        filters.addView(Vault.button(context, "Search", true, v -> find()));
        root.addView(filters);
        search.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH) return false;
            find();
            return true;
        });
        status = Vault.text(context, "", 12, Vault.MUTED, false);
        Vault.padding(status, 0, 5, 0, 5);
        root.addView(status);
        ScrollView scroll = new ScrollView(context);
        cards = Vault.column(context);
        scroll.addView(cards);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        String initial = getArguments() == null ? "" : getArguments().getString("query", "");
        search.setText(initial);
        Bundle args = getArguments();
        String exact = args == null ? null : args.getString("project");
        if (VaultModCatalog.isProjectId(exact) && profile.version.equals(args.getString("version"))
                && profile.loader.equals(args.getString("loader"))) {
            status.setText("Verified recommendation for this profile");
            show(Collections.singletonList(new Project(exact, initial, "Modrinth project")));
        } else {
            find();
        }
        return root;
    }

    private void find() {
        modrinthSource.setBackground(Vault.ripple(requireContext(),!curse,false));
        curseSource.setBackground(Vault.ripple(requireContext(),curse,false));
        keyButton.setVisibility(curse?View.VISIBLE:View.GONE);
        search.setHint(curse?"Search CurseForge":"Search Modrinth");
        cards.removeAllViews();
        int request=++revision;
        String key=CurseForgeAccess.key(requireContext());
        if(curse && key.isEmpty()){
            status.setText("Connect CurseForge to search and install compatible mods.");
            cards.addView(Vault.button(requireContext(),"Connect CurseForge",true,
                    v->CurseForgeAccess.request(requireContext(),this::find)));
            return;
        }
        if (!profile.supportsMods()) {
            status.setText("Select a Fabric, Quilt, Forge or NeoForge profile in Library.");
            return;
        }
        String query = search.getText().toString().trim();
        if (query.length() > 100) query = query.substring(0, 100);
        String term = query;
        boolean fromCurse=curse;
        Profile target = profile;
        status.setText("Searching compatible mods…");
        DrexApplication.sExecutorService.execute(() -> {
            List<Project> result = Collections.emptyList();
            String message;
            try {
                if(fromCurse){
                    SearchResult found=CurseForgeMods.search(key,target,term);
                    if(found==null)throw new IOException("Could not reach CurseForge.");
                    result=new java.util.ArrayList<>();
                    for(ModItem item:found.results)result.add(new Project(item.id,item.title,item.description));
                }else result = VaultModCatalog.search(target, term);
                message = result.isEmpty() ? "No matching mods." : "Compatible with the selected profile";
            } catch (Exception failure) {
                message = fromCurse?"Could not reach CurseForge. Check your connection or key.":"Modrinth could not be reached. Try Search again.";
            }
            List<Project> projects = result;
            String label = message;
            Tools.runOnUiThread(() -> {
                if (cards == null || request != revision) return;
                status.setText(label);
                show(projects);
            });
        });
    }

    private void show(List<Project> projects) {
        cards.removeAllViews();
        Context context = cards.getContext();
        for (Project project : projects) {
            LinearLayout item = Vault.row(context);
            item.setBackground(Vault.surface(context, Vault.SURFACE, Vault.BORDER, 10));
            Vault.padding(item, 10, 6, 7, 6);
            LinearLayout detail = Vault.column(context);
            detail.addView(Vault.line(context, project.title, 15, Vault.WHITE, true));
            TextView summary = Vault.text(context, project.summary, 12, Vault.MUTED, false);
            summary.setMaxLines(2);
            detail.addView(summary);
            item.addView(detail, new LinearLayout.LayoutParams(0, -2, 1));
            item.addView(Vault.button(context, "Install", true, v -> confirm(project)));
            LinearLayout.LayoutParams slot = new LinearLayout.LayoutParams(-1, -2);
            slot.bottomMargin = Vault.dp(context, 6);
            cards.addView(item, slot);
        }
    }

    private void confirm(Project project) {
        Context context = requireContext();
        if (!ProgressLayout.ensureNoOngoingTasks(context)) return;
        if (instance.sharedData) {
            status.setText("Turn off shared game data in Profile settings before installing mods.");
            return;
        }
        new AlertDialog.Builder(context)
                .setTitle("Install " + project.title + "?")
                .setMessage("Install this mod and its required dependencies in " + MainMenuFragment.label(instance) + ".")
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton("Install", (dialog, button) -> install(project))
                .show();
    }

    private void install(Project project) {
        if (!ProgressLayout.ensureNoOngoingTasks(requireContext())) return;
        Instance target = instance;
        boolean fromCurse=curse;
        String key=CurseForgeAccess.key(requireContext());
        status.setText(getString(R.string.drex_installing_mod, project.title));
        ProgressLayout.setProgress(ProgressLayout.INSTALL_MOD, -1, R.string.drex_installing_mod, project.title);
        DrexApplication.sExecutorService.execute(() -> {
            String result;
            try { result = fromCurse?CurseForgeMods.install(key,target,project.id):VaultModCatalog.install(target, project); }
            catch (IOException failure) { result = failure.getMessage(); }
            catch (Exception failure) { result = "Could not install the mod."; }
            finally { ProgressLayout.clearProgress(ProgressLayout.INSTALL_MOD); }
            String message = result;
            Tools.runOnUiThread(() -> {
                if (status != null) status.setText(message);
            });
        });
    }

    @Override
    public void onDestroyView() {
        revision++;
        cards = null;
        status = null;
        search = null;
        super.onDestroyView();
    }
}
