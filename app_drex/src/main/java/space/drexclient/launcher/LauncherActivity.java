package space.drexclient.launcher;

import static android.content.res.Configuration.ORIENTATION_PORTRAIT;
import android.Manifest;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.system.Os;
import android.view.View;
import android.widget.LinearLayout;
import android.content.res.ColorStateList;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.TooltipCompat;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentContainerView;
import androidx.fragment.app.FragmentManager;

import com.kdt.mcgui.ProgressLayout;

import space.drexclient.launcher.authenticator.accounts.Account;
import space.drexclient.launcher.authenticator.accounts.Accounts;
import space.drexclient.launcher.extra.ExtraConstants;
import space.drexclient.launcher.extra.ExtraCore;
import space.drexclient.launcher.extra.ExtraListener;
import space.drexclient.launcher.fragments.MainMenuFragment;
import space.drexclient.launcher.fragments.DrexAssistantFragment;
import space.drexclient.launcher.fragments.VaultBrowseFragment;
import space.drexclient.launcher.fragments.VaultFriendsFragment;
import space.drexclient.launcher.fragments.VaultServersFragment;
import space.drexclient.launcher.game.DiscordAuthorization;
import space.drexclient.launcher.game.LauncherDiscord;
import space.drexclient.launcher.fragments.DevicePerformanceFragment;
import space.drexclient.launcher.fragments.DrexWardrobe;
import space.drexclient.launcher.fragments.VaultModsFragment;
import space.drexclient.launcher.fragments.VaultModpacksFragment;
import space.drexclient.launcher.fragments.VaultPluginsFragment;
import space.drexclient.launcher.fragments.ProfileTypeSelectFragment;
import space.drexclient.launcher.fragments.InstanceEditorFragment;
import space.drexclient.launcher.fragments.SearchModFragment;
import space.drexclient.launcher.ui.Vault;
import space.drexclient.launcher.ui.DockButtonBackground;
import space.drexclient.launcher.ui.WorldPanorama;
import space.drexclient.launcher.fragments.MicrosoftLoginFragment;
import space.drexclient.launcher.fragments.SelectAuthFragment;
import space.drexclient.launcher.instances.Instance;
import space.drexclient.launcher.instances.InstanceInstaller;
import space.drexclient.launcher.instances.Instances;
import space.drexclient.launcher.utils.lifecycle.ContextAwareDoneListener;
import space.drexclient.launcher.utils.lifecycle.ContextExecutor;
import space.drexclient.launcher.modding.modpacks.imagecache.IconCacheJanitor;
import space.drexclient.launcher.prefs.LauncherPreferences;
import space.drexclient.launcher.prefs.screens.LauncherPreferenceFragment;
import space.drexclient.launcher.progresskeeper.ProgressKeeper;
import space.drexclient.launcher.progresskeeper.TaskCountListener;
import space.drexclient.launcher.services.ProgressServiceKeeper;
import space.drexclient.launcher.tasks.mojson.MoJsonExtras;
import space.drexclient.launcher.tasks.AsyncVersionList;
import space.drexclient.launcher.tasks.mojson.MoJsonDownloader;
import space.drexclient.launcher.utils.NotificationUtils;

public class LauncherActivity extends BaseActivity {
    public static final String SETTING_FRAGMENT_TAG = "SETTINGS_FRAGMENT";

    private final LauncherUpdates updates = new LauncherUpdates(this);
    private FragmentContainerView mFragmentView;
    private enum Page {
        PLAY("Play", R.drawable.ic_px_home, null),
        PROFILES("Profiles", R.drawable.drex_grid, null),
        BROWSE("Browse", R.drawable.ic_vault_browse, VaultBrowseFragment.class),
        SERVERS("Servers", R.drawable.ic_vault_servers, VaultServersFragment.class),
        FRIENDS("Friends", R.drawable.ic_vault_friends, VaultFriendsFragment.class),
        WARDROBE("Wardrobe", R.drawable.drex_wardrobe, DrexWardrobe.class),
        SETTINGS("Settings", R.drawable.ic_px_sliders, LauncherPreferenceFragment.class);

        final String label;
        final int icon;
        final Class<? extends Fragment> fragment;

