# The science behind Orogen

This document says which real processes the generator follows, where they come from, and what is only an estimate. Read it
before changing a stage, and update it in the same commit.

Three words are used everywhere:

- **Measured**: a relation or number from a source below.
- **Simplified**: a real process, calculated in a much simpler way than nature does it.
- **Estimate**: a number that was chosen because the result looks right or matches a real map. No source gives it.

No real dataset is part of the mod. Real data was only used to compare with.

## Order of the stages

Each stage only reads what earlier ones have made. Nothing later may contradict it.

| # | Stage | Code | Reads | Makes |
|---|---|---|---|---|
| 1 | Plates | `planet/Tectonics` | seed | plate, thickness and age of the crust, folding, volcanoes, trenches |
| 2 | Height and sea | `planet/Planet` | 1 | height by isostasy, sea level, distance to the coast |
| 3 | Climate | `planet/Climate` | 2 | wind, temperature, seasons, rain in summer and winter |
| 4 | Rivers | `planet/Drainage` | 1, 2, 3 | where water flows, how much of it |
| 5 | Land | `terrain/Terrain` | 1 to 4 | coasts, mountains, valleys, hills at the size of blocks |
| 6 | Valleys | `terrain/Landscape`, `terrain/Erosion` | 5 | side valleys by stream power, gullies |
| 7 | Rock | `terrain/Geology`, `terrain/Rocks` | 1, 3 | kind and hardness of the rock (used by 5 and 6), layers, scree |
| 8 | Biome numbers | `terrain/Terrain` | 3, 5, 6 | what Minecraft picks its biomes with |
| 9 | Plants | `nature/Nature` | 3, 5, 6, 7 | trees, dead wood, soil under trees, boulders |

Stages 1 to 4 are calculated once for the whole planet and kept in memory, in about two seconds. All others work for any single
place, so chunks can be made in any order and always fit together.

**Scale.** The planet has the angles of the earth, but its map is 64000 blocks wide. One cell of the plates is 104 km on earth
and about 170 blocks here. Heights are not to the same scale, or mountains would be a few blocks high.

**Map.** The map is a cylinder with equal areas, so climates cover the right part of it. Shapes are right at 37 degrees.

## 1. Plates

| What | Kind | Source |
|---|---|---|
| Plates part, meet or slide past each other. New floor is made where they part, and old floor is lost where they meet | Measured, simplified | S1 |
| Speeds of 1.5 to 7.5 cm per year. Real ones range from under 1 to over 10 | Measured | S1, S2 |
| The older of two ocean floors sinks. Continents never sink, they fold | Simplified | S1 |
| One large continent breaks up over 240 million years | Simplified | - |
| Volcanoes 250 km behind a trench | Estimate | - |
| How fast crust gets thicker, and that mountains wear down with a time of 110 million years | Estimate | - |
| Working with moving pieces of crust and simple rules, instead of forces | Method | S3 |

There is no mantle, so plates only change their speed when continents collide. There are no hot spots like Hawaii, and sliding
plates leave no faults on the land.

## 2. Height and sea

| What | Kind | Source |
|---|---|---|
| Height of a continent = 0.15 x thickness - 0.12 x ocean crust - 0.7 x depth of the water, in km | Measured | S4 |
| Depth of ocean floor: 2500 + 350 x sqrt(age) m when young, 6400 - 3200 x exp(-age / 62.8) m when older than 20 million years | Measured | S5 |
| Edges that were pulled apart are 9 km thinner and become shelves | Estimate | - |
| Slow movement below lifts and lowers land by up to about 600 m | Estimate | - |
| Sea level is chosen so that 43 % of the planet is land. The earth has 29 % | Decision for the game | - |

## 3. Climate

