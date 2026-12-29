package rotp.addons.thefool.sand;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.saveddata.SavedData;
import rotp.addons.thefool.TheFoolAddon;
import rotp.addons.thefool.TheFoolConfig;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.world.FinishedChunks;

/** The level's temporary sand blocks of walls and prisons (donor rotp_the_fool_constructs: Pos, Expire, Group). */
public final class SandConstructs extends SavedData {
    public static final String NAME = "rotp_the_fool_constructs";
    private static final SavedData.Factory<SandConstructs> FACTORY = new SavedData.Factory<>(SandConstructs::new, SandConstructs::load);
    private final Map<Long, Entry> blocks = new HashMap<>();

    public static SandConstructs get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    public int size() {
        return blocks.size();
    }

    public boolean isConstruct(BlockPos pos) {
        return blocks.containsKey(pos.asLong());
    }

    public List<BlockPos> groupPositions(UUID group) {
        List<BlockPos> out = new ArrayList<>();
        blocks.forEach((pos, entry) -> {
            if (group.equals(entry.group)) {
                out.add(BlockPos.of(pos));
            }
        });
        return out;
    }

    public boolean place(ServerLevel level, BlockPos pos, int durationTicks, UUID group) {
        return place(level, pos, durationTicks, group, null);
    }

    public boolean placeWall(ServerLevel level, BlockPos pos, int durationTicks, UUID group, UUID owner) {
        return place(level, pos, durationTicks, group, owner);
    }

    private boolean place(ServerLevel level, BlockPos pos, int durationTicks, UUID group, @Nullable UUID wallOwner) {
        if (blocks.size() >= TheFoolConfig.COMMON.maxConstructBlocksPerWorld.get()) {
            return false;
        }
        // the level's build limits in place of the donor's 1..254
        if (pos.getY() <= level.getMinBuildHeight() || pos.getY() >= level.getMaxBuildHeight() - 1) {
            return false;
        }
        if (!FinishedChunks.isReadyWithNeighbours(level, pos) || !level.getBlockState(pos).isAir()) {
            return false;
        }
        if (!level.setBlock(pos, TheFoolAddon.SAND_CONSTRUCT.get().defaultBlockState(), 3)) {
            return false;
        }
        blocks.put(pos.asLong(), new Entry(level.getGameTime() + durationTicks, group, wallOwner));
        setDirty();
        return true;
    }

    /**
     * Local correction: the donor dropped the records of an unloaded chunk here and left those blocks for good. A record whose
     * chunk is not loaded now expires at once and goes when its chunk loads; no chunk is loaded for it.
     */
    public void removeGroup(ServerLevel level, UUID group) {
        boolean changed = false;
        long now = level.getGameTime();
        var it = blocks.entrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            if (!group.equals(e.getValue().group)) {
                continue;
            }
            BlockPos pos = BlockPos.of(e.getKey());
            if (FinishedChunks.isReadyWithNeighbours(level, pos)) {
                clear(level, pos);
                it.remove();
            }
            else {
                e.getValue().expireTime = Math.min(e.getValue().expireTime, now);
            }
            changed = true;
        }
        if (changed) {
            setDirty();
        }
    }

    public void dispelWallsInRange(StandNullificationEvent.Others event) {
        ServerLevel level = event.getLevel();
        long now = level.getGameTime();
        Set<UUID> groups = new HashSet<>();
        blocks.forEach((key, entry) -> {
            if (entry.wallOwner == null || event.isCaster(entry.wallOwner) || now >= entry.expireTime) {
                return;
            }
            BlockPos pos = BlockPos.of(key);
            if (event.isInRange(pos) && FinishedChunks.isReadyWithNeighbours(level, pos)
                    && level.getBlockState(pos).is(TheFoolAddon.SAND_CONSTRUCT.get())) {
                groups.add(entry.group);
            }
        });
        groups.forEach(group -> removeGroup(level, group));
    }

    public void tick(ServerLevel level) {
        if (blocks.isEmpty()) {
            return;
        }
        long now = level.getGameTime();
        List<Long> remove = new ArrayList<>();
        for (var e : blocks.entrySet()) {
            BlockPos pos = BlockPos.of(e.getKey());
            if (!FinishedChunks.isReadyWithNeighbours(level, pos)) {
                continue;
            }
            // a block someone put in its place is theirs: the record goes, the block stays
            if (!level.getBlockState(pos).is(TheFoolAddon.SAND_CONSTRUCT.get())) {
                remove.add(e.getKey());
            }
            else if (now >= e.getValue().expireTime) {
                clear(level, pos);
                remove.add(e.getKey());
            }
        }
        if (!remove.isEmpty()) {
            remove.forEach(blocks::remove);
            setDirty();
        }
    }

    private static void clear(ServerLevel level, BlockPos pos) {
        if (FinishedChunks.isReadyWithNeighbours(level, pos) && level.getBlockState(pos).is(TheFoolAddon.SAND_CONSTRUCT.get())) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        }
    }

    public static SandConstructs load(CompoundTag nbt, HolderLookup.Provider registries) {
        SandConstructs data = new SandConstructs();
        ListTag list = nbt.getList("Blocks", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag tag = list.getCompound(i);
            UUID group = tag.hasUUID("Group") ? tag.getUUID("Group") : new UUID(0L, 0L);
            UUID wallOwner = tag.hasUUID("WallOwner") ? tag.getUUID("WallOwner") : null;
            data.blocks.put(tag.getLong("Pos"), new Entry(tag.getLong("Expire"), group, wallOwner));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag nbt, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (var e : blocks.entrySet()) {
            CompoundTag tag = new CompoundTag();
            tag.putLong("Pos", e.getKey());
            tag.putLong("Expire", e.getValue().expireTime);
            tag.putUUID("Group", e.getValue().group);
            if (e.getValue().wallOwner != null) {
                tag.putUUID("WallOwner", e.getValue().wallOwner);
            }
            list.add(tag);
        }
        nbt.put("Blocks", list);
        return nbt;
    }

    private static final class Entry {
        long expireTime;
        final UUID group;
        @Nullable final UUID wallOwner;

        Entry(long expireTime, UUID group, @Nullable UUID wallOwner) {
            this.expireTime = expireTime;
            this.group = group;
            this.wallOwner = wallOwner;
        }
    }
}
