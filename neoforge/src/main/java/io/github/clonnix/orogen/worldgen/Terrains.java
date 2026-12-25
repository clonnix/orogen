package io.github.clonnix.orogen.worldgen;

import io.github.clonnix.orogen.Orogen;
import io.github.clonnix.orogen.terrain.Terrain;
import io.github.clonnix.orogen.terrain.TerrainSettings;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Finds the terrain of a world.
 *
 * <p>Minecraft never tells a density function the seed. It does give every function its noises, which are different for each
 * seed, so a few values of one noise are turned into a number that stands for the seed.
 */
public final class Terrains {
    public static final ResourceKey<NormalNoise.NoiseParameters> SEED_NOISE =
            ResourceKey.create(Registries.NOISE, Orogen.id("seed"));

    private static final int REMEMBERED = 8;

    private record World(long seed, TerrainSettings settings) {
    }

    private static final Map<World, Terrain> TERRAINS = new LinkedHashMap<>(16, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<World, Terrain> eldest) {
            return size() > REMEMBERED;
        }
    };

    private Terrains() {
    }

    public static Terrain of(NormalNoise seedNoise, TerrainSettings settings) {
        World world = new World(seed(seedNoise), settings);

        synchronized (TERRAINS) {
            return TERRAINS.computeIfAbsent(world, key -> new Terrain(key.seed, key.settings));
        }
    }

    private static long seed(NormalNoise noise) {
        long seed = 0;

        for (int i = 0; i < 4; i++) {
            seed = seed * 31 + Double.doubleToLongBits(noise.getValue(i * 37.31 + 0.41, i * 11.17 + 0.23, i * 53.59 + 0.67));
        }

        return seed;
    }
}
