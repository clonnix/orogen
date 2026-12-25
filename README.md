# Orogen

A realistic world type for Minecraft 1.21.1 on NeoForge. Every world is a planet with its own history: plates break apart and
collide, mountains fold up where they meet, wind carries rain over the land, and rivers bring it back to the sea. Every setting
has a slider, next to a live map of your real seed.

## How to use it

1. Put the jar in your `mods` folder.
2. Create a world, open the **World** tab and choose the world type **Orogen**.
3. Press **Customize** to change the terrain. Drag the map to move, scroll to zoom, hover to see the height.

Settings are saved inside the world, so changing a slider never damages a world that already exists.

On a server, set `level-type=orogen\:orogen` before the world is made. It uses the standard settings.

## The planet

| What | How |
|---|---|
| Continents and mountains | 13 plates move for 240 million years. Ranges stand where they collided, and islands where ocean floor sinks. |
| Climate | North is cold until the pole, and south is warm until the equator. If you start on the southern half, it is the other way around. Wind, currents and mountains decide where it rains. |
| Rivers | Follow from rain and height. They join, never run in a circle, and always reach the sea. The greatest are well over 100 blocks wide, with wooded islands, ponds in their valleys, and creeks from both sides. |
| Size | 64000 blocks around, and 32000 from pole to pole. Then it repeats. Change it with Planet Size. |

You start in a mild climate, close to a great river if there is one, with water, wood and flat land close by. Mountains always have ways through. [docs/SCIENCE.md](docs/SCIENCE.md) has the sources, the
simplifications, and what is still missing. To get endless land from noise like before, set Planet to 0.

## Nature

| What | Rule |
|---|---|
| Trees | Sixteen own kinds, and no two trees are the same. Oak, beech and birch grow in mild land, spruce and fir in cold land and higher up, pines on dry and rocky slopes, willows at rivers, palms on warm beaches, cypresses, acacias, and kapoks in jungles. |
| Tree line | Going up, trees get smaller, then only dwarf trees are left, then none. The line is lower on slopes that face north. |
| Old wood | Dead trees, and fallen logs with moss and mushrooms. |
| Rock | Steep ground is bare, in bent and broken layers of granite, limestone, slate, volcanic rock or red desert rock, depending on the region. |
| Landscape | Hard granite stands as high ridges, and soft slate wears down. Wet limestone has sinkholes, and deserts have mesas with one side to walk up. |
| Undergrowth | Ferns in the shade, flower meadows in the open, and reeds, willows, moss and lily pads at the water. Some trees have fallen across a creek. |
| Scree | Loose stones lie below cliffs: gravel close to the cliff, and large boulders where they stopped rolling. |
| Climate | Mountains catch the rain, so the land behind them is drier. |
| Water and sand | Rivers near mountains have gravel islands, and deserts have dunes. |

Trees use Minecraft's own wood and leaves, so they can be cut, decay and burn as usual. Saplings still grow into normal trees.
Cherry groves, mangrove swamps and biomes of other mods keep their own trees. To get Minecraft's trees back, set Own Trees to 0.

## Updates

Orogen updates itself. When the game starts, it looks for a new release here, checks it and puts it into the `mods` folder. The
next start uses it and removes the old file. To turn this off, set `autoUpdate = false` in `config/orogen.toml`.

Versions look like `0.3.12`. When the middle number changes, the same seed gives other terrain, so new areas would not fit to
the explored parts of existing worlds. Orogen always asks before it installs such a version. Nothing is updated on servers.

## Works together with

| Mod | How |
|---|---|
| Streams Reflowing | Reads this terrain like any other. River and ocean biomes are exactly where the water is, which it uses to find where streams end. Orogen makes the big rivers at sea level, Streams adds the small ones on the slopes. To let Streams make all of them, set River Width to 0. |
| Biomes O' Plenty and other TerraBlender mods | The dimension types are in TerraBlender's `overworld_regions` tag. Their biomes keep their own trees. |
| Terralith | Its biomes and surface are used, its terrain is not. |

Do not combine it with another mod's *terrain* and expect a mix. A world has one terrain: the one of its world type.

## How it works

| Part | What it does |
|---|---|
| `core` | The terrain itself, without any Minecraft code. `Planet` is calculated once for a world, with its plates, climate and rivers. `Terrain` works out the height, river and climate of one place, `Landscape` simulates how water shapes the valleys, `Erosion` adds small gullies, `Landmarks` has arches, spikes and caverns, `Rocks` knows the layers of rock, and `Nature` decides what grows where. |
| `neoforge` | `TerrainFunction` hands those numbers to Minecraft's own noise generator, which adds caves, ores, water and biomes. `OwnNature` swaps the trees, only in worlds of this type. |

Below the size of the planet's maps, coasts, large rivers and mountain ranges are calculated for every place alone. The valleys between them are simulated in tiles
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
| Still Life | Trees modelled after real kinds, with large, dead and fallen ones |

Terralith mostly adds biomes, so it has no part in the shape of the land. Tellus uses real maps of the earth,
which noise cannot copy. The roughness, the height distribution and how much valleys flatten downstream were compared with
real elevation data of the Appalachians.
