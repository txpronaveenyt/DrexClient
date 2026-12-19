package space.drexclient.launcher.game;


import static space.drexclient.launcher.Tools.dialogForceClose;
import static space.drexclient.launcher.game.platform.Platform.PLATFORM;
import static space.drexclient.launcher.prefs.LauncherPreferences.PREF_ENABLE_GYRO;
import static space.drexclient.launcher.prefs.LauncherPreferences.PREF_SUSTAINED_PERFORMANCE;
import static space.drexclient.launcher.prefs.LauncherPreferences.PREF_USE_ALTERNATE_SURFACE;
import static space.drexclient.launcher.prefs.LauncherPreferences.PREF_VIRTUAL_MOUSE_START;
import static space.drexclient.launcher.prefs.LauncherPreferences.PREF_ZINK_PREFER_SYSTEM_DRIVER;

import android.app.Activity;
import android.widget.TextView;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Messenger;
import android.util.Log;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewPropertyAnimator;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.RequiresApi;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.kdt.LoggerView;

import space.drexclient.launcher.BaseActivity;
import space.drexclient.launcher.CallbackBridge;
import space.drexclient.launcher.game.renderer.GameRenderer;
import space.drexclient.launcher.performance.PerformanceRecorder;
import space.drexclient.launcher.utils.GpuUtils;
import space.drexclient.launcher.utils.KeycodeUtils;
import space.drexclient.launcher.Logger;
import space.drexclient.launcher.Tools;
import space.drexclient.launcher.authenticator.accounts.Accounts;
import space.drexclient.launcher.input.ControlButtonMenuListener;
import space.drexclient.launcher.input.ControlData;
import space.drexclient.launcher.input.ControlDrawerData;
import space.drexclient.launcher.input.ControlJoystickData;
import space.drexclient.launcher.input.ControlLayout;
import space.drexclient.launcher.input.CustomControls;
import space.drexclient.launcher.input.EditorExitable;
import space.drexclient.launcher.input.keyboard.TouchCharInput;
import space.drexclient.launcher.input.mouse.GyroControl;
import space.drexclient.launcher.input.mouse.HotbarView;
import space.drexclient.launcher.instances.Instance;
import space.drexclient.launcher.instances.Instances;
import space.drexclient.launcher.utils.lifecycle.ContextExecutor;
import space.drexclient.launcher.game.platform.Platform;
import space.drexclient.launcher.game.platform.backend.DummyBackend;
import space.drexclient.launcher.prefs.LauncherPreferences;
import space.drexclient.launcher.prefs.QuickSettingSideDialog;
import space.drexclient.launcher.services.GameService;
import space.drexclient.launcher.tasks.AsyncAssetManager;
import space.drexclient.launcher.utils.JREUtils;
import space.drexclient.launcher.utils.MCOptionUtils;
import space.drexclient.launcher.authenticator.accounts.Account;
import space.drexclient.launcher.utils.jre.GameRunner;

import java.io.File;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

import space.drexclient.launcher.R;

public class GameActivity extends BaseActivity implements ControlButtonMenuListener, EditorExitable, ServiceConnection {
    public static final String INTENT_LAUNCH_SERVER = "drex_launch_server";
    public static final String INTENT_LAUNCH_VERSION = "intent_version";
    public static final String INTENT_LAUNCH_ACCOUNT = "intent_account_id";
    public static final String INTENT_LAUNCH_CLASSPATH = "intent_classpath";

    public static TouchCharInput touchCharInput;
    GameView launcherGLView;
    private static WeakReference<GameCursorView> weakCursor;
    private LoggerView loggerView;
    View mDrawerPullButton;
    private GyroControl mGyroControl = null;
    ControlLayout mControlLayout;
    HotbarView mHotbarView;
    private int requestedScale;
    private final MCOptionUtils.MCOptionListener guiScaleListener = () -> runOnUiThread(() -> {
        int scale = MCOptionUtils.requestedGuiScale();
        if (scale != requestedScale && launcherGLView != null) {
            requestedScale = scale;
            launcherGLView.refreshSize();
            mHotbarView.onResolutionChanged();
        }
    });
    private View mLoadingScreen;
    private GameRenderer mGameRenderer;
    private volatile PerformanceRecorder performanceRecorder;
    private volatile String performanceGameVersion;

