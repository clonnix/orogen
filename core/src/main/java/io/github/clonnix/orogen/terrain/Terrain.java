package io.github.clonnix.orogen.terrain;

import static io.github.clonnix.orogen.terrain.Noise.clamp;
import static io.github.clonnix.orogen.terrain.Noise.lerp;
import static io.github.clonnix.orogen.terrain.Noise.smoothstep;

import io.github.clonnix.orogen.planet.Planet;

import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Works out the ground of a whole world. The height, the rivers and the biomes all come from the same calculation, so a river
 * biome always has water in it and an ocean biome is never dry. Streams Reflowing depends on that to find where water ends.
 */
public final class Terrain {
    public static final int SEA_LEVEL = 63;

    /**
     * How far away the heights are that the slope is measured with. Closer by, the direction would turn around so fast on a
     * ridge that the gullies on both sides would meet in a wall.
     */
    private static final double SLOPE_DISTANCE = 22;

    /** The highest that ground can get stays this far below the world's top, so there is always sky and room for trees. */
    private static final int ROOM_ABOVE = 40;

    private static final int FARTHEST_START = 6000;
    private static final int START_STEP = 48;

    private final Noise warpX;
    private final Noise warpZ;
    private final Noise continents;
    private final Noise coasts;
    private final Noise cliffs;
    private final Noise islands;
    private final Noise ranges;
    private final Noise rangeGaps;
    private final Noise peaks;
    private final Noise crests;
    private final Noise hills;
    private final Noise hilliness;
    private final Noise bumps;
    private final Noise plateaus;
    private final Noise rivers;
    private final Noise valleyStyles;
    private final Noise faces;
    private final Noise beds;
    private final Noise hardRock;
    private final Noise cliffHeights;
    private final Noise patches;
    private final Noise dunes;
    private final Noise lakes;
    private final Noise riverBends;
    private final Noise riverWidths;
    private final Noise seafloor;
    private final Noise temperatures;
    private final Noise humidities;
    private final Noise climateEdges;
    private final Noise variants;
    private final Erosion erosion;
    /** Bigger gullies, for maps on which the simulation would take too long. */
    private final Erosion roughErosion;
    private final Landscape landscape;
    private final Landmarks landmarks;
    private final Rocks rocks;
    private final Geology geology;
    private final Noise mesas;
    private final Noise sinkholes;

    private final long seed;
    private final boolean hasPlanet;
    private final double planetLand;
    /** Blocks between two places of the planet's maps. */
    private final double planetCell;
    private volatile Planet planet;

    private final double scale;
    private final double continentSize;
    private final double landShift;
    private final double coastDetail;
    private final double cliffAmount;
    private final double islandAmount;
    private final double oceanDepth;
    private final double plainsAmount;
    private final double hillHeight;
    private final double landRise;
    private final double plateauAmount;
    private final double mountainAmount;
    private final double mountainHeight;
    private final double rangeSpacing;
    private final double peakSize;
    private final double steepness;
    private final double erosionStrength;
    private final double riverSpacing;
    private final double riverWidth;
    private final double riverDepth;
    private final double valleyWidth;
    private final double sideValleyDepth;
    private final double lakeAmount;
    private final double ledgeAmount;
    private final double climateSize;
    private final double temperatureShift;
    private final double humidityShift;
    private final double snowLine;
    private final double rainShadow;
    private final double duneAmount;
    private final double mesaAmount;
    private final double sinkholeAmount;
    private final double highest;

    /** Minecraft asks for the same place many times: once for the height, and once for every number of the biome. */
    private final ThreadLocal<Remembered> remembered = ThreadLocal.withInitial(Remembered::new);

