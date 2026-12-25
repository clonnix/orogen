package io.github.clonnix.orogen.nature;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.SplittableRandom;

/** The blocks of one tree. The foot of its trunk is at 0, 0, 0. No two trees are the same. */
public final class Tree {
    /** Up to where the trunk of a large conifer is two blocks thick. */
    private static final double THICK_PART = 0.65;
    /** Minecraft lets leaves fall off that are farther than this from a log. */
    private static final int FARTHEST_LEAVES = 6;

    public record Place(int x, int y, int z) {
        Place plus(int dx, int dy, int dz) {
            return new Place(x + dx, y + dy, z + dz);
        }
    }

    /** The axis of a log, see {@link Scenery#place}. */
    final Map<Place, Integer> logs = new HashMap<>();
    /** The distance to the closest log. */
    final Map<Place, Integer> leaves = new HashMap<>();

    private final TreeKind kind;
    private final SplittableRandom random;
    private final int height;
    /** The way that branches lean, because of wind and light. */
    private final double leanX;
    private final double leanZ;

    /** @param size from 0 for the smallest to 1 for the largest of its kind */
    public Tree(TreeKind kind, double size, SplittableRandom random) {
        this.kind = kind;
        this.random = random;
        this.height = (int) Math.round(kind.lowest + size * (kind.highest - kind.lowest));
        double angle = random.nextDouble() * 2 * Math.PI;
        this.leanX = Math.cos(angle);
        this.leanZ = Math.sin(angle);

        switch (kind) {
            case FIR -> this.growTiers(2.7, 0.06, 2);
            case SPRUCE -> this.growTiers(4.9, 0.14, 3);
            case PINE -> this.growPine();
            case DWARF -> this.growDwarf();
            case OAK -> this.growBroad(0.36, 0.62, 3.0, 5);
            case OLD_OAK -> this.growBroad(0.3, 0.72, 3.8, 8);
            case BEECH -> this.growBroad(0.42, 0.34, 3.2, 7);
            case BIRCH -> this.growBirch();
            case WILLOW -> this.growWillow();
            case CYPRESS -> this.growCypress();
            case ACACIA -> this.growAcacia();
            case KAPOK -> this.growKapok();
            case JUNGLE -> this.growBroad(0.6, 0.4, 2.8, 4);
            case PALM -> this.growPalm();
            case BUSH -> this.growBush();
            case DEAD -> this.growDead();
        }

        this.connectLeaves();
    }

    public int height() {
        return height;
    }

    public TreeKind kind() {
        return kind;
    }

    public Map<Place, Integer> logs() {
        return logs;
    }

    public Map<Place, Integer> leaves() {
        return leaves;
    }

    /** Whether the trunk is two blocks thick. */
    private boolean isThick() {
        return height >= 24 || kind == TreeKind.OLD_OAK;
    }

    private double between(double from, double to) {
        return from + random.nextDouble() * (to - from);
    }

    private void log(double x, double y, double z, int axis) {
        logs.putIfAbsent(new Place((int) Math.round(x), (int) Math.round(y), (int) Math.round(z)), axis);
    }

    private void leaf(double x, double y, double z) {
        leaves.putIfAbsent(new Place((int) Math.round(x), (int) Math.round(y), (int) Math.round(z)), 0);
    }

    private void trunk(double to) {
        int thick = isThick() ? 2 : 1;
        boolean isConifer = kind == TreeKind.SPRUCE || kind == TreeKind.FIR;

        for (int x = 0; x < thick; x++) {
            for (int z = 0; z < thick; z++) {
                // Reaches into the ground, for trees on a slope.
                double top = x + z > 0 && isConifer ? height * THICK_PART : to - (x + z) * 0.7;

                for (int y = -2; y <= top; y++) {
                    log(x, y, z, 1);
                }
            }
        }
    }

    /** Logs in a line. Every step touches the one before. */
    private void branch(double x1, double y1, double z1, double x2, double y2, double z2) {
        double longest = Math.max(Math.abs(x2 - x1), Math.max(Math.abs(y2 - y1), Math.abs(z2 - z1)));
        int axis = Math.abs(y2 - y1) == longest ? 1 : Math.abs(x2 - x1) == longest ? 0 : 2;
        int steps = Math.max(1, (int) Math.ceil(longest));

        for (int i = 0; i <= steps; i++) {
            double part = i / (double) steps;
            log(x1 + part * (x2 - x1), y1 + part * (y2 - y1), z1 + part * (z2 - z1), axis);
        }
    }

