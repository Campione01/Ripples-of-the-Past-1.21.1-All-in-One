package rotp.addons.stickyfingers.blockentity;

import java.util.UUID;

import javax.annotation.Nullable;

import rotp.addons.stickyfingers.StickyFingersAddon;
import rotp.addons.stickyfingers.block.StickyFingersZipperBlock;
import rotp.addons.stickyfingers.state.ZipperCloseReason;
import rotp.addons.stickyfingers.state.ZipperLeaseData;
import rotp.addons.stickyfingers.state.ZipperLeaseRecord;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Clearable;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;

public final class StickyFingersZipperBlockEntity
        extends BlockEntity implements Clearable {
    private static final String LEASE_ID_TAG = "LeaseId";
    private static final String OWNER_ID_TAG = "OwnerId";
    private static final String DIMENSION_TAG = "Dimension";
    private static final String CREATED_AT_TAG = "CreatedAt";
    private static final String EXPIRES_AT_TAG = "ExpiresAt";
    private static final String ORIGINAL_STATE_TAG = "OriginalState";
    private static final String ORIGINAL_BLOCK_ENTITY_TAG =
            "OriginalBlockEntity";
    // 1.16 kept the wall block and drew the zipper in the free cell in
    // front of it; here the zipper replaces the block, so the client
    // draws the replaced block's model in its place.
    public static final ModelProperty<BlockState> SHOWN_BLOCK =
            new ModelProperty<>();

    @Nullable
    private UUID leaseId;
    @Nullable
    private UUID ownerId;
    @Nullable
    private ResourceLocation dimension;
    private long createdAt;
    private long expiresAt;
    @Nullable
    private CompoundTag originalState;
    @Nullable
    private CompoundTag originalBlockEntity;
    @Nullable
    private BlockState shownBlock;
    private int reconciliationDelay;

    public StickyFingersZipperBlockEntity(
            BlockPos position, BlockState state) {
        super(
                StickyFingersAddon.STICKY_FINGERS_ZIPPER_BLOCK_ENTITY
                        .get(),
                position,
                state);
    }

    public void initialize(ZipperLeaseRecord record) {
        leaseId = record.leaseId();
        ownerId = record.ownerId();
        dimension = record.dimension();
        createdAt = record.createdAt();
        expiresAt = record.expiresAt();
        originalState = record.originalState();
        originalBlockEntity = record.originalBlockEntity();
        shownBlock = decodeShownBlock(originalState);
        reconciliationDelay = 20;
        setChanged();
    }

    // The replaced block for the chunk to draw, null when it has no
    // block model of its own.
    @Nullable
    public BlockState getShownBlock() {
        return shownAs(RenderShape.MODEL);
    }

    // The replaced block when no chunk draws it, as a shulker box.
    @Nullable
    public BlockState getShownSingleBlock() {
        return shownAs(RenderShape.ENTITYBLOCK_ANIMATED);
    }

    @Nullable
    private BlockState shownAs(RenderShape shape) {
        return shownBlock != null
                        && shownBlock.getRenderShape() == shape
                ? shownBlock
                : null;
    }

    /**
     * The replaced block, to ask for its shape. Null where the zipper
     * counts as a whole cube: until the data is there, and for a block
     * whose shape hangs on its own block entity, which is not there now.
     * Both sides.
     */
    @Nullable
    public BlockState getShapedBlock() {
        return shownBlock != null
                        && shownBlock.hasBlockEntity()
                        && shownBlock.getBlock().hasDynamicShape()
                ? null
                : shownBlock;
    }

    @Override
    public ModelData getModelData() {
        BlockState shown = getShownBlock();
        return shown == null
                ? ModelData.EMPTY
                : ModelData.of(SHOWN_BLOCK, shown);
    }

    /** For whoever replaces a block without a drop, as /setblock does: what was in it is gone with it. */
    @Override
    public void clearContent() {
        originalBlockEntity = null;
        setChanged();
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        if (originalState != null) {
            tag.put(ORIGINAL_STATE_TAG, originalState.copy());
        }
        return tag;
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Nullable
    public UUID getLeaseId() {
        return leaseId;
    }

    // Asked every tick, so not what is in the block: a lease never
    // changes that.
    public boolean matches(ZipperLeaseRecord record) {
        return leaseId != null
                && leaseId.equals(record.leaseId())
                && dimension != null
                && dimension.equals(record.dimension())
                && worldPosition.equals(record.position());
    }

    @Nullable
    public ZipperLeaseRecord toRecoveryRecord(
            ResourceLocation currentDimension, long gameTime) {
        if (leaseId == null
                || ownerId == null
                || dimension == null
                || !dimension.equals(currentDimension)
                || originalState == null
                || originalState.isEmpty()
                || expiresAt < createdAt) {
            return null;
        }
        boolean open = getBlockState().hasProperty(
                        StickyFingersZipperBlock.OPEN)
                && getBlockState().getValue(
                        StickyFingersZipperBlock.OPEN);
        return new ZipperLeaseRecord(
                leaseId,
                ownerId,
                dimension,
                worldPosition.immutable(),
                createdAt,
                expiresAt,
                open,
                originalState,
                originalBlockEntity,
                ZipperCloseReason.ORPHAN_RECOVERY,
                gameTime,
                null);
    }

    public static void serverTick(
            Level level,
            BlockPos position,
            BlockState state,
            StickyFingersZipperBlockEntity blockEntity) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        if (blockEntity.reconciliationDelay > 0) {
            blockEntity.reconciliationDelay--;
            return;
        }
        blockEntity.reconciliationDelay = 20;
        ZipperLeaseData.get(serverLevel)
                .reconcileBlockEntity(serverLevel, blockEntity);
    }

    @Override
    protected void saveAdditional(
            CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (leaseId != null) {
            tag.putUUID(LEASE_ID_TAG, leaseId);
        }
        if (ownerId != null) {
            tag.putUUID(OWNER_ID_TAG, ownerId);
        }
        if (dimension != null) {
            tag.putString(DIMENSION_TAG, dimension.toString());
        }
        tag.putLong(CREATED_AT_TAG, createdAt);
        tag.putLong(EXPIRES_AT_TAG, expiresAt);
        if (originalState != null) {
            tag.put(ORIGINAL_STATE_TAG, originalState.copy());
        }
        if (originalBlockEntity != null) {
            tag.put(
                    ORIGINAL_BLOCK_ENTITY_TAG,
                    originalBlockEntity.copy());
        }
    }

    @Override
    protected void loadAdditional(
            CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        leaseId = tag.hasUUID(LEASE_ID_TAG)
                ? tag.getUUID(LEASE_ID_TAG)
                : null;
        ownerId = tag.hasUUID(OWNER_ID_TAG)
                ? tag.getUUID(OWNER_ID_TAG)
                : null;
        dimension = tag.contains(DIMENSION_TAG)
                ? ResourceLocation.tryParse(
                        tag.getString(DIMENSION_TAG))
                : null;
        createdAt = tag.getLong(CREATED_AT_TAG);
        expiresAt = tag.getLong(EXPIRES_AT_TAG);
        originalState = tag.contains(ORIGINAL_STATE_TAG)
                ? tag.getCompound(ORIGINAL_STATE_TAG).copy()
                : null;
        originalBlockEntity =
                tag.contains(ORIGINAL_BLOCK_ENTITY_TAG)
                        ? tag.getCompound(
                                        ORIGINAL_BLOCK_ENTITY_TAG)
                                .copy()
                        : null;
        shownBlock = decodeShownBlock(originalState);
        reconciliationDelay = 0;
    }

    // A new zipper's block update reaches the client before this data;
    // redraw its section once the replaced block is known.
    @Override
    public void onDataPacket(
            Connection connection,
            ClientboundBlockEntityDataPacket packet,
            HolderLookup.Provider registries) {
        super.onDataPacket(connection, packet, registries);
        if (level != null) {
            requestModelDataUpdate();
            level.sendBlockUpdated(
                    worldPosition,
                    getBlockState(),
                    getBlockState(),
                    Block.UPDATE_IMMEDIATE);
        }
    }

    @Nullable
    private static BlockState decodeShownBlock(
            @Nullable CompoundTag tag) {
        if (tag == null || tag.isEmpty()) {
            return null;
        }
        BlockState state = NbtUtils.readBlockState(
                BuiltInRegistries.BLOCK.asLookup(), tag);
        return state.isAir()
                        || state.getBlock()
                                instanceof StickyFingersZipperBlock
                ? null
                : state;
    }
}
