package rotp.addons.scarymonsters.state;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

public final class ScaryInfectionData extends SavedData {
    private static final String DATA_NAME = "scary_monsters_infections";
    private static final Factory<ScaryInfectionData> FACTORY =
            new Factory<>(ScaryInfectionData::new, ScaryInfectionData::load, null);

    // Keyed by victim so an owner's death or Stand loss can also cancel unloaded victims.
    private final Map<UUID, Infection> infections = new HashMap<>();
    private final Map<UUID, Long> ownerEpochs = new HashMap<>();

    private ScaryInfectionData() {}

    public static ScaryInfectionData get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    @Nullable
    public Infection get(UUID target) {
        return infections.get(target);
    }

    public List<UUID> targets() {
        return List.copyOf(infections.keySet());
    }

    public long ownerEpoch(UUID owner) {
        return ownerEpochs.getOrDefault(owner, 0L);
    }

    public void advanceOwnerEpoch(UUID owner) {
        ownerEpochs.merge(owner, 1L, Long::sum);
        setDirty();
    }

    public void infect(UUID target, UUID owner, int duration) {
        updateElapsed(target, owner, 0, duration);
    }

    public void updateElapsed(UUID target, UUID owner, double elapsed, int duration) {
        infections.put(target, new Infection(owner, elapsed, duration));
        setDirty();
    }

    public void remove(UUID target) {
        if (infections.remove(target) != null) setDirty();
    }

    public List<UUID> removeOwnedBy(UUID owner) {
        List<UUID> removed = new ArrayList<>();
        infections.entrySet().removeIf(entry -> {
            if (!owner.equals(entry.getValue().owner())) return false;
            removed.add(entry.getKey());
            return true;
        });
        if (!removed.isEmpty()) setDirty();
        return removed;
    }

    public static ScaryInfectionData load(CompoundTag tag, HolderLookup.Provider registries) {
        ScaryInfectionData data = new ScaryInfectionData();
        ListTag entries = tag.getList("Infections", Tag.TAG_COMPOUND);
        for (int i = 0; i < entries.size(); i++) {
            CompoundTag entry = entries.getCompound(i);
            double elapsed = entry.getDouble("Elapsed");
            if (entry.hasUUID("Target") && entry.hasUUID("Owner") && Double.isFinite(elapsed) && elapsed >= 0) {
                data.infections.put(entry.getUUID("Target"), new Infection(entry.getUUID("Owner"), elapsed, entry.getInt("Duration")));
            }
        }
        CompoundTag epochs = tag.getCompound("OwnerEpochs");
        for (String owner : epochs.getAllKeys()) {
            try {
                data.ownerEpochs.put(UUID.fromString(owner), epochs.getLong(owner));
            } catch (IllegalArgumentException ignored) {}
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag entries = new ListTag();
        infections.forEach((target, infection) -> {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("Target", target);
            entry.putUUID("Owner", infection.owner());
            entry.putDouble("Elapsed", infection.elapsed());
            entry.putInt("Duration", infection.duration());
            entries.add(entry);
        });
        tag.put("Infections", entries);
        CompoundTag epochs = new CompoundTag();
        ownerEpochs.forEach((owner, epoch) -> epochs.putLong(owner.toString(), epoch));
        tag.put("OwnerEpochs", epochs);
        return tag;
    }

    public record Infection(UUID owner, double elapsed, int duration) {}
}
