package io.github.clonnix.orogen.worldgen;

import io.github.clonnix.orogen.Orogen;
import io.github.clonnix.orogen.terrain.TerrainSettings;
import io.github.clonnix.orogen.terrain.WorldHeight;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.SurfaceRules;
import net.minecraft.world.level.levelgen.WorldDimensions;
import net.minecraft.world.level.levelgen.presets.WorldPreset;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/** Puts terrain settings into the world that is being created. They are saved in the world itself, not in a config file. */
public final class OrogenWorld {
    public static final ResourceKey<WorldPreset> PRESET = ResourceKey.create(Registries.WORLD_PRESET, Orogen.id("orogen"));
    public static final ResourceKey<NoiseGeneratorSettings> GENERATOR =
            ResourceKey.create(Registries.NOISE_SETTINGS, Orogen.id("overworld"));

    private OrogenWorld() {
    }

    public static WorldDimensions apply(RegistryAccess registries, WorldDimensions dimensions, TerrainSettings settings) {
        ChunkGenerator generator = new NoiseBasedChunkGenerator(biomes(registries), Holder.direct(generator(registries, settings)));
        Holder<DimensionType> type =
                registries.registryOrThrow(Registries.DIMENSION_TYPE).getHolderOrThrow(dimensionType(settings.worldHeight()));
        Map<ResourceKey<LevelStem>, LevelStem> stems = WorldDimensions.withOverworld(dimensions.dimensions(), type, generator);
        return new WorldDimensions(stems);
    }

    /** The settings that a world was given, or nothing if it is another kind of world. */
    public static Optional<TerrainSettings> settings(WorldDimensions dimensions) {
        return dimensions.get(LevelStem.OVERWORLD).flatMap(stem -> settings(stem.generator()));
    }

    public static Optional<TerrainSettings> settings(ChunkGenerator generator) {
        if (!(generator instanceof NoiseBasedChunkGenerator noiseBased)) {
            return Optional.empty();
        }

        TerrainSettings[] found = new TerrainSettings[1];
        noiseBased.generatorSettings().value().noiseRouter().continents().mapAll(function -> {
            if (function instanceof TerrainFunction terrain) {
                found[0] = terrain.settings();
            }

            return function;
        });
        return Optional.ofNullable(found[0]);
    }

    /** Whether {@link #apply} was used on this world. The plain world type has not looked at other biome mods yet. */
    public static boolean isApplied(WorldDimensions dimensions) {
        return dimensions.get(LevelStem.OVERWORLD).map(LevelStem::generator)
                .filter(NoiseBasedChunkGenerator.class::isInstance).map(NoiseBasedChunkGenerator.class::cast)
                .map(generator -> generator.generatorSettings().unwrapKey().isEmpty()).orElse(false);
    }

    public static ResourceKey<DimensionType> dimensionType(WorldHeight height) {
        return ResourceKey.create(Registries.DIMENSION_TYPE, Orogen.id(height.name().toLowerCase(Locale.ROOT)));
    }

    /** Terralith and similar packs change the normal world type. Taking its biomes makes them work here as well. */
    private static BiomeSource biomes(RegistryAccess registries) {
        return registries.registryOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL).createWorldDimensions()
                .get(LevelStem.OVERWORLD).orElseThrow().generator().getBiomeSource();
    }

    private static NoiseGeneratorSettings generator(RegistryAccess registries, TerrainSettings settings) {
        NoiseGeneratorSettings standard = registries.registryOrThrow(Registries.NOISE_SETTINGS).getOrThrow(GENERATOR);
        NoiseGeneratorSettings normal =
                registries.registryOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD);
        DensityFunction.Visitor change =
                function -> function instanceof TerrainFunction terrain ? terrain.with(settings) : function;

        int height = settings.worldTop() - WorldHeight.BOTTOM;
        return new NoiseGeneratorSettings(
                NoiseSettings.create(WorldHeight.BOTTOM, height, 1, 2), standard.defaultBlock(), standard.defaultFluid(),
                standard.noiseRouter().mapAll(change), surface(settings, normal.surfaceRule()), standard.spawnTarget(),
                standard.seaLevel(), standard.disableMobGeneration(), standard.aquifersEnabled(), standard.oreVeinsEnabled(),
                standard.useLegacyRandomSource());
    }

    private static SurfaceRules.RuleSource surface(TerrainSettings settings, SurfaceRules.RuleSource normal) {
        SurfaceRules.RuleSource rock = SurfaceRules.ifTrue(SurfaceRules.abovePreliminarySurface(),
                SurfaceRules.ifTrue(new SteepGround(settings),
                        SurfaceRules.ifTrue(SurfaceRules.not(SurfaceRules.isBiome(
                                        Biomes.BADLANDS, Biomes.ERODED_BADLANDS, Biomes.WOODED_BADLANDS)),
                                SurfaceRules.ifTrue(SurfaceRules.UNDER_FLOOR,
                                        SurfaceRules.state(Blocks.STONE.defaultBlockState())))));
        return SurfaceRules.sequence(rock, normal);
    }
}
