package rotp.addons.twoh.client.overwrite.fx.preview;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.overwrite.area.AreaChanges;

/**
 * The blocks around a place as they were when it was looked at, or as they would be after the write, for one thread that is
 * not the render thread. Light and biomes are the level's own, which it lets its chunk builders read from any thread too.
 */
final class PreviewView implements BlockAndTintGetter {
    private final ClientLevel level;
    private final Long2ObjectMap<PalettedContainer<BlockState>> sections;
    private final Long2ObjectMap<ModelData> modelData;
    private final @Nullable AreaChanges changes;
    private long sectionKey = Long.MIN_VALUE;
    private @Nullable PalettedContainer<BlockState> section;

    /** @param changes what is written already in this view; null for the blocks as they are */
    PreviewView(ClientLevel level, Long2ObjectMap<PalettedContainer<BlockState>> sections, Long2ObjectMap<ModelData> modelData,
            @Nullable AreaChanges changes) {
        this.level = level;
        this.sections = sections;
        this.modelData = modelData;
        this.changes = changes;
    }

    @Override
    public BlockState getBlockState(BlockPos pos) {
        int x = pos.getX();
        int y = pos.getY();
        int z = pos.getZ();
        if (changes != null) {
            var pair = changes.at(x, y, z);
            if (pair != null) return pair.then();
        }
        long key = SectionPos.asLong(SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(y),
                SectionPos.blockToSectionCoord(z));
        if (key != sectionKey) {
            sectionKey = key;
            section = sections.get(key);
        }
        return section == null ? Blocks.AIR.defaultBlockState()
                : section.get(SectionPos.sectionRelative(x), SectionPos.sectionRelative(y), SectionPos.sectionRelative(z));
    }

    @Override
    public FluidState getFluidState(BlockPos pos) {
        return getBlockState(pos).getFluidState();
    }

    @Override
    public @Nullable BlockEntity getBlockEntity(BlockPos pos) {
        return null;
    }

    @Override
    public ModelData getModelData(BlockPos pos) {
        var known = changes == null ? modelData.get(pos.asLong()) : null;
        return known == null ? ModelData.EMPTY : known;
    }

    @Override
    public float getShade(Direction direction, boolean shade) {
        return level.getShade(direction, shade);
    }

    @Override
    public float getShade(float normalX, float normalY, float normalZ, boolean shade) {
        return level.getShade(normalX, normalY, normalZ, shade);
    }

    @Override
    public LevelLightEngine getLightEngine() {
        return level.getLightEngine();
    }

    @Override
    public int getBlockTint(BlockPos pos, ColorResolver resolver) {
        return level.getBlockTint(pos, resolver);
    }

    @Override
    public int getHeight() {
        return level.getHeight();
    }

    @Override
    public int getMinBuildHeight() {
        return level.getMinBuildHeight();
    }
}
