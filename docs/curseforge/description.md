**Select an exact place on Xaero's World Map, give it a name and a color, and keep it on the map.**

Exact Selection is an addon for Xaero's World Map. It is for bases, claims, farms, roads and building plans: everything where a waypoint is only a dot and you need the borders.

![A selection with its size and saved areas on the map](https://raw.githubusercontent.com/RigalHD/exact-selection-for-xaeros-map/main/docs/images/en/overview.png)

## What it does

- **Exact frames.** Two clicks make a rectangle. You see its size, area, perimeter, chunks and corners at once, and can type the numbers yourself.
- **Any shape.** The contour tool outlines a place point by point.
- **Saved areas.** Each has a name, a color and a group, and shows on the world map and on Xaero's Minimap.
- **Ruler.** Measures a path through any number of points, with the distance in the Nether and the running time. A path can be saved as a route.
- **PNG pictures.** Saves a piece of the map as an image, with or without areas, names and waypoints.
- **Search.** Finds areas, waypoints and coordinates.
- **Waypoints in bulk.** Recolor, rename, hide or delete the Xaero waypoints inside a frame.
- **Sharing.** Areas can be written to a file and sent to a friend.
- **Magic brush (experimental).** One click outlines a lake, a hill or an island.

## First steps

1. Open the world map (**M**) and press the icon under Xaero's gear at the top left.
2. Click two corners of the place you want.
3. Right-click inside the frame and choose **Save area**.

That is all you need. On the first opening the mod also offers a short tutorial on your own map; you can skip it and start it later from the settings.

![From a click to a saved area](https://raw.githubusercontent.com/RigalHD/exact-selection-for-xaeros-map/main/docs/images/en/save.gif)

## The tools

### Areas and groups

All saved areas are in one window: change the color, the name and the group, hide what you do not need now, or take a picture. Deleting can be undone.

![The window with all areas](https://raw.githubusercontent.com/RigalHD/exact-selection-for-xaeros-map/main/docs/images/en/areas.png)

A right click on an area opens its menu, so most things take one click without any window.

![The menu of a saved area](https://raw.githubusercontent.com/RigalHD/exact-selection-for-xaeros-map/main/docs/images/en/area-menu.png)

### Contour

For places that are not rectangles. Click the corners, close the shape, and move its points later if you need to. New borders stick to neighbouring areas, so no gaps are left between them.

![Drawing a contour](https://raw.githubusercontent.com/RigalHD/exact-selection-for-xaeros-map/main/docs/images/en/contour.png)

### Ruler

Click the start and the end. Hold Ctrl (Cmd on a Mac) and click to go on through more points.

![Measuring a path](https://raw.githubusercontent.com/RigalHD/exact-selection-for-xaeros-map/main/docs/images/en/ruler.png)

### PNG picture

What is in the frame is what the file gets. Choose the scale, day or night, and what to show.

![The frame of a PNG picture](https://raw.githubusercontent.com/RigalHD/exact-selection-for-xaeros-map/main/docs/images/en/export.png)

### Search

Type a part of a name, or coordinates such as `100 -200`.

![Search](https://raw.githubusercontent.com/RigalHD/exact-selection-for-xaeros-map/main/docs/images/en/search.png)

### Magic brush

Click a lake, a hillside or an island, and the brush outlines it. It is still experimental, so look at the contour before you save it.

![The brush outlines a lake](https://raw.githubusercontent.com/RigalHD/exact-selection-for-xaeros-map/main/docs/images/en/brush.gif)

## Keys

| Key | What it does |
| --- | --- |
| 1 – 9, 0 | The tools on the bar at the bottom |
| Enter | Save the frame, close the contour, take the picture |
| Esc | One step back |
| Ctrl/Cmd + Z | Undo |
| Alt | Do not stick to neighbouring areas |
| J, O, R, N | Search, contour, ruler, blocks or whole chunks |

The bar above the tools always says which keys work right now. J, O, R and N can be changed in the settings.

## What you need

The mod is **client-side**: the server does not need it.

| Minecraft | Java | Fabric Loader | Fabric API | Xaero's World Map | Xaero's Minimap (optional) |
| --- | --- | --- | --- | --- | --- |
| 26.3 | 25 | 0.19.5+ | 0.167.0+ | 1.46.2 – 1.47.x | 26.5.1+ |
| 26.2 | 25 | 0.19.5+ | 0.161.0+ | 1.41.0 – 1.47.x | 26.1.0+ |
| 26.1 – 26.1.2 | 25 | 0.19.5+ | 0.145.1+ | 1.40.14 – 1.47.x | 25.3.10+ |
| 1.21.11 | 21 | 0.17.3+ | 0.139.4+ | 1.40.4 – 1.47.x | 25.3.5+ |

- **Required:** Fabric API and Xaero's World Map.
- **Optional:** Xaero's Minimap (areas on the minimap, waypoints) and Mod Menu (settings from the mod list).
- **Languages:** English and Russian.

## Questions

**Can other players see my areas?** No. They are saved on your computer. To share them, write them to a file and send it.

**Does it show anything the map does not know?** No. It works with the parts of the map you have already explored.

**Do my areas from 1.4 stay?** Yes, 2.0 opens them. Going back is not as smooth: version 1.4 loses group icons and cannot read very detailed contours.

**Does it work on Forge, NeoForge or without Xaero's World Map?** No, it needs Fabric and Xaero's World Map.

## Links

- [Report a problem or suggest an idea](https://github.com/RigalHD/exact-selection-for-xaeros-map/issues) in English or Russian
- [Source code](https://github.com/RigalHD/exact-selection-for-xaeros-map) (MIT license)

*This is an unofficial addon. It is not affiliated with or endorsed by Xaero.*
