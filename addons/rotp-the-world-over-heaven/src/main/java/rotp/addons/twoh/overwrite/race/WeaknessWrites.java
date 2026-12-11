package rotp.addons.twoh.overwrite.race;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import rotp.core.api.history.HistoryPreservation;

/** TWOH ownership and price. The active grade itself belongs to the C13 core attachment. */
final class WeaknessWrites extends SavedData {
    static final String DATA_NAME = "rotp_twoh_weakness_writes";
    private static final Factory<WeaknessWrites> FACTORY = new Factory<>(WeaknessWrites::new, WeaknessWrites::load);
    private final Map<Key, Row> rows = new HashMap<>();

    private record Key(UUID target, ResourceLocation weakness) {}
    record Row(UUID id, UUID author, @Nullable ResourceLocation previous, ResourceLocation applied, long paid) {}

    static WeaknessWrites get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    static void registerForHistory() { HistoryPreservation.keepWorldData(DATA_NAME); }

    Optional<Row> find(UUID target, ResourceLocation weakness) { return Optional.ofNullable(rows.get(new Key(target, weakness))); }

    void put(UUID target, ResourceLocation weakness, Row row) {
        rows.put(new Key(target, weakness), row);
        setDirty();
    }

    void remove(UUID target, ResourceLocation weakness) {
        if (rows.remove(new Key(target, weakness)) != null) setDirty();
    }

    Map<ResourceLocation, Row> forTarget(UUID target) {
        var values = new HashMap<ResourceLocation, Row>();
        rows.forEach((key, row) -> { if (key.target().equals(target)) values.put(key.weakness(), row); });
        return Map.copyOf(values);
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var serialized = new ListTag();
        rows.forEach((key, row) -> {
            var saved = new CompoundTag();
            saved.putUUID("target", key.target());
            saved.putString("weakness", key.weakness().toString());
            saved.putUUID("id", row.id());
            saved.putUUID("author", row.author());
            if (row.previous() != null) saved.putString("previous", row.previous().toString());
            saved.putString("applied", row.applied().toString());
            saved.putLong("paid", row.paid());
            serialized.add(saved);
        });
        tag.put("writes", serialized);
        return tag;
    }

    private static WeaknessWrites load(CompoundTag tag, HolderLookup.Provider registries) {
        var writes = new WeaknessWrites();
        for (var entry : tag.getList("writes", Tag.TAG_COMPOUND)) {
            var row = (CompoundTag) entry;
            var weakness = readId(row, "weakness");
            var applied = readId(row, "applied");
            var previous = readId(row, "previous");
            if (!row.hasUUID("target") || !row.hasUUID("author") || !row.hasUUID("id") || weakness == null
                    || applied == null || row.contains("previous") && previous == null) continue;
            writes.rows.put(new Key(row.getUUID("target"), weakness), new Row(row.getUUID("id"), row.getUUID("author"),
                    previous, applied, Math.max(0, row.getLong("paid"))));
        }
        return writes;
    }

    private static @Nullable ResourceLocation readId(CompoundTag row, String key) {
        return row.contains(key, Tag.TAG_STRING) && !row.getString(key).isEmpty() ? ResourceLocation.tryParse(row.getString(key)) : null;
    }
}
