package io.github.clonnix.orogen.planet;

import static io.github.clonnix.orogen.terrain.Noise.clamp;
import static io.github.clonnix.orogen.terrain.Noise.smoothstep;

import io.github.clonnix.orogen.terrain.Noise;

import java.util.Arrays;
import java.util.SplittableRandom;

/**
 * Moves the plates of a planet for 240 million years. It starts with one large continent that breaks apart. New ocean floor
 * appears where plates separate, old floor sinks below its neighbor where they meet, and continents fold up where they collide.
 *
 * <p>docs/SCIENCE.md has the sources, and says what is measured and what is only an estimate.
 */
final class Tectonics {
    private static final int PLATES = 13;
    private static final int STEPS = 96;
    /** Millions of years. */
    private static final double TIME = 2.5;
    private static final double NEVER = -1000;

    /** Kilometers of crust below land that is neither stretched nor folded. */
    static final double NORMAL_CRUST = 35;
    private static final double OCEAN_CRUST = 7;
    private static final double THICKEST_CRUST = 70;
    /** Thicker than this, an island arc floats too well to sink, just like a continent. */
    private static final double FLOATS = 20;

    /** Mountains wear down to about a third in this time. An estimate: the Appalachians are still there after 300. */
    private static final double WEARING = 110;

    /** Volcanoes stand about this far from where the plate sinks. */
    private static final double ARC_DISTANCE = 250 / Sphere.KILOMETERS;

    /** A plate keeps its crust in the position it started in, so moving it never blurs anything. */
    private static final class Plate {
        final boolean[] has = new boolean[Sphere.CELLS];
        final float[] crust = new float[Sphere.CELLS];
        final float[] born = new float[Sphere.CELLS];
        final float[] fold = new float[Sphere.CELLS];
        final float[] oldFold = new float[Sphere.CELLS];
        final float[] fire = new float[Sphere.CELLS];
        final float[] stretched = new float[Sphere.CELLS];
        /** How far it has turned, as rows. */
        double[] turned = {1, 0, 0, 0, 1, 0, 0, 0, 1};
        /** Radians per million years around each axis. */
        double spinX;
        double spinY;
        double spinZ;
        int size;

        int cell(double x, double y, double z) {
            double[] t = turned;
            return Sphere.cell(t[0] * x + t[3] * y + t[6] * z, t[1] * x + t[4] * y + t[7] * z, t[2] * x + t[5] * y + t[8] * z);
        }

        void move() {
            double angle = Math.sqrt(spinX * spinX + spinY * spinY + spinZ * spinZ);

            if (angle < 1e-9) {
                return;
            }

            double x = spinX / angle;
            double y = spinY / angle;
            double z = spinZ / angle;
            double cos = StrictMath.cos(angle * TIME);
            double sin = StrictMath.sin(angle * TIME);
            double rest = 1 - cos;
            double[] turn = {cos + x * x * rest, x * y * rest - z * sin, x * z * rest + y * sin,
                    y * x * rest + z * sin, cos + y * y * rest, y * z * rest - x * sin,
                    z * x * rest - y * sin, z * y * rest + x * sin, cos + z * z * rest};
            double[] result = new double[9];

            for (int row = 0; row < 3; row++) {
                for (int column = 0; column < 3; column++) {
                    for (int i = 0; i < 3; i++) {
                        result[row * 3 + column] += turn[row * 3 + i] * turned[i * 3 + column];
                    }
                }
            }

            turned = result;
        }
    }

    private final SplittableRandom random;
    private final Noise shapes;
    private final Plate[] plates = new Plate[PLATES];
    /** Which of two ocean plates stays on top. */
    private final boolean[] above = new boolean[PLATES * PLATES];

