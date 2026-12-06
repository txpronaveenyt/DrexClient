# DrexClient 2.0

Android launcher forked from MojoLauncher, branch `v3_openjdk`, commit `147e849742697327787c998d6f7f3e0db6a38444`. The source archive includes the original launcher modules and the four native/Java submodule checkouts at their pinned revisions. Original notices and licenses are included.

## Build on a Linux VPS

Use a JDK 21 installation with javac, Android SDK command-line tools, Git, unzip and internet access to Google's Maven repository, Maven Central, Fabric Maven, GitHub and JitPack. Point ANDROID_HOME at the installed SDK and include its cmdline-tools/latest/bin directory in PATH.

```bash
unzip DrexClient-2.0-GitHub-Source.zip -d DrexClient
cd DrexClient
sdkmanager --licenses
sdkmanager "platforms;android-36" "build-tools;35.0.0" "ndk;29.0.14206865" "cmake;3.22.1"
bash build-drex.sh
```

The build script builds the Fabric companion, packages it in the launcher and invokes the full sideload APK task. Android output is `app_drex/build/outputs/apk/full/sideload/app_drex-full-sideload.apk`. The client mod is `drex-fabric/build/libs/drex-cosmetics-0.2.0.jar`. For GitHub Actions, commit the extracted contents to your own repository and run **DrexClient Android**. Additional renderer AARs belong in `app_drex/libs` before building. Drex's optional LTW/Mesa distributions depend on upstream artifact availability. The source includes LTW native libraries.

## First launch

Choose an account method, finish signing in, then select or create a game profile using the version picker. Launch Minecraft from Home. The Android package uses its own app data directory. The version list, Java runtimes and mod-loader installers come from Drex.

## In game

Minecraft renders the home and Esc menus. The title background uses panorama textures from the active resource pack. The Mods and camera shortcuts use installed Mod Menu and Replay Mod respectively. Right Shift and the red Drex toolbar button open the HUD editor. Drag enabled readouts, toggle snapping or guides, and choose Drex Settings to search modules or rebind the editor key. HUD choices and positions are saved in the active game's `config/drexclient/menu/modules.properties`. The rich menus include mappings for Minecraft 1.20.1, 1.21.1 and 1.21.11. Other versions can use the Android pause menu and HUD settings when the game releases its mouse grab.

## Local cosmetics and title logo

Create a dedicated Fabric 1.21.1 profile, choose it on Home and open **Library → Wardrobe**. Tap **Install DrexClient Cosmetics in this profile**. The install button requires a standard Fabric version ID and a dedicated instance directory. For a custom profile, install the companion JAR manually in its mods directory. Shared mods folders can affect other versions, so use a dedicated instance for the companion. Import a 64 × 64 skin or a 64 × 32 cape and restart Minecraft. The title logo and local player textures are supplied by the companion. Other players see the skin supplied by the server/account service. The Android menus and HUD can be used without the companion.


## Signing sideload releases

For public distribution, set DREX_KEYSTORE to the absolute path of your private keystore, and set DREX_STORE_PASSWORD, DREX_KEY_ALIAS and DREX_KEY_PASSWORD before assembling FullSideload. Keep that keystore outside the project. With no DREX_KEYSTORE, FullSideload uses the existing development certificate for compatibility with test installations. Plan the signing transition before publishing a production build.
