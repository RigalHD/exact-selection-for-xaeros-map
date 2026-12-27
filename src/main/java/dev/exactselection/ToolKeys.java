package dev.exactselection;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;

/** The tool's keys in the game's Controls screen; they act while the tool is on with the map open. */
public final class ToolKeys implements ClientModInitializer {
    private static final KeyMapping.Category CATEGORY =
            KeyMapping.Category.register(Identifier.fromNamespaceAndPath("xaero_exact_selection", "tool"));
    static final KeyMapping POLYGON = key("polygon", InputConstants.KEY_O);
    static final KeyMapping RULER = key("ruler", InputConstants.KEY_R);
    static final KeyMapping SEARCH = key("search", InputConstants.KEY_J);
    static final KeyMapping UNITS = key("units", InputConstants.KEY_N);

    private static KeyMapping key(String name, int code) {
        return new KeyMapping("exactselection.key_" + name, code, CATEGORY);
    }

    @Override
    public void onInitializeClient() {
        for (KeyMapping key : List.of(POLYGON, RULER, SEARCH, UNITS)) KeyMappingHelper.registerKeyMapping(key);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> ExactSelectionController.forget());
    }
}
