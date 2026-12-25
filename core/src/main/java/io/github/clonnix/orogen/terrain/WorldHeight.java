package io.github.clonnix.orogen.terrain;

/** Minecraft can only use heights that exist as a dimension type, so there is a fixed list. */
public enum WorldHeight {
    NORMAL(320),
    TALL(640),
    VERY_TALL(1024),
    EXTREME(2032);

    public static final int BOTTOM = -64;

    public final int top;

    WorldHeight(int top) {
        this.top = top;
    }
}