    /** What is on the surface at the end, for every cell of {@link Sphere}. */
    final int[] plate = new int[Sphere.CELLS];
    /** Thickness of the crust in kilometers. */
    final float[] crust = new float[Sphere.CELLS];
    /** Millions of years since the ocean floor was made. */
    final float[] age = new float[Sphere.CELLS];
    /** How high mountains still are, from 0 to about 1. */
    final float[] fold = new float[Sphere.CELLS];
    /** How much was ever folded here, even if the mountains are gone. */
    final float[] oldFold = new float[Sphere.CELLS];
    /** How much volcanoes have built. */
    final float[] fire = new float[Sphere.CELLS];
    /** How much the crust was pulled apart when an ocean opened next to it. */
    final float[] stretched = new float[Sphere.CELLS];
    /** Where ocean floor sinks right now. */
    final float[] trench = new float[Sphere.CELLS];

    Tectonics(long seed, double continents) {
        random = new SplittableRandom(Noise.mix(seed + 0x7EC7));
        shapes = new Noise(seed, 60);
        start(continents);

        for (int step = 0; step < STEPS; step++) {
            for (Plate moving : plates) {
                moving.move();
            }

            surface(step * TIME);
            wear();
        }

        finish();
    }

    static boolean floats(double crust) {
        return crust > FLOATS;
    }

    /** Several layers of noise on the ball. */
    private double noise(double x, double y, double z, double size, double shift) {
        double sum = 0;
        double strength = 1;

        for (int i = 0; i < 4; i++) {
            sum += strength * shapes.solid(x * size + shift, y * size - shift, z * size + 2.7 * shift);
            size *= 2.1;
            strength *= 0.5;
        }

        return sum / 1.5;
    }

    private double[] direction() {
        double up = random.nextDouble() * 2 - 1;
        double angle = random.nextDouble() * 2 * StrictMath.PI;
        double flat = Math.sqrt(1 - up * up);
        return new double[] {flat * StrictMath.cos(angle), up, flat * StrictMath.sin(angle)};
    }

    private void start(double continents) {
        double[][] middles = new double[PLATES][];

        for (int i = 0; i < PLATES; i++) {
            // The best of a few tries is far from the others, so that no plate is tiny.
            double best = -1;

            for (int attempt = 0; attempt < 6; attempt++) {
                double[] middle = direction();
                double closest = 9;

                for (int other = 0; other < i; other++) {
                    closest = Math.min(closest, 2 - 2 * dot(middle, middles[other]));
                }

                if (closest > best) {
                    best = closest;
                    middles[i] = middle;
                }
            }
        }

        // One large continent close to the equator, like Pangaea, made of old cores that have grown together.
        double angle = random.nextDouble() * 2 * StrictMath.PI;
        double up = random.nextDouble() - 0.5;
        double[] heart = {Math.sqrt(1 - up * up) * StrictMath.cos(angle), up, Math.sqrt(1 - up * up) * StrictMath.sin(angle)};
        double[] landness = new double[Sphere.CELLS];

        for (int cell = 0; cell < Sphere.CELLS; cell++) {
            double x = Sphere.X[cell];
            double y = Sphere.Y[cell];
            double z = Sphere.Z[cell];
            landness[cell] = heart[0] * x + heart[1] * y + heart[2] * z + 0.75 * noise(x, y, z, 1.9, 3.3);
        }

        double[] sorted = landness.clone();
        Arrays.sort(sorted);
        double coast = sorted[(int) ((1 - continents) * (Sphere.CELLS - 1))];

        for (int i = 0; i < PLATES; i++) {
            plates[i] = new Plate();
        }

        double[] inside = new double[PLATES];

        for (int cell = 0; cell < Sphere.CELLS; cell++) {
            double x = Sphere.X[cell];
            double y = Sphere.Y[cell];
            double z = Sphere.Z[cell];
            double bendX = x + 0.32 * noise(x, y, z, 2.6, 11.1);
            double bendY = y + 0.32 * noise(x, y, z, 2.6, 23.7);
            double bendZ = z + 0.32 * noise(x, y, z, 2.6, 37.9);
            int closest = 0;

            for (int i = 1; i < PLATES; i++) {
                if (bendX * middles[i][0] + bendY * middles[i][1] + bendZ * middles[i][2]
                        > bendX * middles[closest][0] + bendY * middles[closest][1] + bendZ * middles[closest][2]) {
                    closest = i;
                }
            }

            Plate owner = plates[closest];
            boolean continent = landness[cell] > coast;
            plate[cell] = closest;
            owner.has[cell] = true;
            owner.size++;
            // Old cores are thicker, which keeps them dry when the sea rises.
            owner.crust[cell] = (float) (continent ? NORMAL_CRUST + 3 * noise(x, y, z, 3.1, 5.9) : OCEAN_CRUST);
            owner.born[cell] = (float) -clamp(75 + 90 * noise(x, y, z, 1.7, 47.3), 5, 160);
            // Worn mountains from the time when the large continent came together.
            double seam = 1 - Math.abs(noise(x, y, z, 2.4, 71.7)) * 9;
            owner.fold[cell] = continent ? (float) (0.35 * Math.max(0, seam)) : 0;
            owner.oldFold[cell] = 2 * owner.fold[cell];
            inside[closest] += continent ? 1 : 0;
        }

        for (int i = 0; i < PLATES; i++) {
            Plate moving = plates[i];
            double land = inside[i] / Math.max(1, moving.size);
            // Pieces of the continent drift away from its middle, and ocean plates move in any direction and faster.
            double[] way = {middles[i][0] - 0.9 * heart[0], middles[i][1] - 0.9 * heart[1], middles[i][2] - 0.9 * heart[2]};
            double[] any = direction();
            double free = 0.35 + 0.65 * (1 - land);

            for (int k = 0; k < 3; k++) {
                way[k] = way[k] * (1 - 0.6 * free) + any[k] * free;
            }

            double[] axis = {middles[i][1] * way[2] - middles[i][2] * way[1], middles[i][2] * way[0] - middles[i][0] * way[2],
                    middles[i][0] * way[1] - middles[i][1] * way[0]};
            double length = Math.max(1e-6, Math.sqrt(dot(axis, axis)));
            // Real plates move 1 to 10 cm per year, and 1 cm per year is 10 km per million years.
            double centimeters = 1.5 + 2.5 * random.nextDouble() + 3.5 * (1 - land) * random.nextDouble();
            double speed = centimeters * 10 / 6371 / length;
            moving.spinX = axis[0] * speed;
            moving.spinY = axis[1] * speed;
            moving.spinZ = axis[2] * speed;
        }
    }

