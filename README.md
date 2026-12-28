<img src="src/main/resources/assets/xaero_exact_selection/icon.png" alt="" width="96" align="right">

# Exact Selection for Xaero's map

[![Build](https://github.com/RigalHD/xaero-exact-selection/actions/workflows/build.yml/badge.svg)](https://github.com/RigalHD/xaero-exact-selection/actions/workflows/build.yml)
[![Release](https://img.shields.io/github/v/release/RigalHD/xaero-exact-selection)](https://github.com/RigalHD/xaero-exact-selection/releases/latest)
![Minecraft 1.21.11 – 26.3](https://img.shields.io/badge/Minecraft-1.21.11%20%E2%80%93%2026.3-62b47a)
![Fabric](https://img.shields.io/badge/loader-Fabric-dbd0b4)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue)](LICENSE)

**English** | [Русский](README.ru.md)

A client-side Fabric addon for Minecraft **1.21.11, 26.1, 26.2 and 26.3** that adds precise area selection, saved areas, groups, and PNG map exports to Xaero’s World Map.

Create rectangles or custom polygons, edit their boundaries, and display your saved areas on both the world map and minimap.

**This is an unofficial addon, not affiliated with or endorsed by Xaero.**

**[Download the latest release](https://github.com/RigalHD/xaero-exact-selection/releases/latest)**

<p align="center"><img src="docs/images/en/overview.png" alt="A selection, the hotbar and saved areas on Xaero's World Map" width="800"></p>

## Features

- **Precise selection:** draw rectangles on the map, type their numbers on the map itself or paste coordinates.
- **Custom polygons:** build areas vertex by vertex, with filled interiors and editable outlines.
- **Saved areas and groups:** names, group tabs, colors, hiding and dragging between groups.
- **Menus on the right button:** everything a selection or an area can do, in one list.
- **Magic brush (experimental):** one click outlines a lake, a whole hill or level ground up to a slope or the water.
- **Search:** areas, waypoints and actions by name, and travel to typed coordinates.
- **Persistent overlays:** control area visibility on the world map and minimap separately.
- **Measurements:** dimensions, area and perimeter; a ruler measures a line through any points and saves it as a route.
- **PNG picture:** a viewfinder on the map; the image looks like the in-game map. Its frame can be dragged.
- **Waypoint tools:** manage Xaero waypoints inside the selection or across the whole set.
- **Settings** in a window of their own and in Mod Menu: what saves at once, how copied values are rounded, the keys.

**First time?** On the first opening of the map a card offers a short tutorial on your own map: the basics in five steps, then, if you like, the other tools and their keys. Start it again any time from the settings ("Tutorial") or the search.

## Screenshots

<table>
<tr>
<td width="50%"><img src="docs/images/en/area-menu.png" alt="The menu of a saved area"><br><sub>The menu of a saved area</sub></td>
<td width="50%"><img src="docs/images/en/selection-menu.png" alt="The menu of a selection"><br><sub>The menu of a selection</sub></td>
</tr>
<tr>
<td width="50%"><img src="docs/images/en/areas.png" alt="The Areas window"><br><sub>The Areas window</sub></td>
<td width="50%"><img src="docs/images/en/search.png" alt="Search"><br><sub>Search</sub></td>
</tr>
<tr>
<td width="50%"><img src="docs/images/en/ruler.png" alt="The ruler, with the distance in the Nether"><br><sub>The ruler, with the distance in the Nether</sub></td>
<td width="50%"><img src="docs/images/en/export.png" alt="The viewfinder of the PNG picture"><br><sub>The viewfinder of the PNG picture</sub></td>
</tr>
</table>

## Installation and compatibility

- Download the JAR for your Minecraft version from [Releases](https://github.com/RigalHD/xaero-exact-selection/releases/latest), put it in your instance’s `mods` folder and enable the selection tool on the fullscreen map. Install it on the client only.

| Minecraft | JAR | Java | Fabric Loader | Fabric API | Xaero’s World Map | Xaero’s Minimap |
| --- | --- | --- | --- | --- | --- | --- |
| 26.3 | `exact-selection-for-xaeros-map-2.0.0+26.3.jar` | 25 | 0.19.5+ | 0.167.0+ | 1.46.2 – 1.47.x | 26.5.1+ |
| 26.2 | `exact-selection-for-xaeros-map-2.0.0+26.2.jar` | 25 | 0.19.5+ | 0.161.0+ | 1.41.0 – 1.47.x | 26.1.0+ |
| 26.1, 26.1.1, 26.1.2 | `exact-selection-for-xaeros-map-2.0.0+26.1.jar` | 25 | 0.19.5+ | 0.145.1+ | 1.40.14 – 1.47.x | 25.3.10+ |
| 1.21.11 | `exact-selection-for-xaeros-map-2.0.0+1.21.11.jar` | 21 | 0.17.3+ | 0.139.4+ | 1.40.4 – 1.47.x | 25.3.5+ |

- Xaero’s World Map is required, together with the XaeroLib version that World Map asks for.
- Xaero’s Minimap is optional. It enables minimap overlays and waypoint creation/editing/deletion. Every World Map and Minimap release for these Minecraft versions, up to World Map 1.47.2 and Minimap 26.6.2, has been checked. If a future Minimap changes the parts the addon uses, only the minimap overlay and waypoint features turn off; the game still starts.
- The folder picker of the PNG picture is Minecraft’s own dialog on 26.3; on the older versions it is the system dialog of the time, which blocks the game while it is open.

The addon uses Xaero internals. Other World Map or Minecraft versions need separate compatibility work.

## Selection and editing

The switch under Xaero's gear turns the tool on. A hotbar appears at the bottom: undo and redo, ten slots on the keys 1–9 and 0, the switch between a frame on any block and on whole chunks, and the magnet. The slots are, in order: selection, contour, ruler, areas, waypoints, PNG picture, sharing areas, settings, search and the magic brush. The hotbar moves aside only where a window would cover it. The strip above the hotbar says what the keys do now. A tooltip in the corner of the map holds the numbers of the selection, the contour or the line; click a line to copy it. It keeps out of the way of the shape and can be dragged elsewhere. Windows are dragged by their titles, stay where you leave them and close with the cross. Saving, exporting, importing and deleting are reported by messages at the top right, where a written file can be opened and a deletion undone.

| Action | Result |
|---|---|
| Left click, then left click | Set the two corners of a rectangle; the next click starts a new one |
| Drag a handle or a side | Resize the rectangle |
| Drag inside the finished selection (or Shift + drag, also from a handle) | Move the whole rectangle or polygon, also with the contour tool on; a click inside without moving keeps it, or with the contour tool starts a new contour there |
| Right click the selection or a saved area | Its menu |
| Double click a size label | Exact numbers on the map |
| Right mouse drag | Pan the map |
| Mouse wheel over the map | Zoom around the cursor |
| 1–9, 0 | The hotbar's slots; pressed again, a window closes |
| J, O, R, N | Search, contour, ruler, blocks or chunks; change them in the mod's settings or in Options → Controls → Key Binds |
| Enter | Save the selection, close the contour, save a route, take the picture, add from a file, save a new group |
| Backspace | Remove the last vertex of a contour or point of a line |
| Del, F2 | Delete the checked areas or waypoints; rename waypoints |
| Ctrl/Cmd+Z; Ctrl+Y or Cmd+Shift+Z | Undo; redo |
| Ctrl/Cmd+A | Check every row of the Areas or Waypoints window |
| Esc | One step back: close what is open, leave the tool in use, clear the selection, leave the mode |
| Map key (M by default) | Close the map. The tool, selection, contour and undo history are there when it opens again in the same world |

**The menu.** A right click on the selection or a saved area opens a list beside the pointer; the arrows walk it, Enter runs the lit row (with none lit, saves the selection) and Esc or a click elsewhere closes it. For the selection: Save area (Save borders for an area being edited), Size and position, PNG picture, Waypoints inside, Waypoint at the center and Clear selection. For a saved area: Edit borders, Rename (F2), Group, a row of colors with "…" for your own, PNG picture, Hide from map, Layer up or down, and Delete (Del); of overlapping areas it takes the smallest. Its title shows the size or the area: click to copy.

**Size and position** (in the menu, or a double click on a size) is a window beside the map: width, length and both corners (a corner can be pasted as `334 -180`), arrows that move the frame by 1, 8 or 16 blocks (1, 2 or 4 chunks), a square of nine points that picks which one stays in place while the size changes, and a button for a waypoint in the center. The arrow keys move the frame by a block, with Shift by ten. A contour can only be moved.

New rectangle corners, contour vertices, dragged edges and vertices, and moved shapes stick to saved areas and routes within 8 GUI pixels of the pointer, vertices first, so neighbours share a border without a gap or an overlap. A rectangle corner takes the block on the pointer's side of the border. Alt turns this off for a moment, the magnet on the hotbar altogether; chunk mode keeps its own grid, and hidden areas and the area being edited attract nothing.

**Frame on any block** is the default. Switching to whole chunks widens the current selection to chunk borders, but leaves an area opened for editing as it is; new borders snap to the 16×16 grid, rounding down for negative coordinates. Typed coordinates stay exact.

Both endpoint blocks are included: width is the X extent, length is the Z extent, and `(0, 0)` to `(15, 15)` is **16 × 16 = 256 blocks²**. The center is shown in world coordinates and may end in `.5`.

A click on a line of the tooltip copies the corners, center, area or perimeter. Area and perimeter are copied rounded to whole blocks: down (the default), up or not at all, as the settings say.

The history is kept in memory, holds the last 100 actions, survives closing the map and is cleared when the world or dimension changes. The tooltips of undo and redo name the action.

### Ruler

- The ruler (slot 3 or R) measures a line through points that snap to block corners like contour vertices: click point A, then point B, or drag from A to B.
- Ctrl/Cmd + click goes on with another point and Backspace takes the last one back.
- Shift keeps a point on the previous one's row or column.
- The map shows the line and the length of every segment; the tooltip shows the whole length, ΔX and ΔZ, the distance along the axes, and in the Overworld or the Nether the length in the other dimension (÷8 or ×8), and how long running it takes.
- The next plain click starts a new measurement. Esc clears it, then turns the ruler off.

Enter keeps the line as a route for roads and tunnels: an entry of the Areas window with a name, color and group, drawn as an open line on the world map, minimap and PNG pictures, which you can hide, delete and exchange like an area. A route has no fill and its shape cannot be edited.

### Magic brush (experimental)

The brush is still being tuned: check its contour before you rely on it. It (slot 0) takes a contour with one click: on water, the whole lake, river or sea; on a slope, the whole hill or mountain down to where it levels out; on level ground, everything up to a steep slope or water. Islands and lakes inside are part of the area. The slider "How much land to take" takes less to the left and more to the right, up to all land the water leaves. Save keeps the contour as an area, Edit points hands it to the contour tool.

The contour follows the edges of the blocks; a shape with more than 2048 corners is made simpler outwards, so no land is lost. The brush searches past the edge of the screen, up to 1536 blocks from the click each way, and loads the map there first. Unexplored places are left out. It goes by the steepness of the ground, so very gentle hills merge with the plain around them.

### Polygons

The contour tool (slot 2 or O): click to add a vertex, press Enter or click the first vertex to close, Backspace removes the last one, Esc drops the draft (Ctrl/Cmd+Z brings it back). Shift aligns a new vertex horizontally or vertically. Simple polygons with 3–2048 vertices are supported; intersecting and degenerate ones are refused.

- Drag a vertex to move it, in drafts and completed polygons (Ctrl/Cmd + drag works too); Shift lines it up with a neighbour. A click without movement keeps it in place.
- Double click a side to add a vertex on it; the shape stays.
- Ctrl/Cmd + double click a vertex to delete it; a completed shape keeps at least three.
- Ctrl/Cmd + drag a rectangle corner to turn it into a polygon.
- A polygon has no width and length: Size is unavailable for it and chunk snapping does not apply.
- Every change is one undo step.

## Saved areas and groups

- Enter on a finished frame, or Save area in its menu, opens a window beside the map: name, group, 24 colors or your own (a picker and `#RRGGBB`) and a fill slider. The map shows the result at once. Color and fill are remembered for the next area.
- After saving, the selection is cleared so the next area can be drawn: the first undo brings the frame back, the second removes the saved area.

**The Areas window** (slot 4) stands at the left edge with the map live beside it: a click on an area there checks it.

- Tabs: all areas, each group, areas in no group, and "+" for a new group. A new group is written only when you press Save group; a group's tab has an Edit group button.
- The list shows each area's shape, size and an eye for visibility; it can be searched by name and ordered by layer, name, group or visibility.
- Ctrl/Cmd + click adds or removes a row, Shift + click checks a range, a double click shows the area on the map. Drag checked rows onto a tab to change their group.
- The card of one area: name, group, dyes (right click a dye for a color of your own), fill, Borders, To PNG and Delete.
- Several checked areas show their total area and perimeter (and two, the area they share) and are hidden, written to a file or deleted together.
- Nothing asks before deleting: the message that follows has Undo.

**Borders of a saved area:** Edit borders in the menu or Borders in the card loads it into the frame. Change the shape and press Enter or Save borders in the menu; with autosave of borders every edit is written at once. While an area is being edited, its old shape is drawn faded. Esc or turning the tool off ends editing.

**Groups:** the Edit group button, a feather in the card's list of groups, or a double or right click on a tab opens the group's window: its name, one of twelve icons, separate switches for the map and the Minimap, writing to a file, and deletion (its areas are left without a group).

**Share areas** (slot 7) writes all or the chosen areas to a file and lists the files in `config/xaero-exact-selection/exports/`: how many areas and groups each holds and when it was written, or why it cannot be read. Before adding, the new areas are shown on the map; if names match yours, you can keep both or replace yours, keeping its layer. Enter adds, and the message offers Undo. "All areas" writes everything, "Chosen" the areas checked in the Areas window, and "To a file" in a group's window writes that group. "Open folder" shows where to put a file you were sent; it appears in the list by itself.

**Search** (J or slot 9) finds areas, waypoints and actions by a part of their names. With nothing typed it shows recent areas, the groups and "Show what is hidden". A click on an area opens it in its window, a right click opens its menu. For typed coordinates you can go there, place a waypoint or a selection corner, and see which areas are there.

**Settings** (slot 8): what shows on the map, the Minimap and as names; what saves at once (name and group; color and fill; borders); how copied values are rounded; the keys of search, contour, ruler and blocks or chunks. Saving and rounding are also on the mod's screen in Mod Menu. Without a settings file everything but the borders saves at once.

- Areas show on the map also with the tool off; while it is on they are always drawn on the world map.
- What shows where is saved per world, dimension and subworld.
- The minimap overlay needs Xaero's Minimap, from the version in the table above.
- The technical mod ID `xaero_exact_selection` and the legacy storage directory are retained for compatibility with existing installations.
- Settings and areas are stored per world/server, dimension and subworld in `config/xaero-exact-selection/`.
- A file names its world in its `context` field. Writes use a temporary file and atomic replacement where supported, and keep the previous version beside the file as `.bak`.
- An unreadable existing file is kept and is not overwritten with empty data; **Revert** in the Areas window puts the `.bak` back and keeps the damaged file as `.broken`.
- One dimension holds at most 5000 areas and 1000 groups.
- Routes are stored as a `polyline` geometry, which versions before 1.4 cannot read.
- Version 1.4 does not know a group's icon or its separate Minimap visibility: a file it writes loses them.

## Xaero waypoints

Slot 5 opens a window beside the map: all waypoints of the current set, or those inside the frame, a search by name and filters by visibility and color. Rows are checked with a click, Ctrl/Cmd and Shift; the checked ones can be given one of Xaero's 16 colors with a dye, renamed (F2), hidden or deleted (Del). The frame's waypoints show on the map as banners, the checked ones larger.

Slot 5 opens the whole set with **nothing checked**; "Waypoints inside" in the selection's menu and the "Inside" tab show those in the frame, checked. While a search looks only inside, the window says so and offers to search everywhere. Actions affect only the checked rows that match the filters, and can be undone. Before each write the addon checks that the points and set still match what is shown; if not, it refreshes the list and asks to try again. A failed save rolls the edit back.

Ordinary saved waypoints of the current set in the shown world and dimension are covered, hidden ones included; temporary, server, death and destination points are not. Without Xaero's Minimap, selection, areas and copying still work.

## PNG export

Slot 6 takes a picture of the selection (without one, of the area checked in the Areas window); so do "PNG picture" in a menu and "To PNG" on an area's card. The map becomes a viewfinder: the frame of the picture with its size, and the choices beside it:

- **M**: scale, 1, 2, 4 or 8 image pixels per block, without blurring;
- **T**: the light: as on the map now (the default), day or night;
- **O**: saved areas in the picture;
- **L**: names;
- **F**: the fill of the areas; their outlines and names stay;
- **W**: waypoints, the ones the map shows now (needs Xaero's Minimap);
- **D**: another folder: Xaero's own export folder (normally `map exports/`) or any absolute path.

Below is the file that will be written. The map can be moved and zoomed meanwhile. Drag a corner, a side or the middle of the frame to change the picture only: the selection and the saved area stay as they are, a contour's picture becomes a rectangle, and Cmd/Ctrl+Z brings the frame back. Enter takes the picture, E opens the folder, Esc goes back.

What the frame shows is what the file gets: the light, the areas' fill, outlines and names in Minecraft's pixel font, as large against the map and in the same places as on screen. Players, mobs and your own arrow are not in the picture. Pixels outside a polygon are transparent. The choices are remembered for all worlds. Map data must be loaded; export is limited to 8,000,000 map blocks and 16,000,000 image pixels.

## Building

```sh
./gradlew build
```

This builds and checks the addon for every Minecraft version and collects the JARs in `build/libs/`; `./gradlew :26.2:build` builds one version. One source tree serves all of them through [Stonecutter](https://stonecutter.kikugie.dev/): each version is a project in `versions/<version>/`, whose `gradle.properties` names the Minecraft, Fabric and Xaero versions it builds against. The code is written for 26.3; what differs on the older versions is listed in `stonecutter.gradle` and marked in the code (see [CONTRIBUTING.md](CONTRIBUTING.md)). Gradle runs on Java 25, 1.21.11 builds on Java 21, and Gradle downloads either when it is missing.

The default build resolves Xaero dependencies from its Maven repository. GitHub Actions builds every version on Temurin Java 21 and 25, checks localization, and uploads `build/libs/*.jar`. To use local Xaero JARs (for one version):

```sh
./gradlew -PxaeroDeps=build/xaero-deps :26.3:build
```

The code is formatted with Spotless (palantir-java-format, 120 columns), and the build fails on unformatted code or on a compiler warning. To format:

```sh
./gradlew spotlessApply
```

To check the language files:

```sh
python3 tools/check_localization.py
```

`tools/XaeroApiCheck.java` lists every Xaero class, method and field the built JAR uses, including Mixin targets, shadows and accessors, that a given set of Xaero JARs lacks, and every injection whose arguments do not match its Xaero method: `java -cp <asm, asm-tree>:<classes> XaeroApiCheck <addon.jar> <xaero jars…>`. It prints `OK` when nothing is missing.

The checks run under JUnit for every version as part of `./gradlew build`; the reports are in `versions/<version>/build/reports/tests/test/index.html`.

In-game scenarios in `gametest/` drive the tool in a real client; they are not part of the build and run with `./gradlew -PgameTest :<version>:runClientGameTest`.

Each version is compiled against Xaero’s World Map 1.47.2 and Minimap 26.6.2 for its Minecraft version. The built JARs were checked with `XaeroApiCheck` against those releases, and the 1.21.11 one also against World Map 1.41.0, Minimap 26.1.0 and XaeroLib 1.1.15. The in-game scenarios pass in a real client of each version.

Tests cover geometry, saved-area persistence, waypoint write rollback, editing/undo, localization, and UI widget layouts at 320×240, 480×270 and 960×540. They run without a game; the in-game scenarios above check drawing and input in a real client.

## Contributing

Bug reports and ideas go to [issues](https://github.com/RigalHD/xaero-exact-selection/issues/new/choose); English and Russian are both fine. How to build, check and send a change is described in [CONTRIBUTING.md](CONTRIBUTING.md). Planned work is in [docs/ROADMAP.md](docs/ROADMAP.md) (in Russian).

## License

The addon code is licensed under [MIT](LICENSE). Xaero mods remain separate dependencies and are not bundled. See [CHANGELOG.md](CHANGELOG.md) for release notes.
