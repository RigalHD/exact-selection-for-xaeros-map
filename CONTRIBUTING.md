# Contributing

**English** | [Русский](CONTRIBUTING.ru.md)

Thanks for helping with Exact Selection for Xaero's map. Bug reports, ideas and pull requests are all welcome.

## Reporting a problem

Open an [issue](https://github.com/RigalHD/xaero-exact-selection/issues/new/choose) and include:

- the versions of the mod, Minecraft, Fabric Loader, Fabric API, Xaero's World Map and, if installed, Xaero's Minimap;
- what you did, what you expected and what happened instead;
- the game log (`logs/latest.log`) if the game crashed or the tool stopped responding;
- a screenshot if something looks wrong on the map or in a window.

Saved areas live in `config/xaero-exact-selection/`. An area file names the world or server it belongs to, so attach one only if you are fine with sharing that.

## Building and checking

You need Java 25 to run Gradle; Minecraft 1.21.11 builds on Java 21. If either is missing, Gradle downloads it, as it does everything else, including the Xaero mods.

```sh
./gradlew build
```

This compiles the mod for every Minecraft version, runs the JUnit checks on each and fails on unformatted code or on any compiler warning. The JARs are collected in `build/libs/`. `./gradlew :26.2:build` builds one version.

Before opening a pull request, also run:

```sh
./gradlew spotlessApply
python3 tools/check_localization.py
```

`spotlessApply` formats the code (palantir-java-format, 120 columns). The localization check makes sure both language files have the same keys and placeholders, that every key is used, and that both READMEs have the same sections.

Changes to the map or the windows are best checked in a real client as well. The in-game scenarios in [`gametest/`](gametest/README.md) open a world and drive the tool with real input:

```sh
./gradlew -PgameTest :26.3:runClientGameTest
```

## Minecraft versions

One source tree builds every supported Minecraft version with [Stonecutter](https://stonecutter.kikugie.dev/). Each version is a Gradle project in `versions/<version>/`, whose `gradle.properties` names the Minecraft, Fabric and Xaero versions it builds against and the ranges written into `fabric.mod.json`.

- The code in `src/` and `gametest/` is written for the newest version, 26.3.
- Renames that run through many files (`GuiGraphicsExtractor` and its drawing methods, packages) are rewritten for the older versions by the replacements in `stonecutter.gradle`.
- Everything else that differs is marked in the code, between `// spotless:off` and `// spotless:on` so the formatter keeps Stonecutter's layout:

  ```java
  // spotless:off
  //? if >=26.2 {
  minecraft.gui.setScreen(screen);
  //?} else {
  /*minecraft.setScreen(screen);
  *///?}
  // spotless:on
  ```

  A type that only one version has is written with its full name inside its block, as imports cannot be switched. `Platform` holds the platform calls that differ (folders, the folder picker, screens).
- To work on an older version in the IDE, run `./gradlew "Set active project to 1.21.11"`: the code in `src/` becomes that version's. Run `./gradlew "Reset active project"` before committing, so the code is the 26.3 one again.
- A new Minecraft version is a new entry in `settings.gradle` and a new `versions/<version>/gradle.properties`.

## Guidelines

- Every text the player sees goes into both `en_us.json` and `ru_ru.json`. In Russian a saved shape is called «область».
- Add a line under `## Unreleased` in [CHANGELOG.md](CHANGELOG.md) for anything a player would notice.
- If a change affects how the mod is used, update both [README.md](README.md) and [README.ru.md](README.ru.md).
- Keep pull requests focused on one change, and describe how you checked it.
- Calls into Xaero go through `MapBridge` (World Map) and `WaypointAccess` (Minimap). The Minimap side is wrapped in `SafeWaypointAccess`, so an unsupported Minimap turns the waypoint features off instead of crashing the game; keep new calls behind these two.

## Where things are

- `ExactSelectionController` owns the state; each part of the interface is a `UiPart`: `Hotbar` (the bar and the strip of hints), `SelectionTip` (the tooltip beside the selection), `ActionWheel`, `ExactNumbers` (the numbers on the map), `SearchWindow`, `AreasWindow`, `GroupsWindow`, `NewAreaWindow`, `WaypointsWindow`, `TransferWindow`, `MapExport`, `SettingsWindow`, `RulerTool`, `PolygonTool` and so on.
- `InputRouter` sorts out the mouse and keyboard; `MapOverlays` draws on the map.
- The look lives in `Skin` (frames and colors), `SkinButton`, `SkinField`, `SkinSlider`, `Item` (item icons) and `PixelIcons`.
- Each window describes itself in a `Window` object; `Windows.window()` is the one place that lists them.
- `SavedAreaStore` reads and writes the area files; `AreaExportService` writes PNG exports.
- `src/test` holds the JUnit checks; `gametest/` holds the in-game scenarios; `tools/` holds the localization check and the Xaero API check; `tools/sprites` draws the icons and the window of the interface.
- `versions/` holds the settings of each Minecraft version; `stonecutter.gradle` lists what differs between them.

By contributing you agree that your contribution is licensed under the [MIT License](LICENSE).
