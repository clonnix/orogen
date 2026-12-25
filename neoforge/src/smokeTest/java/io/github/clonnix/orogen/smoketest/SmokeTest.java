package io.github.clonnix.orogen.smoketest;

import com.mojang.logging.LogUtils;
import io.github.clonnix.orogen.terrain.Ground;
import io.github.clonnix.orogen.terrain.Preset;
import io.github.clonnix.orogen.terrain.Terrain;
import io.github.clonnix.orogen.terrain.TerrainSettings;
import io.github.clonnix.orogen.worldgen.NatureFeature;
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
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.configurations.TreeConfiguration;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Presses the same buttons a player would, creates a world, saves screenshots and looks at the blocks that were generated. */
@Mod("orogen_smoketest")
public final class SmokeTest {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String SEED = "20261225";
    private static final int CHUNKS_AROUND = 12;
    private static final int STREAMS_AROUND = 60;
    private static final long LONGEST = 12 * 60_000L;

    private final Minecraft minecraft = Minecraft.getInstance();
    private final long start = Util.getMillis();
    private CompletableFuture<Void> check;
    /** The highest water that is not the sea, or null. */
    private volatile BlockPos stream;
    /** The middle of the densest forest, or null. */
    private volatile BlockPos forest;
    /** Above the bank of the closest great river, or null, and the way along it. */
    private volatile BlockPos river;
    private volatile int riverSide;
    private int step;
    private int wait;

    public SmokeTest() {
        NeoForge.EVENT_BUS.addListener(this::tick);
        Thread watchdog = new Thread(this::watch, "smoke-test-watchdog");
        watchdog.setDaemon(true);
        watchdog.start();
    }

    /** When loading a world hangs, the game does not tick anymore, so only another thread can tell what it is waiting for. */
    private void watch() {
        try {
            Thread.sleep(LONGEST + 30_000);
        } catch (InterruptedException stopped) {
            return;
        }

        Thread.getAllStackTraces().forEach((thread, stack) -> {
            if (stack.length > 0) {
                LOGGER.error("SMOKE TEST: {} is {} at\n    {}", thread.getName(), thread.getState(),
                        String.join("\n    ", Arrays.stream(stack).limit(25).map(Object::toString).toList()));
            }
        });
        LOGGER.error("SMOKE TEST FAILED at step {}, the game hangs", step);
        Runtime.getRuntime().halt(1);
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
                press(screen, "orogen.category.nature");
                this.next(20);
            }
            case 3 -> {
                this.save("2-nature");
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

                if (forest != null) {
                    // From the edge of the forest, just above the trees.
                    this.command("tp @a %d %d %d 45 30".formatted(forest.getX() + 26, forest.getY() + 24, forest.getZ() - 26));
                }

                this.next(400);
            }
            case 11 -> {
                this.save("7-forest");

                if (river != null) {
                    this.command("tp @a %d %d %d %d 24".formatted(river.getX(), river.getY(), river.getZ(), riverSide));
                }

                this.next(600);
            }
            case 12 -> {
                this.save("8-great-river");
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
        int mostTrees = 0;

        for (int chunkX = -CHUNKS_AROUND; chunkX <= CHUNKS_AROUND; chunkX++) {
            for (int chunkZ = -CHUNKS_AROUND; chunkZ <= CHUNKS_AROUND; chunkZ++) {
                int before = trees;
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

                if (trees - before > mostTrees) {
                    mostTrees = trees - before;
                    BlockPos middle = chunk.getPos().getMiddleBlockPosition(0);
                    // Where the camera will be, which can be higher up a slope than the forest.
                    forest = middle.atY((int) Math.max(terrain.block(middle.getX(), middle.getZ()).height,
                            terrain.block(middle.getX() + 26, middle.getZ() - 26).height));
                }
            }
        }

        boolean streams = ModList.get().isLoaded("streamsreflowing");

        if (streams && highWater < 100) {
            // The spawn can be on a hill between two valleys, so this looks for them in four directions.
            for (int far = CHUNKS_AROUND + 1; far <= STREAMS_AROUND; far++) {
                for (int side = 0; side < 4; side++) {
                    LevelChunk chunk = level.getChunk((spawn.getX() >> 4) + (side == 0 ? far : side == 1 ? -far : 0),
                            (spawn.getZ() >> 4) + (side == 2 ? far : side == 3 ? -far : 0));

                    for (int x = 0; x < 16; x += 2) {
                        for (int z = 0; z < 16; z += 2) {
                            BlockPos water = chunk.getPos().getBlockAt(x, chunk.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) + 1, z);

                            if (water.getY() >= Terrain.SEA_LEVEL && chunk.getFluidState(water).is(FluidTags.WATER)) {
                                highWater++;
                                highest = highest == null || water.getY() > highest.getY() ? water : highest;
                            }
                        }
                    }
                }
            }
        }

