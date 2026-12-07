package dev.exactselection;

// The imports differ between versions, so this file is left out of the formatter (see stonecutter.gradle).
//? if >=26.3 {
import com.mojang.blaze3d.Blaze3D;
import org.lwjgl.sdl.SDLDialog;
import org.lwjgl.sdl.SDLProperties;
import org.lwjgl.sdl.SDL_DialogFileCallback;
import org.lwjgl.system.MemoryUtil;
//?} else {
/*import net.minecraft.util.Util;
import org.lwjgl.util.tinyfd.TinyFileDialogs;
*///?}
import java.nio.file.Path;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/** The parts of the game's platform layer that changed between Minecraft versions: folders, file dialogs, screens. */
final class Platform {
    private Platform() {}

    /** Opens a folder in the system's file manager. */
    static void openPath(Path path) {
        //? if >=26.3 {
        Blaze3D.openPath(path);
        //?} else {
        /*Util.getPlatform().openPath(path);
        *///?}
    }

    /** Shows a screen, or closes the open one when {@code screen} is null. */
    static void setScreen(Minecraft minecraft, Screen screen) {
        //? if >=26.2 {
        minecraft.gui.setScreen(screen);
        //?} else {
        /*minecraft.setScreen(screen);
        *///?}
    }

    /**
     * The system folder picker, starting in {@code current} when it is set. A chosen folder goes to {@code chosen} on
     * the game's thread; {@code unavailable} runs there when the picker cannot be shown.
     */
    static void pickFolder(String title, Path current, Consumer<String> chosen, Runnable unavailable) {
        //? if >=26.3 {
        // SDL answers once the user closes the dialog, possibly on another thread, without blocking the game.
        int properties = 0;
        try {
            int props = SDLProperties.SDL_CreateProperties();
            properties = props;
            SDLProperties.SDL_SetStringProperty(props, SDLDialog.SDL_PROP_FILE_DIALOG_TITLE_STRING, title);
            if (current != null)
                SDLProperties.SDL_SetStringProperty(
                        props, SDLDialog.SDL_PROP_FILE_DIALOG_LOCATION_STRING, current.toString());
            SDL_DialogFileCallback[] callback = new SDL_DialogFileCallback[1];
            callback[0] = SDL_DialogFileCallback.create((userdata, files, filter) -> {
                // No list is an error; a list whose first entry is null means the user cancelled.
                String folder = files == 0 ? null : MemoryUtil.memUTF8Safe(MemoryUtil.memGetAddress(files));
                boolean failed = files == 0;
                Minecraft.getInstance().execute(() -> {
                    // The dialog is closed: its callback and properties are no longer used.
                    callback[0].free();
                    SDLProperties.SDL_DestroyProperties(props);
                    if (failed) unavailable.run();
                    else if (folder != null && !folder.isBlank()) chosen.accept(folder);
                });
            });
            SDLDialog.SDL_ShowFileDialogWithProperties(SDLDialog.SDL_FILEDIALOG_OPENFOLDER, callback[0], 0L, props);
        } catch (Throwable failure) {
            // The dialog did not open, so its callback will never free them.
            if (properties != 0) SDLProperties.SDL_DestroyProperties(properties);
            unavailable.run();
        }
        //?} else {
        /*// The dialog blocks the game until it closes, like other mods' file dialogs.
        try {
            String folder = TinyFileDialogs.tinyfd_selectFolderDialog(title, current == null ? "" : current.toString());
            if (folder != null && !folder.isBlank()) chosen.accept(folder);
        } catch (Throwable failure) {
            unavailable.run();
        }
        *///?}
    }
}
