package io.github.clonnix.orogen.worldgen;

import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.clonnix.orogen.terrain.Ground;
import io.github.clonnix.orogen.terrain.Setting;
import io.github.clonnix.orogen.terrain.Terrain;
import io.github.clonnix.orogen.terrain.TerrainSettings;
import io.github.clonnix.orogen.terrain.WorldHeight;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.levelgen.DensityFunction;

import java.util.Locale;
import java.util.Objects;

/** Gives one number about the terrain to Minecraft's own world generation. */
public final class TerrainFunction implements DensityFunction {
    public static final KeyDispatchDataCodec<TerrainFunction> CODEC = KeyDispatchDataCodec.of(
            RecordCodecBuilder.<TerrainFunction>mapCodec(instance -> instance.group(
                    StringRepresentable.fromEnum(Field::values).fieldOf("field").forGetter(function -> function.field),
                    SettingsCodec.CODEC.optionalFieldOf("settings", TerrainSettings.DEFAULT)
                            .forGetter(function -> function.settings),
                    NoiseHolder.CODEC.fieldOf("seed").forGetter(function -> function.seed)
            ).apply(instance, TerrainFunction::new)));

    public enum Field implements StringRepresentable {
        HEIGHT(WorldHeight.BOTTOM, 2032),
        /** How far a block is below the ground, on the scale that Minecraft picks cave biomes with. */
        DEPTH(-20, 3),
        CONTINENTALNESS(-1.2, 1),
        EROSION(-1, 1),
        WEIRDNESS(-1, 1),
        TEMPERATURE(-1, 1),
        HUMIDITY(-1, 1),
        /** Blocks that cliffs are moved up or down, different at each height. */
        ROUGHNESS(-40, 40),
        /** Above 0 in rocks that one height cannot describe, such as arches. */
        ROCK(-1, 1),
        /** Below 0 in caverns and sea caves. */
        HOLLOW(-1, 1),
        /** Added to the shape of caves. The higher these are, the fewer caves are left. */
        ENTRANCE_CLOSING(0, 64),
        CAVE_CLOSING(0, 64);

        private final double min;
        private final double max;

        Field(double min, double max) {
            this.min = min;
            this.max = max;
        }

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    private final Field field;
    private final TerrainSettings settings;
    private final NoiseHolder seed;
    private final Terrain terrain;
    private final double constant;

    private TerrainFunction(Field field, TerrainSettings settings, NoiseHolder seed) {
        this.field = field;
        this.settings = settings;
        this.seed = seed;
        this.terrain = seed.noise() == null ? null : Terrains.of(seed.noise(), settings);
        this.constant = switch (field) {
            case ENTRANCE_CLOSING -> closing(settings.get(Setting.CAVE_ENTRANCES));
            case CAVE_CLOSING -> closing(settings.get(Setting.LARGE_CAVES));
            default -> 0;
        };
    }

    private static double closing(double amount) {
        return amount == 0 ? 64 : (1 - amount) * 0.5;
    }

    public TerrainSettings settings() {
        return settings;
    }

    public TerrainFunction with(TerrainSettings settings) {
        return new TerrainFunction(field, settings, new NoiseHolder(seed.noiseData()));
    }

    @Override
    public double compute(FunctionContext context) {
        if (field == Field.ENTRANCE_CLOSING || field == Field.CAVE_CLOSING) {
            return constant;
        }

        // Minecraft sometimes looks at functions before a world with a seed exists.
        if (terrain == null) {
            return 0;
        }

        if (field == Field.ROUGHNESS) {
            return terrain.roughness(context.blockX(), context.blockY(), context.blockZ());
        }

        if (field == Field.ROCK) {
            return Math.clamp(terrain.rock(context.blockX(), context.blockY(), context.blockZ()) * 0.1, -1, 1);
        }

        if (field == Field.HOLLOW) {
            return Math.clamp(terrain.hollow(context.blockX(), context.blockY(), context.blockZ()) * -0.1, -1, 1);
        }

        Ground ground = terrain.block(context.blockX(), context.blockZ());

        return switch (field) {
            case HEIGHT -> ground.height;
            case DEPTH -> depth(ground.height, context.blockY());
            case CONTINENTALNESS -> ground.continentalness;
            case EROSION -> ground.erosion;
            case WEIRDNESS -> ground.weirdness;
            case TEMPERATURE -> ground.temperature;
            case HUMIDITY -> ground.humidity;
            case ROUGHNESS, ROCK, HOLLOW, ENTRANCE_CLOSING, CAVE_CLOSING -> constant;
        };
    }

    /** Below high mountains this grows more slowly, or everything under them would be deep dark. */
    private static double depth(double height, int y) {
        double below = height - y;
        return below < 0 ? below / 128 : below / Math.max(128, (height - WorldHeight.BOTTOM) / 1.5);
    }

    @Override
    public void fillArray(double[] values, ContextProvider places) {
        places.fillAllDirectly(values, this);
    }

    @Override
    public DensityFunction mapAll(Visitor visitor) {
        NoiseHolder visited = visitor.visitNoise(seed);
        return visitor.apply(visited == seed ? this : new TerrainFunction(field, settings, visited));
    }

    @Override
    public double minValue() {
        return field.min;
    }

    @Override
    public double maxValue() {
        return field.max;
    }

    @Override
    public KeyDispatchDataCodec<? extends DensityFunction> codec() {
        return CODEC;
    }

    // Minecraft shares the caches of functions that are equal.
    @Override
    public boolean equals(Object other) {
        return other instanceof TerrainFunction function && field == function.field
                && terrain == function.terrain && settings.equals(function.settings);
    }

    @Override
    public int hashCode() {
        return Objects.hash(field, settings);
    }
}
