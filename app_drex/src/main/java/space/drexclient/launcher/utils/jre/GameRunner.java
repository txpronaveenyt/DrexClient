package space.drexclient.launcher.utils.jre;

import android.content.Context;
import android.util.ArrayMap;
import android.util.Base64;
import android.util.Log;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import space.drexclient.launcher.Architecture;
import space.drexclient.launcher.JVersionList;
import space.drexclient.launcher.Logger;
import space.drexclient.launcher.Tools;
import space.drexclient.launcher.authenticator.AuthType;
import space.drexclient.launcher.authenticator.accounts.Account;
import space.drexclient.launcher.game.renderer.def.Renderers;
import space.drexclient.launcher.game.renderer.impl.GLESRenderSpec;
import space.drexclient.launcher.instances.Instance;
import space.drexclient.launcher.utils.lifecycle.LifecycleAwareAlertDialog;
import space.drexclient.launcher.multirt.MultiRTUtils;
import space.drexclient.launcher.multirt.Runtime;
import space.drexclient.launcher.prefs.LauncherPreferences;
import space.drexclient.launcher.game.renderer.GameRenderer;
import space.drexclient.launcher.game.renderer.RenderSpec;
import space.drexclient.launcher.utils.DateUtils;
import space.drexclient.launcher.utils.FileUtils;
import space.drexclient.launcher.utils.GpuUtils;
import space.drexclient.launcher.utils.GameOptionsUtils;
import space.drexclient.launcher.utils.JREUtils;
import space.drexclient.launcher.instances.ServerAddress;
import space.drexclient.launcher.utils.JSONUtils;
import space.drexclient.launcher.utils.MCOptionUtils;
import space.drexclient.launcher.utils.OldVersionsUtils;
import space.drexclient.launcher.utils.plugins.LibraryPlugin;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import space.drexclient.launcher.R;

public class GameRunner {
    /**
     * Optimization mods based on Sodium can mitigate the render distance issue. Check if Sodium
     * or its derivative is currently installed to skip the render distance check.
     * @param gameDir current game directory
     * @return whether sodium or a sodium-based mod is installed
     */
    private static boolean hasSodium(File gameDir) {
        File modsDir = new File(gameDir, "mods");
        File[] mods = modsDir.listFiles(file -> file.isFile() && file.getName().endsWith(".jar"));
        if(mods == null) return false;
        for(File file : mods) {
            String name = file.getName();
            if(name.contains("sodium") ||
                    name.contains("embeddium") ||
                    name.contains("rubidium")) return true;
        }
        return false;
    }

    /**
     * Check if Angelica is currently installed to allow usage of LTW
     * @param gameDir current game directory
     * @return whether Angelica is installed
     */
    private static boolean hasAngelica(File gameDir) {
        File modsDir = new File(gameDir, "mods");
        File[] mods = modsDir.listFiles(file -> file.isFile() && file.getName().endsWith(".jar"));
        if(mods == null) return false;
        for(File file : mods) {
            String name = file.getName();
            if(name.contains("angelica")) return true;
        }
        return false;
    }

    /**
     * Initialize OpenGL and do checks to see if the GPU of the device is affected by the render
     * distance issue.

     * Currently only checks whether the user has an Adreno GPU capable of OpenGL ES 3.

     * This issue is caused by a very severe limit on the amount of GL buffer names that could be allocated
     * by the Adreno properietary GLES driver.

     * @return whether the GPU is affected by the Large Thin Wrapper render distance issue on vanilla
     */

    private static boolean affectedByRenderDistanceIssue(JVersionList.Version version) throws ParseException {
        if(LauncherPreferences.PREF_USE_ANGLE) return false;
        GpuUtils.GLInfo info = GpuUtils.getGlInfo();
        return info.isAdreno() &&
                info.glesMajorVersion >= 3 &&
                // 1.21.5 fixes the RD issue, released on march 25 2025
                DateUtils.dateBefore(DateUtils.getOriginalReleaseDate(version), 2025, 2, 25);
    }

