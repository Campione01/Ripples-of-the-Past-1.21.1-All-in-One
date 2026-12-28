package rotp.addons.frosttraveler.state;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import rotp.addons.frosttraveler.FrostTravelerAddon;

/** The host receipt predates impact. Keep its destination even while that body is unloaded. */
public final class SprayImpacts extends SavedData {
    private static final Factory<SprayImpacts> FACTORY = new Factory<>(SprayImpacts::new, SprayImpacts::load);
    private final Map<UUID, Impact> impacts = new HashMap<>();

    private record Impact(UUID shot, UUID recipient) {}

    public static SprayImpacts get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, FrostTravelerAddon.MOD_ID + "_spray_impacts");
    }

    void bind(UUID record, UUID shot, UUID recipient) {
        impacts.put(record, new Impact(shot, recipient));
        setDirty();
    }

    @Nullable
    public UUID recipient(UUID record, UUID shot) {
        Impact impact = impacts.get(record);
        return impact != null && impact.shot().equals(shot) ? impact.recipient() : null;
    }

    public void forget(UUID record) {
        if (impacts.remove(record) != null) {
            setDirty();
        }
    }

    @Override
    public CompoundTag save(CompoundTag data, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        impacts.forEach((record, impact) -> {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("Record", record);
            entry.putUUID("Shot", impact.shot());
            entry.putUUID("Recipient", impact.recipient());
            list.add(entry);
        });
        data.put("Impacts", list);
        return data;
    }

    private static SprayImpacts load(CompoundTag data, HolderLookup.Provider registries) {
        SprayImpacts loaded = new SprayImpacts();
        for (Tag tag : data.getList("Impacts", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) tag;
            if (entry.hasUUID("Record") && entry.hasUUID("Shot") && entry.hasUUID("Recipient")) {
                loaded.impacts.put(entry.getUUID("Record"), new Impact(entry.getUUID("Shot"), entry.getUUID("Recipient")));
            }
        }
        return loaded;
    }
}
