package rotp.addons.d4c;

import java.util.List;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BrushableBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.saveddata.SavedData;

import rotp.core.api.loot.SuspiciousBlockLootEvent;

/** Per-dimension record of spent archaeology sites, indexed by the Palm's template origin. */
final class D4CPalmArchaeologyData extends SavedData {
    private static final SavedData.Factory<D4CPalmArchaeologyData> FACTORY = new SavedData.Factory<>(
            () -> new D4CPalmArchaeologyData(new CompoundTag()), D4CPalmArchaeologyData::load, null);
    static final String NAME = "rotp_d4c_palm_archaeology";
    private final CompoundTag palms;

    private D4CPalmArchaeologyData(CompoundTag palms) {
        this.palms = palms;
    }

    static D4CPalmArchaeologyData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    static D4CPalmArchaeologyData load(CompoundTag tag, HolderLookup.Provider registries) {
        return new D4CPalmArchaeologyData(tag.getCompound("Palms").copy());
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.put("Palms", palms.copy());
        return tag;
    }

    boolean recordBrush(ServerLevel level, BlockPos origin, List<BlockPos> sites, BlockPos brushing) {
        if (!sites.contains(brushing)) {
            return false;
        }
        String key = Long.toString(origin.asLong());
        var spent = new LongOpenHashSet(palms.getLongArray(key));
        if (!spent.add(brushing.asLong())) {
            return false;
        }
        for (BlockPos site : sites) {
            if (spent.contains(site.asLong())) {
                continue;
            }
            LevelChunk chunk = level.getChunkSource().getChunkNow(site.getX() >> 4, site.getZ() >> 4);
            if (chunk != null && (!(chunk.getBlockEntity(site) instanceof BrushableBlockEntity other)
                    || SuspiciousBlockLootEvent.hasRolled(other)
                    || !D4CDevilPalms.ARCHAEOLOGY.location().toString().equals(
                            other.saveWithoutMetadata(level.registryAccess()).getString("LootTable")))) {
                spent.add(site.asLong());
            }
        }
        palms.putLongArray(key, spent.toLongArray());
        setDirty();
        return sites.stream().allMatch(site -> spent.contains(site.asLong()));
    }
}