    private static boolean checkRenderDistance(JVersionList.Version version, File gamedir) throws ParseException {
        if(!affectedByRenderDistanceIssue(version)) return false;
        if(hasSodium(gamedir)) return false;
        try {
            MCOptionUtils.load();
        }catch (Exception e) {
            Log.e("Tools", "Failed to load config", e);
        }
        int renderDistance = GameOptionsUtils.parseIntDefault(MCOptionUtils.get("renderDistance"),12);
        // 7 is the render distance "magic number" above which MC creates too many buffers
        // for Adreno's OpenGL ES implementation
        return renderDistance > 7;
    }

    private static boolean isGl4esCompatible(JVersionList.Version version) throws Exception{
        return DateUtils.dateBefore(DateUtils.getOriginalReleaseDate(version), 2025, 1, 7);
    }

    private static boolean isCompatContext(JVersionList.Version version) throws Exception{
        // Day before the release date of 21w10a, the first OpenGL 3 Core Minecraft version
        return DateUtils.dateBefore(DateUtils.getOriginalReleaseDate(version), 2021, 3, 9);
    }

    private static boolean showDialog(AppCompatActivity activity, int message) throws InterruptedException {
        LifecycleAwareAlertDialog.DialogCreator dialogCreator = ((alertDialog, dialogBuilder) ->
                dialogBuilder.setMessage(activity.getString(message))
                        .setCancelable(false)
                        .setPositiveButton(android.R.string.ok, (d, w)->{}));
        return LifecycleAwareAlertDialog.haltOnDialog(activity.getLifecycle(), activity, dialogCreator);
    }

    // Autoswitch to provided renderer if supported, otherwise - crash with resId dialog message
    private static void switchRendererIfSupported(boolean support,
                                                  RenderSpec renderer,
                                                  GameRenderer gameRenderer,
                                                  Instance instance,
                                                  AppCompatActivity activity,
                                                  int resId) throws InterruptedException, IOException {
        if(support) {
            instance.renderer = renderer.tag();
            instance.write();
            gameRenderer.setCurrentRenderer(renderer);
        }else {
            showDialog(activity, resId);
            System.exit(0);
        }
    }

