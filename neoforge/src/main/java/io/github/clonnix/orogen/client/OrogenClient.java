package io.github.clonnix.orogen.client;

import io.github.clonnix.orogen.Orogen;
import io.github.clonnix.orogen.terrain.TerrainSettings;
import io.github.clonnix.orogen.worldgen.OrogenWorld;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.RegisterPresetEditorsEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

@Mod(value = Orogen.ID, dist = Dist.CLIENT)
public final class OrogenClient {
    /** The create world screens that are already watched. The game sets a screen up again whenever the window changes. */
    private static final Set<WorldCreationUiState> WATCHED = Collections.newSetFromMap(new WeakHashMap<>());

    public OrogenClient(IEventBus bus, ModContainer container) {
        Updates.start(container);
        bus.addListener(OrogenClient::registerEditor);
        NeoForge.EVENT_BUS.addListener(OrogenClient::watch);
    }

    private static void registerEditor(RegisterPresetEditorsEvent event) {
        event.register(OrogenWorld.PRESET, (screen, context) -> new TerrainScreen(screen));
    }

    private static void watch(ScreenEvent.Init.Post event) {
        if (event.getScreen() instanceof CreateWorldScreen screen && WATCHED.add(screen.getUiState())) {
            screen.getUiState().addListener(OrogenClient::useInstalledBiomes);
        }
    }

    /** Also gives players who never press Customize the biomes of their other mods. */
    private static void useInstalledBiomes(WorldCreationUiState state) {
        boolean selected = state.getWorldType().preset() != null && state.getWorldType().preset().is(OrogenWorld.PRESET);

        if (selected && !OrogenWorld.isApplied(state.getSettings().selectedDimensions())) {
            state.updateDimensions((registries, dimensions) -> OrogenWorld.apply(registries, dimensions,
                    OrogenWorld.settings(dimensions).orElse(TerrainSettings.DEFAULT)));
        }
    }
}
