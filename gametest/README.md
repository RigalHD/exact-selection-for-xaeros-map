# In-game tests

End-to-end scenarios for Fabric's client game test API: they open a world, open Xaero's map and drive the tool with real input.

They are not part of the normal build. To run them on one Minecraft version:

```sh
./gradlew -PgameTest :26.3:runClientGameTest
```

A real client opens for about seven minutes and runs the four scenarios one after another, so each starts with what the one before it left in the settings. Each check prints an `E2E: ok` or `E2E: FAIL` line and each scenario ends with `E2E: RESULT passed=… failed=…`; screenshots go to `versions/<version>/build/run/clientGameTest/screenshots/`. Gradle reports success even when checks fail, so read the `RESULT` lines.

To run only some sections, list parts of their names, separated by commas, in `ES_SECTIONS`:

```sh
ES_SECTIONS="right-click menu,areas window" ./gradlew -PgameTest :26.3:runClientGameTest
```

A section runs when its name contains one of the parts, and `tool on` always runs; a scenario with no such section does not create its world. Sections start with what the earlier ones left behind, so name those a section needs as well: `areas window` needs the area that `right-click menu and new area` saves.

The scenarios are written for 26.3 like the rest of the code; the few calls that differ between versions are marked as described in [CONTRIBUTING.md](../CONTRIBUTING.md#minecraft-versions). Shortcuts use Cmd on macOS and Ctrl elsewhere, as text fields read them, so the scenarios pass on any system. The game's sound is turned down at the start; to keep it silent from the first frame on Linux, run Gradle with `ALSOFT_DRIVERS=null`. Without a screen, run Gradle under `xvfb-run`; Minecraft 26.3 opens its window through SDL there only with Mesa's EGL installed (`libegl1`) and `SDL_VIDEO_FORCE_EGL=1` set:

```sh
ALSOFT_DRIVERS=null SDL_VIDEO_FORCE_EGL=1 xvfb-run -a -s "-screen 0 1920x1080x24" ./gradlew -PgameTest :26.3:runClientGameTest
```
