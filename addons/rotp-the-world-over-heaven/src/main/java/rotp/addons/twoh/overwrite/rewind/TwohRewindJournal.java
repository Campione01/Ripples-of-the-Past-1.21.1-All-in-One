package rotp.addons.twoh.overwrite.rewind;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;

/** Server-thread overwrite history. The overworld owns storage, and each record carries its dimension. */
public final class TwohRewindJournal extends SavedData {
    public static final int DEFAULT_MAX_ENTRIES = 100_000;
    public static final String DATA_NAME = "rotp_twoh_rewind_journal";
    public static final Factory<TwohRewindJournal> FACTORY =
            new Factory<>(TwohRewindJournal::new, TwohRewindJournal::load);

    private final Map<Target, Long> latest = new HashMap<>();
    private final TreeMap<Long, LinkedHashSet<Target>> byTime = new TreeMap<>();

    private TwohRewindJournal() {}

    public static void recordEntity(ServerLevel level, UUID entityId, int maxEntries) {
        record(level, new EntityTarget(level.dimension().location(), entityId), maxEntries);
    }

    public static void recordBlock(ServerLevel level, BlockPos pos, int maxEntries) {
        record(level, new BlockTarget(level.dimension().location(), pos.asLong()), maxEntries);
    }

    /** C5 entity rule. Requires only the recorded UUID, including after removal. */
    public static boolean exemptsEntity(ServerLevel level, UUID entityId, long rewindPoint) {
        TwohRewindJournal journal = storage(level).get(FACTORY, DATA_NAME);
        return journal != null && journal.isLaterThan(new EntityTarget(level.dimension().location(), entityId), rewindPoint);
    }

    /** C5 block rule. The rewind point is expressed in the queried level's game time. */
    public static boolean exemptsBlock(ServerLevel level, BlockPos pos, long rewindPoint) {
        TwohRewindJournal journal = storage(level).get(FACTORY, DATA_NAME);
        return journal != null && journal.isLaterThan(new BlockTarget(level.dimension().location(), pos.asLong()), rewindPoint);
    }

    private static DimensionDataStorage storage(ServerLevel level) {
        return level.getServer().overworld().getDataStorage();
    }

    private static void record(ServerLevel level, Target target, int maxEntries) {
        if (maxEntries < 0) {
            throw new IllegalArgumentException("Negative rewind journal entry limit");
        }
        TwohRewindJournal journal = storage(level).computeIfAbsent(FACTORY, DATA_NAME);
        journal.put(target, level.getGameTime());
        journal.evictOldest(maxEntries);
        journal.setDirty();
    }

    private boolean isLaterThan(Target target, long rewindPoint) {
        Long completedAt = latest.get(target);
        return completedAt != null && completedAt > rewindPoint;
    }

    private void put(Target target, long completedAt) {
        Long previous = latest.put(target, completedAt);
        if (previous != null) {
            LinkedHashSet<Target> oldBucket = byTime.get(previous);
            oldBucket.remove(target);
            if (oldBucket.isEmpty()) {
                byTime.remove(previous);
            }
        }
        byTime.computeIfAbsent(completedAt, ignored -> new LinkedHashSet<>()).add(target);
    }

    private void evictOldest(int maxEntries) {
        while (latest.size() > maxEntries) {
            var oldest = byTime.firstEntry();
            LinkedHashSet<Target> bucket = oldest.getValue();
            latest.remove(bucket.removeFirst());
            if (bucket.isEmpty()) {
                byTime.pollFirstEntry();
            }
        }
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag rows = new ListTag();
        // Keep completion order for records that share the same game tick across a reload.
        for (var bucket : byTime.entrySet()) {
            for (Target target : bucket.getValue()) {
                CompoundTag row = new CompoundTag();
                row.putString("dimension", target.dimension().toString());
                row.putLong("completedAt", bucket.getKey());
                switch (target) {
                    case EntityTarget entity -> row.putUUID("entity", entity.id());
                    case BlockTarget block -> row.putLong("block", block.pos());
                }
                rows.add(row);
            }
        }
        tag.put("entries", rows);
        return tag;
    }

    private static TwohRewindJournal load(CompoundTag tag, HolderLookup.Provider registries) {
        TwohRewindJournal journal = new TwohRewindJournal();
        for (Tag entry : tag.getList("entries", Tag.TAG_COMPOUND)) {
            CompoundTag row = (CompoundTag) entry;
            ResourceLocation dimension = ResourceLocation.tryParse(row.getString("dimension"));
            if (dimension == null || !row.contains("completedAt", Tag.TAG_LONG)) {
                continue;
            }
            long completedAt = row.getLong("completedAt");
            if (row.hasUUID("entity")) {
                journal.put(new EntityTarget(dimension, row.getUUID("entity")), completedAt);
            } else if (row.contains("block", Tag.TAG_LONG)) {
                journal.put(new BlockTarget(dimension, row.getLong("block")), completedAt);
            }
        }
        return journal;
    }

    private sealed interface Target permits EntityTarget, BlockTarget {
        ResourceLocation dimension();
    }

    private record EntityTarget(ResourceLocation dimension, UUID id) implements Target {}
    private record BlockTarget(ResourceLocation dimension, long pos) implements Target {}
}