| What | Kind | Source |
|---|---|---|
| Three cells of air per side, with trade winds, west winds and polar east winds | Measured, simplified | S6 |
| High pressure and little rain near 30 degrees, low pressure at the equator and at 50 to 60 degrees | Measured | S6, S7 |
| Warm currents on the western side of oceans and cold ones on the eastern side | Measured, simplified | S8 |
| Rain on slopes = how fast the ground lifts the wind x the water in it, taken along by the wind | Simplified | S9 |
| Mean temperature 27 - 45 x sin(latitude)^3 degrees | Estimate, made to fit the earth | - |
| 6.5 % more water in the air per degree, 6.5 degrees colder per km, 990 mm of rain on average | Textbook numbers, not looked up again | - |
| Seasons by a shift of the belts of 7 degrees, monsoons by the pull of warm land | Simplified | - |
| Dry limit of Köppen, and the classes | Measured | S10 |

Köppen classes are only names for the result. Nothing is generated from them.

**Compared with the earth.** Hot desert covers about 18 % of the land (earth: 14.2 %) and tropical savanna about 11 % (earth:
11.5 %), as the mean of six planets. **Known error:** cold steppe is too common and boreal forest too rare, because too
little rain gets into the middle of cold continents.

## 4. Rivers

| What | Kind | Source |
|---|---|---|
| Hollows fill up until they overflow, so every place has a way to the sea | Method | S11 |
| Part of the rain that evaporates, by the curve of Budyko | Measured | S12 |
| How much could evaporate: 300 + 45 x temperature mm | Estimate | - |
| Width grows with the square root of the water | Measured as a power law, exponent from memory | S13 |

Creeks are smaller than the planet's map. They branch off the rivers by chance, at the sharp angle at which water joins, and stop
before they reach other water. Real ones follow the rain, so this is an **estimate**. Ponds in river valleys are old bends in
nature, and noise here.

All large rivers are at the height of the sea, because water in Minecraft cannot lie on a slope. So they begin at the foot of
mountains, not on them. Rivers on slopes are left to
Streams Reflowing. There are no basins without an outlet, no lakes that a river runs through, no seasons in the flow and no
groundwater.

## 6 and 7. Valleys, rock and scree

| What | Kind | Source |
|---|---|---|
| Slope = hardness x water^-0.45, the stream power law | Measured, simplified | S14 |
| Small stones stay close to a cliff, and large ones roll the farthest | Measured | S15 |
| Rivers near mountains split around islands of gravel | Measured, simplified | S16 |
| Volcanic rock near arcs, slate and granite in folded land, limestone on flat land that seas have covered | Simplified | - |
| Harder rock makes steeper ground and higher hills | Measured, simplified | S14, S18 |
| How hard each kind is: 0.72 for slate to 1.35 for granite. Real differences are larger: quartzite makes river beds 1.5 to 6 times steeper | Estimate, kept small so that land stays walkable | S18 |
| Sinkholes only in limestone with enough rain. Dry limestone stands as cliffs | Measured | S19, S20 |
| Sinkholes 4 to 12 blocks deep. Real ones are 0.3 to over 30 m deep | Measured, smaller for the game | S19 |
| Mesas in dry land: a hard layer protects the soft rock below it | Measured, simplified. Noise decides where one stands | S21 |
| Wind keeps hard tops free of dunes | Estimate | - |

Rock has the same kind from top to bottom. Layers only change its color and its ledges.

## 9. Plants

| What | Kind | Source |
|---|---|---|
| Trees get small and crooked towards the tree line, which is lower on slopes without sun | Measured | S17 |
| Which kind likes which warmth and rain | Estimate, from common knowledge of these trees | - |
| Ferns in shade, flowers in open places, reeds at the water, all in drifts | Estimate | - |

## What is not there yet

Asked for, and not part of the generator. Nothing here is hidden behind a placeholder.

- Rock that decides how the ground drains. Hoodoos, canyons and volcanic cones as shapes of their own. Caves that belong to
  the sinkholes above them.
- Glaciers: ice that carves valleys, cirques and fjords, and moraines. Round valleys exist, but noise decides where.
- Coasts made by waves and sand: barrier islands, lagoons, deltas, tidal flats, salt marshes, coral reefs by water temperature.
- Soil with depth, acidity and nutrients.
- Own biomes. Minecraft's are used, picked by climate.
- Competition, age and fire in forests.
- Lakes on rivers, basins without an outlet, waterfalls, and bends that really get cut off.