    public static void launchGame(final space.drexclient.launcher.game.GameActivity activity, Account account,
                                  Instance instance, String versionId, File[] classpath, GameRenderer gameRenderer) throws Throwable {
        byte[] elyMetadata = null;
        boolean elyOffline = false;
        if (account.authType == AuthType.ELY_BY) {
            try {
                elyMetadata = ElyByInjector.fetchMetadata(new URL(ElyByInjector.API));
            } catch (IOException exception) {
                Log.w("GameRunner", "Could not prepare Ely.by authentication", exception);
                Logger.appendToLog("Ely.by authentication metadata unavailable.");
                AtomicBoolean playOffline = new AtomicBoolean();
                boolean closed = LifecycleAwareAlertDialog.haltOnDialog(activity.getLifecycle(), activity, (dialog, builder) ->
                        builder.setMessage(R.string.ely_game_unavailable)
                                .setPositiveButton(R.string.ely_play_offline, (d, w) -> playOffline.set(true))
                                .setNegativeButton(R.string.ely_back_to_launcher, (d, w) -> {}));
                if (closed) return;
                if (!playOffline.get()) {
                    Tools.restartLauncherActivity(activity);
                    Tools.fullyExit();
                    return;
                }
                account = account.toLocal();
                elyOffline = true;
            }
        }

        int freeDeviceMemory = Tools.getFreeDeviceMemory(activity);
        int localeString;
        int freeAddressSpace = Architecture.is32BitsDevice() ? Tools.getMaxContinuousAddressSpaceSize() : -1;
        Log.i("MemStat", "Free RAM: " + freeDeviceMemory + " Addressable: " + freeAddressSpace);
        boolean showAddressMemoryWarning = freeDeviceMemory > freeAddressSpace && freeAddressSpace != -1;
        if(showAddressMemoryWarning) {
            freeDeviceMemory = freeAddressSpace;
            localeString = R.string.address_memory_warning_msg;
        } else {
            localeString = R.string.memory_warning_msg;
        }

        if(LauncherPreferences.PREF_RAM_ALLOCATION > freeDeviceMemory && LauncherPreferences.PREF_SHOW_MEMORY_WARNING_DIALOG) {
            int finalDeviceMemory = freeDeviceMemory;
            LifecycleAwareAlertDialog.DialogCreator dialogCreator = (dialog, builder) -> {
                int reduced=Math.max(1,Math.min(LauncherPreferences.PREF_RAM_ALLOCATION-1,finalDeviceMemory*3/4));
                android.view.View panel=activity.getLayoutInflater().inflate(R.layout.drex_memory,null);
                ((android.widget.TextView)panel.findViewById(R.id.memory_detail)).setText(activity.getString(localeString,finalDeviceMemory,LauncherPreferences.PREF_RAM_ALLOCATION)+"\n\nReduced allocation: "+reduced+" MB");
                builder.setView(panel);
                panel.findViewById(R.id.memory_reduce).setOnClickListener(v->{
                    LauncherPreferences.PREF_RAM_ALLOCATION=reduced;
                    LauncherPreferences.DEFAULT_PREF.edit().putInt("allocation",reduced).apply();
                    dialog.dismiss();
                });
                panel.findViewById(R.id.memory_hide).setOnClickListener(v->{
                    LauncherPreferences.PREF_SHOW_MEMORY_WARNING_DIALOG=false;
                    LauncherPreferences.DEFAULT_PREF.edit().putBoolean("showMemoryWarning",false).apply();
                    dialog.dismiss();
                });
                panel.findViewById(R.id.memory_ok).setOnClickListener(v->dialog.dismiss());
            };


                if (LifecycleAwareAlertDialog.haltOnDialog(activity.getLifecycle(), activity, dialogCreator)) {
                    return; // If the dialog's lifecycle has ended, return without
                    // actually launching the game, thus giving us the opportunity
                    // to start after the activity is shown again
                }
            }
        File gamedir = instance.getGameDirectory();
        JVersionList.Version versionInfo = Tools.getVersionInfo(versionId);
        // We don't need the library list, the asset index, client download info for the code below
        versionInfo.libraries = null;
        versionInfo.downloads = null;

        RenderSpec renderer = gameRenderer.getCurrentRenderer();

        if(!versionInfo.disableRendererChecks) {
            // Switch renderer to GL4ES when running a compat context version on LTW
            if(isCompatContext(versionInfo) && !hasAngelica(gamedir) && renderer instanceof GLESRenderSpec.LTWRenderSpec) {
                switchRendererIfSupported(true, GameRenderer.getKnownRenderer(Renderers.GL4ES_RENDERER), gameRenderer, instance, activity, 0);
            }

            boolean isGl4es = renderer instanceof GLESRenderSpec.GL4ESRenderSpec;
            RenderSpec ltw = GameRenderer.getKnownRenderer(Renderers.LTW_RENDERER);
            boolean ltwSupported = ltw != null && ltw.compatibleDevice(activity);
            // Block Sodium from running with GL4ES on 1.17+
            if(!isCompatContext(versionInfo) && isGl4es && hasSodium(gamedir)) {
                switchRendererIfSupported(ltwSupported, ltw, gameRenderer, instance, activity, R.string.compat_sodium_not_supported);
            }

            // Switch renderer to LTW when running 1.21.5
            if(!isGl4esCompatible(versionInfo) && isGl4es) {
                switchRendererIfSupported(ltwSupported, ltw, gameRenderer, instance, activity, R.string.compat_version_not_supported);
            }
        }

        boolean isLtw = renderer instanceof GLESRenderSpec.LTWRenderSpec;

        if(isLtw && checkRenderDistance(versionInfo, gamedir)) {
            if(showDialog(activity, R.string.ltw_render_distance_warning_msg)) return;
            // If the code goes here, it means that the user clicked "OK". Fix the render distance.
            try {
                MCOptionUtils.set("renderDistance", "7");
                MCOptionUtils.save();
            }catch (Exception e) {
                Log.e("Tools", "Failed to fix render distance setting", e);
            }
        }

        GameOptionsUtils.fixOptions(isLtw);

        if(isLtw && GpuUtils.getGlInfo().forcedMsaa) {
            if(showDialog(activity, R.string.ltw_4x_msaa_warning_msg)) return;
        }

        int requiredJavaVersion = 8;
        if(versionInfo.javaVersion != null) requiredJavaVersion = versionInfo.javaVersion.majorVersion;

        Runtime runtime = MultiRTUtils.forceReread(pickRuntime(instance, requiredJavaVersion));

        // Pre-process specific files
        disableSplash(gamedir);

        // Select the appropriate openGL version
        OldVersionsUtils.selectOpenGlVersion(versionInfo);

        try {
            WidgetTheme.install(gamedir, classpath, new AndroidWidgetArt(activity.getAssets()));
        } catch (Exception e) {
            Log.w("GameRunner", "Could not apply Drex widget textures", e);
        }

        ArrayList<String> launchClassPath = new ArrayList<>(classpath.length);
        for(int i = 0; i < classpath.length; i++) {
            File classpathEntry = classpath[i];
            String entryPath = classpathEntry.getAbsolutePath();
            if(!classpathEntry.exists()) {
                Log.w("GameRunner", "Skipped classpath entry " + entryPath + " because it is missing");
            }
            launchClassPath.add(entryPath);
            // Unreference the classpath entry to avoid retaining it on heap
            classpath[i] = null;
        }
        launchClassPath.trimToSize();

        List<String> javaArgList = new ArrayList<>();

        if (versionInfo.logging != null && versionInfo.logging.client != null && versionInfo.logging.client.file != null) {
            String configFile = Tools.DIR_DATA + "/security/" + versionInfo.logging.client.file.id.replace("client", "log4j-rce-patch");
            if (!new File(configFile).exists()) {
                configFile = Tools.DIR_GAME_NEW + "/" + versionInfo.logging.client.file.id;
            }
            javaArgList.add("-Dlog4j.configurationFile=" + configFile);
        }

        // This allows some mods to use additional libs provided via plugin so we don't need to bloat our app with uncommon stuff
        String additionalNativesDir;
        LibraryPlugin natives;
        if((natives = LibraryPlugin.discoverPlugin(activity, LibraryPlugin.ID_NATIVES_PLUGIN)) != null){
            additionalNativesDir = natives.getLibraryPath();
            File dir = new File(additionalNativesDir);
            if(dir.isDirectory()){
                String overrides = String.join(" ", dir.list((f, s) -> s.endsWith(".so")));
                JREUtils.setLibraryOverrides(additionalNativesDir, overrides);
            }
            additionalNativesDir = ':' + additionalNativesDir;
        } else additionalNativesDir = "";

        versionInfo.logging = null;

        File versionSpecificNativesDir = new File(Tools.DIR_CACHE, "natives/"+versionId);
        if(versionSpecificNativesDir.exists()) {
            String dirPath = JavaRunner.resolveJvmDirectory(versionSpecificNativesDir).getAbsolutePath();
            javaArgList.add("-Djava.library.path="+dirPath+":"+Tools.NATIVE_LIB_DIR+additionalNativesDir);
            javaArgList.add("-Djna.boot.library.path="+dirPath);
            // Sometimes, the game can extract natives itself onto this path
            javaArgList.add("-Dorg.lwjgl.librarypath="+dirPath);
        } else {
            javaArgList.add("-Djava.library.path="+Tools.NATIVE_LIB_DIR+additionalNativesDir);
        }

        File lwjglExtractDir = new File(Tools.DIR_CACHE, "lwjgl_native/"+versionId);
        FileUtils.ensureDirectory(lwjglExtractDir);
        String lwjglExtractPath = JavaRunner.resolveJvmDirectory(lwjglExtractDir).getAbsolutePath();
        Logger.appendToLog("LWJGL native cache directory: " + lwjglExtractPath);
        javaArgList.add("-Dorg.lwjgl.system.SharedLibraryExtractPath=" + lwjglExtractPath);

        if (runtime.javaVersion >= 17) {
            if(activity instanceof space.drexclient.launcher.game.GameActivity)
                javaArgList.add("-Ddrex.account.channel="+((space.drexclient.launcher.game.GameActivity)activity).accountChannel());
            WardrobeBootstrap.attach(activity,instance,javaArgList);
            File menuJar = space.drexclient.launcher.tasks.AsyncAssetManager.ensureMenuEngine(activity);
            javaArgList.add("-Ddrex.menu.dir=" + instance.ensureMenuTheme().getAbsolutePath());
            javaArgList.add("-Xbootclasspath/a:" + menuJar.getAbsolutePath());
        }
        if (elyMetadata != null) addElyByInjectorArgs(javaArgList, elyMetadata);
        addNoBlocklistArgs(javaArgList);

        mergeMoJsonArgs(javaArgList, getMoJsonJvmArgs(versionId));

        javaArgList.addAll(JREUtils.parseJavaArguments(instance.getLaunchArgs()));
        if (runtime.javaVersion >= 17) {
            String realm = account.authType == AuthType.ELY_BY ? "ely"
                    : account.authType == AuthType.MICROSOFT ? "microsoft" : "local";
            javaArgList.add("-Ddrex.cosmetic.realm=" + realm);
            javaArgList.add("-Ddrex.account.mode=" + (account.authType == AuthType.LOCAL ? "Offline" : "Online"));
            javaArgList.add("-Ddrex.cosmetic.elyOffline=" + elyOffline);
            Logger.appendToLog("Wardrobe account provider: " + realm + (elyOffline ? " (Ely.by offline fallback)" : ""));
        }

        Map<String, String> versionEnvMap = versionInfo.environment;

        // TODO: this should be decoupled from GameRunner completely
        gameRenderer.setupEnvironment(activity);
        JREUtils.setGameEnvironment(activity, versionEnvMap);
        boolean changedDirectory = JREUtils.chdir(gamedir.getAbsolutePath()) == 0;
        File launchDirectory = gamedir;
        if (changedDirectory && versionId.startsWith("fabric-loader-")) {
            // Fabric's NIO cache needs the same directory the JVM sees inside Android containers.
            byte[] workingDirectory = JREUtils.getWorkingDirectory();
            if (workingDirectory != null) {
                launchDirectory = new File(new String(workingDirectory, StandardCharsets.UTF_8));
                if (!launchDirectory.equals(gamedir)) {
                    Logger.appendToLog("Resolved Fabric game directory: " + launchDirectory);
                }
            }
        }
        File remapBackup = FabricRemapCache.backUpBlockingFile(launchDirectory, versionId);
        if (remapBackup != null) {
            Logger.appendToLog("Moved a file blocking Fabric's remap directory to " + remapBackup);
        }
        List<String> launchArgs = getMoJsonClientArgs(account, versionInfo, launchDirectory);
        String release = versionId;
        try {
            JVersionList.Version profile = Tools.getVersionInfo(versionId, true);
            if (profile.inheritsFrom != null && !profile.inheritsFrom.isEmpty()) release = profile.inheritsFrom;
        } catch (RuntimeException e) {
            Log.w("GameRunner", "Using selected profile version", e);
        }
        String server = activity.getIntent().getStringExtra(
                space.drexclient.launcher.game.GameActivity.INTENT_LAUNCH_SERVER);
        if (server != null) {
            try {
                ServerAddress.parse(server).addLaunchArguments(release, launchArgs);
            } catch (IllegalArgumentException invalid) {
                Log.w("GameRunner", "Ignoring invalid server address");
            }
        }

        versionInfo.arguments = null;
        versionInfo.minecraftArguments = null;
        versionInfo.assets = null;
        versionInfo.assetIndex = null;

        if(!gameRenderer.maybeSetupRenderer()) {
            if(showDialog(activity, R.string.gr_err_renderer_load_Failed)) return;
            System.exit(0);
        }
        javaArgList.add("-Dorg.lwjgl.opengl.libname=libGLDrex.so");
        javaArgList.add("-Dorg.lwjgl.freetype.libname="+ Tools.NATIVE_LIB_DIR+"/libfreetype.so");

        activity.runOnUiThread(() -> Toast.makeText(activity, activity.getString(R.string.autoram_info_msg,LauncherPreferences.PREF_RAM_ALLOCATION), Toast.LENGTH_SHORT).show());

        Log.i("GameRunner", "Starting "+versionId);

        String mainClass = versionInfo.mainClass;

        try {
            JavaRunner.nativeSetupExit(activity);
            space.drexclient.launcher.DiscordPresence.game(activity, release, account.username);
            try {
                JavaRunner.startJvm(runtime, javaArgList, launchClassPath, mainClass, launchArgs);
            } finally {
                activity.flushPerformance();
                space.drexclient.launcher.DiscordPresence.leave(activity);
            }
        }catch (VMLoadException e) {
            LifecycleAwareAlertDialog.DialogCreator dialogCreator = (dialog, builder) ->
                builder.setMessage(e.toString(activity)).setPositiveButton(android.R.string.ok, (d, w)->{});

            if(LifecycleAwareAlertDialog.haltOnDialog(activity.getLifecycle(), activity, dialogCreator)) {
                return;
            }
        }

        Tools.restartLauncherActivity(activity);
        Tools.fullyExit();
    }

