package rotp.addons.tusk.state;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import org.slf4j.Logger;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.piston.PistonHeadBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import rotp.core.api.history.BlockCopy;
import rotp.core.api.history.BlockRestore;
import rotp.core.api.history.ProofItems;
import rotp.core.api.history.WorldCopies;
import rotp.core.api.rollback.AtomicRollbackJournal;
import rotp.core.subsystems.history.copy.Halves;
import rotp.core.util.functions.JojoModUtil;
import rotp.core.util.mod.LogOnce;

/**
 * The blocks Open Space took out of a dimension, each put back after {@link #OPEN_TICKS}. Replaces 1.16's block swapper
 * entity: the blocks are saved with the world with everything in them, nothing drops, no chunk is forced, a block is not
 * put back while a living entity stands in it, and a space someone has filled again is given up: only what the block held
 * comes out there. A door or a bed goes and comes back in both its parts.
 */
public final class TuskOpenSpaceLeaseData extends SavedData {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final int OPEN_TICKS = 200;
    private static final int MAX_ENDED_LEASES = 1024;
    private static final String FILE_NAME = "rotp_t-open-space-leases";
    private static final String LEASES_TAG = "Leases";
    private static final int BLOCK_UPDATE_FLAGS =
            Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS | Block.UPDATE_KNOWN_SHAPE;
    private static final SavedData.Factory<TuskOpenSpaceLeaseData> FACTORY =
            new SavedData.Factory<>(TuskOpenSpaceLeaseData::new, TuskOpenSpaceLeaseData::load, null);

    private final Map<Long, Lease> leases = new HashMap<>();
    /** The last leases that ended, for a rewind of their place that brings the gap back. Not saved. */
    private final Deque<Ended> ended = new ArrayDeque<>();

