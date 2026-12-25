package io.github.clonnix.orogen.nature;

/** What nature is made of. The part for Minecraft knows which block belongs to each one. */
public enum Material {
    OAK_LOG, BIRCH_LOG, SPRUCE_LOG, DARK_OAK_LOG, ACACIA_LOG, JUNGLE_LOG, DEAD_LOG,
    OAK_LEAVES, BIRCH_LEAVES, SPRUCE_LEAVES, DARK_OAK_LEAVES, ACACIA_LEAVES, JUNGLE_LEAVES,
    STONE, ANDESITE, GRANITE, DIORITE, TUFF, CALCITE, BASALT, SANDSTONE, TERRACOTTA, COBBLESTONE, MOSSY_COBBLESTONE, GRAVEL,
    PODZOL, COARSE_DIRT, MOSS, MOSS_CARPET, BROWN_MUSHROOM, FERN, LARGE_FERN, GRASS, TALL_GRASS, REEDS, DEAD_BUSH, AZALEA,
    POPPY, OXEYE_DAISY, CORNFLOWER, AZURE_BLUET, ALLIUM, LILY_OF_THE_VALLEY, DANDELION, LILY_PAD, MUD, CLAY;

    public boolean isLog() {
        return ordinal() <= DEAD_LOG.ordinal();
    }

    /** Plants that are two blocks high. */
    public boolean isTall() {
        return this == LARGE_FERN || this == TALL_GRASS;
    }

    public boolean isLeaves() {
        return ordinal() >= OAK_LEAVES.ordinal() && ordinal() <= JUNGLE_LEAVES.ordinal();
    }
}