    public Terrain(long seed, TerrainSettings settings) {
        warpX = new Noise(seed, 1);
        warpZ = new Noise(seed, 2);
        // Not shifted, so that worlds with enough land have some of it at the spawn.
        continents = new Noise(seed, 3, false);
        coasts = new Noise(seed, 4);
        cliffs = new Noise(seed, 5);
        islands = new Noise(seed, 6);
        ranges = new Noise(seed, 7);
        rangeGaps = new Noise(seed, 8);
        peaks = new Noise(seed, 9);
        crests = new Noise(seed, 23);
        hills = new Noise(seed, 10);
        hilliness = new Noise(seed, 11);
        bumps = new Noise(seed, 12);
        plateaus = new Noise(seed, 13);
        rivers = new Noise(seed, 14);
        valleyStyles = new Noise(seed, 25);
        faces = new Noise(seed, 32);
        beds = new Noise(seed, 29);
        hardRock = new Noise(seed, 30);
        cliffHeights = new Noise(seed, 31);
        patches = new Noise(seed, 34);
        dunes = new Noise(seed, 33);
        lakes = new Noise(seed, 26);
        riverBends = new Noise(seed, 21);
        riverWidths = new Noise(seed, 15);
        seafloor = new Noise(seed, 16);
        temperatures = new Noise(seed, 17);
        humidities = new Noise(seed, 18);
        climateEdges = new Noise(seed, 22);
        variants = new Noise(seed, 19);

        this.seed = seed;
        hasPlanet = settings.get(Setting.PLANET) > 0;
        // The earth has 29 % land. A bit more leaves more room to live, without losing the oceans.
        planetLand = 0.15 + 0.45 * settings.get(Setting.LAND_AMOUNT);
        planetCell = settings.get(Setting.PLANET_SIZE) / Planet.WIDTH;
        scale = settings.get(Setting.TERRAIN_SCALE);
        continentSize = settings.get(Setting.CONTINENT_SIZE);
        landShift = (settings.get(Setting.LAND_AMOUNT) - 0.5) * 1.15;
        coastDetail = settings.get(Setting.COAST_DETAIL);
        cliffAmount = settings.get(Setting.CLIFF_COASTS);
        islandAmount = settings.get(Setting.ISLANDS);
        oceanDepth = settings.get(Setting.OCEAN_DEPTH);
        plainsAmount = settings.get(Setting.PLAINS_AMOUNT);
        hillHeight = settings.get(Setting.HILL_HEIGHT);
        landRise = settings.get(Setting.LAND_RISE);
        plateauAmount = settings.get(Setting.PLATEAUS);
        mountainAmount = settings.get(Setting.MOUNTAIN_AMOUNT);
        mountainHeight = settings.get(Setting.MOUNTAIN_HEIGHT);
        rangeSpacing = settings.get(Setting.RANGE_SPACING) * scale;
        peakSize = settings.get(Setting.PEAK_SIZE) * scale;
        steepness = settings.get(Setting.STEEPNESS);
        erosionStrength = settings.get(Setting.EROSION_STRENGTH);
        riverSpacing = settings.get(Setting.RIVER_SPACING) * scale;
        riverWidth = settings.get(Setting.RIVER_WIDTH);
        riverDepth = settings.get(Setting.RIVER_DEPTH);
        valleyWidth = settings.get(Setting.VALLEY_WIDTH);
        sideValleyDepth = settings.get(Setting.SIDE_VALLEYS);
        ledgeAmount = settings.get(Setting.ROCK_LEDGES);
        lakeAmount = settings.get(Setting.LAKES);
        climateSize = settings.get(Setting.CLIMATE_SIZE);
        temperatureShift = settings.get(Setting.TEMPERATURE);
        humidityShift = settings.get(Setting.HUMIDITY);
        rainShadow = settings.get(Setting.RAIN_SHADOW);
        duneAmount = settings.get(Setting.DUNES);
        snowLine = settings.get(Setting.SNOW_LINE);
        highest = settings.worldTop() - ROOM_ABOVE;

        double gullyWidth = settings.get(Setting.GULLY_WIDTH) * scale;
        int layers = (int) settings.get(Setting.EROSION_DETAIL);
        // The simulation already made the large valleys. These only add what is too small for it.
        erosion = new Erosion(new Noise(seed, 20), 0.5 * erosionStrength, gullyWidth, layers);
        roughErosion = new Erosion(new Noise(seed, 20), 1, 340 * scale, 5);
        landscape = new Landscape(this::landWithoutWater, new Noise(seed, 24), 0.52 + 0.66 * steepness);
        geology = new Geology(seed);
        mesas = new Noise(seed, 54);
        sinkholes = new Noise(seed, 55);
        mesaAmount = settings.get(Setting.MESAS);
        sinkholeAmount = settings.get(Setting.SINKHOLES);
        rocks = new Rocks(this, seed, settings);
        landmarks = new Landmarks(this, seed, settings);
    }

    /** What the planet is like here, or null in worlds without one. The first call takes about a second. */
    public Planet.Place planetAt(double x, double z) {
        if (!hasPlanet) {
            return null;
        }

        // Not made in the constructor, because that would stop the settings screen for a moment.
        Planet known = planet;

        if (known == null) {
            known = Planet.of(seed, planetLand);
            planet = known;
        }

        return known.at(x / planetCell, z / planetCell);
    }

    private double raised(double x, double z, boolean simulated) {
        return simulated ? landscape.height(x, z) : shape(x, z).height;
    }

    /** Close to the sea and to large rivers the ground stays as it was, so that banks and beaches keep their shape. */
    private double shaped(double x, double z, Shape here) {
        double wide = riverWidth * here.riverSize * 1.3;
        double free = smoothstep(wide, wide + 40, here.riverDistance) * smoothstep(0.004, 0.04, here.inland);
        double shaped = SEA_LEVEL + Math.max(1, landscape.height(x, z));
        // Plains are meant for building, so they only get a hint of it.
        double hilly = 0.12 + 0.88 * smoothstep(18, 70, here.relief * here.valley);
        return lerp(free * sideValleyDepth * hilly, here.height, shaped);
    }

    private void landWithoutWater(double x, double z, double[] result) {
        Shape shape = shape(x, z);
        // Water falls over the edge of a cliff, so valleys behind it end at its top.
        boolean end = shape.inland <= 0.022 * smoothstep(0.3, 0.7, shape.cliff) || shape.riverDistance < riverWidth * shape.riverSize * 1.3 + 4;
        result[0] = Math.max(0, shape.height - SEA_LEVEL);
        result[1] = end ? 1 : 0;
        result[2] = result[0] * 1.7 + 12;
        result[3] = shape.bedrock == null ? 1 : shape.bedrock.hardness();
    }

    /** What the big shapes are like at one place, before water cuts into them. */
    private static final class Shape {
        double height;
        double inland;
        double mountain;
        double peak;
        double riverDistance;
        /** How wide the river is, compared to a usual one. */
        double riverSize = 1;
        double valley;
        double coast;
        double island;
        /** Blocks that hills and mountains rise above the land around them. */
        double relief;
        /** From 0 at a beach to 1 at a cliff. */
        double cliff;
        /** Null in worlds without a planet. */
        Planet.Place planet;
        /** Null in the sea. */
        Geology.Bedrock bedrock;
    }

    private static final class Remembered {
        static final int SIZE = 2048;

        final long[] places = new long[SIZE];
        final Ground[] grounds = new Ground[SIZE];
    }

    /** The same as {@link #at}, but quick when it was asked not long ago. The result must not be changed. */
    public Ground block(int x, int z) {
        Remembered memory = remembered.get();
        long place = (long) x << 32 | z & 0xFFFFFFFFL;
        int slot = Noise.hash(0, x, z) & Remembered.SIZE - 1;

        if (memory.grounds[slot] == null || memory.places[slot] != place) {
            memory.grounds[slot] = at(x, z);
            memory.places[slot] = place;
        }

        return memory.grounds[slot];
    }