    public static TuskOpenSpaceLeaseData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, FILE_NAME);
    }

    public static TuskOpenSpaceLeaseData load(CompoundTag tag, HolderLookup.Provider registries) {
        TuskOpenSpaceLeaseData data = new TuskOpenSpaceLeaseData();
        ListTag list = tag.getList(LEASES_TAG, Tag.TAG_COMPOUND);
        for (Tag entry : list) {
            if (entry instanceof CompoundTag leaseTag) {
                Lease lease = Lease.fromNbt(leaseTag, registries);
                if (lease != null) {
                    Lease existing = data.leases.get(lease.position().asLong());
                    if (existing == null || existing.createdAt() < lease.createdAt()) {
                        data.leases.put(lease.position().asLong(), lease);
                    }
                }
            }
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        leases.values().stream()
                .sorted(Comparator.comparingLong(lease -> lease.position().asLong()))
                .map(Lease::toNbt)
                .forEach(list::add);
        tag.put(LEASES_TAG, list);
        return tag;
    }

    public boolean canOpen(ServerLevel level, LivingEntity owner, BlockPos position) {
        return !takeWhole(level, owner, position).isEmpty();
    }

    /** The block with the part it breaks without; nothing if one of them has to stay. */
    private List<BlockCopy> takeWhole(ServerLevel level, LivingEntity owner, BlockPos position) {
        BlockCopy block = take(level, owner, position);
        if (block == null) {
            return List.of();
        }
        BlockPos otherPosition = Halves.otherPart(position, block.state());
        if (otherPosition == null
                || !position.equals(Halves.otherPart(otherPosition, level.getBlockState(otherPosition)))) {
            return List.of(block);
        }
        BlockCopy other = take(level, owner, otherPosition);
        if (other == null) {
            return List.of();
        }
        // a piston's head breaks its base as it goes
        return block.state().getBlock() instanceof PistonHeadBlock ? List.of(other, block) : List.of(block, other);
    }

    @Nullable
    private BlockCopy take(ServerLevel level, LivingEntity owner, BlockPos position) {
        if (leases.containsKey(position.asLong()) || !level.getWorldBorder().isWithinBounds(position)) {
            return null;
        }
        BlockState state = level.getBlockState(position);
        if (state.isAir() || state.is(Blocks.BEDROCK) || !state.getFluidState().isEmpty()
                || state.getDestroySpeed(level, position) < 0.0F
                || !JojoModUtil.breakingBlocksEnabled(level)
                || !JojoModUtil.canEntityDestroy(level, position, state, owner)) {
            return null;
        }
        BlockCopy copy = WorldCopies.takeBlock(level, position);
        return copy != null && copy.knowsContents() ? copy : null;
    }

    /** @return how many blocks are gone now: all of the passage, or none */
    public int open(ServerLevel level, LivingEntity owner, List<BlockPos> positions) {
        Map<BlockPos, BlockCopy> taken = new LinkedHashMap<>();
        for (BlockPos position : positions) {
            List<BlockCopy> whole = takeWhole(level, owner, position);
            if (whole.isEmpty()) {
                break;
            }
            whole.forEach(copy -> taken.put(copy.pos(), copy));
        }
        List<BlockCopy> blocks = List.copyOf(taken.values());
        List<BlockCopy> gap = blocks.stream()
                .map(copy -> BlockCopy.of(copy.pos(), Blocks.AIR.defaultBlockState(), null)).toList();
        if (blocks.isEmpty() || !exchange(level, blocks, gap)) {
            return 0;
        }
        long createdAt = level.getGameTime();
        for (BlockCopy copy : blocks) {
            leases.put(copy.pos().asLong(), new Lease(owner.getUUID(), copy, createdAt, createdAt + OPEN_TICKS,
                    NbtUtils.writeBlockState(copy.state())));
        }
        setDirty();
        return blocks.size();
    }

    public void tick(ServerLevel level) {
        long gameTime = level.getGameTime();
        for (Lease lease : new ArrayList<>(leases.values())) {
            // gone with its other part, or a block of a mod that is not installed now
            if (leases.get(lease.position().asLong()) != lease || lease.copy().state().isAir()) {
                continue;
            }
            List<Lease> whole = whole(lease);
            if (!whole.stream().allMatch(part -> isLoaded(level, part.position()))) {
                continue;
            }
            if (!whole.stream().allMatch(part -> isFree(level, part.position()))) {
                whole.forEach(part -> layContents(level, part.copy()));
            } else if (gameTime < lease.expiresAt() || !close(level, whole)) {
                continue;
            }
            for (Lease part : whole) {
                leases.remove(part.position().asLong());
                ended.addLast(new Ended(part, gameTime));
            }
            while (ended.size() > MAX_ENDED_LEASES) {
                ended.removeFirst();
            }
            setDirty();
        }
    }

    /**
     * After a rewind of a place: a passage that was opened since that moment is forgotten, for its blocks stand again, and
     * one that has closed since is open again for the time it had left then.
     */
    public void rewound(ServerLevel level, long moment, AABB region) {
        if (leases.values().removeIf(lease -> lease.createdAt() > moment && region.contains(lease.position().getCenter())
                && isLoaded(level, lease.position()) && !isFree(level, lease.position()))) {
            setDirty();
        }
        for (Iterator<Ended> last = ended.iterator(); last.hasNext();) {
            Ended one = last.next();
            Lease lease = one.lease();
            BlockPos position = lease.position();
            if (lease.createdAt() <= moment && moment <= one.endedAt() && region.contains(position.getCenter())
                    && !leases.containsKey(position.asLong()) && isLoaded(level, position) && isFree(level, position)) {
                leases.put(position.asLong(), lease.until(level.getGameTime() + lease.expiresAt() - moment));
                last.remove();
                setDirty();
            }
        }
    }

    public int activeCount() {
        return leases.size();
    }

    /** The lease with that of the part its block breaks without. */
    private List<Lease> whole(Lease lease) {
        BlockPos otherPosition = Halves.otherPart(lease.position(), lease.copy().state());
        Lease other = otherPosition != null ? leases.get(otherPosition.asLong()) : null;
        return other != null && lease.position().equals(Halves.otherPart(otherPosition, other.copy().state()))
                ? List.of(lease, other) : List.of(lease);
    }

    private static boolean close(ServerLevel level, List<Lease> whole) {
        List<BlockCopy> gap = new ArrayList<>();
        for (Lease part : whole) {
            if (!level.getEntitiesOfClass(LivingEntity.class, new AABB(part.position()), LivingEntity::isAlive).isEmpty()) {
                return false;
            }
            gap.add(WorldCopies.takeBlock(level, part.position()));
        }
        return exchange(level, gap, whole.stream().map(Lease::copy).toList());
    }

    /**
     * Puts blocks in the place of others, all or none. First all of them stand, then they get what they hold, and only
     * then their neighbours look: half a door would break.
     */
    private static boolean exchange(ServerLevel level, List<BlockCopy> out, List<BlockCopy> in) {
        for (BlockCopy copy : in) {
            BlockPos position = copy.pos();
            if (level.getBlockState(position) == copy.state()) {
                continue;
            }
            // else it spills what its copy holds
            level.removeBlockEntity(position);
            if (!level.setBlock(position, copy.state(), BLOCK_UPDATE_FLAGS)) {
                putBack(level, out);
                return false;
            }
        }
        putBack(level, in.stream().filter(copy -> copy.data() != null).map(copy -> settled(level, copy)).toList());
        for (BlockCopy copy : out) {
            BlockPos position = copy.pos();
            BlockState state = level.getBlockState(position);
            copy.state().updateIndirectNeighbourShapes(level, position, Block.UPDATE_CLIENTS);
            state.updateNeighbourShapes(level, position, Block.UPDATE_CLIENTS);
            state.updateIndirectNeighbourShapes(level, position, Block.UPDATE_CLIENTS);
        }
        return true;
    }

    /** The contents for the block as it stands: a hopper that gets a signal now has another state than it left in. */
    private static BlockCopy settled(ServerLevel level, BlockCopy copy) {
        BlockState state = level.getBlockState(copy.pos());
        return state != copy.state() && state.is(copy.state().getBlock())
                ? BlockCopy.of(copy.pos(), state, copy.data()) : copy;
    }

    /** Exactly as they were taken; what one of them held and does not take any more lies there. */
    private static void putBack(ServerLevel level, List<BlockCopy> copies) {
        if (copies.isEmpty()) {
            return;
        }
        BlockRestore restore = WorldCopies.prepareBlocks(level, copies, ProofItems.GO_BACK);
        AtomicRollbackJournal.Outcome outcome =
                AtomicRollbackJournal.apply(List.of(restore.asJournalEntry("open_space")));
        if (outcome.applied()) {
            restore.commit();
            return;
        }
        BlockCopy first = copies.getFirst();
        LogOnce.warn(LOGGER, first.state().getBlock(), "{} at {} did not get its content back; it lies there",
                first.state().getBlock(), first.pos(), outcome.failure());
        for (BlockCopy copy : copies) {
            WorldCopies.lay(level, copy.pos().getCenter(), copy.items(level.registryAccess(), ProofItems.GO_BACK));
        }
    }

    /** What stands there may be the block itself, put back by a rewind with what it held. */
    private static void layContents(ServerLevel level, BlockCopy copy) {
        BlockCopy now = WorldCopies.takeBlock(level, copy.pos());
        WorldCopies.lay(level, copy.pos().getCenter(),
                copy.itemsBeyond(now, level.registryAccess(), ProofItems.GO_BACK));
    }

    private static boolean isFree(ServerLevel level, BlockPos position) {
        return level.getBlockState(position).canBeReplaced();
    }

    private static boolean isLoaded(ServerLevel level, BlockPos position) {
        return level.getChunkSource().getChunkNow(position.getX() >> 4, position.getZ() >> 4) != null;
    }

    /** @param savedState as it is in the file: that of a block that is not installed now reads as air, and is kept */
    private record Lease(UUID ownerId, BlockCopy copy, long createdAt, long expiresAt, CompoundTag savedState) {
        private BlockPos position() {
            return copy.pos();
        }

        private Lease until(long tick) {
            return new Lease(ownerId, copy, createdAt, tick, savedState);
        }

        private CompoundTag toNbt() {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("OwnerId", ownerId);
            tag.putLong("Position", position().asLong());
            tag.putLong("CreatedAt", createdAt);
            tag.putLong("ExpiresAt", expiresAt);
            tag.put("OriginalState", savedState.copy());
            if (copy.data() != null) {
                tag.put("OriginalBlockEntity", copy.data().copy());
            }
            return tag;
        }

        @Nullable
        private static Lease fromNbt(CompoundTag tag, HolderLookup.Provider registries) {
            if (!tag.hasUUID("OwnerId") || !tag.contains("Position") || !tag.contains("CreatedAt")
                    || !tag.contains("ExpiresAt") || !tag.contains("OriginalState")) {
                return null;
            }
            long createdAt = tag.getLong("CreatedAt");
            long expiresAt = tag.getLong("ExpiresAt");
            if (expiresAt < createdAt) {
                return null;
            }
            CompoundTag savedState = tag.getCompound("OriginalState").copy();
            BlockState state = NbtUtils.readBlockState(registries.lookupOrThrow(Registries.BLOCK), savedState);
            CompoundTag data = tag.contains("OriginalBlockEntity") ? tag.getCompound("OriginalBlockEntity").copy() : null;
            return new Lease(tag.getUUID("OwnerId"), BlockCopy.of(BlockPos.of(tag.getLong("Position")), state, data),
                    createdAt, expiresAt, savedState);
        }
    }

    private record Ended(Lease lease, long endedAt) {}
}
