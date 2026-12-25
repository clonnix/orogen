package io.github.clonnix.orogen.terrain;

import java.util.Locale;

/** One slider on the settings screen. */
public enum Setting {
    WORLD_HEIGHT(Category.WORLD, 0, 3, 1, 1),
    PLANET(Category.WORLD, 0, 1, 1, 1),
    PLANET_SIZE(Category.WORLD, 16000, 256000, 4000, 64000),

    CONTINENT_SIZE(Category.CONTINENTS, 500, 10000, 100, 3200),
    LAND_AMOUNT(Category.CONTINENTS, 0.1, 1, 0.01, 0.62),
    COAST_DETAIL(Category.CONTINENTS, 0, 1, 0.05, 0.5),
    CLIFF_COASTS(Category.CONTINENTS, 0, 1, 0.05, 0.45),
    ISLANDS(Category.CONTINENTS, 0, 1, 0.05, 0.35),
    OCEAN_DEPTH(Category.CONTINENTS, 15, 110, 1, 45),

    TERRAIN_SCALE(Category.LAND, 0.4, 3, 0.05, 1),
    PLAINS_AMOUNT(Category.LAND, 0, 1, 0.05, 0.55),
    HILL_HEIGHT(Category.LAND, 0, 120, 1, 32),
    LAND_RISE(Category.LAND, 0, 100, 1, 24),
    PLATEAUS(Category.LAND, 0, 1, 0.05, 0.3),

    MOUNTAIN_AMOUNT(Category.MOUNTAINS, 0, 1, 0.05, 0.4),
    MOUNTAIN_HEIGHT(Category.MOUNTAINS, 40, 1800, 10, 430),
    RANGE_SPACING(Category.MOUNTAINS, 800, 8000, 100, 3000),
    PEAK_SIZE(Category.MOUNTAINS, 200, 2000, 25, 850),
    STEEPNESS(Category.MOUNTAINS, 0, 1, 0.05, 0.5),
    ROCK_LEDGES(Category.MOUNTAINS, 0, 1, 0.05, 0.6),

    EROSION_STRENGTH(Category.EROSION, 0, 2, 0.05, 1),
    GULLY_WIDTH(Category.EROSION, 40, 400, 10, 120),
    EROSION_DETAIL(Category.EROSION, 1, 5, 1, 4),

    RIVER_SPACING(Category.RIVERS, 600, 6000, 100, 1900),
    RIVER_WIDTH(Category.RIVERS, 0, 60, 1, 16),
    RIVER_DEPTH(Category.RIVERS, 2, 24, 1, 7),
    VALLEY_WIDTH(Category.RIVERS, 0.2, 3, 0.05, 1.2),
    SIDE_VALLEYS(Category.RIVERS, 0, 1, 0.05, 1),
    LAKES(Category.RIVERS, 0, 1, 0.05, 0.4),

    SEA_ARCHES(Category.LANDMARKS, 0, 1, 0.05, 0.5),
    SEA_STACKS(Category.LANDMARKS, 0, 1, 0.05, 0.5),
    ROCK_SPIKES(Category.LANDMARKS, 0, 1, 0.05, 0.35),
    SEA_CAVES(Category.LANDMARKS, 0, 1, 0.05, 0.5),
    MESAS(Category.LANDMARKS, 0, 1, 0.05, 0.5),
    SINKHOLES(Category.LANDMARKS, 0, 1, 0.05, 0.5),
    GIANT_CAVERNS(Category.LANDMARKS, 0, 1, 0.05, 0.5),

    CLIMATE_SIZE(Category.CLIMATE, 500, 10000, 100, 2400),
    TEMPERATURE(Category.CLIMATE, -1, 1, 0.05, 0),
    HUMIDITY(Category.CLIMATE, -1, 1, 0.05, 0),
    SNOW_LINE(Category.CLIMATE, 120, 1500, 10, 340),
    RAIN_SHADOW(Category.CLIMATE, 0, 1, 0.05, 0.6),
    DUNES(Category.CLIMATE, 0, 1, 0.05, 0.6),
    BARE_ROCK(Category.CLIMATE, 0, 1, 0.05, 0.5),

    OWN_TREES(Category.NATURE, 0, 1, 1, 1),
    FOREST_DENSITY(Category.NATURE, 0, 2, 0.05, 1),
    TREE_SIZE(Category.NATURE, 0, 1, 0.05, 0.5),
    UNDERGROWTH(Category.NATURE, 0, 1, 0.05, 0.5),
    FALLEN_WOOD(Category.NATURE, 0, 1, 0.05, 0.5),
    BOULDERS(Category.NATURE, 0, 1, 0.05, 0.5),
    ROCK_COLORS(Category.NATURE, 0, 1, 0.05, 0.6),

    CAVE_ENTRANCES(Category.CAVES, 0, 1, 0.05, 0.6),
    LARGE_CAVES(Category.CAVES, 0, 1, 0.05, 1);

    public enum Category { WORLD, CONTINENTS, LAND, MOUNTAINS, EROSION, RIVERS, LANDMARKS, CLIMATE, NATURE, CAVES }

    public final Category category;
    public final double min;
    public final double max;
    public final double step;
    public final double standard;

    Setting(Category category, double min, double max, double step, double standard) {
        this.category = category;
        this.min = min;
        this.max = max;
        this.step = step;
        this.standard = standard;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public double limit(double value) {
        if (Double.isNaN(value)) {
            return standard;
        }

        // Rounding again gets rid of values like 0.30000000000000004.
        double stepped = Math.round(value / step) * step;
        return Math.max(min, Math.min(max, Math.round(stepped * 1000) / 1000.0));
    }
}