    /** A place to start in. */
    public record Start(int x, int z) {
    }

    /**
     * Places where a new player can live: low, dry, not too cold and with enough flat land around. The closest to the middle of
     * the world come first.
     */
    public Stream<Start> starts() {
        return IntStream.rangeClosed(0, FARTHEST_START / START_STEP).boxed().flatMap(ring -> {
            int places = Math.max(1, ring * 6);
            return IntStream.range(0, places).mapToObj(i -> {
                double angle = 2 * Math.PI * i / places;
                return new Start((int) (Math.cos(angle) * ring * START_STEP), (int) (Math.sin(angle) * ring * START_STEP));
            });
        }).filter(this::isGoodStart);
    }

    /** For a farm, a boat and fish. Nobody should have to look for it on the first day. */
    private boolean hasWaterClose(Start place) {
        for (int i = 0; i < 48; i++) {
            double angle = 2 * Math.PI * (i % 16) / 16 + i / 16 * 0.13;
            double far = 60 + 60 * (i / 16);

            if (roughly(place.x + Math.cos(angle) * far, place.z + Math.sin(angle) * far).height < SEA_LEVEL - 1) {
                return true;
            }
        }

        return false;
    }

    private boolean isGoodStart(Start place) {
        // The quick version sorts out most places, without a simulation.
        Ground middle = roughly(place.x, place.z);

        if (middle.height < SEA_LEVEL + 1 || middle.height > SEA_LEVEL + 45 || middle.mountain > 0.25
                || Math.abs(middle.temperature) > 0.45) {
            return false;
        }

        double height = block(place.x, place.z).height;

        if (height < SEA_LEVEL + 1 || height > SEA_LEVEL + 40 || !hasWaterClose(place)) {
            return false;
        }

        int gentle = 0;

        for (int i = -2; i <= 2; i++) {
            for (int j = -2; j <= 2; j++) {
                int x = place.x + i * 24;
                int z = place.z + j * 24;
                gentle += block(x, z).height >= SEA_LEVEL && steepness(x, z) < 0.35 ? 1 : 0;
            }
        }

        return gentle >= 20;
    }

    /** How steep the finished ground is, gullies included. Measured between the places that Minecraft builds the ground from. */
    public double steepness(int x, int z) {
        int west = x >> 2 << 2;
        int north = z >> 2 << 2;
        double northWest = block(west, north).height;
        double northEast = block(west + 4, north).height;
        double southWest = block(west, north + 4).height;
        double southEast = block(west + 4, north + 4).height;
        double slopeX = (northEast + southEast - northWest - southWest) / 8;
        double slopeZ = (southWest + southEast - northWest - northEast) / 8;
        return Math.sqrt(slopeX * slopeX + slopeZ * slopeZ);
    }

    public Ground at(double x, double z) {
        return at(x, z, sideValleyDepth > 0);
    }

    /** Has the same coasts, rivers and mountains as {@link #at}, but not the same valleys. Meant for maps of large areas. */
    public Ground roughly(double x, double z) {
        return at(x, z, false);
    }

    private Ground at(double x, double z, boolean shapedByWater) {
        Shape here = shape(x, z);
        double height = here.height;
        double land = here.coast * here.valley;
        boolean simulated = shapedByWater && here.inland > 0;
        double distance = simulated ? Landscape.CELL * 0.75 : SLOPE_DISTANCE;
        double slopeX = (raised(x + distance, z, simulated) - raised(x - distance, z, simulated)) / (2 * distance);
        double slopeZ = (raised(x, z + distance, simulated) - raised(x, z - distance, simulated)) / (2 * distance);

        if (simulated) {
            height = shaped(x, z, here);
        }

        double slope = Math.sqrt(slopeX * slopeX + slopeZ * slopeZ);

        if (land > 0 && erosionStrength > 0) {
            // Low hills only get shallow gullies, or they would look like crumpled paper.
            double relief = clamp((height - SEA_LEVEL) / 70, 0, 1) * clamp(0.15 + here.relief / 45, 0, 1);
            Erosion gullies = simulated ? erosion : roughErosion;
            height += gullies.at(x, z, slopeX, slopeZ, here.peak) * land * relief;
        }

        Weather weather = weather(x, z, here);
        height = addSinkholes(x, z, addLake(x, z, addLedges(x, z, height, slope, here), here), here, weather);
        double mesa = mesa(x, z, height, here, weather);
        // Wind blows the sand off a hard top, and around it.
        height = lerp(smoothstep(0, 4, mesa), addDunes(x, z, height, here, weather), height) + mesa;
        height = limit(height);
        Ground ground = new Ground();
        ground.inland = here.inland;
        ground.mountain = here.mountain;
        ground.riverDistance = here.riverDistance;

        if (here.bedrock != null) {
            ground.rock = weather.temperature > 0.55 ? Rock.SANDSTONE : here.bedrock.rock();
        }

        ground.steepness = slope;
        // The ground faces north when it gets higher towards the south.
        ground.shade = slopeZ / (1 + slope);
        ground.height = carveRiver(x, z, height, here, ground);
        addClimate(x, z, ground, here, weather);
        return ground;
    }