    Instance instance;
    Account account;

    private ArrayAdapter<String> gameActionArrayAdapter;
    AdapterView.OnItemClickListener gameActionClickListener;
    public ArrayAdapter<String> ingameControlsEditorArrayAdapter;
    public AdapterView.OnItemClickListener ingameControlsEditorListener;
    private static final AtomicBoolean GAME_RUNNING = new AtomicBoolean();
    private static final Messenger GAME_PROCESS = new Messenger(new Handler(Looper.getMainLooper(), message -> {
        if (message.what != GameService.MSG_TERMINATE) return false;
        android.os.Process.killProcess(android.os.Process.myPid());
        return true;
    }));
    private boolean mServiceBound;

    private QuickSettingSideDialog mQuickSettingSideDialog;

    public static int mForcedPanningHeight = 0;
    public static int mImeHeight = 0;

    SocialHub socialHub;
    DiscordAlerts discordAlerts;
    private Intent discordLaunchIntent;

    @Override
    protected boolean shouldIgnoreNotch() {
        return true;
    }

    Intent discordNotificationIntent(int tab, long target) {
        return new Intent(discordLaunchIntent)
                .setClass(this, GameActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(DiscordAlerts.TAB, tab)
                .putExtra(DiscordAlerts.TARGET, target);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        openDiscordFromNotification(intent);
    }

    private void openDiscordFromNotification(Intent intent) {
        if (socialHub == null || !intent.hasExtra(DiscordAlerts.TAB)) return;
        int tab = intent.getIntExtra(DiscordAlerts.TAB, 0);
        long target = intent.getLongExtra(DiscordAlerts.TARGET, 0);
        intent.removeExtra(DiscordAlerts.TAB);
        intent.removeExtra(DiscordAlerts.TARGET);
        pauseHandler.post(() -> socialHub.openTarget(tab, target));
    }

    private space.drexclient.launcher.fragments.LocalCosmetics.Slot pendingCosmetic;
    private final androidx.activity.result.ActivityResultLauncher<String> cosmeticPicker =
            registerForActivityResult(new androidx.activity.result.contract.ActivityResultContracts.GetContent(), uri -> {
                space.drexclient.launcher.fragments.LocalCosmetics.Slot selected = pendingCosmetic;
                pendingCosmetic = null;
                if (uri == null || selected == null || instance == null) return;
                try {
                    space.drexclient.launcher.fragments.LocalCosmetics.save(this, instance.getGameDirectory(), selected, uri);
                } catch (java.io.IOException | SecurityException e) {
                    Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
                }
            });

    void pickCosmetic(space.drexclient.launcher.fragments.LocalCosmetics.Slot slot) {
        if (instance == null || pendingCosmetic != null) return;
        pendingCosmetic = slot;
        try {
            cosmeticPicker.launch("image/png");
        } catch (android.content.ActivityNotFoundException unavailable) {
            pendingCosmetic = null;
            Toast.makeText(this, "No Android file picker is available", Toast.LENGTH_LONG).show();
        }
    }

    void removeCosmetic(space.drexclient.launcher.fragments.LocalCosmetics.Slot slot) {
        if (instance == null) return;
        try {
            space.drexclient.launcher.fragments.LocalCosmetics.remove(instance.getGameDirectory(), slot);
        } catch (java.io.IOException e) {
            Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results){
        super.onRequestPermissionsResult(code,permissions,results);
        if(code==761 && socialHub!=null)socialHub.permission(results.length>0 && results[0]==android.content.pm.PackageManager.PERMISSION_GRANTED);
        if(code==762 && socialHub!=null)socialHub.notificationPermissionChanged();
    }
    @Override
    protected void onSaveInstanceState(Bundle state) {
        if (pendingCosmetic != null) state.putString("pendingCosmetic", pendingCosmetic.name());
        super.onSaveInstanceState(state);
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            String slot = savedInstanceState.getString("pendingCosmetic");
            if (slot != null) pendingCosmetic = space.drexclient.launcher.fragments.LocalCosmetics.Slot.valueOf(slot);
        }
        instance = Instances.loadSelectedInstance();
        String accountId = getIntent().getStringExtra(INTENT_LAUNCH_ACCOUNT);
        account = accountId == null ? Accounts.getCurrent() : Accounts.loadById(accountId);
        if (account == null) {
            Toast.makeText(this, R.string.launch_account_unavailable, Toast.LENGTH_LONG).show();
            Tools.restartLauncherActivity(this);
            finish();
            return;
        }
        if(instance == null) {
            Toast.makeText(this, R.string.instance_dir_missing, Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        mGameRenderer = new GameRenderer(instance.getLaunchRenderer());

        if(!PREF_ZINK_PREFER_SYSTEM_DRIVER) {
            mGameRenderer.overrideVulkanDriver();
        }

        AsyncAssetManager.extractDefaultSettings(this, instance.getGameDirectory());
        MCOptionUtils.load(instance.getGameDirectory().getAbsolutePath());

        Intent gameServiceIntent = new Intent(this, GameService.class)
                .putExtra(GameService.EXTRA_GAME_PROCESS, GAME_PROCESS);
        // Start the service a bit early
        ContextCompat.startForegroundService(this, gameServiceIntent);
        discordLaunchIntent = new Intent(getIntent());
        initLayout(R.layout.activity_basemain);

        Platform.initialize(this, launcherGLView);
        discordAlerts = new DiscordAlerts(this);
        socialHub=new SocialHub(this);
        openDiscordFromNotification(getIntent());

        mGyroControl = new GyroControl(this);

        // Enabling this on TextureView results in a broken white result
        if(PREF_USE_ALTERNATE_SURFACE) getWindow().setBackgroundDrawable(null);
        else getWindow().setBackgroundDrawable(new ColorDrawable(Color.BLACK));

        // Set the sustained performance mode for available APIs
        if(Build.VERSION.SDK_INT >= Build.VERSION_CODES.N)
            getWindow().setSustainedPerformanceMode(PREF_SUSTAINED_PERFORMANCE);

        // This is required on Android 10 for the insets listener
        // https://issuetracker.google.com/issues/266331465
        boolean androidCompat = Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q;
        if(androidCompat)
            getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        // Make keyboard pan the activity so the user sees what they're typing
        ViewCompat.setOnApplyWindowInsetsListener(getWindow().getDecorView(), (view, insets) -> {
            if(launcherGLView.mSurface == null)
                return insets;
            if (socialHub != null && socialHub.isOpen()) {
                socialHub.keyboardInset(insets.getInsets(WindowInsetsCompat.Type.ime()).bottom);
                return insets;
            }
            ViewPropertyAnimator animSurface = launcherGLView.mSurface.animate()
                    .setDuration(100);
            ViewPropertyAnimator animCursor = launcherGLView.mCursorView.animate()
                    .setDuration(100);
            if(!insets.isVisible(WindowInsetsCompat.Type.ime())){
                animSurface.translationY(0).start();
                animCursor.translationY(0).start();
                mImeHeight = 0;
                if(androidCompat) {
                    // AndroidX keeps SystemUI visible for some reason after IME session
                    view.postDelayed(() -> {
                        view.setSystemUiVisibility(View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN);
                    }, 150);
                }
                return insets;
            }
            if(mForcedPanningHeight == 0 && !LauncherPreferences.PREF_KEYBOARD_AUTOPANNING)
                return insets;
            mImeHeight = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom;
            int translationY;
            // Autopanning (if keyboardPan wasn't clicked)
            if(mForcedPanningHeight == 0) {
                translationY = Tools.getTranslationFromCursorY(
                        (int)(Platform.cursorY * launcherGLView.getCursorRatioY() + 100),
                        launcherGLView.getHeight(),
                        mImeHeight,
                        0
                );
            } else
                translationY = mForcedPanningHeight == -1 ? mImeHeight : Math.clamp(mImeHeight - mForcedPanningHeight, 0, mImeHeight);
            animSurface.translationY(-translationY).start();
            animCursor.translationY(-translationY).start();
            return insets;
        });

        ingameControlsEditorArrayAdapter = new ArrayAdapter<>(this,
                space.drexclient.launcher.R.layout.drex_version_tool, getResources().getStringArray(R.array.menu_customcontrol));
        ingameControlsEditorListener = (parent, view, position, id) -> {
            switch(position) {
                case 0: mControlLayout.addControlButton(new ControlData("New")); break;
                case 1: mControlLayout.addDrawer(new ControlDrawerData()); break;
                case 2: mControlLayout.addJoystickButton(new ControlJoystickData()); break;
                case 3: mControlLayout.openLoadDialog(); break;
                case 4: mControlLayout.openSaveDialog(this); break;
                case 5: mControlLayout.openSetDefaultDialog(); break;
                case 6: mControlLayout.openExitDialog(this);
            }
        };

        // Recompute the gui scale when options are changed
        requestedScale = MCOptionUtils.requestedGuiScale();
        MCOptionUtils.addMCOptionListener(guiScaleListener);
        mControlLayout.setModifiable(false);

        // Set the activity for the executor. Must do this here, or else Tools.showErrorRemote() may not
        // execute the correct method
        ContextExecutor.setActivity(this);
        // Wait for the service before attaching the game surface.
        mServiceBound = bindService(gameServiceIntent, this, Context.BIND_AUTO_CREATE);
        if (!mServiceBound) {
            stopService(gameServiceIntent);
            Toast.makeText(this, R.string.main_please_restart, Toast.LENGTH_LONG).show();
            finish();
        }
    }

    private space.drexclient.launcher.authenticator.accounts.GameAccountBroker accountBroker;
    public String accountChannel() throws java.io.IOException {
        if(accountBroker==null) accountBroker=new space.drexclient.launcher.authenticator.accounts.GameAccountBroker(getCacheDir());
        return accountBroker.address();
    }
    public void openGameAccounts(boolean add){
        startActivityForResult(new Intent(this, space.drexclient.launcher.GameAccountsActivity.class), 731);
    }

    protected void initLayout(int resId) {
        setContentView(resId);
        bindValues();
        portableHud = new PortableHudEditor(this, instance);
        mControlLayout.setMenuListener(this);

        mDrawerPullButton.setOnClickListener(v -> onClickedMenu());
        launcherGLView.mCursorView.setCursorScale(LauncherPreferences.PREF_MOUSESCALE);
        weakCursor = new WeakReference<>(launcherGLView.mCursorView);

        try {
            File latestLogFile = new File(Tools.DIR_GAME_HOME, "latestlog.txt");
            if(!latestLogFile.exists() && !latestLogFile.createNewFile())
                throw new IOException("Failed to create a new log file");
            Logger.begin(latestLogFile.getAbsolutePath());

            Intent activityIntent = getIntent();
            Bundle extras = Objects.requireNonNull(activityIntent.getExtras());
            String version = extras.getString(INTENT_LAUNCH_VERSION);
            space.drexclient.launcher.ExitActivity.remember(this,activityIntent,version);
            File[] classpath = (File[]) extras.getSerializable(INTENT_LAUNCH_CLASSPATH);

            
            activityIntent.removeExtra(INTENT_LAUNCH_VERSION);
            activityIntent.removeExtra(INTENT_LAUNCH_CLASSPATH);

            setIntent(activityIntent);

            setTitle("DrexClient (" + version + ")");

            // Menu
            gameActionArrayAdapter = new ArrayAdapter<>(this,
                    space.drexclient.launcher.R.layout.item_simple_list_1, getResources().getStringArray(R.array.menu_ingame));
            gameActionClickListener = (parent, view, position, id) -> {
                switch(position) {
                     case 0: dialogForceClose(GameActivity.this); break;
                     case 1: openLogOutput(); break;
                     case 2: dialogSendCustomKey(); break;
                     case 3: openQuickSettings(); break;
                     case 4: openCustomControls(); break;
                }
            };

            launcherGLView.setSurfaceReadyListener(() -> {
                try {
                    Tools.runOnUiThread(() -> { if(PREF_VIRTUAL_MOUSE_START) launcherGLView.mCursorView.setVisibility(View.VISIBLE); });
                    if(version == null || classpath == null) {
                        Tools.runOnUiThread(()->{
                            Toast.makeText(this, R.string.main_please_restart, Toast.LENGTH_LONG).show();
                            finish();
                        });
                        return;
                    }
                    if (!GAME_RUNNING.compareAndSet(false, true)) return;
                    try {
                        runCraft(version, classpath);
                    } finally {
                        GAME_RUNNING.set(false);
                    }
                }catch (Throwable e){
                    Tools.showErrorRemote(e);
                }
            });
        } catch (Throwable e) {
            Tools.showError(this, e, true);
        }
    }

    private void loadControls() {
        try {
            // Load keys
            mControlLayout.loadLayout(instance.getLaunchControls());
        } catch(IOException e) {
            try {
                Log.w("MainActivity", "Unable to load the control file, loading the default now", e);
                mControlLayout.loadLayout(Tools.CTRLDEF_FILE);
            } catch (IOException ioException) {
                Tools.showError(this, ioException);
            }
        } catch (Throwable th) {
            Tools.showError(this, th);
        }
        mDrawerPullButton.setVisibility(mControlLayout.hasMenuButton() ? View.GONE : View.VISIBLE);
        mControlLayout.toggleControlVisible();
    }

    @Override
    public void onAttachedToWindow() {
        // Post to get the correct display dimensions after layout.
        mControlLayout.post(()->{
            Tools.getDisplayMetrics(this);
            loadControls();
        });
    }

    /** Boilerplate binding */
    private void bindValues(){
        mControlLayout = findViewById(R.id.main_control_layout);
        launcherGLView = findViewById(R.id.main_game_render_view);
        loggerView = findViewById(R.id.mainLoggerView);
        touchCharInput = findViewById(R.id.mainTouchCharInput);
        mDrawerPullButton = findViewById(R.id.drawer_button);
        mHotbarView = findViewById(R.id.hotbar_view);
        mLoadingScreen = findViewById(R.id.main_loading_screen);
    }

    @Override
    public void onResume() {
        super.onResume();
        ContextExecutor.setActivity(this);
        if (discordAlerts != null) discordAlerts.setForeground(true);
        if(PREF_ENABLE_GYRO && mGyroControl != null) mGyroControl.enable();
        PLATFORM.setHovered(true);
        if (Platform.isGrabbing()) updatePerformance(true);
    }

    @Override
    protected void onPause() {
        if(socialHub!=null)socialHub.releaseMic();
        if (discordAlerts != null) discordAlerts.setForeground(false);
        clearPauseMenu();
        if (portableHud != null) portableHud.setInGame(false);
        updatePerformance(false);
        ContextExecutor.clearActivity();
        if (mGyroControl != null) mGyroControl.disable();
        // Avoid going through the JNI each time.
        if (Platform.isGrabbing() && (socialHub == null || !socialHub.isOpen())){
            CallbackBridge.sendKeyPress(KeyEvent.KEYCODE_ESCAPE);
        }
        if(mQuickSettingSideDialog != null) {
            mQuickSettingSideDialog.cancel();
        }
        PLATFORM.setHovered(false);
        super.onPause();
    }

    @Override
    protected void onStart() {
        super.onStart();
        PLATFORM.setVisible(true);
    }

    @Override
    protected void onStop() {
        PLATFORM.setVisible(false);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        if (mServiceBound) {
            unbindService(this);
            mServiceBound = false;
            if (isFinishing() && !GAME_RUNNING.get()) stopService(new Intent(this, GameService.class));
        }
        if(socialHub!=null)socialHub.close();
        if (discordAlerts != null) discordAlerts.close();
        MCOptionUtils.removeMCOptionListener(guiScaleListener);
        if (portableHud != null) portableHud.setInGame(false);
        if (performanceRecorder != null) performanceRecorder.close();
        space.drexclient.launcher.DiscordPresence.leave(this);
        super.onDestroy();
        if(accountBroker!=null)try{accountBroker.close();}catch(java.io.IOException ignored){}
        ContextExecutor.clearActivity();
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);

        if(mGyroControl != null) mGyroControl.updateOrientation();
        // Layout resize is practically guaranteed on a configuration change, and `onConfigurationChanged`
        // does not implicitly start a layout. So, request a layout and expect the screen dimensions to be valid after the]
        // post.
        if(mControlLayout == null) return;
        mControlLayout.requestLayout();
        mControlLayout.post(()->{
            // Child of mControlLayout, so refreshing size here is correct
            launcherGLView.refreshSize();
            mControlLayout.refreshControlButtonPositions();
        });
    }

    @Override
    protected void onPostResume() {
        super.onPostResume();
        if(mLoadingScreen != null && !(PLATFORM instanceof DummyBackend)) hideLoadingScreen();
        if(launcherGLView != null)  // Useful when backing out of the app
            Tools.MAIN_HANDLER.postDelayed(() -> launcherGLView.refreshSize(), 500);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == 731 && accountBroker != null) {
            String id = resultCode == RESULT_OK && data != null ? data.getStringExtra("accountId") : null;
            try { accountBroker.microsoftResult(id == null ? "" : id); }
            catch (IOException e) { android.util.Log.w("DrexAccounts", "Unable to return account selection"); }
            return;
        }
        if (requestCode == 1 && resultCode == Activity.RESULT_OK) {
            // Reload PREF_DEFAULTCTRL_PATH
            // If the storage root got unmounted/unreadable we won't be able to load the file anyway,
            // and MissingStorageActivity will be started.
            if(!Tools.checkStorageRoot(this)) return;
            LauncherPreferences.loadPreferences(getApplicationContext());
            try {
                mControlLayout.loadLayout(LauncherPreferences.PREF_DEFAULTCTRL_PATH);
            } catch (IOException e) {
                e.printStackTrace();
            }
        }
    }

    private void runCraft(String versionId, File[] classpath) throws Throwable {
        Logger.appendToLog("--------- Starting game with Launcher Debug!");
        Tools.printLauncherInfo(versionId, instance.getLaunchArgs(), mGameRenderer.getCurrentRenderer(), this);
        JREUtils.redirectAndPrintJRELog();
        performanceGameVersion = versionId;
        GameRunner.launchGame(this, account, instance, versionId, classpath, mGameRenderer);
    }

    private void dialogSendCustomKey() {
        AlertDialog.Builder dialog = new AlertDialog.Builder(this);
        dialog.setTitle(R.string.control_customkey);
        dialog.setItems(KeycodeUtils.generateKeyName(), (dInterface, position) -> KeycodeUtils.execKeyIndex(position));
        dialog.show();
    }

    private final android.os.Handler pauseHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private long escapeTime;
    private int pauseFrameAtEscape;
    private AlertDialog pauseDialog;

    private PortableHudEditor portableHud;
    private boolean settingsRequested, syntheticEscape;
    private static int savedEditorKey = 344;

    public static int editorKeyCode() {
        int live = CallbackBridge.editorKey();
        return space.drexclient.launcher.input.LayoutConverter.keyCodeFromGLFW(live > 0 ? live : savedEditorKey);
    }

    static void setSavedEditorKey(int key) { savedEditorKey = key; }

    private final Runnable pauseForSettings = () -> {
        if (!settingsRequested || !Platform.isGrabbing() || !hasWindowFocus()) return;
        syntheticEscape = true;
        // Let Minecraft pause normally before opening the portable settings.
        CallbackBridge.sendKeyPress(KeyEvent.KEYCODE_ESCAPE);
    };

    public void onGameMenuKey(int key, int pauseFrame) {
        if (isInEditor || !hasWindowFocus()) return;
        if (key != KeyEvent.KEYCODE_ESCAPE) {
            settingsRequested = true;
            pauseHandler.removeCallbacks(pauseForSettings);
            pauseHandler.postDelayed(pauseForSettings, 450);
        }
        escapeTime = android.os.SystemClock.uptimeMillis();
        pauseFrameAtEscape = pauseFrame;
    }

    private void updatePerformance(boolean active) {
        if (performanceGameVersion == null || instance == null) return;
        String renderer = mGameRenderer.getCurrentRenderer().name();
        int resolution = Math.round(LauncherPreferences.PREF_SCALE_FACTOR * 100);
        if (active && performanceRecorder == null) {
            performanceRecorder = new PerformanceRecorder(instance, performanceGameVersion, renderer,
                    resolution, LauncherPreferences.PREF_RAM_ALLOCATION);
        }
        if (performanceRecorder != null) {
            performanceRecorder.setGameplayActive(active, performanceGameVersion, renderer, resolution);
        }
    }

    public void flushPerformance() {
        if (performanceRecorder != null) performanceRecorder.flush();
    }

    public void onGameGrabChanged(boolean grabbed) {
        updatePerformance(grabbed && getLifecycle().getCurrentState()
                .isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED));
        if (portableHud != null) portableHud.setInGame(grabbed);
        if (discordAlerts != null) discordAlerts.setShortcutVisible(grabbed && mLoadingScreen == null && !isInEditor);
        if (grabbed) {
            clearPauseMenu();
            return;
        }
        pauseHandler.removeCallbacks(pauseForSettings);
        if (escapeTime != 0 && android.os.SystemClock.uptimeMillis() - escapeTime <= 4000) {
            pauseHandler.removeCallbacks(checkPauseMenu);
            pauseHandler.postDelayed(checkPauseMenu, 350);
        }
        escapeTime = 0;
    }

