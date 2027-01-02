package rotp.addons.rokakaka;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;

final class RokakakaWorldData extends SavedData {
    private static final Factory<RokakakaWorldData> FACTORY =
            new Factory<>(RokakakaWorldData::new, RokakakaWorldData::load, null);

    record Sacrifice(ResourceLocation type, UUID survivor, ResourceKey<Level> dimension, long fusedGameTime) {}

    final Map<Long, Long> grafts = new HashMap<>();
    final Map<Long, Long> shrines = new HashMap<>();
    final Map<UUID, Integer> refunds = new HashMap<>();
    // Fruits with their own name or data, saved as item stacks. Plain fruits are only counted above.
    final Map<UUID, ListTag> refundItems = new HashMap<>();
    final Map<UUID, Sacrifice> sacrifices = new HashMap<>();

    static RokakakaWorldData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "rotp_rokakaka_world");
    }

    /** A player has another id from now on: what is owed to the former one is owed to them. */
    void refundsGoOnTo(UUID former, UUID player) {
        var count = refunds.remove(former);
        if (count != null) refunds.merge(player, count, Integer::sum);
        var items = refundItems.remove(former);
        if (items != null) refundItems.computeIfAbsent(player, ignored -> new ListTag()).addAll(items);
        if (count != null || items != null) setDirty();
    }

    private static CompoundTag positions(Map<Long, Long> values) {
        var nbt = new CompoundTag();
        values.forEach((pos, value) -> nbt.putLong(pos.toString(), value));
        return nbt;
    }

    private static void readPositions(CompoundTag nbt, Map<Long, Long> values) {
        for (String key : nbt.getAllKeys()) values.put(Long.parseLong(key), nbt.getLong(key));
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.put("Grafts", positions(grafts));
        tag.put("Shrines", positions(shrines));
        var waiting = new CompoundTag();
        refunds.forEach((id, count) -> waiting.putInt(id.toString(), count));
        tag.put("Refunds", waiting);
        var items = new CompoundTag();
        refundItems.forEach((id, stacks) -> items.put(id.toString(), stacks.copy()));
        tag.put("RefundItems", items);
        var records = new CompoundTag();
        sacrifices.forEach((id, record) -> {
            var entry = new CompoundTag();
            entry.putString("Type", record.type().toString());
            entry.putUUID("Survivor", record.survivor());
            entry.putString("Dimension", record.dimension().location().toString());
            entry.putLong("Time", record.fusedGameTime());
            records.put(id.toString(), entry);
        });
        tag.put("Sacrifices", records);
        return tag;
    }

    static RokakakaWorldData load(CompoundTag tag, HolderLookup.Provider registries) {
        var result = new RokakakaWorldData();
        readPositions(tag.getCompound("Grafts"), result.grafts);
        readPositions(tag.getCompound("Shrines"), result.shrines);
        var waiting = tag.getCompound("Refunds");
        for (String key : waiting.getAllKeys()) result.refunds.put(UUID.fromString(key), waiting.getInt(key));
        var items = tag.getCompound("RefundItems");
        for (String key : items.getAllKeys()) {
            result.refundItems.put(UUID.fromString(key), items.getList(key, Tag.TAG_COMPOUND).copy());
        }
        var records = tag.getCompound("Sacrifices");
        for (String key : records.getAllKeys()) {
            var entry = records.getCompound(key);
            result.sacrifices.put(UUID.fromString(key), new Sacrifice(ResourceLocation.parse(entry.getString("Type")),
                    entry.getUUID("Survivor"), ResourceKey.create(Registries.DIMENSION,
                    ResourceLocation.parse(entry.getString("Dimension"))), entry.getLong("Time")));
        }
        return result;
    }
}
