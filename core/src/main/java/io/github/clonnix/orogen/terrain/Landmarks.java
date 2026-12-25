package io.github.clonnix.orogen.terrain;

import static io.github.clonnix.orogen.terrain.Noise.clamp;
import static io.github.clonnix.orogen.terrain.Noise.lerp;
import static io.github.clonnix.orogen.terrain.Noise.smoothstep;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Rocks and caves with a shape that one height per place cannot describe: sea arches, sea stacks, spikes, sea caves and giant
 * caverns.
 *
 * <p>The world is divided into squares. Each square decides from the coast or the mountains in it whether something stands
 * there, and what. Every block then only looks at the things that can reach it.
 */
final class Landmarks {
    private static final int SITE = 288;
    private static final int CAVERN = 272;
    private static final int REMEMBERED = 1024;
    private static final double NOTHING = -100;

    private static final Body[] NONE = {};

    /** Something with a shape. Positive inside, in blocks from its surface. */
    private interface Shape {
        double inside(double x, double y, double z);
    }

    private record Body(double x, double z, double reach, double bottom, double top, Shape shape) {
        boolean covers(int blockX, int blockZ) {
            double dx = blockX - x;
            double dz = blockZ - z;
            return dx * dx + dz * dz < reach * reach;
        }
    }

    /** What stands on or lies under one square. */
    private record Bodies(List<Body> rocks, List<Body> hollows) {
    }

    /** What can be found at one place, from the bottom to the top. */
    private static final class Column {
        Body[] bodies = NONE;
        double bottom;
        double top;

        static Column of(List<Body> bodies) {
            Column column = new Column();

            if (!bodies.isEmpty()) {
                column.bodies = bodies.toArray(Body[]::new);
                column.bottom = bodies.stream().mapToDouble(Body::bottom).min().orElseThrow();
                column.top = bodies.stream().mapToDouble(Body::top).max().orElseThrow();
            }

            return column;
        }

        double inside(int x, int y, int z) {
            if (bodies.length == 0 || y < bottom || y > top) {
                return NOTHING;
            }

            double best = NOTHING;

            for (Body body : bodies) {
                if (y >= body.bottom && y <= body.top) {
                    best = Math.max(best, body.shape.inside(x, y, z));
                }
            }

            return best;
        }
    }

    /** The game builds a chunk in layers, so it comes back to the same places again and again. */
    private static final class Nearby {
        final long[] places = new long[REMEMBERED];
        final Column[] rocks = new Column[REMEMBERED];
        final Column[] seaCaves = new Column[REMEMBERED];
        final Column[] caverns = new Column[REMEMBERED];
    }

    private final Terrain terrain;
    private final Noise places;
    private final Noise surface;
    private final Noise regions;
    private final double arches;
    private final double stacks;
    private final double spikes;
    private final double seaCaves;
    private final double caverns;

    private final Map<Long, Bodies> sites = remembering();
    private final Map<Long, Bodies> undergrounds = remembering();
    private final ThreadLocal<Nearby> nearby = ThreadLocal.withInitial(Nearby::new);

    Landmarks(Terrain terrain, long seed, TerrainSettings settings) {
        this.terrain = terrain;
        this.places = new Noise(seed, 40);
        this.surface = new Noise(seed, 41);
        this.regions = new Noise(seed, 42);
        this.arches = settings.get(Setting.SEA_ARCHES);
        this.stacks = settings.get(Setting.SEA_STACKS);
        this.spikes = settings.get(Setting.ROCK_SPIKES);
        this.seaCaves = settings.get(Setting.SEA_CAVES);
        this.caverns = settings.get(Setting.GIANT_CAVERNS);
    }

