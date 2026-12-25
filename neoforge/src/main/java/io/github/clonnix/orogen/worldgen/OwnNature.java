package io.github.clonnix.orogen.worldgen;

import io.github.clonnix.orogen.Orogen;
import io.github.clonnix.orogen.nature.Nature;
import io.github.clonnix.orogen.terrain.Setting;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.carver.ConfiguredWorldCarver;
import net.minecraft.world.level.levelgen.feature.configurations.TreeConfiguration;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.neoforged.neoforge.common.util.Lazy;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * Replaces the trees in worlds of this mod. Other worlds and dimensions stay as they are, because only the generator of this one
 * world is changed, and nothing of it is saved.
 */
public final class OwnNature {
    private static final ResourceKey<PlacedFeature> TREES = ResourceKey.create(Registries.PLACED_FEATURE, Orogen.id("trees"));
    private static final ResourceKey<PlacedFeature> BOULDERS = ResourceKey.create(Registries.PLACED_FEATURE, Orogen.id("boulders"));

    private static final Map<ChunkGenerator, Optional<Nature>> KNOWN = Collections.synchronizedMap(new WeakHashMap<>());

    private OwnNature() {
    }

    public static void prepare(ServerAboutToStartEvent event) {
        RegistryAccess registries = event.getServer().registryAccess();
        LevelStem stem = registries.registryOrThrow(Registries.LEVEL_STEM).get(LevelStem.OVERWORLD);

        if (stem != null) {
            replaceTrees(registries, stem.generator());
        }
    }

    private static void replaceTrees(RegistryAccess registries, ChunkGenerator generator) {
        OrogenWorld.settings(generator).ifPresent(settings -> {
            var features = registries.registryOrThrow(Registries.PLACED_FEATURE);
            Holder<PlacedFeature> trees = features.getHolderOrThrow(TREES);
            Holder<PlacedFeature> boulders = features.getHolderOrThrow(BOULDERS);
            boolean own = settings.get(Setting.OWN_TREES) > 0;

            Function<Holder<Biome>, BiomeGenerationSettings> normal = generator.generationSettingsGetter;
            Map<Holder<Biome>, BiomeGenerationSettings> changed = new ConcurrentHashMap<>();
            Function<Holder<Biome>, BiomeGenerationSettings> getter =
                    biome -> changed.computeIfAbsent(biome, key -> change(key, normal.apply(key), own, trees, boulders));
            generator.generationSettingsGetter = getter;
            // The generator only sorts the features that it was made with, even when it is told to refresh them.
            generator.featuresPerStep = Lazy.of(() -> FeatureSorter.buildFeaturesPerStep(
                    List.copyOf(generator.getBiomeSource().possibleBiomes()), biome -> getter.apply(biome).features(), true));
        });
    }

    private static BiomeGenerationSettings change(Holder<Biome> biome, BiomeGenerationSettings normal, boolean own,
                                                  Holder<PlacedFeature> trees, Holder<PlacedFeature> boulders) {
        List<HolderSet<PlacedFeature>> steps = new ArrayList<>(normal.features());

        while (steps.size() <= GenerationStep.Decoration.VEGETAL_DECORATION.ordinal()) {
            steps.add(HolderSet.direct());
        }

        add(steps, GenerationStep.Decoration.LOCAL_MODIFICATIONS, boulders, false);

        if (own) {
            // Every biome gets the feature, so that a chunk with several biomes is planted everywhere it should be.
            add(steps, GenerationStep.Decoration.VEGETAL_DECORATION, trees, isWild(biome));
        }

        Map<GenerationStep.Carving, HolderSet<ConfiguredWorldCarver<?>>> carvers =
                new EnumMap<>(GenerationStep.Carving.class);

        for (GenerationStep.Carving step : normal.getCarvingStages()) {
            List<Holder<ConfiguredWorldCarver<?>>> kept = new ArrayList<>();
            normal.getCarvers(step).forEach(kept::add);
            carvers.put(step, HolderSet.direct(kept));
        }

        return new BiomeGenerationSettings(carvers, steps);
    }

    private static void add(List<HolderSet<PlacedFeature>> steps, GenerationStep.Decoration step, Holder<PlacedFeature> feature,
                            boolean withoutTrees) {
        Stream<Holder<PlacedFeature>> old = steps.get(step.ordinal()).stream().filter(placed -> !withoutTrees || !isTree(placed));
        steps.set(step.ordinal(), HolderSet.direct(Stream.concat(old, Stream.of(feature)).toList()));
    }

    private static boolean isTree(Holder<PlacedFeature> placed) {
        return placed.value().getFeatures().anyMatch(feature -> feature.config() instanceof TreeConfiguration);
    }

    /** Biomes of other mods keep their trees, and so do those that are all about one special tree. */
    static boolean isWild(Holder<Biome> biome) {
        return biome.unwrapKey().filter(key -> key.location().getNamespace().equals("minecraft") && key != Biomes.CHERRY_GROVE
                && key != Biomes.MANGROVE_SWAMP && key != Biomes.MUSHROOM_FIELDS).isPresent();
    }

    static Optional<Nature> of(ServerLevel level, ChunkGenerator generator) {
        Optional<Nature> known = KNOWN.get(generator);

        if (known == null) {
            known = OrogenWorld.settings(generator).map(settings -> new Nature(
                    Terrains.of(level.getChunkSource().randomState().getOrCreateNoise(Terrains.SEED_NOISE), settings),
                    level.getSeed(), settings));
            KNOWN.put(generator, known);
        }

        return known;
    }
}
