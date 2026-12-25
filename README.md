# Orogen

A realistic world type for Minecraft 1.21.1 on NeoForge: mountain ranges with branching gullies, wide river valleys, varied
coasts, and flat land in between to live on. Every setting has a slider, next to a live map of your real seed.

## How to use it

1. Put the jar in your `mods` folder.
2. Create a world, open the **World** tab and choose the world type **Orogen**.
3. Press **Customize** to change the terrain. Drag the map to move, scroll to zoom, hover to see the height.

Settings are saved inside the world, so changing a slider never damages a world that already exists.

On a server, set `level-type=orogen\:orogen` before the world is made. It uses the standard settings.

## Updates

Orogen updates itself. When the game starts, it looks for a new release here, checks it and puts it into the `mods` folder. The
next start uses it and removes the old file. To turn this off, set `autoUpdate = false` in `config/orogen.toml`.

Versions look like `0.3.12`. When the middle number changes, the same seed gives other terrain, so new areas would not fit to
the explored parts of existing worlds. Orogen always asks before it installs such a version. Nothing is updated on servers.

## Works together with

| Mod | How |
|---|---|
| Streams Reflowing | Reads this terrain like any other. River and ocean biomes are exactly where the water is, which it uses to find where streams end. Orogen makes the big rivers at sea level, Streams adds the small ones on the slopes. To let Streams make all of them, set River Width to 0. |
| Biomes O' Plenty and other TerraBlender mods | The dimension types are in TerraBlender's `overworld_regions` tag. |
| Terralith | Its biomes and surface are used, its terrain is not. |

Do not combine it with another mod's *terrain* and expect a mix. A world has one terrain: the one of its world type.

## How it works

| Part | What it does |
|---|---|
| `core` | The terrain itself, without any Minecraft code. `Terrain` works out the height, river and climate of one place, `Landscape` simulates how water shapes the valleys, `Erosion` adds small gullies, `Landmarks` has arches, spikes and caverns. |
| `neoforge` | `TerrainFunction` hands those numbers to Minecraft's own noise generator, which adds caves, ores, water and biomes. |

Coasts, large rivers and mountain ranges are calculated for every place alone. The valleys between them are simulated in tiles
of 2048 blocks, which takes about a quarter of a second for 16384 chunks. Large rivers are all at the height of the sea, so
water on one side never changes the other side. That is why neighboring tiles agree, and the last small differences are
blended. Other mods can ask for the height of any place without generating it.

## Building

`./gradlew build` puts the mod in `build/mods`. `./gradlew :neoforge:runClient` starts the game with it.

Every push to `main` is built, played through on GitHub with and without other mods, and then released. When a change gives
other terrain, raise `TERRAIN_VERSION` in `BuildConfig.kt`.

## Credits

All code is written for this mod. Ideas came from:

| Mod | Idea |
|---|---|
| ReTerraForged | Settings in categories with a live map, and own terrain on Minecraft's noise router |
| Lithosphere | A different kind of river valley per region, lakes in low land, and rocks in the sea like karst |
| JJThunder To The Max | High mountains above calm plains, and a taller world |
| Terrain Diffusion | Biomes that follow slope, height and temperature |

Still Life and Terralith mostly add biomes, so they have no part in the shape of the land. Tellus uses real maps of the earth,
which noise cannot copy. The roughness, the height distribution and how much valleys flatten downstream were compared with
real elevation data of the Appalachians.
