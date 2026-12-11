package rotp.addons.scarymonsters.object;

import java.util.HashMap;
import java.util.HashSet;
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
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;

final class PoseBlockIndex extends SavedData {
    private static final Factory<PoseBlockIndex> FACTORY =
            new Factory<>(PoseBlockIndex::new, PoseBlockIndex::load, null);
    final Map<Long, Map<BlockPos, Link>> chunks = new HashMap<>();
    final Set<Long> loading = new HashSet<>();

    record Link(UUID dinosaur, BlockPos anchor) {}

    static PoseBlockIndex get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, "scary_monsters_pose_blocks");
    }

    boolean isEmpty() {
        return chunks.isEmpty();
    }

    void bind(BlockPos pos, Link link) {
        Link previous = chunks.computeIfAbsent(new ChunkPos(pos).toLong(), key -> new HashMap<>())
                .put(pos.immutable(), link);
        if (!link.equals(previous)) setDirty();
    }

    void unbind(BlockPos pos, Link link) {
        long chunk = new ChunkPos(pos).toLong();
        var entries = chunks.get(chunk);
        if (entries != null && entries.remove(pos, link)) {
            if (entries.isEmpty()) chunks.remove(chunk);
            setDirty();
        }
    }

    @Nullable
    Link linkAt(ServerLevel level, BlockPos pos) {
        var entries = chunks.get(new ChunkPos(pos).toLong());
        Link link = entries != null ? entries.get(pos) : null;
        if (link != null && level.areEntitiesLoaded(new ChunkPos(link.anchor()).toLong())
                && !(level.getEntity(link.dinosaur()) instanceof ScaryDinosaurEntity dinosaur && SourcePose.isPosed(dinosaur))) {
            unbind(pos, link);
            return null;
        }
        return link;
    }

    void loadedChunk(ServerLevel level, long chunk) {
        var entries = chunks.get(chunk);
        if (entries == null) return;
        for (BlockPos pos : Set.copyOf(entries.keySet())) linkAt(level, pos);
    }

    private static PoseBlockIndex load(CompoundTag tag, HolderLookup.Provider registries) {
        PoseBlockIndex index = new PoseBlockIndex();
        for (Tag entry : tag.getList("Blocks", Tag.TAG_COMPOUND)) {
            CompoundTag data = (CompoundTag) entry;
            if (!data.hasUUID("Dinosaur")) continue;
            index.bind(BlockPos.of(data.getLong("Pos")),
                    new Link(data.getUUID("Dinosaur"), BlockPos.of(data.getLong("Anchor"))));
        }
        return index;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag blocks = new ListTag();
        for (Map<BlockPos, Link> entries : chunks.values()) {
            entries.forEach((pos, link) -> {
                CompoundTag data = new CompoundTag();
                data.putLong("Pos", pos.asLong());
                data.putUUID("Dinosaur", link.dinosaur());
                data.putLong("Anchor", link.anchor().asLong());
                blocks.add(data);
            });
        }
        tag.put("Blocks", blocks);
        return tag;
    }
}
