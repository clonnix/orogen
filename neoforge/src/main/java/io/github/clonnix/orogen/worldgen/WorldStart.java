package io.github.clonnix.orogen.worldgen;

import io.github.clonnix.orogen.terrain.Terrain;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.features.MiscOverworldFeatures;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.event.level.LevelEvent;

import java.util.Iterator;

/**
 * Chooses where new players start. Minecraft only tries a few points and takes the best of them, which is often on the side of
 * a mountain. The terrain knows where low and flat land is, so it can be found on purpose.
 */
public final class WorldStart {
    /** How many places are looked at in the real world. Each one has to generate a chunk. */
    private static final int MOST_TRIES = 12;

    private WorldStart() {
    }

    public static void choose(LevelEvent.CreateSpawnPosition event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) {
            return;
        }

        ChunkGenerator generator = level.getChunkSource().getGenerator();
        OrogenWorld.settings(generator).ifPresent(settings -> {
            Terrain terrain = Terrains.of(level.getChunkSource().randomState().getOrCreateNoise(Terrains.SEED_NOISE), settings);
            Iterator<Terrain.Start> starts = terrain.starts().limit(MOST_TRIES).iterator();

            while (starts.hasNext()) {
                Terrain.Start start = starts.next();
                level.getChunk(start.x() >> 4, start.z() >> 4);
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, start.x(), start.z());

                // Not on a roof or in the entrance of a cave.
                if (Math.abs(y - terrain.block(start.x(), start.z()).height) <= 2) {
                    BlockPos place = new BlockPos(start.x(), y, start.z());
                    event.getSettings().setSpawn(place, 0);
                    event.setCanceled(true);
                    addBonusChest(level, generator, place);
                    return;
                }
            }
        });
    }

    /** Minecraft leaves this out when a mod chooses the start. */
    private static void addBonusChest(ServerLevel level, ChunkGenerator generator, BlockPos place) {
        if (level.getServer().getWorldData().worldGenOptions().generateBonusChest()) {
            level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE).getHolder(MiscOverworldFeatures.BONUS_CHEST)
                    .ifPresent(chest -> chest.value().place(level, generator, level.random, place));
        }
    }
}