    /**
     * Steep rock is made of layers. Soft ones crumble into slopes and ledges, hard ones stay as cliffs. The layers lie a bit
     * tilted, so a ledge can be a way up a mountain.
     */
    private double addLedges(double x, double z, double height, double slope, Shape shape) {
        double layered = shape.bedrock == null ? 0.7 : shape.bedrock.layered();
        double rocky = smoothstep(0.5, 0.95, slope) * ledgeAmount * Math.min(1, 1.25 * layered);

        if (rocky == 0 || height < SEA_LEVEL + 6) {
            return height;
        }

        rocky *= smoothstep(-0.35, 0.25, hardRock.layered(x / 420, z / 420, 2, 0.5));
        double thickness = 19 + 8 * beds.layered(x / 900 + 3.1, z / 900, 1, 1);
        double layer = (height + 0.05 * x - 0.035 * z + 9 * beds.layered(x / 110, z / 110, 3, 0.5)) / thickness;
        int number = Noise.floor(layer);
        double part = layer - number;
        // Some layers are much harder than others, so the ledges do not look like stairs.
        rocky *= 0.3 + 0.7 * ((beds.hash(number, 77) >>> 1) / (double) Integer.MAX_VALUE);
        double step = 0.2 * part + 0.8 * smoothstep(0.52, 0.94, part);
        return height + (step - part) * thickness * rocky;
    }

    /** Smooth random areas for things that grow, from about -1 to 1. Different numbers give different areas. */
    public double patches(int number, double x, double z) {
        return patches.layered(x + number * 171.3, z - number * 93.7, 3, 0.5);
    }

    public Rocks rocks() {
        return rocks;
    }

    /** For looking for a coast: below 0 is sea. */
    double inland(double x, double z) {
        return shape(x, z).inland;
    }

    double cliff(double x, double z) {
        return shape(x, z).cliff;
    }

    double riverDistanceAt(double x, double z) {
        return shape(x, z).riverDistance;
    }

    /**
     * How many blocks steep ground is moved up or down here. It is different at each height, so cliffs get cracks, bulges and
     * small overhangs instead of looking like a curtain.
     */
    public double roughness(int x, int y, int z) {
        double steep = steepness(x, z);

        if (steep < 1.1) {
            return 0;
        }

        double amount = Math.min(24, (steep - 1.1) * 6.5);
        return amount * (faces.solid(x / 21.0, y / 15.0, z / 21.0) + 0.5 * faces.solid(x / 9.0, y / 9.0, z / 9.0));
    }

    /** How far inside of a rock landmark a block is, in blocks. Below 0 is outside. */
    public double rock(int x, int y, int z) {
        return landmarks.rock(x, y, z);
    }

    /** How far inside of a cavern or sea cave a block is, in blocks. Below 0 is outside. */
    public double hollow(int x, int y, int z) {
        return landmarks.hollow(x, y, z);
    }

    /** Lakes fill low land up to the height of the sea. Hills that were there become islands. */
    private double addLake(double x, double z, double height, Shape shape) {
        if (lakeAmount == 0 || shape.inland < 0.07 || height > SEA_LEVEL + 45) {
            return height;
        }

        double size = 1100 * scale;
        double place = lakes.layered(x / size, z / size, 4, 0.42);
        double start = 0.62 - 0.42 * lakeAmount;
        double inside = smoothstep(start, start + 0.16, place) * smoothstep(0.07, 0.12, shape.inland)
                * smoothstep(0.4, 0.15, shape.mountain) * smoothstep(SEA_LEVEL + 45, SEA_LEVEL + 22, height);
        double bed = SEA_LEVEL - 9 + 0.35 * (height - SEA_LEVEL - 14);
        return lerp(inside, height, Math.min(height, bed));
    }

    /** Presses everything that would poke out of the world together near the top, so that no peak is cut off flat. */
    private double limit(double height) {
        double soft = highest - 0.25 * (highest - SEA_LEVEL);

        if (height <= soft) {
            return Math.max(height, WorldHeight.BOTTOM + 14);
        }

        double room = highest - soft;
        return soft + room * (1 - Math.exp(-(height - soft) / room));
    }