        Page(String label, int icon, Class<? extends Fragment> fragment) {
            this.label = label;
            this.icon = icon;
            this.fragment = fragment;
        }
    }

    private final ImageButton[] navigation = new ImageButton[Page.values().length];
    private LauncherDiscord discord;
    private ProgressLayout mProgressLayout;
    private ProgressServiceKeeper mProgressServiceKeeper;
    private NotificationManager mNotificationManager;
    private static ActivityResultLauncher<String> mRequestPermissionLauncher;

    /* Allows to switch from one button "type" to another */
    private final FragmentManager.FragmentLifecycleCallbacks mFragmentCallbackListener = new FragmentManager.FragmentLifecycleCallbacks() {
        @Override
        public void onFragmentResumed(@NonNull FragmentManager fm, @NonNull Fragment f) {
            if (f.getId() == R.id.container_fragment) highlightVaultNav(f);
        }
    };

    /* Listener for the back button in settings */
    private final ExtraListener<String> mBackPreferenceListener = (key, value) -> {
        if(value.equals("true")) onBackPressed();
        return false;
    };

    /* Listener for the auth method selection screen */
    private final ExtraListener<Boolean> mSelectAuthMethod = (key, value) -> {
        // The "false" value is used to stop auth method selection
        FragmentManager manager = getSupportFragmentManager();
        if(!value || manager.isStateSaved()) return false;
        com.kdt.mcgui.AccountSpinner accounts = findViewById(R.id.account_spinner);
        accounts.showProviders();
        return false;
    };

    private final ExtraListener<Boolean> mLaunchGameListener = (key, value) -> {
        if (value) launchGame(null);
        return false;
    };

    public void joinServer(String address) {
        launchGame(address);
    }

    private void launchGame(String server) {
        if(!ProgressLayout.ensureNoOngoingTasks(this)) return;

        Instance selectedInstance = Instances.loadSelectedInstance();

        if(selectedInstance == null) {
            Toast.makeText(this, R.string.no_instance, Toast.LENGTH_LONG).show();
            return;
        }

        if (server != null && selectedInstance.installer != null) {
            Toast.makeText(this, "Finish installing this profile before joining.", Toast.LENGTH_LONG).show();
            return;
        }
        if(selectedInstance.installer != null) {
            selectedInstance.installer.start();
            return;
        }

        if (!Tools.isValidString(selectedInstance.versionId)){
            Toast.makeText(this, R.string.error_no_version, Toast.LENGTH_LONG).show();
            return;
        }

        Account selectedAccount = Accounts.getCurrent();
        if(selectedAccount == null){
            Toast.makeText(this, R.string.no_saved_accounts, Toast.LENGTH_LONG).show();
            ExtraCore.setValue(ExtraConstants.SELECT_AUTH_METHOD, true);
            return;
        }
        String normalizedVersionId = MoJsonExtras.normalizeVersionId(selectedInstance.versionId);
        JVersionList.Version mcVersion = MoJsonExtras.getListedVersion(normalizedVersionId);
        new MoJsonDownloader().start(
                this.getAssets(),
                mcVersion,
                normalizedVersionId,
                new ContextAwareDoneListener(this, normalizedVersionId, selectedAccount.storageId(), server)
        );
    }

    private final TaskCountListener mDoubleLaunchPreventionListener = taskCount -> {
        // Hide the notification that starts the game if there are tasks executing.
        // Prevents the user from trying to launch the game with tasks ongoing.
        if(taskCount > 0) {
            Tools.runOnUiThread(() ->
                    mNotificationManager.cancel(NotificationUtils.NOTIFICATION_ID_GAME_START)
            );
        }
        return false;
    };
    @Override
    protected boolean shouldIgnoreNotch() {
        return getResources().getConfiguration().orientation == ORIENTATION_PORTRAIT;
    }

    @Override
    public boolean setFullscreen() {
        return true;
    }

    @Override
    protected void onNewIntent(android.content.Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
    }

