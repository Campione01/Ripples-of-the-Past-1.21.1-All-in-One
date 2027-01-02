package rotp.addons.killerqueenlion.state;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.util.INBTSerializable;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.killerqueenlion.network.KillerQueenStateSyncPayload;
import rotp.core.api.history.BodyTraces;

public final class KillerQueenState
        implements INBTSerializable<CompoundTag>, BodyTraces {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final int SERIALIZATION_VERSION = 5;

    private static final String VERSION_TAG = "Version";
    private static final String PRIMARY_TARGET_TAG = "PrimaryTarget";
    private static final String PRIMARY_DIMENSION_TAG = "PrimaryDimension";
    private static final String BLOCK_TARGET_TAG = "BlockTarget";
    private static final String BLOCK_DIMENSION_TAG = "BlockDimension";
    private static final String SHEER_HEART_TAG = "SheerHeart";
    private static final String SHEER_HEART_DIMENSION_TAG =
            "SheerHeartDimension";
    private static final String BUBBLE_BLOCK_MARKS_TAG =
            "BubbleBlockMarks";
    private static final String BUBBLE_BLOCK_DIMENSION_TAG =
            "BubbleBlockDimension";
    // R773 BTD-Q (owner G3): Part 8's Killer Queen has no Bites the Dust; a save from before keeps these keys
    private static final List<String> REMOVED_BITES_THE_DUST_TAGS = List.of(
            "BtdMarked",
            "BtdArmed",
            "BtdVictim",
            "BtdVictimDimension",
            "BtdMarkerTime",
            "BtdMarkerGameTime",
            "BtdMarkerDimension",
            "BtdMarkerEpoch",
            "BtdPlayerSnapshots",
            "BtdTimeStop",
            "BtdAwakened");
    // 1.16 LivingData kept no timestamps in NBT: a mark restored from a save never expires
    private static final long NO_PLACING_TIME = -1L;

    @Nullable
    private UUID primaryTargetUuid;
    @Nullable
    private ResourceLocation primaryTargetDimension;
    @Nullable
    private BlockPos blockBombPos;
    @Nullable
    private ResourceLocation blockBombDimension;
    @Nullable
    private UUID sheerHeartUuid;
    @Nullable
    private ResourceLocation sheerHeartDimension;
    private final Map<BlockPos, Long> bubbleBlockMarks =
            new LinkedHashMap<>();
    @Nullable
    private ResourceLocation bubbleBlockDimension;

    public boolean hasPrimaryBomb() {
        return primaryTargetUuid != null
                && primaryTargetDimension != null;
    }

    @Nullable
    public UUID primaryTargetUuid() {
        return primaryTargetUuid;
    }

    @Nullable
    public ResourceLocation primaryTargetDimension() {
        return primaryTargetDimension;
    }

    public boolean hasBlockBomb() {
        return blockBombPos != null
                && blockBombDimension != null;
    }

    @Nullable
    public BlockPos blockBombPos() {
        return blockBombPos;
    }

    @Nullable
    public ResourceLocation blockBombDimension() {
        return blockBombDimension;
    }

    public boolean hasSheerHeart() {
        return sheerHeartUuid != null
                && sheerHeartDimension != null;
    }

    @Nullable
    public UUID sheerHeartUuid() {
        return sheerHeartUuid;
    }

    @Nullable
    public ResourceLocation sheerHeartDimension() {
        return sheerHeartDimension;
    }

    public boolean setPrimaryBomb(
            UUID targetUuid, ResourceLocation dimension) {
        if (targetUuid == null || dimension == null) {
            return clearPrimaryBomb();
        }
        boolean changed = !targetUuid.equals(primaryTargetUuid)
                || !dimension.equals(primaryTargetDimension);
        primaryTargetUuid = targetUuid;
        primaryTargetDimension = dimension;
        return changed;
    }

    public boolean clearPrimaryBomb() {
        boolean changed = primaryTargetUuid != null
                || primaryTargetDimension != null;
        primaryTargetUuid = null;
        primaryTargetDimension = null;
        return changed;
    }

    public boolean setBlockBomb(
            BlockPos position, ResourceLocation dimension) {
        if (position == null || dimension == null) {
            return clearBlockBomb();
        }
        BlockPos immutable = position.immutable();
        boolean changed = !immutable.equals(blockBombPos)
                || !dimension.equals(blockBombDimension);
        blockBombPos = immutable;
        blockBombDimension = dimension;
        return changed;
    }

    public boolean clearBlockBomb() {
        boolean changed = blockBombPos != null
                || blockBombDimension != null;
        blockBombPos = null;
        blockBombDimension = null;
        return changed;
    }

    public boolean setSheerHeart(
            UUID entityUuid, ResourceLocation dimension) {
        if (entityUuid == null || dimension == null) {
            return clearSheerHeart();
        }
        boolean changed = !entityUuid.equals(sheerHeartUuid)
                || !dimension.equals(sheerHeartDimension);
        sheerHeartUuid = entityUuid;
        sheerHeartDimension = dimension;
        return changed;
    }

    public boolean clearSheerHeart() {
        boolean changed = sheerHeartUuid != null
                || sheerHeartDimension != null;
        sheerHeartUuid = null;
        sheerHeartDimension = null;
        return changed;
    }

    public List<BlockPos> bubbleBlockMarks() {
        return bubbleBlockMarks.keySet().stream()
                .sorted(Comparator.comparingLong(BlockPos::asLong))
                .toList();
    }

    @Nullable
    public ResourceLocation bubbleBlockDimension() {
        return bubbleBlockDimension;
    }

    public boolean addBubbleBlockMark(
            BlockPos position,
            long placedAt,
            ResourceLocation dimension) {
        return placedAt >= 0L
                && putBubbleBlockMark(position, placedAt, dimension);
    }

    private boolean putBubbleBlockMark(
            BlockPos position,
            long placedAt,
            ResourceLocation dimension) {
        if (position == null || dimension == null) {
            return false;
        }
        boolean changed = false;
        if (bubbleBlockDimension != null
                && !bubbleBlockDimension.equals(dimension)) {
            changed = clearBubbleBlockMarks();
        }
        bubbleBlockDimension = dimension;
        Long previous = bubbleBlockMarks.put(
                position.immutable(), placedAt);
        return previous == null || previous != placedAt || changed;
    }

    /** 1.16 LivingData.cleanupExpiredMarks, which ran only when a mark was placed. */
    public boolean purgeExpiredBubbleBlockMarks(
            long currentTime, long lifetime) {
        boolean changed = bubbleBlockMarks.entrySet().removeIf(
                entry -> entry.getValue() != NO_PLACING_TIME
                        && currentTime - entry.getValue() > lifetime);
        if (changed && bubbleBlockMarks.isEmpty()) {
            bubbleBlockDimension = null;
        }
        return changed;
    }

    public boolean removeBubbleBlockMarks(Predicate<BlockPos> which) {
        boolean changed = bubbleBlockMarks.keySet().removeIf(which);
        if (changed && bubbleBlockMarks.isEmpty()) {
            bubbleBlockDimension = null;
        }
        return changed;
    }

    public boolean clearBubbleBlockMarks() {
        boolean changed = !bubbleBlockMarks.isEmpty()
                || bubbleBlockDimension != null;
        bubbleBlockMarks.clear();
        bubbleBlockDimension = null;
        return changed;
    }

    /** What a logout or a dimension change drops; the primary bomb, the bubble block marks and Sheer Heart Attack stay. */
    public boolean clearSessionState() {
        return clearBlockBomb();
    }

    public boolean clearOperationalState() {
        boolean changed = clearPrimaryBomb();
        changed = clearSessionState() || changed;
        changed = clearSheerHeart() || changed;
        return clearBubbleBlockMarks() || changed;
    }

    public boolean clearAll() {
        return clearOperationalState();
    }

    public void applyClientSnapshot(
            @Nullable UUID newPrimaryTarget,
            @Nullable ResourceLocation newPrimaryDimension,
            @Nullable BlockPos newBlockBombPos,
            @Nullable ResourceLocation newBlockBombDimension,
            List<BlockPos> newBubbleBlockMarks,
            @Nullable ResourceLocation newBubbleBlockDimension,
            @Nullable UUID newSheerHeartUuid,
            @Nullable ResourceLocation newSheerHeartDimension) {
        clearAll();
        if (newPrimaryTarget != null
                && newPrimaryDimension != null) {
            setPrimaryBomb(
                    newPrimaryTarget, newPrimaryDimension);
        }
        if (newBlockBombPos != null
                && newBlockBombDimension != null) {
            setBlockBomb(
                    newBlockBombPos, newBlockBombDimension);
        }
        if (newBubbleBlockDimension != null
                && newBubbleBlockMarks != null) {
            for (BlockPos mark : newBubbleBlockMarks) {
                addBubbleBlockMark(
                        mark, 0L, newBubbleBlockDimension);
            }
        }
        if (newSheerHeartUuid != null
                && newSheerHeartDimension != null) {
            setSheerHeart(
                    newSheerHeartUuid, newSheerHeartDimension);
        }
    }

    // a rewind removes this without a packet, and the clients' copy would stay; only a player's is ever sent
    @Override
    public void onBodyPutBack(LivingEntity body) {
        if (body instanceof Player player) {
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(
                    player, KillerQueenStateSyncPayload.from(player, new KillerQueenState()));
        }
    }

    @Override
    public CompoundTag serializeNBT(
            HolderLookup.Provider provider) {
        CompoundTag tag = new CompoundTag();
        tag.putInt(VERSION_TAG, SERIALIZATION_VERSION);
        if (hasPrimaryBomb()) {
            tag.putUUID(PRIMARY_TARGET_TAG, primaryTargetUuid);
            tag.putString(
                    PRIMARY_DIMENSION_TAG,
                    primaryTargetDimension.toString());
        }
        if (hasBlockBomb()) {
            tag.putLong(BLOCK_TARGET_TAG, blockBombPos.asLong());
            tag.putString(
                    BLOCK_DIMENSION_TAG,
                    blockBombDimension.toString());
        }
        if (hasSheerHeart()) {
            tag.putUUID(SHEER_HEART_TAG, sheerHeartUuid);
            tag.putString(
                    SHEER_HEART_DIMENSION_TAG,
                    sheerHeartDimension.toString());
        }
        if (!bubbleBlockMarks.isEmpty()
                && bubbleBlockDimension != null) {
            tag.putString(
                    BUBBLE_BLOCK_DIMENSION_TAG,
                    bubbleBlockDimension.toString());
            ListTag marks = new ListTag();
            for (BlockPos position : bubbleBlockMarks.keySet()) {
                CompoundTag mark = new CompoundTag();
                mark.putLong("Pos", position.asLong());
                marks.add(mark);
            }
            tag.put(BUBBLE_BLOCK_MARKS_TAG, marks);
        }
        return tag;
    }

    @Override
    public void deserializeNBT(
            HolderLookup.Provider provider, CompoundTag tag) {
        clearAll();
        int version = tag.getInt(VERSION_TAG);
        if (version < 1 || version > SERIALIZATION_VERSION) {
            return;
        }
        if (hasRemovedBitesTheDust(tag)) {
            LOGGER.info("Killer Queen (JoJolion): dropped the Bites the Dust fields of a saved state; "
                    + "Part 8's Killer Queen has no Bites the Dust");
        }

        ResourceLocation primaryDimension = parseLocation(
                tag.getString(PRIMARY_DIMENSION_TAG));
        if (tag.hasUUID(PRIMARY_TARGET_TAG)
                && primaryDimension != null) {
            setPrimaryBomb(
                    tag.getUUID(PRIMARY_TARGET_TAG),
                    primaryDimension);
        }

        if (version >= 2) {
            ResourceLocation blockDimension = parseLocation(
                    tag.getString(BLOCK_DIMENSION_TAG));
            if (tag.contains(BLOCK_TARGET_TAG)
                    && blockDimension != null) {
                setBlockBomb(
                        BlockPos.of(tag.getLong(BLOCK_TARGET_TAG)),
                        blockDimension);
            }
            ResourceLocation sheerHeartDimension = parseLocation(
                    tag.getString(SHEER_HEART_DIMENSION_TAG));
            if (tag.hasUUID(SHEER_HEART_TAG)
                    && sheerHeartDimension != null) {
                setSheerHeart(
                        tag.getUUID(SHEER_HEART_TAG),
                        sheerHeartDimension);
            }
        }

        if (version >= 5) {
            ResourceLocation bubbleDimension = parseLocation(
                    tag.getString(BUBBLE_BLOCK_DIMENSION_TAG));
            if (bubbleDimension != null
                    && tag.contains(
                            BUBBLE_BLOCK_MARKS_TAG,
                            Tag.TAG_LIST)) {
                ListTag marks = tag.getList(
                        BUBBLE_BLOCK_MARKS_TAG,
                        Tag.TAG_COMPOUND);
                for (int index = 0; index < marks.size(); index++) {
                    CompoundTag mark = marks.getCompound(index);
                    putBubbleBlockMark(
                            BlockPos.of(mark.getLong("Pos")),
                            NO_PLACING_TIME,
                            bubbleDimension);
                }
            }
        }
    }

    public static boolean hasRemovedBitesTheDust(CompoundTag tag) {
        for (String key : REMOVED_BITES_THE_DUST_TAGS) {
            if (tag.contains(key)) {
                return true;
            }
        }
        return false;
    }

    @Nullable
    private static ResourceLocation parseLocation(String value) {
        return value == null || value.isBlank()
                ? null
                : ResourceLocation.tryParse(value);
    }
}