    private Shape shape(double x, double z) {
        Shape shape = new Shape();
        double warp = 90 * scale;
        double frequency = 1 / (620 * scale);
        double wx = x + warpX.layered(x * frequency, z * frequency, 2, 0.45) * warp;
        double wz = z + warpZ.layered(x * frequency, z * frequency, 2, 0.45) * warp;

        shape.planet = planetAt(wx, wz);
        double inland;

        if (shape.planet == null) {
            inland = continents.layered(wx / continentSize, wz / continentSize, 4, 0.42) * 1.5 + landShift;
        } else {
            // The planet knows the coast to about 200 blocks. Bays, headlands and islands are smaller than that.
            double blocks = shape.planet.coast * planetCell * 0.001;
            inland = blocks / Math.sqrt(1 + blocks * blocks);
            inland += continents.layered(wx / 1500, wz / 1500, 4, 0.5) * 0.36 * smoothstep(0.75, 0.2, Math.abs(inland));
        }

        inland += coasts.layered(wx / 460, wz / 460, 4, 0.55) * 0.3 * coastDetail * smoothstep(0.35, 0.1, Math.abs(inland));
        shape.island = 0;

        if (islandAmount > 0 && inland < -0.02) {
            double island = islands.layered(wx / 520, wz / 520, 4, 0.5);
            double raised = smoothstep(0.62 - 0.45 * islandAmount, 0.95 - 0.35 * islandAmount, island) * 0.75;
            raised *= smoothstep(-0.02, -0.16, inland);
            shape.island = raised;
            inland = Math.min(inland + raised, Math.max(inland, 0.22));
        }

        shape.inland = inland;

        // A low number lets hills go down into the sea steeply.
        double cliff = smoothstep(0.55 - cliffAmount, 0.85 - cliffAmount, cliffs.layered(wx / 800, wz / 800, 2, 0.5) * 0.9 + 0.3);
        shape.cliff = cliff;
        double coastWidth = lerp(cliff, 0.13, 0.009);
        shape.coast = smoothstep(0, coastWidth, inland);

        if (inland <= 0) {
            shape.height = SEA_LEVEL - 1.5 - depth(wx, wz, -inland, cliff, shape.planet);
            shape.riverDistance = Double.MAX_VALUE;
            shape.valley = 1;
            return shape;
        }

        shape.bedrock = geology.at(wx, wz, shape.planet);

        // Mountain ranges follow lines, like where two plates of the earth meet, instead of being round blobs.
        double mountain = range(wx, wz, shape.planet) * smoothstep(0.015, 0.2, inland);
        shape.mountain = mountain;

        // Sharp crests that branch, mixed with round tops. The steeper the player wants it, the more crests.
        double round = peaks.layered(wx / peakSize, wz / peakSize, 3, 0.34) * 1.35;
        double crest = 1.15 - rounded(crests.layered(wx / (peakSize * 1.25), wz / (peakSize * 1.25), 3, 0.3)) * 3.1;
        double sharp = 0.35 + 0.6 * steepness;
        double peak = lerp(sharp, round, crest * 0.75);
        shape.peak = clamp(peak * 0.5, -0.5, 0.5);
        double envelope = Math.pow(mountain, 1.25);
        double summit = 0.3 + 0.7 * Math.pow(clamp(0.5 + peak * 0.62, 0, 1.3), 1 + steepness);
        double mountains = mountainHeight * envelope * summit;

        double rough = hilliness.layered(wx / (1300 * scale), wz / (1300 * scale), 2, 0.5) * 1.3 + 0.5;

        if (shape.planet != null) {
            // Worn ranges and the feet of young ones are hilly. The old middle of a continent is flat.
            rough += 0.75 * smoothstep(0.05, 0.4, shape.planet.oldMountains) + 0.32;
        }

        rough = smoothstep(plainsAmount - 0.3, plainsAmount + 0.45, rough);
        double hill = (hills.layered(wx / (380 * scale), wz / (380 * scale), 2, 0.35) * 0.75 + 0.42) * hillHeight;
        double bump = bumps.layered(wx / (170 * scale), wz / (170 * scale), 2, 0.4) * 3.2;
        double rise = landRise * smoothstep(0, 0.6, inland);
        // Hard rock is left standing as higher hills, while soft rock around it wears down.
        hill *= clamp(0.35 + 0.65 * shape.bedrock.hardness(), 0.7, 1.3);
        double low = 3 + rise + Math.max(0, hill) * rough + bump * (0.5 + 0.5 * rough);

        if (plateauAmount > 0) {
            double flat = plateaus.layered(wx / (900 * scale), wz / (900 * scale), 3, 0.4);
            low += 34 * smoothstep(0.75 - 0.6 * plateauAmount, 0.84 - 0.6 * plateauAmount, flat) * smoothstep(0.08, 0.2, inland);
        }

        shape.relief = low - 3 - rise + mountains;

        if (cliff > 0) {
            // High land right behind the sea. Rivers still cut down through it.
            double top = 34 + 34 * cliffHeights.layered(wx / 700, wz / 700, 2, 0.5) + 14 * steepness;
            low += Math.max(12, top) * cliff * smoothstep(0.5, 0.1, inland);
        }

        double above = low + mountains;

        double distance = riverWidth > 0 ? riverDistance(wx, wz, shape) : Double.MAX_VALUE;
        shape.riverDistance = distance;
        shape.valley = 1;

        if (riverWidth > 0) {
            shape.valley = valley(wx, wz, distance, above, mountain, shape.riverSize);
        }
        shape.height = SEA_LEVEL + 0.6 + (1.8 * Math.min(1, shape.coast * 1.6)) + (above - 1.5) * shape.valley * shape.coast;
        return shape;
    }

    /**
     * Like {@link Math#abs}, but without the sharp corner at 0. Along such a corner the slope would turn around at once, and
     * the gullies on both sides would not fit together.
     */
    private static double rounded(double value) {
        return Math.sqrt(value * value + 0.0081);
    }

    /** How much a mountain range is here, from 0 to 1, if there is land. */
    private double range(double x, double z, Planet.Place planet) {
        if (mountainAmount == 0) {
            return 0;
        }

        double line = 1.1 - rounded(ranges.layered(x / rangeSpacing, z / rangeSpacing, 2, 0.35)) * 2.4;
        double gaps = rangeGaps.layered(x / (rangeSpacing * 1.3), z / (rangeSpacing * 1.3), 2, 0.5);

        if (planet != null) {
            // Mountains stand where plates met. The noise only splits a range into chains, with passes in between.
            double pushed = planet.mountains * (0.75 + 0.9 * mountainAmount) + 0.13 * planet.oldMountains;
            return smoothstep(0.12, 0.62, pushed * (0.72 + 0.28 * line + 0.3 * gaps));
        }

        double start = 1.12 - 1.05 * mountainAmount;
        return smoothstep(start - 0.42, start + 0.34, line + gaps * 0.75);
    }

    private double depth(double x, double z, double out, double cliff, Planet.Place planet) {
        double shelf = 13 * smoothstep(0, lerp(cliff, 0.1, 0.03), out);
        double deep = (oceanDepth - 13) * smoothstep(0.1, 0.34, out);

        if (planet != null) {
            // Young ocean floor is warm and stands high, old floor is deep, and trenches are the deepest.
            deep *= clamp(planet.depth / 4.8, 0.35, 1.7);
        }

        double uneven = seafloor.layered(x / 260, z / 260, 4, 0.5) * (3 + 0.28 * deep);
        return Math.max(0, shelf + deep + uneven * smoothstep(0.02, 0.12, out));
    }