    private final Runnable checkPauseMenu = new Runnable() {
        @Override public void run() {
            if (Platform.isGrabbing() || (!syntheticEscape && CallbackBridge.pauseFrameCount() != pauseFrameAtEscape)) {
                clearPauseMenu();
                return;
            }
            if (isFinishing() || isDestroyed() || isInEditor || (socialHub != null && socialHub.isOpen())) return;
            if (pauseDialog == null) {
                if (!hasWindowFocus()) return;
                if (settingsRequested) {
                    settingsRequested = false;
                    pauseDialog = portableHud.createDialog();
                } else pauseDialog = new AlertDialog.Builder(GameActivity.this)
                        .setTitle(R.string.drex_pause_title)
                        .setItems(R.array.drex_pause_actions, (dialog, choice) -> {
                            switch (choice) {
                                case 0: CallbackBridge.sendKeyPress(KeyEvent.KEYCODE_ESCAPE); break;
                                case 1: break; // Dismiss to Minecraft's own pause screen.
                                case 2: openQuickSettings(); break;
                                case 3: openCustomControls(); break;
                                case 4: portableHud.createDialog().show(); break;
                                case 5: socialHub.open(1); break;
                            }
                        }).create();
                pauseDialog.setOnDismissListener(dialog -> {
                    pauseHandler.removeCallbacks(this);
                    pauseDialog = null;
                });
                pauseDialog.show();
            }
            // A slow first frame may deliver the in-game Drex menu after this dialog opens.
            pauseHandler.postDelayed(this, 250);
        }
    };

