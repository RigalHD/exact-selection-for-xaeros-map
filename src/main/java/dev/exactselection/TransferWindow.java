package dev.exactselection;

import static dev.exactselection.ExactSelectionController.place;
import static dev.exactselection.ModLog.LOG;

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
import net.minecraft.util.Util;

/** Area exchange files: exporting areas and groups, and the window that lists files and adds one of them. */
final class TransferWindow extends UiPart {
    private static final int ROW = 29, MAX_ROWS = 5, TEXT_WIDTH = 218, HALF = 107, SECOND = 119;
    /** How often the open window looks for new files. */
    private static final long WATCH_MILLIS = 1000;

    /** What reading a file gave: its areas, or the translation key of why it cannot be read; {@code when} may be 0. */
    record FileInfo(State state, String error, long when) {}

    SkinButton areaExportFile,
            areaImport,
            groupExport,
            importOpenFolder,
            importKeep,
            importReplace,
            importAdd,
            exportEverything,
            exportChosen;
    /** Exchange files listed by the window, newest first; refreshed while it is open. */
    List<Path> importFiles = List.of();
    /** Each listed file as it is read in the background; the list does not wait for it. */
    Map<Path, CompletableFuture<FileInfo>> importInfos = Map.of();

    /** When the folder was last looked at, and what each listed file was then. */
    long listedAt;

    private Map<Path, Stamp> stamps = Map.of();
    int importScroll;
    /** The file picked in the list; null picks the newest one that can be read. */
    Path importPick;
    /** Whether an area of the same name takes the file's shape and look instead of getting a neighbour. */
    boolean replaceSameName;
    /** The window Esc leads to. */
    private Dialog importReturn = Dialog.AREAS;

    /** What the chosen file would do, worked out again only when the file, the areas or the choice change. */
    private State previewFile, previewAreas;