    /** A cloud of leaves with a ragged edge. */
    private void cloud(double x, double y, double z, double wide, double high) {
        int reach = (int) Math.ceil(wide);
        int up = (int) Math.ceil(high);

        for (int dx = -reach; dx <= reach; dx++) {
            for (int dy = -up; dy <= up; dy++) {
                for (int dz = -reach; dz <= reach; dz++) {
                    // Flat below and round above, because leaves grow towards the light.
                    double v = dy < 0 ? dy / (high * 0.6) : dy / high;
                    double distance = (dx * dx + dz * dz) / (wide * wide) + v * v;

                    if (distance < between(0.72, 1.08)) {
                        leaf(x + dx, y + dy, z + dz);
                    }
                }
            }
        }
    }

    private void growTiers(double widest, double bare, int tier) {
        this.trunk(height - 1);
        double spread = widest / (height * 0.8);
        int offset = random.nextInt(tier);
        widest *= between(0.85, 1.12);

        for (int y = (int) Math.max(1, height * bare); y <= height + 1; y++) {
            double down = height + 1 - y;
            // Thick trunks end in a thin top.
            double middle = isThick() && y < height * THICK_PART ? 0.5 : 0;
            // Each tier is wide at its bottom and narrow at its top.
            int step = (y + offset) % tier;
            double radius = Math.min(widest, 0.5 + down * spread) * (1 - 0.4 * step / Math.max(1, tier - 1.0));
            radius = Math.max(radius, down <= 2 ? 0.3 : 1.15);

            // The lowest branches get too little light.
            if (y < height * (bare + 0.12)) {
                radius *= 0.7;
            }

            int reach = (int) Math.ceil(radius);

            for (int x = -reach; x <= reach + 1; x++) {
                for (int z = -reach; z <= reach + 1; z++) {
                    double distance = Math.sqrt((x - middle) * (x - middle) + (z - middle) * (z - middle)) - middle;

                    if (distance <= radius + between(-0.55, 0.35)) {
                        // The ends hang down.
                        leaf(x, y - (distance > 2.6 && step == 0 ? 1 : 0), z);
                    }
                }
            }
        }

        leaf(0, height + 2, 0);
    }

    private void growPine() {
        double x = 0;
        double z = 0;
        double bend = between(0.02, 0.13);

        for (int y = -2; y < height; y++) {
            double part = Math.max(0, y) / (double) height;
            double nextX = leanX * bend * height * Math.sin(part * 2.4) * 0.6;
            double nextZ = leanZ * bend * height * Math.sin(part * 2.4) * 0.6;
            branch(x, y, z, nextX, y, nextZ);
            log(nextX, y, nextZ, 1);
            x = nextX;
            z = nextZ;
        }

        cloud(x, height + 0.4, z, between(2.2, 3.1), 1.4);
        int branches = 3 + random.nextInt(4);
        double angle = random.nextDouble() * Math.PI;

        for (int i = 0; i < branches; i++) {
            angle += between(1.7, 2.6);
            double from = height * between(0.58, 0.88);
            double part = from / height;
            double startX = leanX * bend * height * Math.sin(part * 2.4) * 0.6;
            double startZ = leanZ * bend * height * Math.sin(part * 2.4) * 0.6;
            double length = between(2, 4.2) * (1.25 - 0.5 * part);
            double endX = startX + Math.cos(angle) * length;
            double endZ = startZ + Math.sin(angle) * length;
            branch(startX, from, startZ, endX, from + length * 0.4, endZ);
            cloud(endX, from + length * 0.4 + 0.8, endZ, between(1.7, 2.6), 1.1);
        }
    }

    private void growDwarf() {
        log(0, 0, 0, 1);
        double length = between(0.6, 2.2);
        branch(0, 0, 0, leanX * length, Math.min(height - 1, 1), leanZ * length);
        cloud(leanX * length, height * 0.5, leanZ * length, between(1.2, 2.3), Math.max(0.9, height * 0.55));
    }

