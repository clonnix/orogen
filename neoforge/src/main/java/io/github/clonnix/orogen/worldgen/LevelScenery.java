package io.github.clonnix.orogen.worldgen;

import io.github.clonnix.orogen.nature.Material;
import io.github.clonnix.orogen.nature.Scenery;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.Heightmap;

/** The chunk that is being generated, and the ones around it. */
final class LevelScenery implements Scenery {
    private static final Direction.Axis[] AXES = {Direction.Axis.X, Direction.Axis.Y, Direction.Axis.Z};

    private final WorldGenLevel level;
    private final BlockPos.MutableBlockPos place = new BlockPos.MutableBlockPos();

    LevelScenery(WorldGenLevel level) {
        this.level = level;
    }

    private BlockState state(int x, int y, int z) {
        return level.getBlockState(place.set(x, y, z));
    }

    @Override
    public int surface(int x, int z) {
        // This one stays as it was before anything was planted.
        return level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z);
    }

    @Override
    public Soil soil(int x, int z) {
        int y = this.surface(x, z);

        if (!this.state(x, y, z).getFluidState().isEmpty()) {
            return Soil.NONE;
        }

        BlockState below = this.state(x, y - 1, z);

        if (below.is(BlockTags.DIRT) || below.is(Blocks.SNOW_BLOCK)) {
            return Soil.EARTH;
        }

        if (below.is(BlockTags.SAND)) {
            return Soil.SAND;
        }

        return below.is(Blocks.GRAVEL) ? Soil.GRAVEL : below.is(BlockTags.BASE_STONE_OVERWORLD) ? Soil.ROCK : Soil.NONE;
    }

    @Override
    public boolean isFree(int x, int y, int z) {
        BlockState state = this.state(x, y, z);
        return state.isAir() || state.canBeReplaced() && state.getFluidState().isEmpty();
    }

    @Override
    public boolean isFreeForWood(int x, int y, int z) {
        return this.isFree(x, y, z) || this.state(x, y, z).is(BlockTags.LEAVES);
    }

    @Override
    public boolean isLog(int x, int y, int z) {
        return this.state(x, y, z).is(BlockTags.LOGS);
    }

    @Override
    public boolean isWild(int x, int z) {
        return OwnNature.isWild(level.getBiome(place.set(x, this.surface(x, z), z)));
    }

    @Override
    public void place(int x, int y, int z, Material material, int axis) {
        BlockState state = MaterialBlocks.state(material);

        // Plants need the right ground, and reeds need water next to them.
        if (!state.canSurvive(level, place.set(x, y, z))) {
            return;
        }

        if (material.isTall()) {
            if (this.isFree(x, y + 1, z)) {
                this.set(x, y, z, state);
                this.set(x, y + 1, z, state.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER));
            }

            return;
        }

        this.set(x, y, z, state.hasProperty(RotatedPillarBlock.AXIS) ? state.setValue(RotatedPillarBlock.AXIS, AXES[axis]) : state);
    }

    @Override
    public void placeLeaves(int x, int y, int z, Material material, int distance) {
        this.set(x, y, z, MaterialBlocks.state(material).setValue(LeavesBlock.DISTANCE, distance));
    }

    private void set(int x, int y, int z, BlockState state) {
        place.set(x, y, z);

        if (level.ensureCanWrite(place)) {
            level.setBlock(place, state, Block.UPDATE_CLIENTS);
        }
    }
}