    private void clearPauseMenu() {
        escapeTime = 0;
        syntheticEscape = false;
        settingsRequested = false;
        pauseHandler.removeCallbacks(pauseForSettings);
        pauseHandler.removeCallbacks(checkPauseMenu);
        if (pauseDialog != null) pauseDialog.dismiss();
    }

    boolean isInEditor;
    private void openCustomControls() {
        if(ingameControlsEditorListener == null || ingameControlsEditorArrayAdapter == null) return;

        mControlLayout.setModifiable(true);
        mDrawerPullButton.setVisibility(View.VISIBLE);
        isInEditor = true;
    }

    private void openLogOutput() {
        loggerView.setVisibility(View.VISIBLE);
    }

    void openQuickSettings() {
        if(mQuickSettingSideDialog == null) {
            mQuickSettingSideDialog = new QuickSettingSideDialog(this, mControlLayout) {
                @Override
                public void onResolutionChanged() {
                    launcherGLView.refreshSize();
                    mHotbarView.onResolutionChanged();
                    if (Platform.isGrabbing()) updatePerformance(true);
                }

                @Override
                public void onGyroStateChanged() {
                    mGyroControl.updateOrientation();
                    if (PREF_ENABLE_GYRO) {
                        mGyroControl.enable();
                    } else {
                        mGyroControl.disable();
                    }
                }

                @Override
                public void onButtonTransparencyChanged() {
                    mControlLayout.updateButtonOpacity();
                }
            };
        }
        mQuickSettingSideDialog.appear(true);
    }

