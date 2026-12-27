package dev.exactselection;

import static dev.exactselection.ExactSelectionController.place;
import static dev.exactselection.ModLog.LOG;
import static dev.exactselection.SelectionTip.shown;

import com.mojang.blaze3d.platform.InputConstants;
import dev.exactselection.ExactSelectionController.Dialog;
import dev.exactselection.SavedAreaStore.Area;
import dev.exactselection.SavedAreaStore.Group;
import dev.exactselection.SavedAreaStore.State;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;

/** Area exchange files: exporting areas and groups, and the window that lists files and adds one of them. */
final class TransferWindow extends UiPart {
    private static final int LIST_TOP = 30, ROW = 29, MIN_ROWS = 2, MAX_ROWS = 5;

    /** What reading a file gave: its areas, or the translation key of why it cannot be read; {@code when} may be 0. */
    record FileInfo(State state, String error, long when) {}

    SkinButton areaExportFile,
            areaImport,
            groupExport,
            importOpenFolder,
            importKeep,
            importReplace,
            importAdd,
            exportEverything;
    /** Exchange files listed by the window, newest first; refreshed each time it opens. */
    List<Path> importFiles = List.of();
    /** Each listed file as it is read in the background; the list does not wait for it. */
    Map<Path, CompletableFuture<FileInfo>> importInfos = Map.of();

    int importScroll;
    /** The file picked in the list; null picks the newest one that can be read. */
    Path importPick;
    /** Whether an area of the same name takes the file's shape and look instead of getting a neighbour. */
    boolean replaceSameName;
    /** The window Esc leads to. */
    private Dialog importReturn = Dialog.AREAS;

    /** What the chosen file would do, worked out again only when the file, the areas or the choice change. */
    private State previewFile, previewAreas;

    private boolean previewReplace;
    private AreaTransfer.Preview preview;
    private List<Area> incoming = List.of();

    final Window importWindow = new Window() {
        @Override
        int width() {
            return Windows.DOCKED_WIDTH;
        }

        @Override
        int height() {
            return arrange().height();
        }

        @Override
        String title() {
            return "tool_exchange";
        }

        @Override
        Dialog returnTo() {
            return importReturn;
        }

        @Override
        void show() {
            refresh();
            boolean matches = preview != null && !preview.sameName().isEmpty();
            ui.show(!importFiles.isEmpty(), importAdd);
            ui.show(matches, importKeep, importReplace);
            ui.show(true, importOpenFolder, exportEverything);
            importKeep.on = !replaceSameName;
            importReplace.on = replaceSameName;
            int count =
                    preview == null ? 0 : preview.added() + preview.sameName().size();
            importAdd.setMessage(ui.tr("import_add", count));
            importAdd.active = count > 0 && !ui.loadFailed;
            exportEverything.active = !ui.loadFailed && !ui.areas().isEmpty();
        }

        @Override
        void layout(Rect r, int buttonY) {
            Plan plan = arrange();
            importScroll = Math.min(importScroll, Math.max(0, importFiles.size() - plan.rows()));
            int x = r.x() + 8, y = r.y();
            place(importKeep, x, y + plan.choiceY(), 108, 18);
            place(importReplace, x + 110, y + plan.choiceY(), 108, 18);
            if (importFiles.isEmpty()) place(importOpenFolder, x, y + plan.addY(), 218, 19);
            else {
                place(importAdd, x, y + plan.addY(), 145, 19);
                place(importOpenFolder, x + 148, y + plan.addY(), 70, 19);
            }
            place(exportEverything, x, y + plan.exportY(), 218, 18);
        }

        @Override
        void render(GuiGraphicsExtractor g, Rect r) {
            renderExchange(g, r);
        }

        @Override
        void click(MouseButtonEvent event, Rect r) {
            Plan plan = arrange();
            for (int i = 0; i < plan.rows() && i + importScroll < importFiles.size(); i++)
                if (rowRect(r, i).contains(event.x(), event.y())) pick(importFiles.get(i + importScroll));
        }

        @Override
        boolean key(KeyEvent event) {
            if (event.key() != InputConstants.KEY_RETURN && event.key() != InputConstants.KEY_NUMPADENTER) return false;
            addPicked();
            return true;
        }

        @Override
        void scroll(int step, Rect r, double x, double y) {
            importScroll = InputRouter.scrolled(
                    importScroll, step, importFiles.size(), arrange().rows());
        }
    };