The next stage should be soil, which can now follow from rock, climate and slope.

## Realistic, but playable

Where nature would be no fun to play in, the game wins:

- 43 % of the planet is land instead of 29 %.
- The start has water within about 200 blocks, a mild climate, flat land and fewer trees.
- At least 95 % of the land around a start can be reached on foot without digging. In the last measurement it was 99.9 %.
- Every mesa has a slope on one side, and no sinkhole is too steep to climb out of.

## Checks

`PlanetTest` fails when a river ends on land, runs in a circle or loses water, when high mountains are far from the edge of a
plate, when climates jump or cover a very different part of the land than on earth, or when the ends of the map do not fit.
`TerrainTest` looks for seams between tiles, water in the wrong biome, and starts that are bad to play in. `NatureTest` checks trees.

`./gradlew :core:planetMaps` paints plates, height, temperature, rain, climates and rivers of a seed into `core/build/planet`.

## Sources

Most were read as abstracts or excerpts, not as whole papers. Before using more from one of them, read it in full.

| | Source |
|---|---|
| S1 | Kious and Tilling, *This Dynamic Earth*, USGS. https://pubs.usgs.gov/gip/dynamic/understanding.html |
| S2 | Earle, *Physical Geology*, chapter 10. https://opentextbc.ca/geology/?p=2321 |
| S3 | Cortial and others, *Procedural Tectonic Planets*, 2019. https://diglib.eg.org/handle/10.1111/cgf13614 |
| S4 | *Isostasy*, Primer on Computational Mathematics, Imperial College. https://primer-computational-mathematics.github.io/book/d_geosciences/Continental%20Tectonics/Isostasy.html |
| S5 | Parsons and Sclater, 1977. https://ui.adsabs.harvard.edu/abs/1977JGR....82..803P/abstract |
| S6 | NOAA JetStream, *Global Atmospheric Circulations*. https://www.noaa.gov/jetstream/global/global-circulations |
| S7 | University of Wisconsin CIMSS, *General Circulation*. https://cimss.ssec.wisc.edu/wxwise/class/gencirc.html |
| S8 | NOAA Ocean Service, *Boundary Currents*. https://oceanservice.noaa.gov/education/tutorial_currents/04currents3.html |
| S9 | Smith and Barstad, *A Linear Theory of Orographic Precipitation*. https://ams.confex.com/ams/pdfpapers/62756.pdf |
| S10 | Peel, Finlayson and McMahon, 2007. https://hess.copernicus.org/articles/11/1633/2007/ and its table at https://pmc.ncbi.nlm.nih.gov/articles/PMC4676011/table/t1 |
| S11 | Barnes, Lehman and Mulla, *Priority-Flood*, 2014. https://arxiv.org/pdf/1511.04463 |
| S12 | Overview of the Budyko framework. https://hess.copernicus.org/preprints/hess-2016-379/hess-2016-379-manuscript-version5.pdf |
| S13 | Leopold and Maddock, 1953, USGS Professional Paper 252. https://pubs.usgs.gov/publication/pp252 |
| S14 | Cordonnier and others, 2016. https://www.cs.purdue.edu/homes/bbenes/papers/Cordonier16CGF.pdf |
| S15 | US National Park Service, notes on scree and talus |
| S16 | *Alluvial river*, and USGS Professional Paper 282-B on river patterns |
| S17 | *Tree line*, Wikipedia |
| S18 | Stock and Montgomery, 1999. https://earthref.org/ERR/42355 and, for quartzite, https://core.ac.uk/download/81048.pdf |
| S19 | USGS, *Sinkholes*. https://www.usgs.gov/special-topics/water-science-school/science/sinkholes |
| S20 | USGS Circular 1182, part 3 |
| S21 | US National Park Service, *Arid and Semi-arid Region Landforms*. https://www.nps.gov/subjects/geology/arid-landforms.htm |

**Data to use later, with its license checked first:** GEBCO, HydroSHEDS, WorldClim, SoilGrids. So far only an elevation model
of the Appalachians was used, to compare valleys with.