    private static void disableSplash(File dir) {
        File configDir = new File(dir, "config");
        if(FileUtils.ensureDirectorySilently(configDir)) {
            File forgeSplashFile = new File(dir, "config/splash.properties");
            String forgeSplashContent = "enabled=true";
            try {
                if (forgeSplashFile.exists()) {
                    forgeSplashContent = Tools.read(forgeSplashFile.getAbsolutePath());
                }
                if (forgeSplashContent.contains("enabled=true")) {
                    Tools.write(forgeSplashFile,
                            forgeSplashContent.replace("enabled=true", "enabled=false"));
                }
            } catch (IOException e) {
                Log.w(Tools.APP_NAME, "Could not disable Forge 1.12.2 and below splash screen!", e);
            }
        } else {
            Log.w(Tools.APP_NAME, "Failed to create the configuration directory");
        }
    }

    private static void addElyByInjectorArgs(List<String> javaArgList, byte[] metadata) {
        javaArgList.add("-Dauthlibinjector.yggdrasil.prefetched=" + Base64.encodeToString(metadata, Base64.NO_WRAP));
        javaArgList.add("-javaagent:" + Tools.DIR_DATA + "/authlib-injector/authlib-injector.jar=" + ElyByInjector.API);
    }

    private static void addNoBlocklistArgs(List<String> javaArgList) {
        if(!LauncherPreferences.PREF_DISABLE_BLOCKLIST) return;
        javaArgList.add("-javaagent:"+Tools.DIR_DATA+"/noblocklist/NoBlocklist-1.0-SNAPSHOT-all.jar");
    }

