package io.github.clonnix.orogen.terrain;

/** The kinds of rock that decide what a landscape looks like. */
public enum Rock {
    /** Cooled slowly, deep below. Very hard, so it stands as high ridges and round domes. */
    GRANITE,
    /** Mud that was pressed and folded. It splits easily and wears down into soft slopes. */
    SLATE,
    /** From the floor of old seas. Rain dissolves it slowly, and in dry land it stands as cliffs. */
    LIMESTONE,
    /** Lava and ash, in hard and soft layers. */
    VOLCANIC,
    /** Sand of old deserts, in flat layers with a hard one on top. */
    SANDSTONE;
}