    /**
     * @param fork   how far up the trunk splits, from 0 to 1
     * @param spread how wide the crown is, compared to the height
     */
    private void growBroad(double fork, double spread, double cloud, int branches) {
        double split = height * fork * between(0.85, 1.15);
        this.trunk(height * 0.72);
        double middle = isThick() ? 0.5 : 0;
        double angle = random.nextDouble() * 2 * Math.PI;
        double crown = height * spread * 0.78;
        cloud(middle, height - cloud * 0.35, middle, cloud * between(0.95, 1.2), cloud * 0.72);

        for (int i = 0; i < branches; i++) {
            // The golden angle spreads branches evenly around a trunk, in real trees as well.
            angle += 2.4 + between(-0.35, 0.35);
            double part = (i + between(0.1, 0.9)) / branches;
            double from = split + part * (height * 0.72 - split);
            double length = Math.min(kind.reach - cloud * 0.6, crown * (1.05 - 0.5 * part) * between(0.75, 1.1));
            double endX = middle + Math.cos(angle) * length;
            double endZ = middle + Math.sin(angle) * length;
            double endY = Math.min(height - 1, from + length * between(0.3, 0.75));
            branch(middle, from, middle, endX, endY, endZ);
            cloud(endX, endY + 0.6, endZ, cloud * between(0.75, 1.1), cloud * between(0.55, 0.75));
        }

        if (kind == TreeKind.OLD_OAK) {
            this.roots(3);
        }
    }

    private void roots(int length) {
        for (int i = 0; i < 5; i++) {
            double angle = i * 1.256 + between(-0.3, 0.3);
            double far = between(1.6, length);
            branch(0.5, 0.4, 0.5, 0.5 + Math.cos(angle) * far, -1, 0.5 + Math.sin(angle) * far);
        }
    }

    private void growBirch() {
        this.trunk(height - 2);
        double start = height * between(0.32, 0.45);

        for (double y = start; y < height; y += 1.8) {
            double part = (y - start) / (height - start);
            double wide = 1.3 + 2.0 * Math.sin(Math.PI * Math.min(1, 0.2 + part * 0.85));
            double angle = random.nextDouble() * 2 * Math.PI;
            double off = wide * 0.35;
            cloud(Math.cos(angle) * off, y, Math.sin(angle) * off, wide, 1.3);
        }

        cloud(0, height - 0.5, 0, 1.4, 1.6);
    }

    private void growWillow() {
        double top = height * 0.62;
        this.trunk(top);
        double angle = random.nextDouble() * 2 * Math.PI;
        cloud(0, height - 1.6, 0, 3.6, 2.1);
        int branches = 5 + random.nextInt(3);

        for (int i = 0; i < branches; i++) {
            angle += 2 * Math.PI / branches + between(-0.25, 0.25);
            double length = between(2.6, 4.4);
            double endX = Math.cos(angle) * length;
            double endZ = Math.sin(angle) * length;
            branch(0, top * between(0.7, 0.95), 0, endX, height - 2.4, endZ);
            cloud(endX, height - 1.8, endZ, between(2, 2.7), 1.4);
        }

        // Long twigs that nearly touch the ground.
        for (Place leaf : leaves.keySet().toArray(Place[]::new)) {
            double far = Math.hypot(leaf.x, leaf.z);

            if (far > 3.2 && random.nextDouble() < 0.34) {
                int length = (int) between(1, Math.max(2, Math.min(5, leaf.y - 1.5)));

                for (int down = 1; down <= length; down++) {
                    leaf(leaf.x, leaf.y - down, leaf.z);
                }
            }
        }
    }

    private void growCypress() {
        this.trunk(height - 2);

        for (int y = 1; y <= height; y++) {
            double part = y / (double) height;
            double wide = 0.7 + 1.1 * Math.sin(Math.PI * Math.min(1, 0.15 + part * 0.8));

            for (int x = -2; x <= 2; x++) {
                for (int z = -2; z <= 2; z++) {
                    if (Math.sqrt(x * x + z * z) < wide + between(-0.3, 0.25)) {
                        leaf(x, y, z);
                    }
                }
            }
        }

        leaf(0, height + 1, 0);
    }