    private static double dot(double[] a, double[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    /** Finds out which crust lies on top of every place, and what happens where there is none or too much. */
    private void surface(double now) {
        int[] touching = new int[PLATES * PLATES];
        Arrays.fill(trench, 0);

        for (int cell = 0; cell < Sphere.CELLS; cell++) {
            double x = Sphere.X[cell];
            double y = Sphere.Y[cell];
            double z = Sphere.Z[cell];
            int top = -1;
            int topCell = 0;

            for (int i = 0; i < PLATES; i++) {
                Plate other = plates[i];
                int at = other.cell(x, y, z);

                if (!other.has[at]) {
                    continue;
                }

                if (top < 0) {
                    top = i;
                    topCell = at;
                    continue;
                }

                boolean above = isAbove(i, at, top, topCell, i == plate[cell]);
                int lost = above ? top : i;
                int lostCell = above ? topCell : at;

                if (above) {
                    top = i;
                    topCell = at;
                }

                if (floats(plates[lost].crust[lostCell])) {
                    collide(top, topCell, lost, lostCell, x, y, z);
                    touching[top * PLATES + lost]++;
                } else {
                    sink(top, lost, x, y, z);
                    trench[cell] = 1;
                }

                plates[lost].has[lostCell] = false;
            }

            if (top < 0) {
                // The gap belongs to the plate that has just left it.
                top = plate[cell];
                Plate leaving = plates[top];
                topCell = leaving.cell(x, y, z);
                leaving.has[topCell] = true;
                leaving.crust[topCell] = (float) OCEAN_CRUST;
                leaving.born[topCell] = (float) now;
                leaving.fold[topCell] = 0;
                leaving.oldFold[topCell] = 0;
                leaving.fire[topCell] = 0;
                leaving.stretched[topCell] = 0;
                stretch(x, y, z);
            }

            plate[cell] = top;
        }

        slowDown(touching);
    }

    private boolean isAbove(int first, int cellA, int second, int cellB, boolean aWasThere) {
        Plate a = plates[first];
        Plate b = plates[second];
        boolean floatsA = floats(a.crust[cellA]);
        boolean floatsB = floats(b.crust[cellB]);

        if (floatsA != floatsB) {
            return floatsA;
        }

        if (floatsA) {
            return aWasThere;
        }

        // Old ocean floor is colder and heavier, so it is the one that sinks. Once a plate has started to, it pulls the rest of
        // itself down behind it.
        if (above[first * PLATES + second] == above[second * PLATES + first]) {
            boolean younger = a.born[cellA] > b.born[cellB];
            above[(younger ? first : second) * PLATES + (younger ? second : first)] = true;
        }

        return above[first * PLATES + second];
    }

    /** How fast plate a moves compared to plate b, in cells per step. */
    private double[] motion(int a, int b, double x, double y, double z) {
        double spinX = plates[a].spinX - plates[b].spinX;
        double spinY = plates[a].spinY - plates[b].spinY;
        double spinZ = plates[a].spinZ - plates[b].spinZ;
        double scale = TIME / Sphere.STEP;
        return new double[] {(spinY * z - spinZ * y) * scale, (spinZ * x - spinX * z) * scale, (spinX * y - spinY * x) * scale};
    }

    /** Water in the sinking plate melts the rock above it, so a line of volcanoes grows behind the edge. */
    private void sink(int top, int lost, double x, double y, double z) {
        double[] way = motion(lost, top, x, y, z);
        double speed = Math.sqrt(dot(way, way));

        if (speed < 0.02) {
            return;
        }

        Plate above = plates[top];

        for (int i = 0; i <= 5; i++) {
            double far = i * Sphere.STEP / speed;
            int at = above.cell(x + way[0] * far, y + way[1] * far, z + way[2] * far);

            if (!above.has[at]) {
                continue;
            }

            double fromArc = (i - ARC_DISTANCE) / 1.1;
            double arc = 1 / (1 + fromArc * fromArc * fromArc * fromArc);
            double amount = Math.min(1, speed) * TIME / 10;

            if (floats(above.crust[at])) {
                // The edge of a continent is pushed together as well, like the Andes.
                above.fold[at] = (float) Math.min(1.1, above.fold[at] + amount * (0.1 * arc + 0.07 * (i > 0 ? 1 - i / 6.0 : 0.2)));
                above.crust[at] = (float) Math.min(THICKEST_CRUST, above.crust[at] + amount * 1.6 * arc);
            } else {
                above.crust[at] = (float) (above.crust[at] + amount * 1.5 * arc);
                above.fold[at] = (float) Math.min(0.75, above.fold[at] + amount * 0.07 * arc);
            }

            above.fire[at] = (float) Math.min(1, above.fire[at] + amount * 0.2 * arc);
        }
    }

    /** Neither side can sink, so the crust gets thicker over a wide area, like the Himalayas and Tibet. */
    private void collide(int top, int topCell, int lost, int lostCell, double x, double y, double z) {
        Plate above = plates[top];
        double extra = plates[lost].crust[lostCell];
        double[] way = motion(lost, top, x, y, z);
        double speed = Math.max(0.05, Math.sqrt(dot(way, way)));

        for (int i = -1; i <= 4; i++) {
            double far = i * Sphere.STEP / speed;
            int at = above.cell(x + way[0] * far, y + way[1] * far, z + way[2] * far);

            if (above.has[at] && floats(above.crust[at])) {
                double part = 1 - Math.abs(i - 0.5) / 5;
                above.crust[at] = (float) Math.min(THICKEST_CRUST, above.crust[at] + extra * 0.12 * part);
                above.fold[at] = (float) Math.min(1.15, above.fold[at] + 0.2 * part);
                above.oldFold[at] = Math.max(above.oldFold[at], above.fold[at]);
            }
        }
    }

    /** Next to a new ocean, the edge of the continent was pulled thin before it broke. It sinks, and becomes a shelf. */
    private void stretch(double x, double y, double z) {
        for (Plate torn : plates) {
            for (int i = 0; i < 7; i++) {
                double reach = 1.2 * Sphere.STEP;
                int at = torn.cell(x + (i == 1 ? reach : i == 2 ? -reach : 0), y + (i == 3 ? reach : i == 4 ? -reach : 0),
                        z + (i == 5 ? reach : i == 6 ? -reach : 0));

                if (torn.has[at] && floats(torn.crust[at]) && torn.stretched[at] < 1) {
                    torn.stretched[at] = Math.min(1, torn.stretched[at] + 0.5F);
                }
            }
        }
    }

    /** Colliding continents brake each other, until they move as one. */
    private void slowDown(int[] touching) {
        for (int a = 0; a < PLATES; a++) {
            for (int b = 0; b < PLATES; b++) {
                int cells = touching[a * PLATES + b];

                if (cells < 3) {
                    continue;
                }

                Plate first = plates[a];
                Plate second = plates[b];
                double brake = Math.min(0.35, cells * 0.006);
                double share = first.size / (double) (first.size + second.size);
                double x = share * first.spinX + (1 - share) * second.spinX;
                double y = share * first.spinY + (1 - share) * second.spinY;
                double z = share * first.spinZ + (1 - share) * second.spinZ;

                for (Plate slowed : new Plate[] {first, second}) {
                    slowed.spinX += (x - slowed.spinX) * brake;
                    slowed.spinY += (y - slowed.spinY) * brake;
                    slowed.spinZ += (z - slowed.spinZ) * brake;
                }
            }
        }
    }

    private void wear() {
        float left = (float) StrictMath.exp(-TIME / WEARING);

        for (Plate worn : plates) {
            for (int cell = 0; cell < Sphere.CELLS; cell++) {
                if (worn.has[cell]) {
                    worn.oldFold[cell] = Math.max(worn.oldFold[cell], worn.fold[cell]);
                    worn.fold[cell] *= left;
                    worn.fire[cell] *= left;

                    if (worn.crust[cell] > NORMAL_CRUST) {
                        worn.crust[cell] = (float) (NORMAL_CRUST + (worn.crust[cell] - NORMAL_CRUST) * left);
                    }
                }
            }
        }
    }

    private void finish() {
        double now = STEPS * TIME;

        for (int cell = 0; cell < Sphere.CELLS; cell++) {
            Plate owner = plates[plate[cell]];
            int at = owner.cell(Sphere.X[cell], Sphere.Y[cell], Sphere.Z[cell]);
            crust[cell] = owner.crust[at];
            age[cell] = (float) (now - owner.born[at]);
            fold[cell] = owner.fold[at];
            oldFold[cell] = owner.oldFold[at];
            fire[cell] = owner.fire[at];
            stretched[cell] = owner.stretched[at];
        }
    }

    /**
     * Kilometers above the sea as it is on earth, if nothing but the crust decided it. Crust floats on the denser rock below, so
     * thick crust stands higher. Ocean floor cools and sinks with age.
     */
    double height(int cell) {
        if (!floats(crust[cell])) {
            double old = Math.max(0, age[cell]);
            double depth = old < 20 ? 2.5 + 0.35 * Math.sqrt(old) : 6.4 - 3.2 * StrictMath.exp(-old / 62.8);
            // Volcanic islands that are not finished yet.
            return -depth + 0.15 * (crust[cell] - OCEAN_CRUST) * 1.4 - 2.5 * trench[cell];
        }

        double thickness = crust[cell] - 9 * smoothstep(0, 1, stretched[cell]) * (1 - Math.min(1, 2 * fold[cell]));
        // Densities of 2.8 for the crust and 3.3 for the rock below. The rest is what floats next to it: ocean crust and water.
        // Volcanoes stand on top of that.
        return 0.15 * thickness - 0.12 * OCEAN_CRUST - 0.7 * 4.5 + 1.5 * fire[cell];
    }
}
