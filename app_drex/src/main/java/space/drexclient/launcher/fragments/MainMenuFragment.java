package space.drexclient.launcher.fragments;

import static space.drexclient.launcher.Tools.openPath;
import static space.drexclient.launcher.Tools.shareLog;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.kdt.mcgui.ProgressLayout;
import com.kdt.mcgui.mcVersionSpinner;

import space.drexclient.launcher.CustomControlsActivity;
import space.drexclient.launcher.R;

import space.drexclient.launcher.Tools;
import space.drexclient.launcher.contracts.OpenDocumentWithExtension;
import space.drexclient.launcher.extra.ExtraConstants;
import space.drexclient.launcher.extra.ExtraCore;
import space.drexclient.launcher.instances.Instance;
import space.drexclient.launcher.instances.Instances;
import space.drexclient.launcher.utils.FileUtils;

import java.io.File;

public class MainMenuFragment extends Fragment {
    public static final String TAG = "MainMenuFragment";

    private mcVersionSpinner mVersionSpinner;

    private final ActivityResultLauncher<Object> mModInstallerLauncher =
            registerForActivityResult(new OpenDocumentWithExtension("jar"), (data)->{
                if(data != null) Tools.launchModInstaller(requireContext(), data);
            });

    public MainMenuFragment(){
        super(R.layout.fragment_launcher);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        displayPage(view,savedInstanceState == null ? libraryOpen : savedInstanceState.getBoolean("library"));
        view.findViewById(R.id.drex_library_tab).setOnClickListener(v -> displayPage(view,true));
        view.findViewById(R.id.drex_home_tab).setOnClickListener(v -> displayPage(view,false));
        view.findViewById(R.id.home_website).setOnClickListener(v ->
                Tools.openURL(requireActivity(), getString(R.string.drex_website_url)));
        view.findViewById(R.id.home_discord).setOnClickListener(v ->
                Tools.openURL(requireActivity(), getString(R.string.drex_discord_url)));
        Button mCustomControlButton = view.findViewById(R.id.custom_control_button);
        Button mInstallJarButton = view.findViewById(R.id.install_jar_button);
        Button mShareLogsButton = view.findViewById(R.id.share_logs_button);
        Button mOpenDirectoryButton = view.findViewById(R.id.open_files_button);

        ImageButton mEditProfileButton = view.findViewById(R.id.edit_profile_button);
        Button mPlayButton = view.findViewById(R.id.play_button);
        mVersionSpinner = view.findViewById(R.id.mc_version_spinner);

        view.findViewById(R.id.drex_wardrobe).setOnClickListener(v -> Tools.swapFragment(requireActivity(), DrexWardrobe.class, "drexWardrobe", null));
        mCustomControlButton.setOnClickListener(v -> startActivity(new Intent(requireContext(), CustomControlsActivity.class)));
        view.findViewById(R.id.drex_controls_shortcut).setOnClickListener(v -> mCustomControlButton.performClick());
        view.findViewById(R.id.drex_files_shortcut).setOnClickListener(v -> openGameDirectory(v.getContext()));
        mInstallJarButton.setOnClickListener(v -> runInstallerWithConfirmation());
        mEditProfileButton.setOnClickListener(v -> mVersionSpinner.openProfileEditor(requireActivity()));

        mPlayButton.setOnClickListener(v -> ExtraCore.setValue(ExtraConstants.LAUNCH_GAME, true));

        mShareLogsButton.setOnClickListener((v) -> shareLog(requireContext()));

        mOpenDirectoryButton.setOnClickListener((v)-> openGameDirectory(v.getContext()));


        view.findViewById(R.id.controller_button).setOnClickListener(v ->
                Tools.swapFragment(requireActivity(), GamepadMapperFragment.class, GamepadMapperFragment.TAG, null));
    }

    private boolean libraryOpen;
    public boolean closeLibrary() {
        if (!libraryOpen || getView() == null) return false;
        displayPage(requireView(),false);
        return true;
    }
    private void displayPage(View root, boolean library) {
        libraryOpen = library;
        root.findViewById(R.id.library_page).setVisibility(library ? View.VISIBLE : View.GONE);
        root.findViewById(R.id.play_page).setVisibility(library ? View.GONE : View.VISIBLE);
        root.findViewById(R.id.drex_library_tab).setBackgroundResource(library ? R.drawable.drex_action : R.drawable.drex_panel);
        root.findViewById(R.id.drex_home_tab).setBackgroundResource(library ? R.drawable.drex_panel : R.drawable.drex_action);
    }
    @Override public void onSaveInstanceState(@NonNull Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("library",libraryOpen);
    }
    private void openGameDirectory(Context context) {
        Instance instance = Instances.loadSelectedInstance();
        if(instance == null) {
            Toast.makeText(context, R.string.no_instance, Toast.LENGTH_LONG).show();
            return;
        }
        File gameDirectory = instance.getGameDirectory();
        if(FileUtils.ensureDirectorySilently(gameDirectory)) {
            openPath(context, gameDirectory, false);
        }else {
            Toast.makeText(context, R.string.gamedir_open_failed, Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        ExtraCore.setValue(ExtraConstants.REFRESH_ACCOUNT_SPINNER, true);
    }

    private void runInstallerWithConfirmation() {
        if(!ProgressLayout.ensureNoOngoingTasks(requireContext())) return;
        mModInstallerLauncher.launch(null);
    }
}