    /**
     * How much of the ground's height is left at some distance from a river, from 0 to 1. Valleys look different per region:
     * wide with gentle sides, U-shaped like glaciers leave them, or a canyon through flat land.
     */
    private double valley(double x, double z, double distance, double above, double mountain, double riverSize) {
        double style = valleyStyles.layered(x / (2300 * scale), z / (2300 * scale), 2, 0.4);
        double canyon = smoothstep(0.22, 0.34, style) * smoothstep(0.35, 0.1, mountain);
        double glacial = smoothstep(-0.1, -0.24, style);

        // High ground needs a wide valley. Otherwise, rivers would run through impossible canyons.
        double width = (55 + 0.95 * above) * valleyWidth * Math.sqrt(scale) * lerp(canyon, 1, 0.45);
        double floor = (riverWidth * riverSize * 1.6 + 6) * lerp(glacial, lerp(canyon, 1, 0.7), 2.4);
        double side = Math.max(0, distance - floor) / width;
        double gentle = 1 - Math.exp(-side * (0.35 + side));
        double round = 1 - Math.exp(-2.2 * side * side);
        return lerp(glacial, gentle, round);
    }

    /** Rivers follow the line where a noise is 0. Dividing by how fast the noise changes turns it into a distance in blocks. */
    private double riverDistance(double x, double z, Shape shape) {
        // Bends of a few hundred blocks, so that rivers do not run through the land like a road.
        double bendX = riverBends.layered(x / 330, z / 330, 2, 0.4) * 75;
        double bendZ = riverBends.layered(x / 330 + 91.7, z / 330 - 47.3, 2, 0.4) * 75;
        x += bendX;
        z += bendZ;

        if (hasPlanet) {
            // Small bends, which make creeks wind and give wide rivers an uneven bank.
            double small = 105;
            double windX = riverBends.layered(x / small + 17.3, z / small, 2, 0.45) * 24;
            double windZ = riverBends.layered(x / small, z / small + 61.9, 2, 0.45) * 24;
            x += windX;
            z += windZ;
            double[] nearest = new double[2];
            // About as many blocks between two rivers as the setting says, if it rains as much as usual.
            double spacing = Math.pow(riverSpacing / planetCell, 2) * 0.11;
            planet.river(x / planetCell, z / planetCell, Math.max(5 / 0.4, spacing), riverWidth / planetCell,
                    nearest);
            shape.riverSize = nearest[1];
            return nearest[0] * planetCell;
        }

        double value = riverNoise(x, z);

        double changeX = (riverNoise(x + 8, z) - value) / 8;
        double changeZ = (riverNoise(x, z + 8) - value) / 8;
        double change = Math.sqrt(changeX * changeX + changeZ * changeZ);
        double flatness = change * riverSpacing;
        // Where the noise barely crosses 0, the river would be a small circle. Those are pushed away until they disappear.
        return Math.abs(value) / Math.max(change, 0.35 / riverSpacing) + 60 * smoothstep(0.45, 0.2, flatness);
    }

    private double riverNoise(double x, double z) {
        return rivers.layered(x / riverSpacing, z / riverSpacing, 3, 0.3);
    }

    private double carveRiver(double x, double z, double height, Shape shape, Ground ground) {
        if (shape.inland <= 0 || shape.riverDistance > 400) {
            return height;
        }

        // Rivers get wider on their way to the sea.
        double width = riverWidth * shape.riverSize * (0.8 + 0.35 * riverWidths.layered(x / 500, z / 500, 2, 0.5) + 0.7 * smoothstep(0.3, 0, shape.inland));
        double bank = width + 7;

        ground.riverEdge = shape.riverDistance - width;
        ground.riverSize = shape.riverSize;

        if (shape.riverDistance >= bank) {
            return addPonds(x, z, height, shape, ground);
        }

        double middle = clamp(shape.riverDistance / width, 0, 1);
        double bed = SEA_LEVEL - 1 - riverDepth * clamp(shape.riverSize, 0.36, 1.7) * (1 - middle * middle);
        double carved = lerp(smoothstep(width * 0.9, bank, shape.riverDistance), bed, height);
        ground.river = carved < SEA_LEVEL;

        // Gravel that the river has left behind, mostly where it comes out of the mountains with many stones.
        double stones = riverWidths.layered(x / 60 + 71.3, z / 60, 2, 0.5) - 0.42 + 0.22 * smoothstep(0.02, 0.4, shape.mountain);

        if (stones > 0 && middle < 0.75 && shape.inland > 0.12) {
            carved = Math.min(SEA_LEVEL + 0.9, carved + stones * 60);
            ground.river = carved < SEA_LEVEL;
        }

        // Great rivers split around islands that are old enough for trees.
        double island = riverWidths.layered(x / 210 + 13.7, z / 210, 3, 0.45) - 0.3;

        if (island > 0 && shape.riverSize > 1.5 && middle < 0.8) {
            double raised = SEA_LEVEL - 4 + island * 60 * smoothstep(1.5, 2, shape.riverSize) * smoothstep(0.8, 0.55, middle);
            carved = Math.max(carved, Math.min(SEA_LEVEL + 2.4 + 6 * Math.min(0.3, island), raised));
            ground.river = carved < SEA_LEVEL;
        }

        return Math.min(height, carved);
    }

    /** Old bends that the river has left behind fill up with still water. */
    private double addPonds(double x, double z, double height, Shape shape, Ground ground) {
        if (shape.riverSize < 0.9 || ground.riverEdge > 240 || shape.inland < 0.08 || height > SEA_LEVEL + 9 || lakeAmount == 0) {
            return height;
        }

        double wet = smoothstep(0.24, 0.36, lakes.layered(x / 95 + 5.3, z / 95, 2, 0.45)) * smoothstep(14, 26, ground.riverEdge)
                * smoothstep(240, 170, ground.riverEdge) * smoothstep(SEA_LEVEL + 9, SEA_LEVEL + 5, height);
        double result = lerp(wet, height, Math.min(height, SEA_LEVEL - 2.8));
        ground.river = result < SEA_LEVEL;
        return result;
    }