    public static void toggleMouse(Context ctx) {
        // Avoid going through the JNI each time.
        if (Platform.isGrabbing()) return;
        GameCursorView cursorView = Tools.getWeakReference(weakCursor);
        if(cursorView == null) return;
        int toastString = 0;
        switch (cursorView.getVisibility()) {
            case View.GONE:
            case View.INVISIBLE:
                toastString = R.string.control_mouseon;
                cursorView.setVisibility(View.VISIBLE);
                break;
            case View.VISIBLE:
                toastString = R.string.control_mouseoff;
                cursorView.setVisibility(View.GONE);
                break;
        }

        if(toastString != 0) Toast.makeText(ctx, toastString, Toast.LENGTH_SHORT).show();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (socialHub != null && socialHub.isOpen()) {
            if (event.getKeyCode() == KeyEvent.KEYCODE_BACK || event.getKeyCode() == KeyEvent.KEYCODE_ESCAPE) {
                if (event.getAction() == KeyEvent.ACTION_UP) socialHub.dismiss();
                return true;
            }
            super.dispatchKeyEvent(event);
            return true;
        }
        if(isInEditor) {
            if(event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                if(event.getAction() == KeyEvent.ACTION_DOWN) mControlLayout.askToExit(this);
                return true;
            }
            return super.dispatchKeyEvent(event);
        }
        boolean handleEvent;
        if(!(handleEvent = launcherGLView.processKeyEvent(event))) {
            if (event.getKeyCode() == KeyEvent.KEYCODE_BACK && !touchCharInput.isEnabled()) {
                if(event.getAction() != KeyEvent.ACTION_UP) return true; // We eat it anyway
                CallbackBridge.sendKeyPress(KeyEvent.KEYCODE_ESCAPE);
                return true;
            }
        }
        return handleEvent;
    }

