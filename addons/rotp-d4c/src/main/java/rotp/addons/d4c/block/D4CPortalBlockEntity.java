package rotp.addons.d4c.block;

import java.util.UUID;

import javax.annotation.Nullable;

import rotp.addons.d4c.D4CAddon;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The destination of a portal to a dimension that has no portal block of
 * its own; empty on portals whose block names their destination.
 */
public final class D4CPortalBlockEntity extends BlockEntity {
    private static final String TARGET = "target";
    private static final String PULL_OWNER = "pull_owner";
    @Nullable
    private ResourceLocation target;
    @Nullable
    private UUID pullOwner;

    public D4CPortalBlockEntity(BlockPos position, BlockState state) {
        super(D4CAddon.PORTAL_TARGET.get(), position, state);
    }

    @Nullable
    public ResourceLocation target() {
        return target;
    }

    public void setTarget(@Nullable ResourceLocation target) {
        this.target = target;
        setChanged();
    }

    @Nullable
    public UUID pullOwner() {
        return pullOwner;
    }

    public void setPullOwner(@Nullable UUID pullOwner) {
        this.pullOwner = pullOwner;
        setChanged();
    }

    @Override
    protected void saveAdditional(
            CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (target != null) {
            tag.putString(TARGET, target.toString());
        }
        if (pullOwner != null) {
            tag.putUUID(PULL_OWNER, pullOwner);
        }
    }

    @Override
    protected void loadAdditional(
            CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        target = tag.contains(TARGET)
                ? ResourceLocation.tryParse(tag.getString(TARGET))
                : null;
        pullOwner = tag.hasUUID(PULL_OWNER) ? tag.getUUID(PULL_OWNER) : null;
    }
}