    TransferWindow(ExactSelectionController ui) {
        super(ui);
    }

    private Path transferFolder() {
        return AreaTransfer.folder(ui.areaStore.root());
    }

    private void openTransferFolder() {
        try {
            Files.createDirectories(transferFolder());
        } catch (IOException ignored) {
        }
        Platform.openPath(transferFolder());
    }

    /** Exports the checked areas, or every area of this world when none is checked. */
    private void exportAreaFile() {
        if (ui.loadFailed) return;
        List<Area> areas = ui.areasWindow.selectedAreas().isEmpty() ? ui.areas() : ui.areasWindow.selectedAreas();
        exportTransfer(
                ui.areasWindow.selectedAreas().isEmpty()
                        ? "areas"
                        : areas.size() == 1 ? areas.get(0).name() : "areas",
                areas);
    }

    private void exportGroupFile() {
        Group group = ui.groupsWindow.selectedGroup();
        if (group == null || ui.loadFailed) return;
        exportTransfer(
                group.name(),
                ui.areas().stream()
                        .filter(a -> Objects.equals(a.groupId(), group.id()))
                        .toList());
    }

    private void exportTransfer(String label, List<Area> areas) {
        if (areas.isEmpty()) return;
        try {
            Path file = AreaTransfer.export(transferFolder(), label, areas, ui.groups());
            ui.message = "";
            ui.mapExport.announceFile(Item.BOOK, ui.tr("areas_exported", areas.size()), file);
            // The exchange window shows the new file at once.
            if (ui.dialog == Dialog.IMPORT) listFiles();
        } catch (Exception e) {
            ui.sayError("areas_export_failed");
            LOG.error("Could not export areas", e);
        }
    }

    void openImport(Dialog returnTo) {
        if (ui.loadFailed) return;
        importReturn = returnTo;
        ui.areaEdits.flushDraft();
        listFiles();
        importScroll = 0;
        importPick = null;
        replaceSameName = false;
        ui.dialog = Dialog.IMPORT;
        ui.message = "";
        ui.focus(null);
    }

    private void listFiles() {
        try {
            importFiles = AreaTransfer.list(transferFolder());
        } catch (Exception e) {
            importFiles = List.of();
            LOG.warn("Could not list the exchange files in {}", transferFolder(), e);
        }
        importInfos = new HashMap<>();
        for (Path file : importFiles) importInfos.put(file, CompletableFuture.supplyAsync(() -> read(file)));
    }

    private static FileInfo read(Path file) {
        long when = 0;
        try {
            when = Files.getLastModifiedTime(file).toMillis();
            return new FileInfo(AreaTransfer.read(file), null, when);
        } catch (Exception e) {
            LOG.warn("Cannot read the exchange file {}", file, e);
            boolean newer = e.getCause() instanceof SavedAreaStore.NewerSchemaException;
            return new FileInfo(null, newer ? "file_newer" : "file_broken", when);
        }
    }

    /** What is known of a file so far; null while it is being read. */
    private FileInfo info(Path file) {
        CompletableFuture<FileInfo> read = importInfos.get(file);
        return read == null ? null : read.getNow(null);
    }

    /** The file the window speaks of: the one clicked, or else the newest that can be read; null when none can. */
    Path chosenFile() {
        if (importPick != null && importFiles.contains(importPick)) return importPick;
        for (Path file : importFiles) {
            FileInfo info = info(file);
            // A newer file still being read may turn out to be the one.
            if (info == null) return null;
            if (info.state() != null) return file;
        }
        return null;
    }

    private void pick(Path file) {
        FileInfo info = info(file);
        if (info == null || info.state() == null || file.equals(chosenFile())) return;
        importPick = file;
        replaceSameName = false;
    }

