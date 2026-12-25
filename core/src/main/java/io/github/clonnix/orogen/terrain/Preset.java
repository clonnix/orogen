package io.github.clonnix.orogen.terrain;

import java.util.Locale;
import java.util.Map;

/** Ready-made settings to start from. */
public enum Preset {
    REALISTIC(Map.of()),
    GENTLE(Map.of(
            Setting.PLAINS_AMOUNT, 0.75, Setting.HILL_HEIGHT, 28.0, Setting.MOUNTAIN_AMOUNT, 0.3,
            Setting.MOUNTAIN_HEIGHT, 260.0, Setting.STEEPNESS, 0.2, Setting.VALLEY_WIDTH, 1.7,
            Setting.EROSION_STRENGTH, 0.7)),
    HIGH_PEAKS(Map.of(
            Setting.WORLD_HEIGHT, 2.0, Setting.MOUNTAIN_HEIGHT, 760.0, Setting.RANGE_SPACING, 3400.0,
            Setting.PEAK_SIZE, 1050.0, Setting.GULLY_WIDTH, 160.0,
            Setting.SNOW_LINE, 480.0, Setting.RIVER_SPACING, 2600.0, Setting.STEEPNESS, 0.6)),
    FJORDS(Map.ofEntries(
            Map.entry(Setting.PLANET, 0.0),
            Map.entry(Setting.LAND_AMOUNT, 0.5), Map.entry(Setting.CONTINENT_SIZE, 2200.0),
            Map.entry(Setting.COAST_DETAIL, 1.0), Map.entry(Setting.CLIFF_COASTS, 0.85),
            Map.entry(Setting.ISLANDS, 0.8), Map.entry(Setting.SEA_ARCHES, 0.9),
            Map.entry(Setting.SEA_STACKS, 0.9), Map.entry(Setting.ROCK_SPIKES, 0.6), Map.entry(Setting.MOUNTAIN_AMOUNT, 0.65),
            Map.entry(Setting.MOUNTAIN_HEIGHT, 360.0), Map.entry(Setting.RIVER_WIDTH, 34.0),
            Map.entry(Setting.RIVER_DEPTH, 16.0), Map.entry(Setting.TEMPERATURE, -0.3),
            Map.entry(Setting.SNOW_LINE, 260.0))),
    ARCHIPELAGO(Map.of(
            Setting.PLANET, 0.0, Setting.LAND_AMOUNT, 0.25, Setting.CONTINENT_SIZE, 1500.0, Setting.ISLANDS, 1.0,
            Setting.COAST_DETAIL, 0.9, Setting.MOUNTAIN_HEIGHT, 260.0, Setting.TEMPERATURE, 0.3)),
    WIDE_PLAINS(Map.of(
            Setting.PLANET, 0.0, Setting.CONTINENT_SIZE, 6000.0, Setting.LAND_AMOUNT, 0.8, Setting.PLAINS_AMOUNT, 0.95,
            Setting.HILL_HEIGHT, 20.0, Setting.MOUNTAIN_AMOUNT, 0.15, Setting.RANGE_SPACING, 5000.0,
            Setting.CLIMATE_SIZE, 4000.0));

    public final TerrainSettings settings;

    Preset(Map<Setting, Double> changed) {
        settings = new TerrainSettings(changed);
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }
}
