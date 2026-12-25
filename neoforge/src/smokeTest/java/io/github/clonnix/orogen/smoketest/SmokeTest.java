package io.github.clonnix.orogen.smoketest;

import com.mojang.logging.LogUtils;
import io.github.clonnix.orogen.terrain.Preset;
import io.github.clonnix.orogen.terrain.Terrain;
import io.github.clonnix.orogen.terrain.TerrainSettings;
import io.github.clonnix.orogen.worldgen.OrogenWorld;
import io.github.clonnix.orogen.worldgen.Terrains;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;

/** Presses the same buttons a player would, creates a world, saves screenshots and looks at the blocks that were generated. */
@Mod("orogen_smoketest")
public final class SmokeTest {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String SEED = "20261225";
    private static final int CHUNKS_AROUND = 12;
    private static final long LONGEST = 25 * 60_000L;

    private final Minecraft minecraft = Minecraft.getInstance();
    private final long start = Util.getMillis();
    private CompletableFuture<Void> check;
    /** The highest water that is not the sea, or null. */
    private volatile BlockPos stream;
    private int step;
    private int wait;

    public SmokeTest() {
        NeoForge.EVENT_BUS.addListener(this::tick);
    }

    private void tick(ClientTickEvent.Post event) {
        if (wait > 0) {
            wait--;
            return;
        }

        try {
            if (Util.getMillis() - start > LONGEST) {
                throw new IllegalStateException("This takes too long");
            }

            this.run();
        } catch (Throwable error) {
            LOGGER.error("SMOKE TEST FAILED at step {} on {}", step, minecraft.screen, error);
            Runtime.getRuntime().halt(1);
        }
    }

    private void run() throws Exception {
        Screen screen = minecraft.screen;

        switch (step) {
            case 0 -> {
                if (screen instanceof TitleScreen && minecraft.getOverlay() == null) {
                    CreateWorldScreen.openFresh(minecraft, screen);
                    this.next(10);
                }
            }
            case 1 -> {
                if (screen instanceof CreateWorldScreen creating) {
                    WorldCreationUiState state = creating.getUiState();
                    state.setSeed(SEED);
                    state.setAllowCommands(true);
                    state.setWorldType(state.getNormalPresetList().stream()
                            .filter(type -> type.preset() != null && type.preset().is(OrogenWorld.PRESET))
                            .findFirst().orElseThrow());

                    if (!OrogenWorld.isApplied(state.getSettings().selectedDimensions())) {
                        throw new IllegalStateException("The biomes of other mods are not used");
                    }

                    minecraft.setScreen(state.getPresetEditor().createEditScreen(creating, state.getSettings()));
                    this.next(200);
                }
            }
            case 2 -> {
                this.save("1-settings");
                press(screen, "orogen.category.mountains");
                this.next(20);
            }
            case 3 -> {
                this.save("2-mountains");
                // Turns the presets one further, and starts from a quick zoom.
                pressStartingWith(screen, "orogen.screen.preset");
                this.next(200);
            }
            case 4 -> {
                this.save("3-other-preset");
                press(screen, "gui.done");
                this.next(5);
            }
            case 5 -> {
                CreateWorldScreen creating = (CreateWorldScreen) screen;
                TerrainSettings chosen = OrogenWorld.settings(creating.getUiState().getSettings().selectedDimensions()).orElseThrow();

                if (!chosen.equals(Preset.GENTLE.settings)) {
                    throw new IllegalStateException("The chosen settings are not used");
                }

                // The standard settings are what most players get, so the world is made with those.
                creating.getUiState().updateDimensions((registries, dimensions) ->
                        OrogenWorld.apply(registries, dimensions, TerrainSettings.DEFAULT));
                press(screen, "selectWorld.create");
                this.next(5);
            }
            case 6 -> {
                if (screen instanceof ConfirmScreen) {
                    // The warning about experimental settings.
                    ((AbstractButton) screen.children().stream().filter(AbstractButton.class::isInstance).findFirst().orElseThrow())
                            .onPress();
                    wait = 5;
                } else if (minecraft.level != null && minecraft.player != null && screen == null) {
                    MinecraftServer server = minecraft.getSingleplayerServer();
                    check = CompletableFuture.runAsync(() -> this.look(server.overworld()), server);
                    this.next(0);
                }
            }
            case 7 -> {
                if (check.isDone()) {
                    check.join();
                    this.command("gamemode spectator @a");
                    this.command("time set 2000");
                    this.command("execute as @a at @s run tp @s ~ ~70 ~ 45 25");
                    this.next(400);
                }
            }
            case 8 -> {
                this.save("4-world");
                this.command("execute as @a at @s run tp @s ~ ~ ~ 225 25");
                this.next(100);
            }
            case 9 -> {
                this.save("5-world-behind");

                if (stream != null) {
                    this.command("tp @a %d %d %d 45 40".formatted(stream.getX() + 22, stream.getY() + 24, stream.getZ() - 22));
                }

                this.next(400);
            }
            case 10 -> {
                this.save("6-highest-water");
                LOGGER.info("SMOKE TEST PASSED");
                Runtime.getRuntime().halt(0);
            }
            default -> throw new IllegalStateException("There is no step " + step);
        }
    }