    private void refresh() {
        Path file = chosenFile();
        State read = file == null ? null : info(file).state();
        State here = ui.areaStore.state();
        if (read == previewFile && here == previewAreas && replaceSameName == previewReplace) return;
        previewFile = read;
        previewAreas = here;
        previewReplace = replaceSameName;
        preview = read == null ? null : AreaTransfer.preview(here, read);
        if (read == null) incoming = List.of();
        else {
            Set<Area> before = new HashSet<>(here.areas());
            incoming = AreaTransfer.merge(here, read, replaceSameName).state().areas().stream()
                    .filter(area -> !before.contains(area))
                    .toList();
        }
    }

    /** The shapes the chosen file would draw: the new areas and, when they replace, the new outlines of old ones. */
    List<Area> incoming() {
        refresh();
        return incoming;
    }

    /** Adds the chosen file's areas to this world as one undo step and returns to the Areas window. */
    private void addPicked() {
        Path file = chosenFile();
        if (file == null || ui.loadFailed) return;
        AreaTransfer.Merge merge =
                AreaTransfer.merge(ui.areaStore.state(), info(file).state(), replaceSameName);
        if (merge.added() == 0 && merge.groupsAdded() == 0) return;
        if (!ui.areaEdits.changeAreas(merge.state(), "area_import")) return;
        ui.dialog = Dialog.AREAS;
        ui.message = "";
        ui.toasts.undoable(Item.BOOK, ui.tr("toast_added", merge.added()), Component.literal(name(file)));
        ui.focus(null);
    }

    private static String name(Path file) {
        String name = file.getFileName().toString();
        return name.substring(0, name.length() - ".json".length());
    }

    // ---- the window

    /** Where the parts of the window stand, down from its top. */
    private record Plan(int rows, int infoY, int choiceY, int addY, int exportY, int height) {}

    private List<String> emptyText() {
        return ui.mc.font.getSplitter().splitLines(ui.tr("import_empty"), 218, Style.EMPTY).stream()
                .map(FormattedText::getString)
                .toList();
    }

    private Plan arrange() {
        refresh();
        boolean info = preview != null, matches = info && !preview.sameName().isEmpty();
        // What stands under the list: the two lines, the choice and the two rows of buttons.
        int below = (info ? matches ? 61 : 27 : 9) + 23 + 26;
        int rows = 0, listBottom;
        if (importFiles.isEmpty()) listBottom = LIST_TOP + emptyText().size() * 10;
        else {
            int fit = (ui.screen.height - 8 - LIST_TOP - below) / ROW;
            rows = Math.min(importFiles.size(), Math.max(MIN_ROWS, Math.min(MAX_ROWS, fit)));
            listBottom = LIST_TOP + rows * ROW - 1;
        }
        int infoY = listBottom + 9;
        int choiceY = infoY + 26;
        int addY = info ? matches ? choiceY + 26 : infoY + 18 : infoY;
        int exportY = addY + 23;
        return new Plan(rows, infoY, choiceY, addY, exportY, exportY + 26);
    }

    Rect rowRect(Rect r, int i) {
        boolean scrolled = importFiles.size() > arrange().rows();
        return new Rect(r.x() + 8, r.y() + LIST_TOP + i * ROW, scrolled ? 206 : 218, 28);
    }

    private String when(long time) {
        ZoneId zone = ZoneId.systemDefault();
        long days =
                ChronoUnit.DAYS.between(Instant.ofEpochMilli(time).atZone(zone).toLocalDate(), LocalDate.now(zone));
        if (days <= 0) return ui.tr("date_today").getString();
        return days == 1
                ? ui.tr("date_yesterday").getString()
                : ui.tr("date_days", days).getString();
    }

    /** The second line of a file's row. */
    String summary(Path file) {
        FileInfo info = info(file);
        if (info == null) return "…";
        if (info.state() == null) return ui.tr(info.error()).getString();
        return ui.tr(
                        "file_summary",
                        info.state().areas().size(),
                        info.state().groups().size(),
                        when(info.when()))
                .getString();
    }