    /**
     * Rain dissolves limestone, until the roof of a hollow sinks in. Dry limestone does not do this. The bowls are at most half
     * as deep as they are wide to each side, so that nobody gets trapped in one.
     */
    private double addSinkholes(double x, double z, double height, Shape shape, Weather weather) {
        if (sinkholeAmount == 0 || shape.bedrock == null || shape.bedrock.limestone() < 0.3 || shape.riverDistance < 90
                || shape.inland < 0.08 || height < SEA_LEVEL + 9) {
            return height;
        }

        double wet = smoothstep(-0.05, 0.12, weather.humidity) * smoothstep(0.3, 0.7, shape.bedrock.limestone());
        // They come in groups, where the rock has many cracks.
        double cracked = smoothstep(0.3 - 0.45 * sinkholeAmount, 0.5 - 0.3 * sinkholeAmount, sinkholes.layered(x / 420, z / 420, 2, 0.5));

        if (wet * cracked == 0) {
            return height;
        }

        double size = 84;
        int cellX = Noise.floor(x / size);
        int cellZ = Noise.floor(z / size);
        double deepest = 0;

        for (int i = -1; i <= 1; i++) {
            for (int j = -1; j <= 1; j++) {
                int hash = sinkholes.hash(cellX + i, cellZ + j);
                double middleX = (cellX + i + 0.25 + 0.5 * (hash & 0xFF) / 255.0) * size;
                double middleZ = (cellZ + j + 0.25 + 0.5 * (hash >>> 8 & 0xFF) / 255.0) * size;
                double chance = (hash >>> 16 & 0xFF) / 255.0;
                double luck = (hash >>> 24) / 255.0;

                if (chance > 0.75) {
                    continue;
                }

                double radius = 9 + 20 * luck * luck;
                double away = Math.sqrt((x - middleX) * (x - middleX) + (z - middleZ) * (z - middleZ)) / radius;
                deepest = Math.max(deepest, 0.42 * radius * smoothstep(1, 0.1, away));
            }
        }

        // Never below the water in the ground.
        return Math.max(height - deepest * wet * cracked, Math.min(height, SEA_LEVEL + 3));
    }

    /**
     * In dry land with flat layers, one hard layer protects the soft rock below it, so flat tops with steep sides are left. One
     * side has always crumbled into a slope that can be walked up.
     *
     * @return how many blocks the ground is higher because of it
     */
    private double mesa(double x, double z, double height, Shape shape, Weather weather) {
        if (mesaAmount == 0 || shape.inland < 0.08 || shape.riverDistance < 60 || shape.relief > 60
                || height < SEA_LEVEL + 4 || weather.temperature < 0.5) {
            return 0;
        }

        double dry = smoothstep(0.55, 0.62, weather.temperature) * smoothstep(0.08, 0.16, shape.inland)
                * smoothstep(60, 130, shape.riverDistance) * smoothstep(60, 40, shape.relief);
        double place = mesas.layered(x / 560, z / 560, 4, 0.4) + 0.12 * mesas.layered(x / 1700 + 9.7, z / 1700, 1, 1);
        double edge = 0.46 - 0.4 * mesaAmount;

        if (dry == 0 || place < edge - 0.33) {
            return 0;
        }

        double ramp = 0.012 + 0.3 * smoothstep(0.12, 0.34, mesas.layered(x / 300 + 31.7, z / 300, 2, 0.5));
        double tall = 36 + 14 * mesas.layered(x / 900, z / 900 + 17.3, 1, 1);
        double lower = smoothstep(edge - 0.012 - ramp, edge + 0.012, place);
        double upper = smoothstep(edge + 0.06 - 0.4 * ramp, edge + 0.078, place);
        return dry * tall * (0.62 * lower + 0.38 * upper);
    }

    /** Sand that the wind has blown together. The side towards the wind is long, and the other one steep. */
    private double addDunes(double x, double z, double height, Shape shape, Weather weather) {
        if (duneAmount == 0 || shape.inland < 0.06 || shape.riverDistance < 70 || shape.relief > 40
                || height < SEA_LEVEL + 3 || weather.temperature < 0.5) {
            return height;
        }

        double dry = smoothstep(0.1, -0.15, weather.humidity) * smoothstep(0.5, 0.65, weather.temperature);
        double sandy = dry * smoothstep(-0.2, 0.25, dunes.layered(x / 600, z / 600, 2, 0.5)) * duneAmount
                * smoothstep(70, 140, shape.riverDistance) * smoothstep(40, 22, shape.relief);

        if (sandy == 0) {
            return height;
        }

        double wave = (x + 46 * dunes.layered(x / 130 + 9.1, z / 130, 2, 0.5) + 0.25 * z) / 74;
        double part = wave - Noise.floor(wave);
        double shapeOfDune = part < 0.74 ? smoothstep(0, 0.74, part) : smoothstep(1, 0.74, part);
        double tall = 9 + 8 * dunes.layered(x / 210, z / 210 + 5.3, 2, 0.5);
        return height + Math.max(0, tall) * shapeOfDune * sandy;
    }

    /** Warmth and rain at the height of the sea, in the numbers that Minecraft picks biomes with. */
    private record Weather(double temperature, double humidity) {
    }

    private Weather weather(double x, double z, Shape shape) {
        double temperature;
        double humidity;
        double wind = 1;

        if (shape.planet == null) {
            temperature = temperatures.layered(x / climateSize, z / climateSize, 3, 0.35) * 1.5 + temperatureShift;
            humidity = humidities.layered(x / (climateSize * 0.8), z / (climateSize * 0.8), 3, 0.38) * 1.5 + humidityShift;
        } else {
            double degrees = shape.planet.temperature + 15 * temperatureShift;
            double wetness = shape.planet.wetness() * Math.pow(4, humidityShift);
            wind = clamp(shape.planet.wind / 2, -1, 1);
            temperature = between(DEGREES, degrees) + 0.22 * temperatures.layered(x / 1100, z / 1100, 4, 0.5);
            humidity = between(WETNESS, wetness) + 0.2 * humidities.layered(x / 800, z / 800, 3, 0.5);
            // Minecraft has only deserts in its hottest climate, so only places that are dry and warm enough may get there.
            temperature += 0.45 * smoothstep(0.62, 0.42, wetness) * smoothstep(12, 19, degrees);
        }

        return new Weather(temperature, humidity + rainShadow(x, z, wind));
    }

