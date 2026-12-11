package rotp.addons.scarymonsters.attack;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

final class AttackBornIndex extends SavedData {
    private static final Factory<AttackBornIndex> FACTORY =
            new Factory<>(AttackBornIndex::new, AttackBornIndex::load, null);
    private final Map<UUID, Map<UUID, Long>> owners = new HashMap<>();

    static AttackBornIndex get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(FACTORY, "scary_monsters_attack_born");
    }

    boolean hasRoom(UUID owner, long now, int cap) {
        var live = owners.get(owner);
        if (live == null) return cap > 0;
        if (live.values().removeIf(until -> now >= until)) setDirty();
        if (live.isEmpty()) owners.remove(owner);
        return live.size() < cap;
    }

    @Nullable
    UUID oldest(UUID owner) {
        var live = owners.get(owner);
        if (live == null) return null;
        UUID oldest = null;
        long first = Long.MAX_VALUE;
        for (var entry : live.entrySet()) {
            if (entry.getValue() < first) {
                first = entry.getValue();
                oldest = entry.getKey();
            }
        }
        return oldest;
    }

    void add(UUID owner, UUID dinosaur, long expires) {
        owners.computeIfAbsent(owner, unused -> new HashMap<>()).put(dinosaur, expires);
        setDirty();
    }

    void remove(UUID owner, UUID dinosaur) {
        var live = owners.get(owner);
        if (live == null || live.remove(dinosaur) == null) return;
        if (live.isEmpty()) owners.remove(owner);
        setDirty();
    }

    private static AttackBornIndex load(CompoundTag tag, HolderLookup.Provider registries) {
        var index = new AttackBornIndex();
        for (Tag row : tag.getList("Dinosaurs", Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag) row;
            if (entry.hasUUID("Owner") && entry.hasUUID("Dinosaur")) {
                index.add(entry.getUUID("Owner"), entry.getUUID("Dinosaur"), entry.getLong("Expires"));
            }
        }
        return index;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        owners.forEach((owner, live) -> live.forEach((dinosaur, expires) -> {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("Owner", owner);
            entry.putUUID("Dinosaur", dinosaur);
            entry.putLong("Expires", expires);
            list.add(entry);
        }));
        tag.put("Dinosaurs", list);
        return tag;
    }
}
