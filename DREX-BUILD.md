# DrexClient 4.0.4

Android launcher forked from MojoLauncher, branch `v3_openjdk`, commit `147e849742697327787c998d6f7f3e0db6a38444`. The source archive includes the original launcher modules and the four native/Java submodule checkouts at their pinned revisions. Original notices and licenses are included.

## Build on a Linux VPS

Use JDK 21, Gradle 9.2.1 for the modern cosmetics companion, Android SDK command-line tools, Git, unzip and internet access to Google's Maven repository, Maven Central, Fabric Maven, GitHub and JitPack. Point ANDROID_HOME at the installed SDK and include its cmdline-tools/latest/bin directory in PATH. Put Gradle 9.2.1 on PATH or set DREX_MODERN_GRADLE to its executable. The wrapper builds the launcher and the 1.21.1 companion.

```bash
unzip DrexClient-4.0.4-Source.zip
cd drexclient-source
sdkmanager --licenses
sdkmanager "platforms;android-36" "build-tools;35.0.0" "ndk;29.0.14206865" "cmake;3.22.1"
bash build-drex.sh
./gradlew :app_drex:bundleFullGplay
```

The build script builds both Fabric companions, packages them in the launcher and invokes the full sideload APK task. The Play bundle is written to `app_drex/build/outputs/bundle/fullGplay/app_drex-full-gplay.aab`. Set the distribution signing variables before building the bundle to sign it with your existing Play upload key. Android output is `app_drex/build/outputs/apk/full/sideload/app_drex-full-sideload.apk`. The client mod is `drex-fabric/build/libs/drex-cosmetics-0.2.0.jar`. For GitHub Actions, commit the extracted contents to your own repository and run **DrexClient Android**. Additional renderer AARs belong in `app_drex/libs` before building. Drex's optional LTW/Mesa distributions depend on upstream artifact availability. The source includes LTW native libraries.

## First launch

Choose an account method, finish signing in, then select or create a game profile using the version picker. Launch Minecraft from Home. The `com.drexclient.fun` package has a separate app data directory from earlier builds. Export or back up any old worlds and profiles before removing the earlier app. The version list, Java runtimes and mod-loader installers come from Drex.

## In game

Minecraft renders the home and Esc menus. The title background uses panorama textures from the active resource pack. The Mods and camera shortcuts use installed Mod Menu and Replay Mod respectively. Right Shift and the red Drex toolbar button open the HUD editor. Drag enabled readouts, toggle snapping or guides, and choose Drex Settings to search modules or rebind the editor key. HUD choices and positions are saved in the active game's `config/drexclient/menu/modules.properties`. The rich menus include mappings for Minecraft 1.20.1, 1.21.1 and 1.21.11. Other versions can use the Android pause menu and HUD settings when the game releases its mouse grab.

## Local cosmetics and title logo

Open **Wardrobe** in the launcher or the Minecraft menu. Import a 64 × 64 PNG skin
or a 64 × 32 PNG cape. Standard Fabric 1.21.1 and 1.21.11 profiles load the
bundled companion on launch. The textures apply to the local player and can
be changed while Minecraft is running. Use the in-game Online Collection
for server-synced cosmetics. Drex Mark is included for local players without
an account link.

## Signing sideload releases

For public distribution, set DREX_KEYSTORE to the absolute path of your private keystore, and set DREX_STORE_PASSWORD, DREX_KEY_ALIAS and DREX_KEY_PASSWORD before assembling FullSideload. Keep that keystore outside the project. With no DREX_KEYSTORE, FullSideload uses the build environment's development certificate. Android requires the same signing key for an in-place update. Plan the signing transition before publishing a production build.


## Red Vault and AI Assistant

Version 3.1.2.4 uses the Vault profile library and the in-game Game Controls
panel. The Mods tab searches Modrinth using the selected profile's exact game
version and loader. Mod installs target isolated profile data and verify the
downloaded files before saving them.

The prompt assistant uses the existing Drex HTTPS API service. See
[the service setup](cosmetics-service/README.md#drex-assistant). The default
launcher endpoint is `https://api.drexclient.fun/v1/assistant`. To use a
different host, set `DREX_ASSISTANT_URL=https://your-host.example/v1/assistant`
in a build's Gradle properties. Keep provider credentials in the VPS service
environment and out of Gradle.

Verified suggestions appear with checkboxes and Install all, Install selected,
Remove all and Remove selected actions. The launcher runs each action on the
profile used for the request. Installs include required dependencies. Removals
match the selected projects' mod files against Modrinth hashes and leave other
mods alone.

## Discord Hub

Connect from **Friends** in the launcher or **Discord** in Minecraft. Both share the
same Android Keystore-encrypted sign-in. In the Discord Developer Portal, open application `1575432013152780359` and register
`discord-1575432013152780359:/authorize/callback` under OAuth2 Redirects. Enable **Public Client**
for the SDK's PKCE token exchange. For testing, use a Discord account that has access to the
application. Grant the Social SDK communications entitlement for messaging, parties and voice.
The Hub also offers a friends-only login with the smaller presence scope.

While a world is open, the Discord icon in the upper-right corner brings up
the Hub. It also opens from the Minecraft pause and HUD menus. The Hub has
direct messages, invitations and party voice. Its settings control friend
online alerts and optional Android notifications while the Minecraft session
is running. Discord sign-in is restored using a refresh credential encrypted
with Android Keystore. Disconnect clears the stored credential.

Mods offers Modrinth and CurseForge for the current Minecraft version and loader.
The Modpacks browser installs Modrinth packs and CurseForge packs as separate
profiles. It also supports importing an MRPACK or a CurseForge manifest ZIP.
The distributed APK ships without a CurseForge key. Supply an approved key in
the provider panel to enable it for the current app session. CurseForge limits
files according to the project owner's distribution settings.

SpigotMC lists server plugins through Spiget. Downloadable Paper and Spigot JARs
can be exported through the Android file picker. Premium, external or
browser-only releases can be opened on their SpigotMC pages.

The Discord Hub is drawn over the Minecraft window. Linked DrexClient friends
who opt into Rich Presence publish their Minecraft IGN when the game starts.
The launch alert follows that Drex activity and uses the Discord friend's name.

## Launcher update checks

The sideload launcher checks the DrexClient GitHub latest-release endpoint on
startup. Publish a stable release with a numeric version tag such as
`v3.1.2.5` and attach a signed Android APK. Update Now downloads the matching
APK inside the launcher. It checks the size, GitHub SHA-256 when available,
application ID, signing certificate and version code before opening Android's
installation confirmation. The user may need to allow installs from DrexClient
the first time. Keep the `com.drexclient.fun` application ID and release signing
key and increase the APK version code for each in-place update.

## Partnered Servers

The matching panel update is included under `cosmetics-service/`. Use **Admin →
Integrations** to publish partner servers. Published partners load below saved servers on the same Servers page.
Both sets ping Java servers from the device. On Android 10 and later, the launcher also
looks up Minecraft SRV records for hostnames entered without a port.