    public static void switchKeyboardState(boolean panning) {
        if(touchCharInput != null) {
            touchCharInput.switchKeyboardState();
            GameActivity.mForcedPanningHeight = panning ? -1 : 0;
        }
    }
    public static void toggleKeyboardState(boolean state, int panningHeight) {
        if(touchCharInput != null) {
            touchCharInput.setKeyboardState(state);
            GameActivity.mForcedPanningHeight = panningHeight;
        }
    }

    public void hideLoadingScreen(){
        if(mLoadingScreen == null) return;
        ((TextView) mLoadingScreen.findViewById(R.id.main_loading_screen_text)).setText(getString(R.string.loading_screen_booted, PLATFORM.backendName()));
        mLoadingScreen.animate()
                .alpha(0f)
                .setDuration(300)
                .withEndAction(() -> {
                    ((ViewGroup) mLoadingScreen.getParent()).removeView(mLoadingScreen);
                    mLoadingScreen = null;
                    if (discordAlerts != null) discordAlerts.setShortcutVisible(Platform.isGrabbing() && !isInEditor);
                })
                .start();
    }

    @Override
    public void onClickedMenu() {
        openLauncherDrawer();
    }

    void openLauncherDrawer() {
        VaultControls.open(this);
    }

    @Override
    public void exitEditor() {
        try {
            mControlLayout.loadLayout((CustomControls)null);
            mControlLayout.setModifiable(false);
            System.gc();
            mControlLayout.loadLayout(instance.getLaunchControls());
            mDrawerPullButton.setVisibility(mControlLayout.hasMenuButton() ? View.GONE : View.VISIBLE);
        } catch (Exception e) {
            Tools.showError(this,e);
        }

        isInEditor = false;
    }