    private void growAcacia() {
        double fork = height * between(0.4, 0.6);
        this.trunk(fork);
        int branches = 2 + random.nextInt(3);
        double angle = random.nextDouble() * 2 * Math.PI;

        for (int i = 0; i < branches; i++) {
            angle += 2 * Math.PI / branches + between(-0.4, 0.4);
            double length = between(2, 4.6);
            double endX = Math.cos(angle) * length;
            double endZ = Math.sin(angle) * length;
            double endY = height - random.nextInt(2);
            branch(0, fork, 0, endX * 0.75, fork + (endY - fork) * 0.7, endZ * 0.75);
            branch(endX * 0.75, fork + (endY - fork) * 0.7, endZ * 0.75, endX, endY, endZ);
            // Flat like an umbrella.
            cloud(endX, endY + 0.4, endZ, between(2.8, 3.8), 0.95);
        }
    }

    private void growKapok() {
        this.trunk(height * 0.86);
        this.roots(4);
        double angle = random.nextDouble() * 2 * Math.PI;
        cloud(0.5, height - 1, 0.5, 4.2, 2);
        int branches = 6 + random.nextInt(3);

        for (int i = 0; i < branches; i++) {
            angle += 2.4 + between(-0.3, 0.3);
            double from = height * between(0.68, 0.85);
            double length = between(4, 7.2);
            double endX = 0.5 + Math.cos(angle) * length;
            double endZ = 0.5 + Math.sin(angle) * length;
            double endY = from + length * between(0.35, 0.6);
            branch(0.5, from, 0.5, endX, endY, endZ);
            cloud(endX, endY + 0.6, endZ, between(2.6, 3.7), 1.5);
        }
    }

    private void growPalm() {
        double bend = between(1.2, 3.4);
        double x = 0;
        double z = 0;

        for (int y = -1; y < height; y++) {
            double part = Math.max(0, y) / (double) height;
            double nextX = leanX * bend * part * part;
            double nextZ = leanZ * bend * part * part;
            log(nextX, y, nextZ, 1);
            branch(x, y, z, nextX, y, nextZ);
            x = nextX;
            z = nextZ;
        }

        leaf(x, height, z);
        double angle = random.nextDouble() * 2 * Math.PI;

        for (int i = 0; i < 8; i++) {
            angle += Math.PI / 4;
            double length = between(3.2, 4.8);

            for (double far = 0.7; far <= length; far += 0.7) {
                // Up first, and then down at the end.
                double up = 0.9 * Math.sin(far / length * Math.PI * 0.95) - (far > length * 0.75 ? 1 : 0);
                double leafX = x + Math.cos(angle) * far;
                double leafZ = z + Math.sin(angle) * far;
                leaf(leafX, height + up, leafZ);
                // Leaves that only touch at a corner would fall off.
                leaf(leafX - Math.cos(angle) * 0.7, height + up, leafZ);
                leaf(leafX, height + up - 1, leafZ);
            }
        }
    }

    private void growBush() {
        log(0, 0, 0, 1);
        cloud(0, height * 0.45, 0, between(1.2, 2.2), between(1, 1.5));
    }

    private void growDead() {
        this.trunk(height * between(0.7, 1));
        double angle = random.nextDouble() * 2 * Math.PI;

        for (int i = 0; i < 2 + random.nextInt(4); i++) {
            angle += 2.4;
            double from = height * between(0.35, 0.7);
            double length = between(1.4, 3);
            branch(0, from, 0, Math.cos(angle) * length, from + length * between(0.1, 0.7), Math.sin(angle) * length);
        }
    }

    /** Finds out how far every leaf is from a log, and removes those that would fall off in the game. */
    private void connectLeaves() {
        leaves.keySet().removeAll(logs.keySet());
        ArrayDeque<Place> next = new ArrayDeque<>(logs.keySet());
        Map<Place, Integer> reached = new HashMap<>();

        while (!next.isEmpty()) {
            Place place = next.poll();
            int distance = reached.getOrDefault(place, 0) + 1;

            if (distance > FARTHEST_LEAVES) {
                continue;
            }

            for (int i = 0; i < 6; i++) {
                int side = i % 2 == 0 ? 1 : -1;
                Place neighbor = place.plus(i < 2 ? side : 0, i >= 2 && i < 4 ? side : 0, i >= 4 ? side : 0);

                if (leaves.containsKey(neighbor) && !reached.containsKey(neighbor)) {
                    reached.put(neighbor, distance);
                    next.add(neighbor);
                }
            }
        }

        leaves.clear();
        leaves.putAll(reached);
    }
}