    // Skip setting essential flags from the version JSON as we already override them
    private static boolean shouldSkipArg(String arg) {
        final String[] args = {
                "-Djava.library.path=",
                "-Djna.tmpdir=",
                "-Dorg.lwjgl.system.SharedLibraryExtractPath=",
                "-Dio.netty.native.workdir="
        };
        for(String s : args) {
            if(arg.startsWith(s)) return true;
        }
        return false;
    }

    private static void mergeMoJsonArgs(List<String> userArgs, List<String> moJsonArgs) {
        for(String arg : moJsonArgs) {
            if(shouldSkipArg(arg)) continue;
            userArgs.add(arg);
        }
    }

    private static List<String> getMoJsonJvmArgs(String versionName) {
        JVersionList.Version versionInfo = Tools.getVersionInfo(versionName, true);
        // Parse Forge 1.17+ additional JVM Arguments
        if (versionInfo.arguments == null || versionInfo.arguments.jvm == null) {
            return Collections.emptyList();
        }

        Map<String, String> varArgMap = new ArrayMap<>();
        varArgMap.put("classpath_separator", ":");
        varArgMap.put("library_directory", Tools.DIR_HOME_LIBRARY);
        varArgMap.put("version_name", versionInfo.id);
        varArgMap.put("natives_directory", Tools.NATIVE_LIB_DIR);

        List<String> clientVmArgs = new ArrayList<>();
        if (versionInfo.arguments != null) {
            for (Object arg : versionInfo.arguments.jvm) {
                if (arg instanceof String) {
                    clientVmArgs.add((String) arg);
                } //TODO: implement (?maybe?)
            }
        }
        return JSONUtils.insertJSONValueList(clientVmArgs, varArgMap);
    }

