package dev.exactselection;

import java.awt.image.BufferedImage;
import java.lang.reflect.Method;
import java.util.List;

public final class AreaExportCheck {
    private static BufferedImage compose(
            BufferedImage raw,
            int x,
            int z,
            AreaGeometry geometry,
            List<SavedAreaStore.Area> areas,
            List<SavedAreaStore.Group> groups)
            throws Exception {
        return compose(raw, x, z, geometry, areas, groups, options(1, 1, true, null));
    }

    /** At the map's zoom of one interface pixel per image pixel unless {@code guiPerBlock} says otherwise. */
    private static AreaExportService.Options options(int scale, double guiPerBlock, boolean fill, PixelFont font) {
        return new AreaExportService.Options(null, "test.png", 1, scale, true, true, fill, font, guiPerBlock, null);
    }

    private static BufferedImage compose(
            BufferedImage raw,
            int x,
            int z,
            AreaGeometry geometry,
            List<SavedAreaStore.Area> areas,
            List<SavedAreaStore.Group> groups,
            AreaExportService.Options options)
            throws Exception {
        Method method = AreaExportService.class.getDeclaredMethod(
                "compose",
                BufferedImage.class,
                int.class,
                int.class,
                int.class,
                int.class,
                AreaGeometry.class,
                List.class,
                List.class,
                AreaExportService.Options.class);
        method.setAccessible(true);
        return (BufferedImage) method.invoke(
                null,
                raw,
                x,
                z,
                (int) geometry.bounds().width(),
                (int) geometry.bounds().length(),
                geometry,
                areas,
                groups,
                options);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static BufferedImage checkLabels() throws Exception {
        BufferedImage raw = new BufferedImage(512, 220, BufferedImage.TYPE_INT_ARGB);
        for (int z = 0; z < raw.getHeight(); z++)
            for (int x = 0; x < raw.getWidth(); x++) raw.setRGB(x, z, x < 256 ? 0xFF4D712D : 0xFF18241A);
        var territory = new RectangleGeometry(new SelectionBounds(0, 0, 511, 219));
        var first = SavedAreaStore.create("Магаз2", new SelectionBounds(30, 30, 230, 100), 0xFFE268, 25, null);
        var last =
                SavedAreaStore.create("Перекрывающая область", new SelectionBounds(0, 0, 511, 219), 0xFFFFFF, 40, null);
        var red = SavedAreaStore.create("Красная зона", new SelectionBounds(30, 130, 230, 200), 0xFF5573, 80, null);
        var dark = SavedAreaStore.create("Тёмная зона", new SelectionBounds(280, 30, 480, 100), 0x000000, 80, null);
        var clear = SavedAreaStore.create("Без заливки", new SelectionBounds(280, 130, 480, 200), 0x00D6C3, 0, null);
        var areas = List.of(first, red, dark, clear, last);
        // Pixel-font labels at 2 image pixels per block, as the export window does by default.
        java.util.Map<Integer, PixelFont.Glyph> glyphs = new java.util.HashMap<>();
        boolean[][] block = new boolean[7][5];
        for (boolean[] row : block) java.util.Arrays.fill(row, true);
        for (var area : areas)
            area.name().codePoints().forEach(code -> glyphs.put(code, new PixelFont.Glyph(6, 0, block)));
        glyphs.put((int) ' ', new PixelFont.Glyph(4, 0, new boolean[0][0]));
        BufferedImage result =
                compose(raw, 0, 0, territory, areas, List.of(), options(2, 2, true, new PixelFont(glyphs)));
        require(result.getWidth() == 1024 && result.getHeight() == 440, "Scale did not enlarge the image");
        require(
                result.getRGB(300, 300) == result.getRGB(301, 301)
                        && result.getRGB(300, 300) == result.getRGB(300, 301),
                "Map pixels were smoothed instead of enlarged as blocks");
        int text = 0, shadow = 0, backing = 0;
        for (int y = 60; y < 110; y++)
            for (int x = 60; x < 460; x++) {
                int rgb = result.getRGB(x, y) & 0xFFFFFF;
                if (rgb == 0xFFE268) text++;
                if (rgb == (0xFFE268 & 0xFCFCFC) >> 2) shadow++;
                int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
                if (r < 90 && g < 90 && b < 90) backing++;
            }
        require(text > 50, "Area name is not drawn in the area's own color above later fills");
        require(shadow > 20, "Area name lacks Minecraft's drop shadow");
        require(backing > 100, "Label backing is missing");
        int lifted = 0;
        for (int y = 60; y < 110; y++)
            for (int x = 560; x < 960; x++) if ((result.getRGB(x, y) | 0xFF000000) == Skin.readable(0)) lifted++;
        require(lifted > 20, "A black area's name is not lifted to stay readable");
        var triangle = new PolygonGeometry(List.of(new GridPoint(0, 0), new GridPoint(512, 0), new GridPoint(0, 220)));
        BufferedImage clipped = compose(raw, 0, 0, triangle, areas, List.of());
        require(clipped.getRGB(500, 210) == 0, "Area labels paint outside the exported polygon");

        var polygonTerritory =
                new PolygonGeometry(List.of(new GridPoint(0, 0), new GridPoint(256, 0), new GridPoint(0, 256)));
        var disjoint = SavedAreaStore.create(
                "Must not appear",
                new PolygonGeometry(List.of(new GridPoint(256, 256), new GridPoint(256, 60), new GridPoint(60, 256))),
                0xFF5573,
                100,
                null);
        BufferedImage withoutDisjoint = compose(raw, 0, 0, polygonTerritory, List.of(), List.of());
        BufferedImage withDisjoint = compose(raw, 0, 0, polygonTerritory, List.of(disjoint), List.of());
        int unexpected = 0;
        for (int y = 0; y < withDisjoint.getHeight(); y++)
            for (int x = 0; x < withDisjoint.getWidth(); x++)
                if (withDisjoint.getRGB(x, y) != withoutDisjoint.getRGB(x, y)) unexpected++;
        require(unexpected == 0, "A disjoint overlay label leaked into the exported territory");
        System.out.println(
                "PASS: enlarged crisp map, pixel-font labels in area color with shadow and backing, polygon clipping");
        return result;
    }

    private static PixelFont.Resources vanilla() {
        return id -> {
            String path = "/assets/" + id.replace(':', '/');
            if (AreaExportCheck.class.getResource(path) == null) return List.of();
            return List.of(() -> AreaExportCheck.class.getResourceAsStream(path));
        };
    }

    private static PixelFont.Source bytes(byte[] content) {
        return () -> new java.io.ByteArrayInputStream(content);
    }

    private static PixelFont.Source json(String content) {
        return bytes(content.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    /** A server's pack over the game's own font: the game adds them up, and a bad part takes only itself away. */
    private static void checkPacks() throws Exception {
        var picture = new BufferedImage(6, 42, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 42; y++) for (int x = 0; x < 6; x++) picture.setRGB(x, y, -1);
        var png = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(picture, "png", png);
        var server = json("{\"providers\":[{\"type\":\"bitmap\",\"file\":\"breadland:font/season6.png\","
                + "\"height\":42,\"ascent\":8,\"chars\":[\"\\ue600\"]}]}");
        var missing = json("{\"providers\":[{\"type\":\"bitmap\",\"file\":\"breadland:font/gone.png\","
                + "\"ascent\":8,\"chars\":[\"\\ue601\"]},{\"type\":\"space\",\"advances\":{\"\\ue602\":7}}]}");
        for (var top : List.of(List.of(server), List.of(server, missing), List.of(json("{broken"), server))) {
            PixelFont font = PixelFont.load(id -> {
                var stack = new java.util.ArrayList<PixelFont.Source>();
                if (id.equals("minecraft:font/default.json")) stack.addAll(top);
                if (id.equals("breadland:textures/font/season6.png")) stack.add(bytes(png.toByteArray()));
                stack.addAll(vanilla().stack(id));
                return stack;
            });
            require(font.supports("NewSide+ Дом \ue600"), "The game's letters are lost under a server's pack");
            require(font.width("A") == 5 && font.width("\ue600") == 6, "A pack's own glyph is not read");
            require(!font.supports("\ue601"), "A glyph without its picture was made up");
            if (top.contains(missing))
                require(font.supports("\ue602"), "A missing picture took the rest of its file with it");
        }
        System.out.println("PASS: font providers of every pack, other namespaces, and broken parts skipped");
    }

    private static void checkFillAndZoom(BufferedImage ignored) throws Exception {
        BufferedImage raw = new BufferedImage(160, 160, BufferedImage.TYPE_INT_ARGB);
        for (int z = 0; z < 160; z++) for (int x = 0; x < 160; x++) raw.setRGB(x, z, 0xFF336699);
        var territory = new RectangleGeometry(new SelectionBounds(0, 0, 159, 159));
        var area = SavedAreaStore.create("A", new SelectionBounds(20, 20, 139, 139), 0xFF0000, 100, null);
        BufferedImage filled = compose(raw, 0, 0, territory, List.of(area), List.of());
        BufferedImage clear = compose(raw, 0, 0, territory, List.of(area), List.of(), options(1, 1, false, null));
        require(filled.getRGB(80, 100) == 0xFFFF0000, "The fill is missing");
        require(clear.getRGB(80, 100) == 0xFF336699, "The fill stayed although it was switched off");
        require(clear.getRGB(80, 140) == 0xFFFF0000 || clear.getRGB(80, 139) == 0xFFFF0000, "The outline went too");
        // Four image pixels per interface pixel: the outline and the plate are four times as large.
        BufferedImage near = compose(raw, 0, 0, territory, List.of(area), List.of(), options(4, 1, false, null));
        int thick = 0;
        for (int y = 540; y < 580; y++) if (near.getRGB(320, y) == 0xFFFF0000) thick++;
        require(thick == 4, "The outline is not one interface pixel wide: " + thick);
        // The plate starts 5 interface pixels above its point, 9 under the area's top: 24 blocks down, 4 pixels each.
        require(
                near.getRGB(320, 95) == 0xFF336699 && near.getRGB(300, 97) != 0xFF336699,
                "The plate is not where the map has it");
        require(
                near.getRGB(320, 96 + 43) != 0xFF336699 && near.getRGB(320, 96 + 45) == 0xFF336699,
                "The plate is not 11 interface pixels high");
        System.out.println("PASS: one fill switch for every area, and lines and names sized by the map's zoom");
    }

    private static BufferedImage withMarks(
            AreaGeometry territory, BufferedImage pins, PixelFont font, WaypointAccess.Mark... marks) throws Exception {
        BufferedImage raw = new BufferedImage(100, 100, BufferedImage.TYPE_INT_ARGB);
        for (int z = 0; z < 100; z++) for (int x = 0; x < 100; x++) raw.setRGB(x, z, 0xFF336699);
        var painter = new WaypointPainter(new WaypointAccess.Marks(List.of(marks), true, 1, 1), pins, null);
        var options = new AreaExportService.Options(null, "test.png", 1, 1, true, true, true, font, 1, painter);
        return compose(raw, 0, 0, territory, List.of(), List.of(), options);
    }

    private static WaypointAccess.Mark mark(double x, double z, String symbol) {
        return new WaypointAccess.Mark(x, z, 0xFF0000, symbol, false, false, false, false);
    }

    private static void checkWaypoints() throws Exception {
        // A sheet of white pins and shadows where the game's sheet has them.
        var sheet = new BufferedImage(256, 256, BufferedImage.TYPE_INT_ARGB);
        for (int y = 34; y < 77; y++) for (int x = 35; x < 65; x++) sheet.setRGB(x, y, -1);
        PixelFont font = PixelFont.load(vanilla());
        var square = new RectangleGeometry(new SelectionBounds(0, 0, 99, 99));
        BufferedImage bare = withMarks(square, sheet, font);
        BufferedImage pinned = withMarks(square, sheet, font, mark(50.5, 80.5, "I"));
        require(bare.getRGB(40, 45) == 0xFF336699, "The map under the pin is not the map");
        require(pinned.getRGB(40, 45) == 0xFFFF0000, "The pin is missing or has another color");
        require(pinned.getRGB(40, 82) == 0xFF336699, "The pin does not end at its point");
        boolean letter = false;
        for (int y = 42; y < 68; y++) if (pinned.getRGB(50, y) == -1) letter = true;
        require(letter, "The pin has no letter");
        require(
                withMarks(square, sheet, font, mark(0.5, 80.5, "I")).getRGB(10, 45) == 0xFFFF0000,
                "A pin at the edge of the picture is lost");
        var triangle = new PolygonGeometry(List.of(new GridPoint(0, 0), new GridPoint(99, 99), new GridPoint(0, 99)));
        BufferedImage cut = withMarks(triangle, sheet, font, mark(50.5, 80.5, "I"));
        require(cut.getRGB(64, 42) == 0 && cut.getRGB(40, 55) == 0xFFFF0000, "A contour does not cut its pin");
        require(
                withMarks(square, null, font, mark(50.5, 80.5, "I")).getRGB(40, 45) == 0xFFFF0000,
                "Without the sheet there is no plate");

        var plain = mark(0, 0, "I");
        var off = new WaypointAccess.Mark(0, 0, 0, "I", false, false, false, true);
        var death = new WaypointAccess.Mark(0, 0, 0, "D", true, false, false, false);
        var global = new WaypointAccess.Mark(0, 0, 0, "I", false, true, false, false);
        require(WaypointAccess.drawn(plain, false, false, 1, 0), "An ordinary waypoint is left out");
        require(
                !WaypointAccess.drawn(off, true, false, 1, 0) && WaypointAccess.drawn(off, true, true, 1, 0),
                "A hidden waypoint does not follow Xaero's setting");
        require(
                !WaypointAccess.drawn(death, false, true, 1, 0) && WaypointAccess.drawn(death, true, true, 1, 0),
                "A death point does not follow Xaero's setting");
        require(
                !WaypointAccess.drawn(plain, true, true, 1, 2) && WaypointAccess.drawn(global, true, true, 1, 2),
                "Local waypoints do not hide when the map is zoomed out");
        System.out.println("PASS: waypoint pins, their edges and cuts, and Xaero's rules");
    }

    /** The picture and the map put a name at the same place: the picture is a screen of its own size. */
    private static void checkNamePlaces() {
        var shapes = List.<AreaGeometry>of(
                new RectangleGeometry(new SelectionBounds(10, 10, 109, 69)),
                new PolygonGeometry(List.of(
                        new GridPoint(10, 10),
                        new GridPoint(150, 10),
                        new GridPoint(150, 40),
                        new GridPoint(50, 40),
                        new GridPoint(50, 150),
                        new GridPoint(10, 150))),
                new PolylineGeometry(List.of(new GridPoint(10, 20), new GridPoint(90, 20), new GridPoint(90, 90))),
                // Reaching past the picture: the name goes to the part that is in it.
                new RectangleGeometry(new SelectionBounds(-200, -100, 79, 59)));
        var picture = new RectangleGeometry(new SelectionBounds(0, 0, 159, 159));
        for (double zoom : new double[] {1, 2, 0.75}) {
            // A map showing exactly the picture, its top left corner in the screen's.
            int size = (int) Math.round(160 * zoom);
            var map = new MapBridge.Frame(null, size / 2 / zoom, size / 2 / zoom, zoom, 1, size, size);
            for (AreaGeometry shape : shapes) {
                var onMap = LabelAnchor.of(map, shape, size, size);
                var inPicture = LabelAnchor.inPicture(picture, shape, zoom);
                require(
                        onMap == null ? inPicture == null : onMap.equals(inPicture),
                        "The picture moves a name: " + onMap + " on the map, " + inPicture);
                require(onMap != null || zoom < 1, "A large enough area carries no name");
                if (inPicture != null && shape instanceof PolygonGeometry)
                    require(
                            shape.outline().contains(inPicture.x() / zoom, inPicture.y() / zoom),
                            "The name of a concave contour stands outside it");
            }
        }
        System.out.println("PASS: names of rectangles, contours, routes and cut areas stand as on the map");
    }

    public static void main(String[] args) throws Exception {
        System.setProperty("java.awt.headless", "true");
        BufferedImage raw = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
        for (int z = 0; z < 32; z++) for (int x = 0; x < 32; x++) raw.setRGB(x, z, 0xFF000000 | x << 8 | z);
        var rectangle = new RectangleGeometry(new SelectionBounds(-13, -11, 2, 4));
        BufferedImage cropped = compose(raw, 3, 5, rectangle, List.of(), List.of());
        require(
                cropped.getWidth() == 16 && cropped.getHeight() == 16,
                "Inclusive rectangle has incorrect export dimensions");
        require(
                cropped.getRGB(0, 0) == raw.getRGB(3, 5) && cropped.getRGB(15, 15) == raw.getRGB(18, 20),
                "Negative-coordinate chunk crop shifts map pixels");
        var polygon =
                new PolygonGeometry(List.of(new GridPoint(-13, -11), new GridPoint(3, -11), new GridPoint(-13, 5)));
        BufferedImage masked = compose(raw, 3, 5, polygon, List.of(), List.of());
        require(masked.getRGB(2, 2) == raw.getRGB(5, 7), "Polygon interior lost map pixels");
        require(masked.getRGB(14, 14) == 0, "Pixels outside the polygon are not transparent");
        var visible = SavedAreaStore.create("Visible", new SelectionBounds(-12, -10, -6, -4), 0xFF0000, 100, null);
        var hidden = new SavedAreaStore.Area("hidden", "Hidden", -3, -1, 2, 4, 0x00FF00, 100, null, false);
        var group = new SavedAreaStore.Group("off", "Hidden group", false);
        var grouped = SavedAreaStore.create("Grouped", new SelectionBounds(-5, -9, 1, -3), 0x0000FF, 100, group.id());
        var transparent = SavedAreaStore.create("No fill", new SelectionBounds(-12, -1, -6, 4), 0xFFFFFF, 0, null);
        var areas = List.of(visible, hidden, grouped, transparent);
        BufferedImage output = compose(raw, 3, 5, rectangle, areas, List.of(group));
        require(output.getRGB(4, 4) == 0xFFFF0000, "Visible area fill is missing from export");
        require(output.getRGB(12, 12) == cropped.getRGB(12, 12), "Hidden area leaked into export");
        require(output.getRGB(11, 5) == cropped.getRGB(11, 5), "Hidden group leaked into export");
        require(output.getRGB(4, 13) == cropped.getRGB(4, 13), "Zero opacity area filled the map");
        var half = SavedAreaStore.create("Half", new SelectionBounds(-12, -10, -6, -4), 0xFF0000, 50, null);
        BufferedImage blended = compose(raw, 3, 5, rectangle, List.of(half), List.of());
        int red = blended.getRGB(4, 4) >> 16 & 255;
        require(red >= 127 && red <= 128, "Area opacity is not respected in export");
        BufferedImage clipped = compose(
                raw,
                3,
                5,
                polygon,
                List.of(SavedAreaStore.create("Cover", new SelectionBounds(-13, -11, 2, 4), 0xFFFFFF, 100, null)),
                List.of());
        require(clipped.getRGB(14, 14) == 0, "Overlay painted outside the selected polygon");
        System.out.println("PASS: exact PNG crop, polygon transparency, visible-area overlays, groups, and opacity");
        // The real Minecraft font files from the game JAR on the classpath.
        PixelFont minecraft = PixelFont.load(vanilla());
        require(
                minecraft.supports("Главное здание Dragon_mm 0709")
                        && minecraft.width("A") == 5
                        && minecraft.width("i") == 1
                        && minecraft.width(" ") == 3,
                "Minecraft's bitmap font was not read correctly");
        System.out.println("PASS: Minecraft bitmap font with Latin and Cyrillic glyphs and vanilla widths");
        checkPacks();
        checkWaypoints();
        checkFillAndZoom(raw);
        checkNamePlaces();
        BufferedImage preview = checkLabels();
        if (args.length == 1)
            javax.imageio.ImageIO.write(
                    preview, "png", java.nio.file.Path.of(args[0]).toFile());
    }
}