    /** Runs on the thread of the server. */
    private void look(ServerLevel level) {
        Terrain terrain = Terrains.of(level.getChunkSource().randomState().getOrCreateNoise(Terrains.SEED_NOISE),
                TerrainSettings.DEFAULT);
        BlockPos spawn = level.getSharedSpawnPos();
        int columns = 0;
        int right = 0;
        int trees = 0;
        int highWater = 0;
        BlockPos highest = null;

        for (int chunkX = -CHUNKS_AROUND; chunkX <= CHUNKS_AROUND; chunkX++) {
            for (int chunkZ = -CHUNKS_AROUND; chunkZ <= CHUNKS_AROUND; chunkZ++) {
                LevelChunk chunk = level.getChunk((spawn.getX() >> 4) + chunkX, (spawn.getZ() >> 4) + chunkZ);

                for (int x = 0; x < 16; x += 4) {
                    for (int z = 0; z < 16; z += 4) {
                        int blockX = chunk.getPos().getMinBlockX() + x;
                        int blockZ = chunk.getPos().getMinBlockZ() + z;
                        BlockPos.MutableBlockPos place = new BlockPos.MutableBlockPos(blockX,
                                chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z), blockZ);
                        boolean tree = false;
                        BlockState state = chunk.getBlockState(place);

                        // Goes down through trees and plants to the ground.
                        while (place.getY() > 0 && (state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS)
                                || state.getCollisionShape(level, place).isEmpty() && state.getFluidState().isEmpty())) {
                            tree |= state.is(BlockTags.LOGS) || state.is(BlockTags.LEAVES);
                            state = chunk.getBlockState(place.move(0, -1, 0));
                        }

                        columns++;
                        trees += tree ? 1 : 0;
                        double wanted = Math.max(terrain.block(blockX, blockZ).height, Terrain.SEA_LEVEL);
                        right += Math.abs(place.getY() + 1 - wanted) <= 2 ? 1 : 0;

                        if (state.getFluidState().is(FluidTags.WATER) && place.getY() >= Terrain.SEA_LEVEL) {
                            highWater++;
                            highest = highest == null || place.getY() > highest.getY() ? place.immutable() : highest;
                        }
                    }
                }
            }
        }

        stream = highest;
        boolean streams = ModList.get().isLoaded("streamsreflowing");
        LOGGER.info("SMOKE TEST: spawn {}, {} of {} columns as planned, {} with trees, {} with water above the sea, streams {}",
                spawn.toShortString(), right, columns, trees, highWater, streams);

        // Villages, caves and streams change some of the ground, but never most of it.
        if (right < columns * 0.8) {
            throw new IllegalStateException("The world is not what the terrain said");
        }

        if (spawn.getY() > Terrain.SEA_LEVEL + 60) {
            throw new IllegalStateException("The spawn is on a mountain");
        }

        if (streams && highWater < 100) {
            throw new IllegalStateException("Streams Reflowing hardly makes any streams here");
        }

        if (trees == 0) {
            throw new IllegalStateException("There are no trees at all");
        }
    }

    private void command(String command) {
        MinecraftServer server = minecraft.getSingleplayerServer();
        server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command));
    }

    private void next(int ticks) {
        step++;
        wait = ticks;
        LOGGER.info("SMOKE TEST: step {}", step);
    }

    private static void press(Screen screen, String key) {
        button(screen, I18n.get(key), true).onPress();
    }

    private static void pressStartingWith(Screen screen, String key) {
        button(screen, I18n.get(key), false).onPress();
    }

    private static AbstractButton button(Screen screen, String text, boolean whole) {
        return screen.children().stream().filter(AbstractButton.class::isInstance).map(AbstractButton.class::cast)
                .filter(button -> whole ? button.getMessage().getString().equals(text) : button.getMessage().getString().startsWith(text))
                .findFirst().orElseThrow(() -> new IllegalStateException("There is no button " + text));
    }

    private void save(String name) throws Exception {
        Path folder = minecraft.gameDirectory.toPath().resolve("smoketest");
        Files.createDirectories(folder);

        try (var image = Screenshot.takeScreenshot(minecraft.getMainRenderTarget())) {
            image.writeToFile(folder.resolve(name + ".png"));
        }
    }
}