        stream = highest;
        this.findRiver(terrain, spawn);
        LOGGER.info("SMOKE TEST: starts in {}", level.getBiome(spawn).getRegisteredName());
        LOGGER.info("SMOKE TEST: spawn {}, {} of {} columns as planned, {} with trees, {} with water above the sea, streams {}",
                spawn.toShortString(), right, columns, trees, highWater, streams);

        // Villages, caves and streams change some of the ground, but never most of it.
        if (right < columns * 0.8) {
            throw new IllegalStateException("The world is not what the terrain said");
        }

        if (spawn.getY() > Terrain.SEA_LEVEL + 60) {
            throw new IllegalStateException("The spawn is on a mountain");
        }

        if (streams && highWater < 40) {
            throw new IllegalStateException("Streams Reflowing hardly makes any streams here");
        }

        this.checkTrees(level);

        if (trees == 0) {
            throw new IllegalStateException("There are no trees at all");
        }
    }

    private void findRiver(Terrain terrain, BlockPos spawn) {
        for (int far = 40; far < 2400 && river == null; far += 24) {
            for (int i = 0; i < 48 && river == null; i++) {
                int x = spawn.getX() + (int) (Math.cos(i * Math.PI / 24) * far);
                int z = spawn.getZ() + (int) (Math.sin(i * Math.PI / 24) * far);
                Ground ground = terrain.block(x, z);

                if (ground.riverSize < 1.8 || Math.abs(ground.riverEdge) > 14) {
                    continue;
                }

                // Looks where the most water is.
                int most = 0;

                for (int turn = 0; turn < 360; turn += 15) {
                    int water = 0;

                    for (int away = 20; away < 160; away += 10) {
                        water += terrain.block(x - (int) (Math.sin(Math.toRadians(turn)) * away),
                                z + (int) (Math.cos(Math.toRadians(turn)) * away)).river ? 1 : 0;
                    }

                    if (water > most) {
                        most = water;
                        riverSide = turn;
                    }
                }

                river = new BlockPos(x, (int) Math.max(ground.height, Terrain.SEA_LEVEL) + 34, z);
            }
        }

        LOGGER.info("SMOKE TEST: great river at {}", river);
    }

    /** Vanilla biomes have only the trees of Orogen, and biomes of other mods keep theirs. */
    private void checkTrees(ServerLevel level) {
        var generator = level.getChunkSource().getGenerator();
        int own = 0;
        int others = 0;

        for (Holder<Biome> biome : generator.getBiomeSource().possibleBiomes()) {
            List<PlacedFeature> features = generator.getBiomeGenerationSettings(biome).features().stream()
                    .flatMap(HolderSet::stream).map(Holder::value).toList();
            boolean planted = features.stream().flatMap(PlacedFeature::getFeatures)
                    .anyMatch(feature -> feature.feature() instanceof NatureFeature);
            boolean trees = features.stream().flatMap(PlacedFeature::getFeatures)
                    .anyMatch(feature -> feature.config() instanceof TreeConfiguration);

            if (!planted) {
                throw new IllegalStateException(biome + " has no nature");
            }

            own += trees ? 0 : 1;
            others += trees ? 1 : 0;

            if (trees && (biome.is(Biomes.FOREST) || biome.is(Biomes.TAIGA) || biome.is(Biomes.JUNGLE) || biome.is(Biomes.PLAINS))) {
                throw new IllegalStateException(biome + " still has the trees of Minecraft");
            }
        }

        LOGGER.info("SMOKE TEST: {} biomes with only own trees or none, {} biomes that keep theirs", own, others);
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
