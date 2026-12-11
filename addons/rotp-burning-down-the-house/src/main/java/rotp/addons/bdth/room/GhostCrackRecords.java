package rotp.addons.bdth.room;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Which crack entity is each owner's one active external crack. Server-wide (kept with the overworld's data), since
 * the cracks stand in the ordinary dimensions; an endpoint whose id is not recorded here is stale.
 */
public final class GhostCrackRecords extends SavedData {
    public static final String NAME = "burningdownthehouse_ghost_cracks";
    public static final int VERSION = 1;
    private static final SavedData.Factory<GhostCrackRecords> FACTORY =
            new SavedData.Factory<>(GhostCrackRecords::new, GhostCrackRecords::load, null);

    private final Map<UUID, UUID> activeCracks = new LinkedHashMap<>();

    public static GhostCrackRecords get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    @Nullable
    public UUID getActiveCrack(UUID owner) {
        return activeCracks.get(owner);
    }

    public void setActiveCrack(UUID owner, @Nullable UUID crack) {
        UUID old = crack != null ? activeCracks.put(owner, crack) : activeCracks.remove(owner);
        if (!Objects.equals(old, crack)) {
            setDirty();
        }
    }

    @Override
    public CompoundTag save(CompoundTag nbt, HolderLookup.Provider provider) {
        nbt.putInt("Version", VERSION);
        ListTag cracks = new ListTag();
        activeCracks.forEach((owner, crack) -> {
            CompoundTag crackNbt = new CompoundTag();
            crackNbt.putUUID("Owner", owner);
            crackNbt.putUUID("Crack", crack);
            cracks.add(crackNbt);
        });
        nbt.put("ActiveCracks", cracks);
        return nbt;
    }

    private static GhostCrackRecords load(CompoundTag nbt, HolderLookup.Provider provider) {
        GhostCrackRecords records = new GhostCrackRecords();
        for (Tag tag : nbt.getList("ActiveCracks", Tag.TAG_COMPOUND)) {
            CompoundTag crackNbt = (CompoundTag) tag;
            if (crackNbt.hasUUID("Owner") && crackNbt.hasUUID("Crack")) {
                records.activeCracks.put(crackNbt.getUUID("Owner"), crackNbt.getUUID("Crack"));
            }
        }
        return records;
    }
}
