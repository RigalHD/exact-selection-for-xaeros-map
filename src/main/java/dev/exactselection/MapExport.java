package dev.exactselection;

import static dev.exactselection.ExactSelectionController.place;
import static dev.exactselection.ModLog.LOG;

import com.mojang.blaze3d.Blaze3D;
import dev.exactselection.ExactSelectionController.Dialog;
import dev.exactselection.SavedAreaStore.Area;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

/** Exporting the map to PNG: opening the export window, running the export and reporting its result. */
final class MapExport extends UiPart {
    Button selectionExportButton;
    /** The window the export window returns to. */
    Dialog exportReturn = Dialog.NONE;

    Button openExportButton;
    /** Kept apart from the button, which a window resize creates anew. */
    private Tooltip exportTooltip;

    Path lastExport;
    boolean exportRunning;

    final Window window = new Window() {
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
        MapBridge.Frame frame = ui.checkedFrame();
        Area area = ui.areasWindow.selectedArea();
        if (area == null || frame == null || ui.loadFailed || exportRunning) return;
        ui.areaEdits.flushDraft();
        openExportDialog(area.geometry(), ui.tr("export_what_area", area.name()), Dialog.AREAS, area.id());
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
            ui.say("area_export_unexplored");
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
        ui.say("area_export_failed");
        LOG.error("Could not export selected area", failure);
    }

    private void exportCompleted(AreaExportService.Result result) {
        lastExport = result.file().toAbsolutePath().normalize();
        String notice = ui.tr("area_exported", result.width(), result.height()).getString();
        ui.message = notice;
        setExportTooltip(Component.literal(lastExport.getFileName().toString())
                .append(" · ")
                .append(notice));
        ui.selectionPanel.layoutMainPanel();
    }

    /** Announces a written file and keeps the Show file button for it. */
    void announceFile(Path file, String notice, Component tooltip) {
        lastExport = file.toAbsolutePath().normalize();
        ui.message = notice;
        setExportTooltip(tooltip);
    }

    void setExportTooltip(Component text) {
        exportTooltip = Tooltip.create(text);
        openExportButton.setTooltip(exportTooltip);
    }

    /** A written file the Show file button still points to: until the next export, or until the file is gone. */
    boolean hasExportNotice() {
        return lastExport != null;
    }

    private void openLastExport() {
        if (lastExport == null) return;
        if (!Files.isRegularFile(lastExport)) {
            lastExport = null;
            ui.say("export_file_missing");
            return;
        }
        Blaze3D.openPath(lastExport.getParent());
    }

    void createExportWidgets() {
        selectionExportButton = ui.button("selection_export", "selection_export_tooltip", this::exportCurrentSelection);
        openExportButton = ui.button("export_show_file", this::openLastExport);
        openExportButton.setTooltip(exportTooltip);
        ui.widgets.addAll(ui.exportWindow.createWidgets(this::runExport, text -> ui.message = text));
    }
}