    private static Map<Long, Bodies> remembering() {
        return new LinkedHashMap<>(64, 0.75F, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<Long, Bodies> eldest) {
                return size() > REMEMBERED;
            }
        };
    }

    double rock(int x, int y, int z) {
        return column(x, z).rocks[slot(x, z)].inside(x, y, z);
    }

    double hollow(int x, int y, int z) {
        Nearby memory = column(x, z);
        int slot = slot(x, z);
        double cavern = memory.caverns[slot].inside(x, y, z);

        if (cavern > 0) {
            // Leaves a roof below seas, rivers and lakes, or they would run into the cavern.
            double ground = terrain.block(x, z).height;

            if (ground < Terrain.SEA_LEVEL + 3) {
                cavern = Math.min(cavern, ground - 9 - y);
            }
        }

        return Math.max(memory.seaCaves[slot].inside(x, y, z), cavern);
    }

    private static int slot(int x, int z) {
        return (x & 31) << 5 | z & 31;
    }

    private Nearby column(int x, int z) {
        Nearby memory = nearby.get();
        long place = (long) x << 32 | z & 0xFFFFFFFFL;
        int slot = slot(x, z);

        if (memory.rocks[slot] == null || memory.places[slot] != place) {
            List<Body> rocks = new ArrayList<>();
            List<Body> seaCaves = new ArrayList<>();
            List<Body> caverns = new ArrayList<>();
            int siteX = Math.floorDiv(x, SITE);
            int siteZ = Math.floorDiv(z, SITE);
            int cavernX = Math.floorDiv(x, CAVERN);
            int cavernZ = Math.floorDiv(z, CAVERN);

            for (int i = -1; i <= 1; i++) {
                for (int j = -1; j <= 1; j++) {
                    collect(site(siteX + i, siteZ + j), x, z, rocks, seaCaves);
                    collect(underground(cavernX + i, cavernZ + j), x, z, rocks, caverns);
                }
            }

            memory.rocks[slot] = Column.of(rocks);
            memory.seaCaves[slot] = Column.of(seaCaves);
            memory.caverns[slot] = Column.of(caverns);
            memory.places[slot] = place;
        }

        return memory;
    }

    private static void collect(Bodies bodies, int x, int z, List<Body> rocks, List<Body> hollows) {
        for (Body body : bodies.rocks) {
            if (body.covers(x, z)) {
                rocks.add(body);
            }
        }

        for (Body body : bodies.hollows) {
            if (body.covers(x, z)) {
                hollows.add(body);
            }
        }
    }

    private Bodies site(int siteX, int siteZ) {
        return remember(sites, siteX, siteZ, this::createSite);
    }

    private Bodies underground(int cellX, int cellZ) {
        return remember(undergrounds, cellX, cellZ, this::createUnderground);
    }

    private interface Creator {
        Bodies create(int x, int z);
    }

    /** Two threads may create the same one at the same time. They get the same answer, so that does no harm. */
    private static Bodies remember(Map<Long, Bodies> map, int x, int z, Creator creator) {
        long key = (long) x << 32 | z & 0xFFFFFFFFL;
        Bodies known;

        synchronized (map) {
            known = map.get(key);
        }

        if (known == null) {
            known = creator.create(x, z);

            synchronized (map) {
                map.put(key, known);
            }
        }

        return known;
    }

    /** Random numbers that belong to one square. */
    private final class Dice {
        private final int x;
        private final int z;
        private int count;

        Dice(int x, int z, int kind) {
            this.x = x;
            this.z = z;
            this.count = kind * 1000;
        }

        double roll() {
            count++;
            return (places.hash(x * 7 + count * 131, z * 5 - count * 71) >>> 1) / (double) Integer.MAX_VALUE;
        }

        double between(double from, double to) {
            return from + roll() * (to - from);
        }
    }

    private Bodies createSite(int siteX, int siteZ) {
        List<Body> rocks = new ArrayList<>();
        List<Body> hollows = new ArrayList<>();
        Dice dice = new Dice(siteX, siteZ, 1);
        double x = (siteX + dice.between(0.25, 0.75)) * SITE;
        double z = (siteZ + dice.between(0.25, 0.75)) * SITE;
        double inland = terrain.inland(x, z);

        if (Math.abs(inland) < 0.2) {
            this.addCoast(x, z, dice, rocks, hollows);
        } else if (inland > 0.2) {
            this.addSpikes(x, z, dice, rocks);
        }

        return new Bodies(rocks, hollows);
    }

    private void addCoast(double x, double z, Dice dice, List<Body> rocks, List<Body> hollows) {
        double outX = 0;
        double outZ = 0;
        double startX = x;
        double startZ = z;

        // Walks to the place where the land ends.
        for (int i = 0; i < 4; i++) {
            double here = terrain.inland(x, z);
            double changeX = (terrain.inland(x + 12, z) - here) / 12;
            double changeZ = (terrain.inland(x, z + 12) - here) / 12;
            double change = Math.sqrt(changeX * changeX + changeZ * changeZ);

            if (change < 1e-5) {
                return;
            }

            outX = -changeX / change;
            outZ = -changeZ / change;
            double walk = clamp(here / change, -70, 70);
            x += outX * walk;
            z += outZ * walk;
        }

        boolean lost = Math.abs(terrain.inland(x, z)) > 0.02 || Math.hypot(x - startX, z - startZ) > 130;

        if (lost || terrain.riverDistanceAt(x - outX * 20, z - outZ * 20) < 110) {
            return;
        }

        double cliff = terrain.cliff(x, z);
        // Wild coasts have many rocks close together, and others none for a long way.
        double wild = smoothstep(-0.25, 0.35, regions.layered(x / 1400, z / 1400, 2, 0.5)) * (0.35 + 0.65 * cliff);

        if (dice.roll() < arches * 1.5 * wild) {
            this.addArch(x, z, outX, outZ, cliff, dice, rocks);
        }

        if (dice.roll() < stacks * 1.7 * wild) {
            int count = 2 + (int) (dice.roll() * 6 * (0.4 + wild));

            for (int i = 0; i < count; i++) {
                double out = dice.between(28, 125);
                double along = dice.between(-105, 105);
                double stackX = x + outX * out - outZ * along;
                double stackZ = z + outZ * out + outX * along;

                if (terrain.inland(stackX, stackZ) < -0.004) {
                    double size = dice.roll();
                    size *= size;
                    rocks.add(spike(stackX, stackZ, Terrain.SEA_LEVEL - 34, lerp(size, 34, 105) + 34,
                            lerp(size, 8, 21), 34, dice));
                }
            }
        }

        if (cliff > 0.6 && dice.roll() < seaCaves * 1.4) {
            this.addSeaCave(x, z, outX, outZ, dice, hollows);
        }
    }

    /** A wall of rock that runs from the shore into the sea, in which the waves have broken a hole. */
    private void addArch(double shoreX, double shoreZ, double outX, double outZ, double cliff, Dice dice, List<Body> rocks) {
        double turn = dice.between(-0.6, 0.6);
        double alongX = outX * Math.cos(turn) - outZ * Math.sin(turn);
        double alongZ = outX * Math.sin(turn) + outZ * Math.cos(turn);
        double length = dice.between(34, 62);
        double width = dice.between(9, 15);
        double height = dice.between(34, 52) + 22 * cliff;
        double middleX = shoreX + alongX * length * 0.72;
        double middleZ = shoreZ + alongZ * length * 0.72;
        double holeMiddle = dice.between(0.05, 0.3) * length;
        double holeWidth = length * dice.between(0.34, 0.46);
        double holeHeight = height * dice.between(0.6, 0.74);

        Shape shape = (x, y, z) -> {
            double dx = x - middleX;
            double dz = z - middleZ;
            double u = dx * alongX + dz * alongZ;
            double v = -dx * alongZ + dz * alongX;
            double up = y - Terrain.SEA_LEVEL;
            double rough = surface.solid(x / 17, y / 13, z / 17) * 6 + surface.solid(x / 6.5, y / 5.5, z / 6.5) * 2;
            v += surface.solid(x / 40, 0.5, z / 40) * 9;

            // Lower and thinner towards the sea, and wider under water.
            double end = u / length;
            double top = height * (1 - 0.2 * end - 0.28 * end * end);
            double half = width * (1 - 0.22 * end) + 5 * smoothstep(8, -12, up) - 4 * smoothstep(5, 0, Math.abs(up - 2));
            double wall = Math.min(Math.min(half - Math.abs(v), top - up), (1.05 - Math.abs(end)) * length) + rough;

            double holeX = (u - holeMiddle) / holeWidth;
            double holeY = (up + 4) / (up < -4 ? 16 : holeHeight);
            double hole = (1 - Math.sqrt(holeX * holeX + holeY * holeY)) * Math.min(holeWidth, holeHeight) + rough * 0.4;
            return Math.min(wall, -hole);
        };

        rocks.add(new Body(middleX, middleZ, length + width + 26, Terrain.SEA_LEVEL - 50, Terrain.SEA_LEVEL + height * 1.1 + 10, shape));

        // What is left of an older arch that fell down.
        if (dice.roll() < 0.6) {
            double far = length * dice.between(1.35, 1.7);
            rocks.add(spike(middleX + alongX * far, middleZ + alongZ * far, Terrain.SEA_LEVEL - 34, height * dice.between(0.6, 0.95) + 34,
                    width * dice.between(0.7, 1), 34, dice));
        }
    }

    /** A cave at the height of the waves, that goes into a cliff. */
    private void addSeaCave(double shoreX, double shoreZ, double outX, double outZ, Dice dice, List<Body> hollows) {
        double along = dice.between(-80, 80);
        double x = shoreX - outZ * along;
        double z = shoreZ + outX * along;
        double length = dice.between(45, 85);
        double width = dice.between(8, 14);
        double middleX = x - outX * length * 0.4;
        double middleZ = z - outZ * length * 0.4;

        if (terrain.riverDistanceAt(middleX, middleZ) < 90) {
            return;
        }

        Shape shape = (px, y, pz) -> {
            double dx = px - middleX;
            double dz = pz - middleZ;
            double u = (dx * outX + dz * outZ) / length;
            double v = -dx * outZ + dz * outX + surface.solid(px / 34, 9.5, pz / 34) * 11;
            double up = y - Terrain.SEA_LEVEL;
            // Widest in the middle, like a hall behind a gate.
            double wide = width * (0.75 + 0.7 * (1 - Math.min(1, 4 * u * u)));
            double side = v / wide;
            double high = up / (up < 0 ? 8 : wide * 1.05);
            double inside = (1 - Math.sqrt(side * side + high * high)) * wide;
            return Math.min(inside, (0.62 - Math.abs(u)) * length) + surface.solid(px / 11, y / 9.0, pz / 11) * 3;
        };

        hollows.add(new Body(middleX, middleZ, length * 0.75 + 30, Terrain.SEA_LEVEL - 14, Terrain.SEA_LEVEL + width * 1.7 + 6, shape));
    }

    private void addSpikes(double x, double z, Dice dice, List<Body> rocks) {
        double region = regions.layered(x / 1100 + 40, z / 1100, 2, 0.5);
        Ground middle = terrain.at(x, z);

        if (dice.roll() > spikes * 1.8 * smoothstep(-0.05, 0.3, region) || middle.mountain < 0.2
                || middle.height < Terrain.SEA_LEVEL + 40 || middle.riverDistance < 160) {
            return;
        }

        int count = 6 + (int) (dice.roll() * 13);

        for (int i = 0; i < count; i++) {
            double angle = dice.between(0, 2 * Math.PI);
            double far = Math.sqrt(dice.roll()) * 95;
            double spikeX = x + Math.cos(angle) * far;
            double spikeZ = z + Math.sin(angle) * far;
            double size = dice.roll() * (1 - 0.5 * far / 95);
            double ground = terrain.at(spikeX, spikeZ).height;
            rocks.add(spike(spikeX, spikeZ, ground - 16, 16 + lerp(size, 18, 72), lerp(size, 4.5, 11), 0, dice));
        }
    }

    /**
     * A single rock that gets thinner upwards, with ledges where its layers are harder.
     *
     * @param water how far above its foot the sea is. Waves eat into the rock there. 0 on land.
     */
    private Body spike(double middleX, double middleZ, double foot, double height, double radius, double water, Dice dice) {
        double leanX = dice.between(-0.1, 0.1);
        double leanZ = dice.between(-0.1, 0.1);
        double stretch = dice.between(0.75, 1.3);
        double layers = dice.between(9, 15);
        double blunt = dice.between(0.15, 0.6);

        Shape shape = (x, y, z) -> {
            double up = y - foot;
            double part = up / height;
            double dx = (x - middleX - leanX * up) * stretch;
            double dz = (z - middleZ - leanZ * up) / stretch;
            double thick = radius * (1.25 - (1.25 - 0.55 * blunt) * Math.pow(Math.max(0, part), 1.25));
            // Harder layers stick out, but not equally far on all sides.
            thick += radius * 0.09 * Math.sin((up + 0.8 * dx - 0.5 * dz) / layers * 2 * Math.PI)
                    * (1 + surface.solid(x / 19, y / 40, z / 19));

            if (water > 0) {
                thick -= radius * 0.22 * smoothstep(5, 0, Math.abs(up - water - 1.5));
            }

            double rough = surface.solid(x / 12, y / 24, z / 12) * 0.6 * radius + surface.solid(x / 5.0, y / 6.0, z / 5.0) * 1.6;
            return Math.min(thick - Math.sqrt(dx * dx + dz * dz), (1 - part) * height * 0.8) + rough;
        };

        return new Body(middleX, middleZ, radius * 2.1 + 0.1 * height + 4, foot - 6, foot + height + 8, shape);
    }

    private record Hall(double x, double y, double z, double radius, double high) {
    }

    /** The cavern in a square, or null. */
    private Hall hall(int cellX, int cellZ) {
        Dice dice = new Dice(cellX, cellZ, 2);

        if (dice.roll() > caverns * 1.1) {
            return null;
        }

        double x = (cellX + dice.between(0.3, 0.7)) * CAVERN;
        double z = (cellZ + dice.between(0.3, 0.7)) * CAVERN;
        double size = dice.roll();
        double radius = lerp(size, 26, 62);
        double high = lerp(size, 13, 32) * dice.between(0.85, 1.2);

        if (terrain.inland(x, z) < 0.05 || terrain.riverDistanceAt(x, z) < radius + 70) {
            return null;
        }

        double most = terrain.at(x, z).height - high - 26;
        double y = Math.min(dice.between(-34, 46), most);
        return y < WorldHeight.BOTTOM + high * 0.5 + 12 ? null : new Hall(x, y, z, radius, high);
    }

    private Bodies createUnderground(int cellX, int cellZ) {
        List<Body> hollows = new ArrayList<>();

        if (caverns == 0) {
            return new Bodies(List.of(), hollows);
        }

        Hall here = this.hall(cellX, cellZ);

        if (here != null) {
            hollows.add(this.cavern(here));
            Dice dice = new Dice(cellX, cellZ, 3);

            for (int[] step : new int[][] {{1, 0}, {0, 1}}) {
                Hall next = this.hall(cellX + step[0], cellZ + step[1]);

                if (next != null) {
                    this.addTunnel(here.x, here.y - here.high * 0.25, here.z, next.x, next.y - next.high * 0.25, next.z,
                            dice.between(4.5, 7.5), hollows);
                }
            }

            if (dice.roll() < 0.45) {
                this.addWayIn(here, dice, hollows);
            }
        }

        return new Bodies(List.of(), hollows);
    }

    private Body cavern(Hall hall) {
        Shape shape = (x, y, z) -> {
            double dx = (x - hall.x) / hall.radius;
            double dz = (z - hall.z) / hall.radius;
            double up = (y - hall.y) / hall.high;
            double round = (1 - Math.sqrt(dx * dx + dz * dz + up * up)) * hall.high;
            double rough = surface.solid(x / 26, y / 19, z / 26) * 9 + surface.solid(x / 9.0, y / 8.0, z / 9.0) * 3;
            // Stones from the ceiling have made the floor flat.
            double floor = y - hall.y + hall.high * 0.45 + surface.solid(x / 14, 3.5, z / 14) * 5;
            // Pillars, where stalactites and stalagmites have met.
            double pillar = (0.44 - surface.solid(x / 15.0, 7.5, z / 15.0)) * 22 - 0.02 * (y - hall.y) * (y - hall.y);
            return Math.min(Math.min(round + rough, floor), pillar);
        };

        return new Body(hall.x, hall.z, hall.radius * 1.35 + 6, hall.y - hall.high, hall.y + hall.high * 1.4 + 8, shape);
    }

    /** From the lowest ground around up into the open, so that players can find the caverns. */
    private void addWayIn(Hall hall, Dice dice, List<Body> hollows) {
        double lowest = Double.MAX_VALUE;
        double x = 0;
        double z = 0;
        double start = dice.between(0, Math.PI);

        for (int i = 0; i < 8; i++) {
            double angle = start + i * Math.PI / 4;
            double far = Math.max(hall.radius + 40, 105);
            double placeX = hall.x + Math.cos(angle) * far;
            double placeZ = hall.z + Math.sin(angle) * far;
            double height = terrain.at(placeX, placeZ).height;

            if (height > Terrain.SEA_LEVEL + 5 && height < lowest && terrain.riverDistanceAt(placeX, placeZ) > 60) {
                lowest = height;
                x = placeX;
                z = placeZ;
            }
        }

        // Too steep to walk down.
        if (lowest == Double.MAX_VALUE || lowest - hall.y > 130) {
            return;
        }

        this.addTunnel(x, lowest + 3, z, hall.x, hall.y, hall.z, dice.between(5.5, 9), hollows);
    }

    private void addTunnel(double x1, double y1, double z1, double x2, double y2, double z2, double radius, List<Body> hollows) {
        double wayX = x2 - x1;
        double wayY = y2 - y1;
        double wayZ = z2 - z1;
        double length = wayX * wayX + wayY * wayY + wayZ * wayZ;
        double flat = Math.sqrt(wayX * wayX + wayZ * wayZ);

        Shape shape = (x, y, z) -> {
            // Bends of the whole tunnel, so that it does not look drilled.
            double px = x + surface.solid(x / 47, y / 47 + 20, z / 47) * 17;
            double pz = z + surface.solid(x / 47, y / 47 - 20, z / 47) * 17;
            double py = y + surface.solid(x / 38, 31.5, z / 38) * 7;
            double part = clamp(((px - x1) * wayX + (py - y1) * wayY + (pz - z1) * wayZ) / length, 0, 1);
            double dx = px - x1 - part * wayX;
            double dy = (py - y1 - part * wayY) * 1.15;
            double dz = pz - z1 - part * wayZ;
            return radius - Math.sqrt(dx * dx + dy * dy + dz * dz) + surface.solid(x / 9.0, y / 9.0, z / 9.0) * 2.5;
        };

        hollows.add(new Body((x1 + x2) / 2, (z1 + z2) / 2, flat / 2 + radius + 24, Math.min(y1, y2) - radius - 10,
                Math.max(y1, y2) + radius + 10, shape));
    }
}