    /** A file changes when it is written again. */
    private record Stamp(long time, long size) {}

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
            if (Util.getMillis() - listedAt >= WATCH_MILLIS) listFiles();
            refresh();
            boolean matches = preview != null && !preview.sameName().isEmpty();
            ui.show(!importFiles.isEmpty(), importAdd);
            ui.show(matches, importKeep, importReplace);
            ui.show(true, importOpenFolder, exportEverything, exportChosen);
            importKeep.on = !replaceSameName;
            importReplace.on = replaceSameName;
            int count =
                    preview == null ? 0 : preview.added() + preview.sameName().size();
            importAdd.setMessage(ui.tr("import_add", count));
            importAdd.active = count > 0 && !ui.loadFailed;
            int chosen = ui.areasWindow.selectedAreas().size();
            exportEverything.setMessage(ui.tr("export_everything", ui.areas().size()));
            exportChosen.setMessage(ui.tr("export_chosen", chosen));
            exportEverything.active = !ui.loadFailed && !ui.areas().isEmpty();
            exportChosen.active = !ui.loadFailed && chosen > 0;
        }

        @Override
        void layout(Rect r, int buttonY) {
            Plan plan = arrange();
            importScroll = Math.min(importScroll, Math.max(0, importFiles.size() - plan.rows()));
            int x = r.x() + 8, y = r.y();
            place(exportEverything, x, y + plan.giveY(), HALF, 18);
            place(exportChosen, r.x() + SECOND, y + plan.giveY(), HALF, 18);
            place(importOpenFolder, x, y + plan.folderY(), TEXT_WIDTH, plan.folderHeight());
            place(importKeep, x, y + plan.choiceY(), HALF, 18);
            place(importReplace, r.x() + SECOND, y + plan.choiceY(), HALF, 18);
            place(importAdd, x, y + plan.addY(), TEXT_WIDTH, plan.addHeight());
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
    void exportAreaFile() {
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
            // The window shows the new file at once.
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
        stamps = Map.of();
        importFiles = List.of();
        listFiles();
        importScroll = 0;
        importPick = null;
        replaceSameName = false;
        ui.dialog = Dialog.IMPORT;
        ui.message = "";
        ui.focus(null);
    }

    /** Takes what is in the folder now; a file that has not changed is not read again. */
    private void listFiles() {
        listedAt = Util.getMillis();
        List<Path> files;
        Map<Path, Stamp> found = new HashMap<>();
        try {
            files = AreaTransfer.list(transferFolder());
            for (Path file : files)
                found.put(file, new Stamp(Files.getLastModifiedTime(file).toMillis(), Files.size(file)));
        } catch (Exception e) {
            files = List.of();
            LOG.warn("Could not list the exchange files in {}", transferFolder(), e);
        }
        if (files.equals(importFiles) && found.equals(stamps)) return;
        Map<Path, CompletableFuture<FileInfo>> infos = new HashMap<>();
        for (Path file : files) {
            boolean same = found.containsKey(file) && found.get(file).equals(stamps.get(file));
            infos.put(file, same ? importInfos.get(file) : CompletableFuture.supplyAsync(() -> read(file)));
        }
        importFiles = files;
        importInfos = infos;
        stamps = found;
    }

    private static FileInfo read(Path file) {
        long when = 0;
        try {
            when = Files.getLastModifiedTime(file).toMillis();
            return new FileInfo(AreaTransfer.read(file), null, when);
        } catch (Exception e) {
            LOG.warn("Cannot read the exchange file {}", file, e);
            boolean newer = e.getCause() instanceof SavedAreaStore.NewerSchemaException;
            String why = e instanceof AreaTransfer.TooLargeException
                    ? "file_too_large"
                    : newer ? "file_newer" : "file_broken";
            return new FileInfo(null, why, when);
        }
    }

    /** What is known of a file so far; null while it is being read. */
    private FileInfo info(Path file) {
        CompletableFuture<FileInfo> read = importInfos.get(file);
        return read == null ? null : read.getNow(null);
    }

    /** The file the window speaks of: the one clicked, or else the newest that can be read; null when none can. */
    Path chosenFile() {
        if (importPick != null && importFiles.contains(importPick)) {
            FileInfo picked = info(importPick);
            // While it is read again nothing is chosen, rather than another file.
            if (picked == null) return null;
            if (picked.state() != null) return importPick;
        }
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
    private record Plan(
            int rows,
            int giveY,
            int takeHead,
            int folderY,
            int folderHeight,
            int listY,
            int questionY,
            int choiceY,
            int addY,
            int addHeight,
            int height) {}

    private List<String> wrapped(Component text) {
        return ui.mc.font.getSplitter().splitLines(text, TEXT_WIDTH, Style.EMPTY).stream()
                .map(FormattedText::getString)
                .toList();
    }

    /** "«Port» and 2 more are already here. What now?" */
    private Component question() {
        List<String> names = preview.sameName();
        return names.size() == 1
                ? ui.tr("share_same", names.get(0))
                : ui.tr("share_same_more", names.get(0), names.size() - 1);
    }

    /** Whether the chosen file has nothing this world lacks. */
    boolean nothingNew() {
        refresh();
        return preview != null && preview.added() == 0 && preview.sameName().isEmpty();
    }

    private Plan arrange() {
        refresh();
        int available = ui.screen.height - 8;
        // A screen too low for the roomy window with two files gets the parts closer together.
        Plan roomy = plan(true, Math.min(importFiles.size(), 2));
        boolean fits = roomy.height() <= available;
        int bare = plan(fits, 0).height();
        int rows = importFiles.isEmpty()
                ? 0
                : Math.min(importFiles.size(), Math.max(1, Math.min(MAX_ROWS, (available - bare) / ROW)));
        return plan(fits, rows);
    }

    private Plan plan(boolean roomy, int rows) {
        boolean matches = preview != null && !preview.sameName().isEmpty();
        int give = wrapped(ui.tr("share_give_text")).size() * 10;
        int take = wrapped(ui.tr("share_take_text")).size() * 10;
        int giveY = (roomy ? 41 : 32) + give + (roomy ? 5 : 1);
        int takeHead = giveY + 18 + (roomy ? 20 : 8);
        int folderY = takeHead + (roomy ? 11 : 10) + take + (roomy ? 4 : 1);
        int folderHeight = roomy ? 20 : 18;
        int listY = folderY + folderHeight + (roomy ? 5 : 3);
        int listBottom = rows == 0 ? folderY + folderHeight : listY + rows * ROW - 1;
        int questionY = listBottom + (roomy ? 8 : 4);
        int choiceY = matches ? questionY + wrapped(question()).size() * 10 + (roomy ? 4 : 1) : listBottom;
        int addY = matches ? choiceY + (roomy ? 23 : 21) : listBottom + (roomy ? 8 : 4);
        // The words that say why nothing can be added stand above the button.
        if (nothingNew()) addY = questionY + wrapped(ui.tr("share_nothing_new")).size() * 10 + (roomy ? 4 : 1);
        int addHeight = roomy ? 20 : 19;
        int height = importFiles.isEmpty() ? listBottom + 8 : addY + addHeight + (roomy ? 8 : 5);
        return new Plan(
                rows, giveY, takeHead, folderY, folderHeight, listY, questionY, choiceY, addY, addHeight, height);
    }

    Rect rowRect(Rect r, int i) {
        Plan plan = arrange();
        boolean scrolled = importFiles.size() > plan.rows();
        return new Rect(r.x() + 8, r.y() + plan.listY() + i * ROW, scrolled ? 206 : TEXT_WIDTH, 28);
    }

    private String when(long time) {
        ZoneId zone = ZoneId.systemDefault();
        long days =
                ChronoUnit.DAYS.between(Instant.ofEpochMilli(time).atZone(zone).toLocalDate(), LocalDate.now(zone));
        if (days <= 0) return ui.tr("date_today").getString();
        return days == 1
                ? ui.tr("date_yesterday").getString()
                : ui.counted(days, Long.toString(days), "days_one", "days_few", "days_many")
                        .getString();
    }

    /** The second line of a file's row. */
    String summary(Path file) {
        FileInfo info = info(file);
        if (info == null) return "…";
        if (info.state() == null) return ui.tr(info.error()).getString();
        int count = info.state().areas().size();
        Component areas = ui.counted(count, Integer.toString(count), "areas_one", "areas_few", "areas_many");
        return ui.tr("file_summary", areas, when(info.when())).getString();
    }

    private void renderExchange(GuiGraphicsExtractor g, Rect r) {
        Font font = ui.mc.font;
        Plan plan = arrange();
        boolean roomy = plan.folderHeight() == 20;
        int x = r.x() + 8;
        block(g, x, r.y() + (roomy ? 30 : 22), "share_give", "share_give_text", roomy ? 11 : 10);
        int separator = r.y() + plan.takeHead() - (roomy ? 9 : 4);
        g.fill(x, separator, x + TEXT_WIDTH, separator + 1, 0xFF5E5E69);
        block(g, x, r.y() + plan.takeHead(), "share_take", "share_take_text", roomy ? 11 : 10);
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
                    r.y() + plan.listY(),
                    plan.rows() * ROW - 1,
                    (double) plan.rows() / importFiles.size(),
                    (double) importScroll / (importFiles.size() - plan.rows()));
        if (nothingNew()) {
            List<String> lines = wrapped(ui.tr("share_nothing_new"));
            for (int i = 0; i < lines.size(); i++)
                g.text(font, lines.get(i), x, r.y() + plan.questionY() + i * 10, Skin.MUTED, true);
        }
        if (preview == null || preview.sameName().isEmpty()) return;
        List<String> lines = wrapped(question());
        for (int i = 0; i < lines.size(); i++)
            g.text(font, lines.get(i), x, r.y() + plan.questionY() + i * 10, Skin.TEXT, true);
    }

    /** A heading with its explanation under it. */
    private void block(GuiGraphicsExtractor g, int x, int y, String head, String text, int gap) {
        g.text(ui.mc.font, ui.tr(head), x, y, Skin.TITLE, true);
        List<String> lines = wrapped(ui.tr(text));
        for (int i = 0; i < lines.size(); i++) g.text(ui.mc.font, lines.get(i), x, y + gap + i * 10, Skin.MUTED, false);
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
                SkinButton.of(Skin.Kind.NORMAL, Item.CHEST, ui.tr("share_folder"), button -> openTransferFolder()));
        importKeep =
                ui.add(SkinButton.of(Skin.Kind.NORMAL, null, ui.tr("import_keep"), button -> replaceSameName = false));
        importReplace = ui.add(
                SkinButton.of(Skin.Kind.NORMAL, null, ui.tr("import_replace"), button -> replaceSameName = true));
        importAdd =
                ui.add(SkinButton.of(Skin.Kind.PRIMARY, Item.EMERALD, ui.tr("import_add", 0), button -> addPicked()));
        exportEverything = ui.add(SkinButton.of(
                Skin.Kind.NORMAL,
                Item.PAPER,
                ui.tr("export_everything", 0),
                button -> exportTransfer("areas", ui.areas())));
        exportChosen = ui.add(
                SkinButton.of(Skin.Kind.NORMAL, Item.PAPER, ui.tr("export_chosen", 0), button -> exportAreaFile()));
    }
}
