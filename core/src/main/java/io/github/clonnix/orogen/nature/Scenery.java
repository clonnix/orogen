package io.github.clonnix.orogen.nature;

/** The part of a world that is being planted. */
public interface Scenery {
    enum Soil { EARTH, SAND, GRAVEL, ROCK, NONE }

    /** The first free block above the ground, without trees. */
    int surface(int x, int z);

    /** What is right below the surface, or NONE if nothing can stand there, for example in water. */
    Soil soil(int x, int z);

    /** Whether there is only air, or something small like grass. */
    boolean isFree(int x, int y, int z);

    /** Like {@link #isFree}, but wood may also grow through leaves. */
    boolean isFreeForWood(int x, int y, int z);

    boolean isLog(int x, int y, int z);

    /** Whether Orogen decides what grows here. Biomes of other mods bring their own trees. */
    boolean isWild(int x, int z);

    /** @param axis 0 for logs that lie from west to east, 1 for upright ones, 2 for north to south */
    void place(int x, int y, int z, Material material, int axis);

    /** @param distance how many blocks away the closest log is, from 1 to 6 */
    void placeLeaves(int x, int y, int z, Material material, int distance);
}