    /** Degrees Celsius, and the number that Minecraft has for a climate like that. */
    private static final double[][] DEGREES = {{-22, -1}, {-4, -0.45}, {5, -0.15}, {15, 0.2}, {24, 0.48}, {32, 0.52}};
    /** Rain compared to the limit below which Köppen calls a place dry, and Minecraft's number. */
    private static final double[][] WETNESS = {{0, -1}, {0.5, -0.35}, {1, -0.1}, {1.5, 0.1}, {2.4, 0.3}, {5, 1}};

    private static double between(double[][] line, double value) {
        for (int i = 1; i < line.length; i++) {
            if (value < line[i][0] || i == line.length - 1) {
                double part = clamp((value - line[i - 1][0]) / (line[i][0] - line[i - 1][0]), 0, 1);
                return lerp(part, line[i - 1][1], line[i][1]);
            }
        }

        throw new IllegalArgumentException("A line needs two points");
    }

    /**
     * Mountains force the wind up, so it rains on the side that it comes from, and the land behind them stays dry. The planet
     * already knows this for whole ranges. This adds single valleys and slopes.
     *
     * @param wind 1 if it comes from the west and -1 if it comes from the east
     */
    private double rainShadow(double x, double z, double wind) {
        if (rainShadow == 0 || mountainAmount == 0) {
            return 0;
        }

        double before = Math.max(rangeAt(x - 260 * wind, z), Math.max(rangeAt(x - 600 * wind, z), 0.7 * rangeAt(x - 1000 * wind, z)));
        double here = rangeAt(x + 180 * wind, z);
        return Math.abs(wind) * rainShadow * (0.45 * here * (1 - before) - 0.6 * before * (1 - 0.6 * here));
    }

    private double rangeAt(double x, double z) {
        return range(x, z, planetAt(x, z));
    }

    private void addClimate(double x, double z, Ground ground, Shape shape, Weather weather) {
        double height = ground.height;
        double temperature = weather.temperature;
        double humidity = weather.humidity;
        // Ragged borders between biomes, instead of smooth curves.
        temperature += climateEdges.layered(x / 140, z / 140, 3, 0.55) * 0.12;
        humidity += climateEdges.layered(x / 140 + 57.1, z / 140 + 13.9, 3, 0.55) * 0.12;
        boolean water = height < SEA_LEVEL;

        // It gets colder on the way up, and hot places have snow only much higher up than cold ones.
        double coldStart = Math.min(130, snowLine * 0.6);
        double cooling = Math.max(0, height - coldStart) / (snowLine - coldStart);
        // Snow and the last trees reach farther down on slopes without sun.
        cooling += 0.16 * ground.shade * smoothstep(0.1, 0.5, cooling);
        temperature = clamp(temperature, -1, 1);
        ground.cold = cooling - Math.max(0, temperature) * 0.35;
        temperature -= 0.4 * cooling;
        ground.temperature = clamp(temperature, -1, 1);
        ground.humidity = clamp(humidity, -1, 1);

        double variant = variants.layered(x / 700, z / 700, 2, 0.5) > 0 ? 1 : -1;
        double inlandness = shape.inland <= 0 ? 0 : clamp(-0.1 + shape.inland * 0.9, -0.1, 0.9);

        if (shape.inland <= 0 && water) {
            ground.river = false;
            boolean lonely = shape.island == 0 && -shape.inland > 0.2;
            ground.continentalness = lonely && SEA_LEVEL - height > 28 ? clamp(-0.4 + shape.inland, -1, -0.5) : -0.3;
            ground.erosion = 0;
            ground.weirdness = 0.3 * variant;
            return;
        }

        if (water) {
            // Exactly these numbers mean "river" everywhere in the normal biome layout.
            ground.river = true;
            ground.continentalness = inlandness;
            ground.erosion = 0;
            ground.weirdness = 0;
            return;
        }

        boolean seaside = shape.inland < 0.045 && shape.coast < 0.999;

        if (seaside && height < SEA_LEVEL + 5) {
            ground.continentalness = -0.15;
            ground.erosion = ground.steepness > 0.6 ? -0.5 : 0.2;
            ground.weirdness = 0.15 * variant;
            return;
        }

        ground.continentalness = inlandness;
        double snowiness = smoothstep(0.62, 0.8, cooling - Math.max(0, clamp(temperature + 0.4 * cooling, -1, 1)) * 0.5);

        if (snowiness > 0.5) {
            boolean top = cooling > 1.15 || ground.steepness > 0.95 && cooling > 0.85;
            ground.erosion = -0.9;
            ground.weirdness = (top ? 0.667 : 0.48) * variant;
        } else if (cooling > 0.35) {
            // Forested slopes and high meadows.
            ground.erosion = ground.steepness > 0.75 ? 0.5 : -0.3;
            ground.weirdness = 0.48 * variant;
        } else if (height < SEA_LEVEL + 5 && ground.steepness < 0.06 && humidity > 0.12 && shape.inland > 0.08) {
            ground.erosion = 0.7;
            ground.weirdness = 0.15 * variant;
        } else {
            // Both 0.4 and 0.1 give the same biomes, but the spawn is only looked for where it is 0.1.
            boolean goodStart = ground.steepness < 0.25 && height < SEA_LEVEL + 40 && ground.mountain < 0.15;
            ground.erosion = ground.steepness > 0.8 ? 0.5 : goodStart ? 0.1 : 0.4;
            ground.weirdness = 0.33 * variant;
        }
    }
}
