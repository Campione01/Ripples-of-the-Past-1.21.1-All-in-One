package rotp.addons.twoh.overwrite.race;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.stream.Stream;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import rotp.addons.twoh.overwrite.LedgerData;
import rotp.core.api.history.HistoryPreservation;

/** TWOH ownership and price. The active grade itself belongs to the C13 core attachment. */
final class WeaknessWrites extends LedgerData<WeaknessWrites.Write> {
    static final String DATA_NAME = "rotp_twoh_weakness_writes";
    private static final String ENDED = "ended";
    private static final Factory<WeaknessWrites> FACTORY = new Factory<>(WeaknessWrites::new, WeaknessWrites::load);
    private final Map<Key, Row> rows = new HashMap<>();
    /** Ended rows of beings that have not been seen since the server died, newest first. */
    private final Map<Key, List<Row>> earlier = new HashMap<>();

    private record Key(UUID target, ResourceLocation weakness) {}
    /**
     * @param created the game time in ticks of the last write; 0 in a world saved before it was kept
     * @param arena   set while it is to end with his Dark Dimension
     */
    record Row(UUID id, UUID author, @Nullable ResourceLocation previous, ResourceLocation applied, long paid, long created,
            Optional<ArenaBound<Row>> arena) {}
    record Write(UUID target, ResourceLocation weakness, Row row) {}

    static WeaknessWrites get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    /** Creates no file in a world where no weakness was ever overwritten. */
    static @Nullable WeaknessWrites existing(MinecraftServer server) {
        return server.overworld().getDataStorage().get(FACTORY, DATA_NAME);
    }

    static void registerForHistory() { HistoryPreservation.keepWorldData(DATA_NAME); }

    Optional<Row> find(UUID target, ResourceLocation weakness) { return Optional.ofNullable(rows.get(new Key(target, weakness))); }

    void put(UUID target, ResourceLocation weakness, Row row) {
        var replaced = rows.put(new Key(target, weakness), row);
        if (replaced == null) changed(target);
        else givenBack(target, new Write(target, weakness, replaced));
        writeSoon();
    }

    void remove(UUID target, ResourceLocation weakness) {
        var ended = rows.remove(new Key(target, weakness));
        if (ended == null) return;
        givenBack(target, new Write(target, weakness, ended));
        writeSoon();
    }

    /** Ends the rows of a being that will not come back. */
    void drop(UUID target) {
        if (!rows.keySet().removeIf(key -> key.target().equals(target))) return;
        earlier.keySet().removeIf(key -> key.target().equals(target));
        forget(target);
    }

    /**
     * The server died, and the disk may have the being from before the last changes in here. Its own grade tells which row
     * of a weakness is true: the newest one that gave it that grade, or none.
     *
     * @param grades what is recorded on the being, by weakness
     */
    void settle(UUID target, Map<ResourceLocation, ResourceLocation> grades) {
        if (!isUnsure(target)) return;
        sure(target);
        var keys = Stream.of(rows, earlier).flatMap(all -> all.keySet().stream()).filter(key -> key.target().equals(target))
                .distinct().toList();
        for (var key : keys) {
            var live = rows.remove(key);
            var ended = earlier.remove(key);
            Stream.concat(Stream.ofNullable(live), Stream.ofNullable(ended).flatMap(List::stream))
                    .filter(row -> row.applied().equals(grades.get(key.weakness()))).findFirst().ifPresent(row -> rows.put(key, row));
        }
        writeSoon();
    }

    List<Write> all() {
        return rows.entrySet().stream().map(entry -> new Write(entry.getKey().target(), entry.getKey().weakness(), entry.getValue())).toList();
    }

    Map<ResourceLocation, Row> forTarget(UUID target) {
        var values = new HashMap<ResourceLocation, Row>();
        rows.forEach((key, row) -> { if (key.target().equals(target)) values.put(key.weakness(), row); });
        return Map.copyOf(values);
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var serialized = new ListTag();
        rows.forEach((key, row) -> serialized.add(saveRow(key, row)));
        tag.put("writes", serialized);
        var former = new HashMap<>(earlier);
        for (var write : heldBack()) {
            var ended = former.computeIfAbsent(new Key(write.target(), write.weakness()), key -> new ArrayList<>());
            // Of two that gave the same grade only the later one is ever asked for.
            if (ended.stream().noneMatch(row -> row.applied().equals(write.row().applied()))) ended.add(write.row());
        }
        var formerRows = new ListTag();
        former.forEach((key, ended) -> ended.forEach(row -> formerRows.add(saveRow(key, row))));
        if (!formerRows.isEmpty()) tag.put(ENDED, formerRows);
        saveUnsure(tag);
        return tag;
    }

    private static CompoundTag saveRow(Key key, Row row) {
        var saved = new CompoundTag();
        saved.putUUID("target", key.target());
        saved.putString("weakness", key.weakness().toString());
        saved.putUUID("id", row.id());
        saved.putUUID("author", row.author());
        if (row.previous() != null) saved.putString("previous", row.previous().toString());
        saved.putString("applied", row.applied().toString());
        saved.putLong("paid", row.paid());
        saved.putLong("created", row.created());
        row.arena().ifPresent(arena -> arena.save(saved, covered -> saveRow(key, covered)));
        return saved;
    }

    static WeaknessWrites load(CompoundTag tag, HolderLookup.Provider registries) {
        var writes = new WeaknessWrites();
        loadRows(tag, "writes", writes.rows::put);
        loadRows(tag, ENDED, (key, row) -> writes.earlier.computeIfAbsent(key, absent -> new ArrayList<>()).add(row));
        writes.loadUnsure(tag);
        return writes;
    }

    private static void loadRows(CompoundTag tag, String list, BiConsumer<Key, Row> rows) {
        for (var entry : tag.getList(list, Tag.TAG_COMPOUND)) {
            var row = (CompoundTag) entry;
            var weakness = readId(row, "weakness");
            if (!row.hasUUID("target") || weakness == null) continue;
            loadRow(row).ifPresent(loaded -> rows.accept(new Key(row.getUUID("target"), weakness), loaded));
        }
    }

    private static Optional<Row> loadRow(CompoundTag row) {
        var applied = readId(row, "applied");
        var previous = readId(row, "previous");
        if (!row.hasUUID("author") || !row.hasUUID("id") || applied == null || row.contains("previous") && previous == null) {
            return Optional.empty();
        }
        return Optional.of(new Row(row.getUUID("id"), row.getUUID("author"), previous, applied, Math.max(0, row.getLong("paid")),
                row.getLong("created"), ArenaBound.load(row, WeaknessWrites::loadRow)));
    }

    private static @Nullable ResourceLocation readId(CompoundTag row, String key) {
        return row.contains(key, Tag.TAG_STRING) && !row.getString(key).isEmpty() ? ResourceLocation.tryParse(row.getString(key)) : null;
    }
}