    private static List<String> getMoJsonClientArgs(Account profile, JVersionList.Version versionInfo, File gameDir) {
        String username = profile.username;
        String versionName = versionInfo.id;
        if (versionInfo.inheritsFrom != null) {
            versionName = versionInfo.inheritsFrom;
        }

        String userType = "mojang";
        try {
            Date creationDate = DateUtils.getOriginalReleaseDate(versionInfo);
            // Minecraft 22w43a which adds chat reporting (and signing) was released on
            // 26th October 2022. So, if the date is not before that (meaning it is equal or higher)
            // change the userType to MSA to fix the missing signature
            if(creationDate != null && !DateUtils.dateBefore(creationDate, 2022, 9, 26)) {
                userType = "msa";
            }
        }catch (ParseException e) {
            Log.e("CheckForProfileKey", "Failed to determine profile creation date, using \"mojang\"", e);
        }


        Map<String, String> varArgMap = new ArrayMap<>();
        varArgMap.put("auth_session", profile.accessToken); // For legacy versions of MC
        varArgMap.put("auth_access_token", profile.accessToken);
        varArgMap.put("auth_player_name", username);
        varArgMap.put("auth_uuid", profile.profileId.replace("-", ""));
        varArgMap.put("auth_xuid", profile.xuid);
        varArgMap.put("assets_root", Tools.ASSETS_PATH);
        varArgMap.put("assets_index_name", versionInfo.assetIndexName());
        varArgMap.put("game_assets", Tools.ASSETS_PATH + File.separator + "virtual" + File.separator + versionInfo.assets);
        varArgMap.put("game_directory", gameDir.getAbsolutePath());
        varArgMap.put("user_properties", "{}");
        varArgMap.put("user_type", userType);
        varArgMap.put("version_name", versionName);
        varArgMap.put("version_type", versionInfo.type);

        List<String> clientArgs = new ArrayList<>();
        if (versionInfo.arguments != null && versionInfo.arguments.game != null) {
            // Support Minecraft 1.13+
            for (Object arg : versionInfo.arguments.game) {
                if (arg instanceof String) {
                    clientArgs.add((String) arg);
                } //TODO: implement else clause
            }
        }
        if(versionInfo.minecraftArguments != null){
            clientArgs.addAll(splitAndFilterEmpty(versionInfo.minecraftArguments));
        }
        return JSONUtils.insertJSONValueList(clientArgs, varArgMap);
    }

    private static List<String> splitAndFilterEmpty(String argStr) {
        List<String> strList = new ArrayList<>();
        for (String arg : argStr.split(" ")) {
            if (!arg.isEmpty()) {
                strList.add(arg);
            }
        }
        return strList;
    }

    public static @NonNull String pickRuntime(Instance instance, int targetJavaVersion) {
        String runtime = Tools.getSelectedRuntime(instance);
        String profileRuntime = instance.selectedRuntime;
        Runtime pickedRuntime = MultiRTUtils.read(runtime);
        if(runtime == null || pickedRuntime.javaVersion == 0 || pickedRuntime.javaVersion < targetJavaVersion) {
            String preferredRuntime = MultiRTUtils.getNearestJreName(targetJavaVersion);
            if(preferredRuntime == null) throw new RuntimeException("Failed to autopick runtime!");
            if(profileRuntime != null) {
                instance.selectedRuntime = preferredRuntime;
                instance.maybeWrite();
            }
            runtime = preferredRuntime;
        }
        return runtime;
    }
}