    @Override protected void onPostResume() {
        super.onPostResume();
        updates.resume();
        String action=getIntent().getStringExtra("drex_accounts");
        if(action==null)return;
        getIntent().removeExtra("drex_accounts");
        com.kdt.mcgui.AccountSpinner accounts=findViewById(R.id.account_spinner);
        if("add".equals(action)) accounts.showProviders(); else accounts.performClick();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) updates.showIfReady();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_drex);
        setupVaultNav();
        findViewById(R.id.top_gamepad).setOnClickListener(v -> Tools.swapFragment(this, space.drexclient.launcher.fragments.GamepadMapperFragment.class, "gamepadMapper", null));
        MoJsonDownloader.prepareSubstitutionMap(getAssets());

        try {
            Os.setenv("TMPDIR", Tools.DIR_CACHE.getAbsolutePath(), true);
         }
        catch (Exception e) {
            throw new RuntimeException(e);
        }

        IconCacheJanitor.runJanitor();

        getWindow().setBackgroundDrawable(null);
        bindViews();
        mRequestPermissionLauncher = this.registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                isAllowed -> {
                    if(!isAllowed) Tools.runOnUiThread(() -> Toast.makeText(this, R.string.notification_permission_toast, Toast.LENGTH_LONG).show());
                }
        );
        checkNotificationPermission();
        if(LauncherPreferences.PREF_MIGRATION_NOTICE)
            DrexApplication.sExecutorService.submit(this::checkPreviousInstalls);

        mNotificationManager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        ProgressKeeper.addTaskCountListener(mDoubleLaunchPreventionListener);
        ProgressKeeper.addTaskCountListener((mProgressServiceKeeper = new ProgressServiceKeeper(this)));

        ProgressKeeper.addTaskCountListener(mProgressLayout);
        ExtraCore.addExtraListener(ExtraConstants.BACK_PREFERENCE, mBackPreferenceListener);
        ExtraCore.addExtraListener(ExtraConstants.SELECT_AUTH_METHOD, mSelectAuthMethod);

        ExtraCore.addExtraListener(ExtraConstants.LAUNCH_GAME, mLaunchGameListener);

        if (savedInstanceState == null && Accounts.getCurrent() == null
                && !getPreferences(MODE_PRIVATE).getBoolean("drexWelcomeSeen", false)) {
            mFragmentView.post(() -> {
                if (!isFinishing() && !getSupportFragmentManager().isStateSaved()) {
                    ExtraCore.setValue(ExtraConstants.SELECT_AUTH_METHOD, true);
                    getPreferences(MODE_PRIVATE).edit().putBoolean("drexWelcomeSeen", true).apply();
                }
            });
        }

        new AsyncVersionList().getVersionList(versions -> ExtraCore.setValue(ExtraConstants.RELEASE_TABLE, versions));

        mProgressLayout.observe(ProgressLayout.DOWNLOAD_GAME);
        mProgressLayout.observe(ProgressLayout.UNPACK_RUNTIME);
        mProgressLayout.observe(ProgressLayout.INSTALL_MOD);
        mProgressLayout.observe(ProgressLayout.INSTALL_MODPACK);
        mProgressLayout.observe(ProgressLayout.AUTHENTICATE);
        mProgressLayout.observe(ProgressLayout.DOWNLOAD_VERSION_LIST);
        mProgressLayout.observe(ProgressLayout.INSTANCE_INSTALL);
        mProgressLayout.observe(ProgressLayout.DATA_MIGRATION);
        mProgressLayout.observe(ProgressLayout.DRIVER_INSTALL);
    }

    private void setupVaultNav() {
        View sidebar = findViewById(R.id.vault_sidebar);
        WorldPanorama panorama = findViewById(R.id.vault_panorama);
        panorama.setGlassDock(sidebar);
        LinearLayout rail = findViewById(R.id.vault_rail);
        int minimumHeight = getResources().getConfiguration().screenHeightDp < 380 ? 37 : 44;
        ColorStateList iconTint = new ColorStateList(
                new int[][]{{android.R.attr.state_selected}, {android.R.attr.state_focused}, {}},
                new int[]{Vault.WHITE, 0xffff9ab8, 0xffe1c6d6});
        for (Page page : Page.values()) {
            if (page == Page.WARDROBE) {
                View divider = new View(this);
                divider.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                divider.setBackgroundColor(0x70df9db7);
                LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(-1, Vault.dp(this, 1));
                gap.setMarginStart(Vault.dp(this, 15));
                gap.setMarginEnd(Vault.dp(this, 15));
                gap.topMargin = gap.bottomMargin = Vault.dp(this, 7);
                rail.addView(divider, gap);
            }
            ImageButton button = new ImageButton(this);
            button.setBackground(DockButtonBackground.make(this));
            button.setImageResource(page.icon);
            button.setScaleType(ImageView.ScaleType.FIT_CENTER);
            button.setImageTintList(iconTint);
            Vault.padding(button, 18, 7, 18, 7);
            button.setContentDescription(page.label);
            TooltipCompat.setTooltipText(button, page.label);
            button.setOnClickListener(v -> navigateVault(page));
            button.setFocusable(true);
            rail.addView(button, new LinearLayout.LayoutParams(-1, Vault.dp(this, minimumHeight), 1));
            navigation[page.ordinal()] = button;
        }
        highlightVaultNav(getSupportFragmentManager().findFragmentById(R.id.container_fragment));
    }

    private void navigateVault(Page page) {
        FragmentManager manager = getSupportFragmentManager();
        if (manager.isStateSaved()) return;
        Fragment active = manager.findFragmentById(R.id.container_fragment);
        if (page == Page.PLAY || page == Page.PROFILES) {
            if (!(active instanceof MainMenuFragment)) {
                manager.popBackStackImmediate(null, FragmentManager.POP_BACK_STACK_INCLUSIVE);
                active = manager.findFragmentById(R.id.container_fragment);
            }
            if (active instanceof MainMenuFragment) ((MainMenuFragment) active).showLibrary(page == Page.PROFILES);
        } else if (active == null || active.getClass() != page.fragment) {
            Tools.swapFragment(this, page.fragment, page.fragment.getName(), null);
        }
    }

    public void highlightVaultNav(Fragment active) {
        Page page = Page.PLAY;
        if (active instanceof MainMenuFragment) {
            page = ((MainMenuFragment) active).isLibrary() ? Page.PROFILES : Page.PLAY;
        } else if (active instanceof ProfileTypeSelectFragment || active instanceof InstanceEditorFragment) {
            page = Page.PROFILES;
        } else if (active instanceof VaultBrowseFragment || active instanceof VaultModsFragment
                || active instanceof VaultModpacksFragment || active instanceof VaultPluginsFragment
                || active instanceof SearchModFragment || active instanceof DrexAssistantFragment) {
            page = Page.BROWSE;
        } else if (active instanceof VaultFriendsFragment) {
            page = Page.FRIENDS;
        } else if (active instanceof VaultServersFragment) {
            page = Page.SERVERS;
        } else if (active instanceof DrexWardrobe) {
            page = Page.WARDROBE;
        } else if (active instanceof LauncherPreferenceFragment || active instanceof DevicePerformanceFragment) {
            page = Page.SETTINGS;
        }
        for (Page item : Page.values()) {
            ImageButton button = navigation[item.ordinal()];
            if (button != null) button.setSelected(item == page);
        }
    }

    public LauncherDiscord discord() {
        if (discord == null) discord = new LauncherDiscord(this);
        return discord;
    }

    public void finishDiscordHandoff(Runnable startGame) {
        if (discord == null) startGame.run();
        else discord.handoff(startGame);
    }

    @Override
    public void startActivity(Intent intent) {
        super.startActivity(DiscordAuthorization.routeLauncherRequest(this, intent));
    }

    @Override
    protected void onResume() {
        super.onResume();
        DiscordPresence.home(this);
        ContextExecutor.setActivity(this);
        InstanceInstaller.postInstallCheck(this);
    }

    @Override
    protected void onPause() {
        updates.pause();
        DiscordPresence.leave(this);
        super.onPause();
        ContextExecutor.clearActivity();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (discord != null) discord.resume();
        updates.check();
        getSupportFragmentManager().registerFragmentLifecycleCallbacks(mFragmentCallbackListener, true);
    }

    @Override
    protected void onStop() {
        if (discord != null) discord.suspend();
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        updates.close();
        if (discord != null) discord.close();
        super.onDestroy();
        mProgressLayout.cleanUpObservers();
        ProgressKeeper.removeTaskCountListener(mProgressLayout);
        ProgressKeeper.removeTaskCountListener(mProgressServiceKeeper);
        ExtraCore.removeExtraListenerFromValue(ExtraConstants.BACK_PREFERENCE, mBackPreferenceListener);
        ExtraCore.removeExtraListenerFromValue(ExtraConstants.SELECT_AUTH_METHOD, mSelectAuthMethod);
        ExtraCore.removeExtraListenerFromValue(ExtraConstants.LAUNCH_GAME, mLaunchGameListener);

        getSupportFragmentManager().unregisterFragmentLifecycleCallbacks(mFragmentCallbackListener);
    }

    /** Custom implementation to feel more natural when a backstack isn't present */
    @Override
    public void onBackPressed() {
        Fragment page = getSupportFragmentManager().findFragmentById(R.id.container_fragment);
        if (page instanceof MainMenuFragment && ((MainMenuFragment) page).closeLibrary()) return;
        MicrosoftLoginFragment fragment = (MicrosoftLoginFragment) getVisibleFragment(MicrosoftLoginFragment.TAG);
        if(fragment != null){
            if(fragment.canGoBack()){
                fragment.goBack();
                return;
            }
        }

        super.onBackPressed();
    }

    @SuppressWarnings("SameParameterValue")
    private Fragment getVisibleFragment(String tag){
        Fragment fragment = getSupportFragmentManager().findFragmentByTag(tag);
        if(fragment != null && fragment.isVisible()) {
            return fragment;
        }
        return null;
    }

    @SuppressWarnings("unused")
    private Fragment getVisibleFragment(int id){
        Fragment fragment = getSupportFragmentManager().findFragmentById(id);
        if(fragment != null && fragment.isVisible()) {
            return fragment;
        }
        return null;
    }

    public void askForPermission(int minApi, final String permission) {
        if(Build.VERSION.SDK_INT < minApi) return;
        mRequestPermissionLauncher.launch(permission);
    }
    public boolean checkForPermission(int minApi, final String permission) {
        return Build.VERSION.SDK_INT < minApi ||
                ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_DENIED;
    }
    public boolean checkForPermissionRationale(int minApi, final String permission) {
        return checkForPermission(minApi, permission) || ActivityCompat.shouldShowRequestPermissionRationale(this, permission);
    }

    private void checkNotificationPermission() {
        if(LauncherPreferences.PREF_SKIP_NOTIFICATION_PERMISSION_CHECK ||
            this.checkForPermission(33, Manifest.permission.POST_NOTIFICATIONS)) {
            return;
        }
        showNotificationPermissionReasoning();
    }

    // Call async
    private void checkPreviousInstalls(){
        final String[] packages = {"git.artdeell.mojo", "git.artdeell.mojo.debug", "git.artdeell.mojo.pub"};
        for(String s : packages){
            Intent i = getPackageManager().getLaunchIntentForPackage(s);
            if(i == null) continue;
            Tools.runOnUiThread(() ->
                    new AlertDialog.Builder(this)
                        .setTitle(R.string.migration_progress_warning_title)
                        .setMessage(R.string.migration_notice)
                        .setPositiveButton(android.R.string.ok, (d, button) -> LauncherPreferences.DEFAULT_PREF.edit().putBoolean("migrationNotice", false).apply())
                        .setOnDismissListener(d -> LauncherPreferences.PREF_MIGRATION_NOTICE = false)
                        .show());
            break;
        }
    }

    private void showNotificationPermissionReasoning() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.notification_permission_dialog_title)
                .setMessage(R.string.notification_permission_dialog_text)
                .setPositiveButton(android.R.string.ok, (d, w) ->
                        askForPermission(33, Manifest.permission.POST_NOTIFICATIONS))
                .setNegativeButton(android.R.string.cancel, (d, w)-> handleNoNotificationPermission())
                .show();
    }

    private void handleNoNotificationPermission() {
        LauncherPreferences.PREF_SKIP_NOTIFICATION_PERMISSION_CHECK = true;
        LauncherPreferences.DEFAULT_PREF.edit()
                .putBoolean(LauncherPreferences.PREF_KEY_SKIP_NOTIFICATION_CHECK, true)
                .apply();
    }

    /** Stuff all the view boilerplate here */
    private void bindViews(){
        mFragmentView = findViewById(R.id.container_fragment);
        mProgressLayout = findViewById(R.id.progress_layout);
    }
}
