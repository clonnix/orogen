package io.github.clonnix.orogen.worldgen;

import io.github.clonnix.orogen.nature.Material;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** The block for every material. */
final class MaterialBlocks {
    private MaterialBlocks() {
    }

    static BlockState state(Material material) {
        return block(material).defaultBlockState();
    }

    private static Block block(Material material) {
        return switch (material) {
            case OAK_LOG -> Blocks.OAK_LOG;
            case BIRCH_LOG -> Blocks.BIRCH_LOG;
            case SPRUCE_LOG -> Blocks.SPRUCE_LOG;
            case DARK_OAK_LOG -> Blocks.DARK_OAK_LOG;
            case ACACIA_LOG -> Blocks.ACACIA_LOG;
            case JUNGLE_LOG -> Blocks.JUNGLE_LOG;
            case DEAD_LOG -> Blocks.STRIPPED_SPRUCE_LOG;
            case OAK_LEAVES -> Blocks.OAK_LEAVES;
            case BIRCH_LEAVES -> Blocks.BIRCH_LEAVES;
            case SPRUCE_LEAVES -> Blocks.SPRUCE_LEAVES;
            case DARK_OAK_LEAVES -> Blocks.DARK_OAK_LEAVES;
            case ACACIA_LEAVES -> Blocks.ACACIA_LEAVES;
            case JUNGLE_LEAVES -> Blocks.JUNGLE_LEAVES;
            case STONE -> Blocks.STONE;
            case ANDESITE -> Blocks.ANDESITE;
            case GRANITE -> Blocks.GRANITE;
            case DIORITE -> Blocks.DIORITE;
            case TUFF -> Blocks.TUFF;
            case CALCITE -> Blocks.CALCITE;
            case BASALT -> Blocks.SMOOTH_BASALT;
            case SANDSTONE -> Blocks.SANDSTONE;
            case TERRACOTTA -> Blocks.TERRACOTTA;
            case COBBLESTONE -> Blocks.COBBLESTONE;
            case MOSSY_COBBLESTONE -> Blocks.MOSSY_COBBLESTONE;
            case GRAVEL -> Blocks.GRAVEL;
            case PODZOL -> Blocks.PODZOL;
            case COARSE_DIRT -> Blocks.COARSE_DIRT;
            case MOSS -> Blocks.MOSS_BLOCK;
            case MOSS_CARPET -> Blocks.MOSS_CARPET;
            case BROWN_MUSHROOM -> Blocks.BROWN_MUSHROOM;
            case FERN -> Blocks.FERN;
            case LARGE_FERN -> Blocks.LARGE_FERN;
            case GRASS -> Blocks.SHORT_GRASS;
            case TALL_GRASS -> Blocks.TALL_GRASS;
            case REEDS -> Blocks.SUGAR_CANE;
            case DEAD_BUSH -> Blocks.DEAD_BUSH;
            case AZALEA -> Blocks.AZALEA;
            case POPPY -> Blocks.POPPY;
            case OXEYE_DAISY -> Blocks.OXEYE_DAISY;
            case CORNFLOWER -> Blocks.CORNFLOWER;
            case AZURE_BLUET -> Blocks.AZURE_BLUET;
            case ALLIUM -> Blocks.ALLIUM;
            case LILY_OF_THE_VALLEY -> Blocks.LILY_OF_THE_VALLEY;
            case DANDELION -> Blocks.DANDELION;
            case LILY_PAD -> Blocks.LILY_PAD;
            case MUD -> Blocks.MUD;
            case CLAY -> Blocks.CLAY;
        };
    }
}
