<p align="center">
  <img src="app_drex/src/main/ic_launcher-playstore.png" width="112" alt="DrexClient logo">
</p>

<h1 align="center">DrexClient</h1>
<p align="center"><strong>Minecraft: Java Edition on Android</strong></p>
<p align="center">Developed by <strong>TxProNaveenYT (Naveen Khatri)</strong> · <strong>Drex Development™</strong></p>
<p align="center">
  <a href="https://github.com/txpronaveenyt/DrexClient/releases/latest"><strong>Download APK</strong></a> ·
  <a href="https://DrexClient.fun">Website</a> ·
  <a href="https://discord.gg/mX9GKVnJZA">Discord</a> ·
  <a href="README_RU.md">Русский</a>
</p>

<p align="center">
  <img alt="Platform: Android" src="https://img.shields.io/badge/Platform-Android-3DDC84?style=flat-square&logo=android">
  <img alt="License: LGPL-3.0" src="https://img.shields.io/badge/License-LGPL--3.0-blue?style=flat-square">
  <img alt="Minecraft Java Edition" src="https://img.shields.io/badge/Minecraft-Java%20Edition-red?style=flat-square">
</p>

## About DrexClient

**DrexClient** is an independently maintained Android launcher for Minecraft: Java Edition, built on [MojoLauncher](https://github.com/MojoLauncher/MojoLauncher), which builds on [PojavLauncher](https://github.com/PojavLauncherTeam/PojavLauncher). Its client experience is inspired by Fast Client.

Manage Minecraft instances, play with touch controls, customize your in-game HUD, and explore with maps and waypoints — all from your Android device.

## Features

- Separate Minecraft instances for vanilla and modded gameplay.
- Fabric and Forge support, with Modrinth and CurseForge modpack imports.
- Customizable HUD with FPS, coordinates, direction and ping.
- World map, minimap, saved places and in-game waypoints.
- Adjustable GUI scaling and touch controls.
- Animated DrexClient loading screen.
- Dedicated Cosmetics and Mods menu entries.

## Download

Get the latest available APK from [GitHub Releases](https://github.com/txpronaveenyt/DrexClient/releases/latest). For support and project updates, join the [official DrexClient Discord](https://discord.gg/mX9GKVnJZA).

Minecraft: Java Edition is a separate product; DrexClient does not grant a Minecraft game license.

<!-- drex-gallery-start -->
## Inside DrexClient

### Home

![DrexClient home screen with the game modes and player preview](does/screenshots/s1home.jpg)

Start a **Singleplayer** world or open **Multiplayer** to join a server. Your player preview appears beside the main menu, with **Cosmetics** and **Mods** just below the two game modes.

### Drex Settings

![Drex Settings showing the FPS widget enabled](does/screenshots/s2ds.jpg)

Choose what you want to see while playing. Turn on **FPS** to check your frame rate, **Coordinates** and **Direction** for exploring, or **Ping** for multiplayer. Browse the HUD, World and Network tabs, or search for a widget by name.

### World Map

![World map showing explored terrain, a coastline and the player marker](does/screenshots/s3m.jpg)

Open the map to see where the ice meets the coast and how far the land stretches beyond your position. Use the arrows to pan, **+** and **−** to zoom, and **Center** to bring the view back to your player.

### Places

![Add place screen with a name field, coordinates, an icon selector and marker colors](does/screenshots/s4p.jpg)

Save the entrance to a cave, your base, or a village you want to visit again. In **Add place**, give the location a name, check its X, Y and Z coordinates, then choose an icon and color. Select **Save place** when you're done.

### Waypoints in Game

![A waypoint named test way1 visible 36 metres away across the ice](does/screenshots/s5w.jpg)

Once you're back in the world, the marker shows the saved place's **name and distance** over the terrain. In this shot, **test way1** is **36 m** away across the ice. You can follow it while keeping the minimap and touch controls in view.
<!-- drex-gallery-end -->

## Build from source

Clone the repository and initialize its submodules:

```bash
git clone --recursive https://github.com/txpronaveenyt/DrexClient.git
cd DrexClient
./gradlew :app_drex:assembleDebug
```

The Gradle build downloads required components as configured by the project. See [DREX-BUILD.md](DREX-BUILD.md) for additional build guidance.

On Windows, use `.\gradlew.bat :app_drex:assembleDebug` and ensure `drexexec`, `sdl` and `glfw` are symlinked into `app_drex/src/main/jni/`.

<details>
<summary>Roadmap and known issues</summary>

### Inherited roadmap (upstream baseline)
- [x] Instance system in favor of profiles
- [x] Out-of-the box 1.21.5 support
- [x] mrpack/CurseForge zip import
- [x] LTW: enable compute shader/image extensions
- [ ] LTW: resolve issues with Create
- [ ] LTW: switch to a color-renderable format for framebuffers
- [ ] Modpack/mod management tool
- [ ] MMC-compatible instance import
- [ ] Vintage Story support
- [ ] Implement common native library standard

### Known issues
- Some physical mice may have very slow mouse speed
- On Holy GL4ES, large texture atlases may be distorted (resulting in stretched/blocky textures in modpacks)
- Other issues may be reported through the project issue tracker. 

</details>

## License and source availability

The LGPL-covered portions of DrexClient, including modifications to the upstream LGPL-covered launcher code, are licensed under the **GNU Lesser General Public License, version 3 (LGPL-3.0)**. See the repository [LICENSE](LICENSE), the [LGPLv3 text](https://www.gnu.org/licenses/lgpl-3.0.html), and the incorporated [GPLv3 terms](https://www.gnu.org/licenses/gpl-3.0.html).

Upstream copyright notices and applicable license terms must be preserved. Third-party components remain subject to their respective licenses, as listed below. DrexClient branding does not replace upstream authorship or copyright attribution.

Corresponding source for distributed LGPL-covered binaries, including applicable modifications and build materials, must be made available in accordance with the license. Release-specific source and modification history should be maintained through repository commits and release tags.

## Contributing

Contributions, bug reports and suggestions are welcome. Submit code changes through pull requests, explaining the changes and providing steps to reproduce or test them. Please retain applicable copyright notices and identify significant modifications and their dates.

For upstream translation contributions, see the [MojoLauncher translation page](https://mojolauncher.ru/translate/translator.html).

## Credits

### DrexClient development

**Drex Development™** — **TxProNaveenYT (Naveen Khatri)**

DrexClient-specific development, customization and maintenance.

### Upstream projects

- [MojoLauncher](https://github.com/MojoLauncher/MojoLauncher) — upstream launcher and its developers and contributors.
- [PojavLauncher](https://github.com/PojavLauncherTeam/PojavLauncher) — original launcher foundation and its developers and contributors.
- Fast Client — inspiration for the client experience.

Special thanks to the open-source developers and contributors whose work makes this project possible.

## Disclaimer

DrexClient is an independent project and is not officially affiliated with, endorsed by, or sponsored by MojoLauncher, PojavLauncher, Fast Client, Mojang Studios or Microsoft. Minecraft and other third-party names and trademarks belong to their respective owners.

## Third-party components, licenses and sources (when applicable)
- [PojavLauncher](https://github.com/PojavLauncherTeam/PojavLauncher): [GNU LGPLv3 License](https://github.com/PojavLauncherTeam/PojavLauncher/blob/v3_openjdk/LICENSE)
- Android Support Libraries: [Apache License 2.0](https://android.googlesource.com/platform/prebuilts/maven_repo/android/+/master/NOTICE.txt).
- [Holy GL4ES](https://github.com/artdeell/gl4es_extra_extra/): [MIT License](https://github.com/ptitSeb/gl4es/blob/master/LICENSE).
- [OpenJDK](https://github.com/PojavLauncherTeam/openjdk-multiarch-jdk8u): [GNU GPLv2 License](https://openjdk.java.net/legal/gplv2+ce.html).
- [GLFW](https://github.com/MojoLauncher/glfw): [zlib license](https://github.com/MojoLauncher/glfw/blob/glfw34/LICENSE.md)
- [SDL](https://github.com/MojoLauncher/MojoSDL): [zlib license](https://github.com/MojoLauncher/MojoSDL/blob/main/LICENSE.txt)
- [LWJGL2-GLFW](https://github.com/MojoLauncher/lwjgl2-glfw): 3-Clause BSD license
- [LWJGL3](https://github.com/LWJGL/lwjgl3): [BSD-3 License](https://github.com/LWJGL/lwjgl3/blob/master/LICENSE.md).
- [mojoexec](https://github.com/MojoLauncher/mojoexec): [MIT License](https://github.com/MojoLauncher/mojoexec/blob/master/LICENSE)
- [Mesa 3D Graphics Library](https://gitlab.freedesktop.org/mesa/mesa): [MIT License](https://docs.mesa3d.org/license.html).
- [pro-grade](https://github.com/pro-grade/pro-grade) (Java sandboxing security manager): [Apache License 2.0](https://github.com/pro-grade/pro-grade/blob/master/LICENSE.txt).
- [Authlib-Injector](https://github.com/yushijinhun/authlib-injector) (Used for authorisation via ely.by): [AGPL-3.0](https://github.com/yushijinhun/authlib-injector/blob/develop/LICENSE).
- [alsoft](https://github.com/kcat/openal-soft/) (Audio output library): [GNU Library General Public License](https://github.com/kcat/openal-soft/blob/master/COPYING) and [Modified PFFFT](https://github.com/kcat/openal-soft/blob/master/LICENSE-pffft).
- [oboe](https://github.com/google/oboe): [Apache License 2.0](https://github.com/google/oboe/blob/main/LICENSE).
- Thanks to [Mineskin](https://mineskin.eu/) for providing Minecraft avatars.