    @Override
    public void onServiceConnected(ComponentName name, IBinder service) {
        if (isFinishing() || isDestroyed() || launcherGLView.mSurface != null) return;
        launcherGLView.start(GAME_RUNNING.get());
    }

    @Override
    public void onServiceDisconnected(ComponentName name) {

    }

    /*
     * Android 14 (or some devices, at least) seems to dispatch the the captured mouse events as trackball events
     * due to a bug(?) somewhere(????)
     */
    @RequiresApi(api = Build.VERSION_CODES.O)
    private boolean checkCaptureDispatchConditions(MotionEvent event) {
        int eventSource = event.getSource();
        // On my device, the mouse sends events as a relative mouse device.
        // Not comparing with == here because apparently `eventSource` is a mask that can
        // sometimes indicate multiple sources, like in the case of InputDevice.SOURCE_TOUCHPAD
        // (which is *also* an InputDevice.SOURCE_MOUSE when controlling a cursor)
        return (eventSource & InputDevice.SOURCE_MOUSE_RELATIVE) != 0 ||
                (eventSource & InputDevice.SOURCE_MOUSE) != 0;
    }

    @Override
    public boolean dispatchTrackballEvent(MotionEvent ev) {
        if(socialHub!=null&&socialHub.isOpen())return super.dispatchTrackballEvent(ev);
        if(Tools.isAndroid8OrHigher() && checkCaptureDispatchConditions(ev))
            return launcherGLView.dispatchCapturedPointerEvent(ev);
        else return super.dispatchTrackballEvent(ev);
    }
}