    private void renderExchange(GuiGraphicsExtractor g, Rect r) {
        Font font = ui.mc.font;
        Plan plan = arrange();
        if (importFiles.isEmpty()) {
            List<String> lines = emptyText();
            for (int i = 0; i < lines.size(); i++)
                g.text(font, lines.get(i), r.x() + 8, r.y() + LIST_TOP + i * 10, Skin.MUTED, false);
            return;
        }
        Path chosen = chosenFile();
        for (int i = 0; i < plan.rows() && i + importScroll < importFiles.size(); i++) {
            Path file = importFiles.get(i + importScroll);
            Rect row = rowRect(r, i);
            boolean on = file.equals(chosen);
            FileInfo info = info(file);
            boolean broken = info != null && info.state() == null;
            Skin.row(g, row.x(), row.y(), row.width(), row.height(), on, row.contains(ui.lastMouseX, ui.lastMouseY));
            Skin.slot(g, row.x() + 5, row.y() + 5, Skin.SLOT, Skin.SLOT, false);
            (broken ? Item.LAVA : Item.BOOK).draw(g, row.x() + 6, row.y() + 6);
            int width = row.width() - 32;
            g.text(
                    font,
                    Skin.fit(font, name(file), width),
                    row.x() + 28,
                    row.y() + 5,
                    on ? Skin.CHOSEN_TEXT : Skin.TEXT,
                    true);
            g.text(
                    font,
                    Skin.fit(font, summary(file), width),
                    row.x() + 28,
                    row.y() + 16,
                    broken ? Skin.RED : on ? Skin.CHOSEN_MUTED : Skin.MUTED,
                    false);
        }
        if (importFiles.size() > plan.rows())
            Skin.scrollbar(
                    g,
                    r.x() + 216,
                    r.y() + LIST_TOP,
                    plan.rows() * ROW - 1,
                    (double) plan.rows() / importFiles.size(),
                    (double) importScroll / (importFiles.size() - plan.rows()));
        if (preview == null) return;
        line(g, r, plan.infoY(), ui.tr("import_new").getString(), shown(Integer.toString(preview.added())));
        if (!preview.sameName().isEmpty())
            line(g, r, plan.infoY() + 12, ui.tr("import_same").getString(), sameText(preview.sameName()));
    }

    /** A label at the left and its value at the right, which is cut when there is no room for both. */
    private void line(GuiGraphicsExtractor g, Rect r, int y, String label, String value) {
        Font font = ui.mc.font;
        g.text(font, label, r.x() + 8, r.y() + y, Skin.MUTED, false);
        String fitted = Skin.fit(font, value, r.width() - 24 - font.width(label));
        g.text(font, fitted, r.right() - 8 - font.width(fitted), r.y() + y, Skin.TEXT, false);
    }

    /** "3: Port, Mill and 1 more". */
    private String sameText(List<String> names) {
        String listed = String.join(", ", names.subList(0, Math.min(2, names.size())));
        if (names.size() > 2)
            listed = ui.tr("import_more", listed, names.size() - 2).getString();
        return names.size() + ": " + listed;
    }

    void createTransferWidgets() {
        areaExportFile = ui.button("areas_export", "areas_export_tooltip", this::exportAreaFile);
        areaImport = ui.add(
                new SkinButton(SkinButton.Look.SLOT, Item.BOOK, Component.empty(), button -> openImport(Dialog.AREAS)));
        ui.tip(areaImport, ui.tr("areas_import_tooltip"));
        groupExport = ui.add(
                SkinButton.of(Skin.Kind.NORMAL, Item.PAPER, ui.tr("button_to_file"), button -> exportGroupFile()));
        ui.tip(groupExport, ui.tr("group_export_tooltip"));
        importOpenFolder = ui.add(
                SkinButton.of(Skin.Kind.NORMAL, Item.CHEST, ui.tr("button_folder"), button -> openTransferFolder()));
        importKeep =
                ui.add(SkinButton.of(Skin.Kind.NORMAL, null, ui.tr("import_keep"), button -> replaceSameName = false));
        importReplace = ui.add(
                SkinButton.of(Skin.Kind.NORMAL, null, ui.tr("import_replace"), button -> replaceSameName = true));
        importAdd = ui.add(SkinButton.of(Skin.Kind.PRIMARY, Item.BOOK, ui.tr("import_add", 0), button -> addPicked()));
        exportEverything = ui.add(SkinButton.of(
                Skin.Kind.NORMAL,
                Item.PAPER,
                ui.tr("export_everything"),
                button -> exportTransfer("areas", ui.areas())));
    }
}
