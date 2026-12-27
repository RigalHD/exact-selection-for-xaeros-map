package dev.exactselection;

import static dev.exactselection.ExactSelectionController.place;
import static dev.exactselection.ModLog.LOG;

import dev.exactselection.ExactSelectionController.Dialog;
import dev.exactselection.SavedAreaStore.Area;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/** Exporting the map to PNG: opening the export window, running the export and reporting its result. */
final class MapExport extends UiPart {
    /** The window the export window returns to. */
    Dialog exportReturn = Dialog.NONE;

    boolean exportRunning;

    final Window window = new Window() {
        @Override
        Mode mode() {
            return Mode.MODAL;
        }

        @Override
        int width() {
            return 560;
        }

        @Override
        int height() {
            return ui.exportWindow.hasTargetArea() ? 242 : 220;
        }

        @Override
        String title() {
            return "export_title";
        }

        @Override
        Dialog returnTo() {
            return exportReturn;
        }

        @Override
        void show() {
            ui.exportWindow.show(exportRunning);
            ui.show(true, ui.modalCancel);
        }

        @Override
        void layout(Rect r, int buttonY) {
            ui.exportWindow.layout(r.x(), r.y(), r.width(), buttonY);
            place(ui.modalCancel, r.x() + r.width() / 2 + 6, buttonY, 110, 18);
        }

        @Override
        void render(GuiGraphicsExtractor g, Rect r) {
            ui.exportWindow.render(g, r.x(), r.y(), r.width(), ui.message);
        }
    };

    MapExport(ExactSelectionController ui) {
        super(ui);
    }

    void exportSelectedArea() {
        Area area = ui.areasWindow.selectedArea();
        if (area != null) exportArea(area, Dialog.AREAS);
    }

    private void exportArea(Area area, Dialog returnTo) {
        if (ui.checkedFrame() == null || ui.loadFailed || exportRunning) return;
        ui.areaEdits.flushDraft();
        openExportDialog(area.geometry(), ui.tr("export_what_area", area.name()), returnTo, area.id());
    }

    /** The picture slot: the selection, or without one the area picked in the list. */
    void exportFromHotbar() {
        if (ui.state.bounds() != null) {
            exportCurrentSelection();
            return;
        }
        Area area = ui.areasWindow.selectedArea();
        if (area == null) ui.say("nothing_to_export");
        else exportArea(area, Dialog.NONE);
    }

    boolean canExportSelection() {
        return ui.enabled()
                && ui.dialog == Dialog.NONE
                && ui.state.phase() == SelectionState.Phase.SELECTED
                && ui.state.geometry() != null
                && !ui.dirty
                && !ui.dragging
                && ui.gesture == null
                && ui.polygonTool.draft.isEmpty()
                && !ui.loadFailed
                && !exportRunning;
    }

    private void exportCurrentSelection() {
        MapBridge.Frame frame = ui.checkedFrame();
        if (frame == null || !canExportSelection()) return;
        Area edited = ui.areasWindow.editedArea();
        openExportDialog(
                ui.state.geometry(), ui.tr("export_what_selection"), Dialog.NONE, edited == null ? null : edited.id());
    }

    private void openExportDialog(AreaGeometry geometry, Component title, Dialog returnTo, String areaId) {
        ui.exportWindow.open(geometry, title, areaId);
        exportReturn = returnTo;
        ui.dialog = Dialog.EXPORT;
        ui.message = "";
        ui.focus(null);
    }

    /** Xaero's export folder, or the mod's exchange folder before the map has one. */
    Path defaultExportFolder() {
        Path folder = AreaExportService.defaultFolder(ui.bridge.exactselection$processor());
        return folder != null
                ? folder
                : ModFiles.directory(ui.areaStore.root()).resolve("map-exports").toAbsolutePath();
    }

    private void runExport() {
        MapBridge.Frame frame = ui.checkedFrame();
        if (frame == null || exportRunning) return;
        AreaExportService.Options options = ui.exportWindow.options();
        if (options == null) return;
        ui.dialog = exportReturn;
        exportGeometry(frame, ui.exportWindow.target(), options, ui.exportWindow.unfilledArea());
    }

    private void exportGeometry(
            MapBridge.Frame frame, AreaGeometry geometry, AreaExportService.Options options, String unfilledArea) {
        CompletableFuture<AreaExportService.Result> pendingExport;
        try {
            pendingExport = AreaExportService.export(
                    ui.bridge.exactselection$processor(),
                    frame.context(),
                    geometry,
                    ui.areas().stream()
                            .map(a -> !a.id().equals(unfilledArea) ? a : a.withOpacity(0))
                            .toList(),
                    ui.groups(),
                    options);
        } catch (AreaExportService.TooLargeException e) {
            ui.say("area_export_too_large", AreaExportService.MAX_PIXELS);
            return;
        } catch (AreaExportService.UnexploredException e) {
            ui.message = "";
            ui.toasts.show(Item.COMPASS, ui.tr("toast_unexplored"), ui.tr("toast_unexplored_text"), null, null);
            return;
        } catch (Exception e) {
            exportFailed(e);
            return;
        }
        exportRunning = true;
        ui.say("area_exporting");
        // The image is composed in the background; the result returns to the client thread for the UI.
        pendingExport.whenComplete((result, failure) -> ui.mc.execute(() -> {
            exportRunning = false;
            if (failure == null) exportCompleted(result);
            else
                exportFailed(
                        failure instanceof CompletionException && failure.getCause() != null
                                ? failure.getCause()
                                : failure);
        }));
    }

    private void exportFailed(Throwable failure) {
        ui.sayError("area_export_failed");
        LOG.error("Could not export selected area", failure);
    }

    private void exportCompleted(AreaExportService.Result result) {
        ui.message = "";
        announceFile(
                Item.PAINT,
                ui.tr("toast_picture_saved"),
                Component.literal(result.width() + " × " + result.height()),
                result.file());
    }

    /** Announces a written file, with an offer to show it. */
    void announceFile(Item item, Component title, Path file) {
        Path written = file.toAbsolutePath().normalize();
        announceFile(item, title, Component.literal(written.getFileName().toString()), written);
    }

    private void announceFile(Item item, Component title, Component text, Path file) {
        Path written = file.toAbsolutePath().normalize();
        ui.toasts.show(item, title, text, ui.tr("toast_open"), () -> showFile(written));
    }

    private void showFile(Path file) {
        if (!Files.isRegularFile(file)) {
            ui.say("export_file_missing");
            return;
        }
        Platform.openPath(file.getParent());
    }

    void createExportWidgets() {
        ui.widgets.addAll(ui.exportWindow.createWidgets(this::runExport, text -> ui.message = text));
    }
}
