package io.github.clonnix.orogen.nature;

/** Trees by the real ones they are modeled after. Minecraft has fewer kinds of wood, so some share theirs. */
public enum TreeKind {
    /** Narrow and dense, high in the mountains. */
    FIR(Material.SPRUCE_LOG, Material.SPRUCE_LEAVES, 9, 24, 3),
    /** The tallest one of cold forests, with branches that hang down in tiers. */
    SPRUCE(Material.SPRUCE_LOG, Material.SPRUCE_LEAVES, 14, 36, 5),
    /** A bare, bent trunk with a few flat tufts on top. Stands where it is dry or rocky. */
    PINE(Material.SPRUCE_LOG, Material.SPRUCE_LEAVES, 10, 25, 6),
    /** What is left of a spruce at the tree line, pressed to the ground by wind and snow. */
    DWARF(Material.SPRUCE_LOG, Material.SPRUCE_LEAVES, 1, 3, 3),
    OAK(Material.OAK_LOG, Material.OAK_LEAVES, 8, 16, 7),
    /** Very old, wide and with a thick trunk. Stands alone or in few places in a forest. */
    OLD_OAK(Material.OAK_LOG, Material.OAK_LEAVES, 14, 22, 12),
    BEECH(Material.DARK_OAK_LOG, Material.DARK_OAK_LEAVES, 14, 27, 7),
    BIRCH(Material.BIRCH_LOG, Material.BIRCH_LEAVES, 9, 19, 4),
    /** Hangs over rivers and lakes. */
    WILLOW(Material.OAK_LOG, Material.OAK_LEAVES, 7, 13, 8),
    /** A narrow column, in warm and dry land. */
    CYPRESS(Material.DARK_OAK_LOG, Material.SPRUCE_LEAVES, 8, 18, 2),
    ACACIA(Material.ACACIA_LOG, Material.ACACIA_LEAVES, 6, 12, 8),
    /** Far above the rest of a jungle, with roots like walls. */
    KAPOK(Material.JUNGLE_LOG, Material.JUNGLE_LEAVES, 24, 42, 11),
    JUNGLE(Material.JUNGLE_LOG, Material.JUNGLE_LEAVES, 8, 18, 6),
    PALM(Material.JUNGLE_LOG, Material.JUNGLE_LEAVES, 7, 13, 6),
    BUSH(Material.OAK_LOG, Material.OAK_LEAVES, 1, 2, 2),
    /** Only a trunk with broken branches. */
    DEAD(Material.DEAD_LOG, Material.SPRUCE_LEAVES, 6, 18, 4);

    final Material log;
    final Material leaves;
    final int lowest;
    final int highest;
    /** Blocks from the trunk to the end of the crown, at most. */
    final int reach;

    TreeKind(Material log, Material leaves, int lowest, int highest, int reach) {
        this.log = log;
        this.leaves = leaves;
        this.lowest = lowest;
        this.highest = highest;
        this.reach = reach;
    }
}
