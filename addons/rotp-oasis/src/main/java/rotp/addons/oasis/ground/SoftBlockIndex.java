package rotp.addons.oasis.ground;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;

/** In which chunks of a world whose liquefied blocks lie, and how often each maker has undone his. Server only, saved with the world. */
final class SoftBlockIndex extends SavedData {
    private static final String NAME = "rotp_oasis_soft_blocks";
    private static final String MAKERS = "Makers";
    private static final String MAKER = "Maker";
    private static final String CHUNKS = "Chunks";
    private static final String UNDONE = "Undone";

    private static final class Maker {
        final LongSet chunks = new LongOpenHashSet();
        int undone;
    }

    private final Map<UUID, Maker> makers = new HashMap<>();

    static SoftBlockIndex of(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new Factory<>(SoftBlockIndex::new, SoftBlockIndex::load), NAME);
    }

    private static SoftBlockIndex load(CompoundTag tag, HolderLookup.Provider registries) {
        SoftBlockIndex index = new SoftBlockIndex();
        for (Tag entry : tag.getList(MAKERS, Tag.TAG_COMPOUND)) {
            CompoundTag saved = (CompoundTag) entry;
            Maker maker = new Maker();
            for (long chunk : saved.getLongArray(CHUNKS)) {
                maker.chunks.add(chunk);
            }
            maker.undone = saved.getInt(UNDONE);
            index.makers.put(saved.getUUID(MAKER), maker);
        }
        return index;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        makers.forEach((id, maker) -> {
            CompoundTag saved = new CompoundTag();
            saved.putUUID(MAKER, id);
            saved.putLongArray(CHUNKS, maker.chunks.toLongArray());
            saved.putInt(UNDONE, maker.undone);
            list.add(saved);
        });
        tag.put(MAKERS, list);
        return tag;
    }

    /** What a block laid now is marked with. One that is loaded with another number has been undone in the meantime. */
    int cast(UUID maker) {
        Maker known = makers.get(maker);
        return known != null ? known.undone : 0;
    }

    long[] chunks(UUID maker) {
        Maker known = makers.get(maker);
        return known != null ? known.chunks.toLongArray() : new long[0];
    }

    void add(UUID maker, ChunkPos chunk) {
        if (makers.computeIfAbsent(maker, id -> new Maker()).chunks.add(chunk.toLong())) {
            setDirty();
        }
    }

    void remove(UUID maker, ChunkPos chunk) {
        Maker known = makers.get(maker);
        if (known != null && known.chunks.remove(chunk.toLong())) {
            setDirty();
        }
    }

    void undo(UUID maker) {
        Maker known = makers.get(maker);
        if (known != null) {
            known.chunks.clear();
            known.undone++;
            setDirty();
        }
    }
}
