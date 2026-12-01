<p align="center">
  <img src="app_drex/src/main/ic_launcher-playstore.png" width="96" alt="DrexClient logo">
</p>

<h1 align="center">DrexClient</h1>
<p align="center">Minecraft: Java Edition on Android</p>
<p align="center">
  <a href="https://DrexClient.fun">Website</a> ·
  <a href="https://discord.gg/mX9GKVnJZA">Discord</a> ·
  <a href="README_RU.md">Русский</a>
</p>

DrexClient 1.24 is an Android launcher built on MojoLauncher and inspired by Fast Client. Pick a Minecraft instance from the launcher, play with touch controls, and keep your FPS and coordinates in view while you explore.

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

## Playing with DrexClient

- **Instances** keep your Minecraft setups separate, so you can switch between vanilla and modded games.
- **Mod support** includes Fabric and Forge, plus modpack imports from Modrinth and CurseForge.
- **In-game HUD** shows FPS and coordinates while you play. GUI scaling lets you adjust how much space the interface takes up on your screen.
- **Loading screen** features the animated DrexClient logo as the game starts.

## Build from source 
* Build the launcher (it will automatically download all required components)
```
./gradlew :app_drex:assembleDebug
```
If you are building on Windows:
* Replace `./gradlew` with `.\gradlew.bat`
* Make sure `drexexec`, `sdl`, `glfw` are symlinked into `app_drex/src/main/jni/`

<details>
<summary>Roadmap and known issues</summary>

### Current roadmap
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
- Probably more, that's why we have a bug tracker ;) 

</details>

## License
- MojoLauncher is licensed under [GNU LGPLv3](https://github.com/MojoLauncher/MojoLauncher/blob/v3_openjdk/LICENSE).

## Contributing
Contributions are welcome! We appreciate any type of contribution, not only code. For example, you can help the wiki shape up. You can help the [translation](https://mojolauncher.ru/translate/translator.html) too!


Any code change to this repository should be submitted as a pull request. The description should explain what the code does and give steps to execute it.

## Credits

DrexClient development — **Drex Development™** · **TxProNaveenYT (Naveen Khatri)**.

Upstream launcher — [MojoLauncher](https://github.com/MojoLauncher/MojoLauncher).

## Third party components, licenses and sources (when applicable)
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
