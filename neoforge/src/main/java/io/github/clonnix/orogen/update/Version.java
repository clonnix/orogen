package io.github.clonnix.orogen.update;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * For example 0.3.12. The number in the middle goes up when the same seed gives other terrain, the last one with every build.
 */
public record Version(int major, int terrain, int build) implements Comparable<Version> {
    private static final Pattern NUMBERS = Pattern.compile("(\\d{1,8})\\.(\\d{1,8})\\.(\\d{1,8})");
    private static final Pattern FILE = Pattern.compile("orogen-neoforge-([\\d.]+)-mc1\\.21\\.1\\.jar");

    public static Optional<Version> read(String text) {
        Matcher matcher = NUMBERS.matcher(text);

        if (!matcher.matches()) {
            return Optional.empty();
        }

        return Optional.of(new Version(Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2)),
                Integer.parseInt(matcher.group(3))));
    }

    /** The version of a mod file, or nothing if it is another mod or for another version of the game. */
    public static Optional<Version> ofFile(String name) {
        Matcher matcher = FILE.matcher(name);
        return matcher.matches() ? read(matcher.group(1)) : Optional.empty();
    }

    public String fileName() {
        return "orogen-neoforge-" + this + "-mc1.21.1.jar";
    }

    public boolean hasSameTerrain(Version other) {
        return major == other.major && terrain == other.terrain;
    }

    @Override
    public int compareTo(Version other) {
        int difference = Integer.compare(major, other.major);
        difference = difference != 0 ? difference : Integer.compare(terrain, other.terrain);
        return difference != 0 ? difference : Integer.compare(build, other.build);
    }

    @Override
    public String toString() {
        return major + "." + terrain + "." + build;
    }
}
