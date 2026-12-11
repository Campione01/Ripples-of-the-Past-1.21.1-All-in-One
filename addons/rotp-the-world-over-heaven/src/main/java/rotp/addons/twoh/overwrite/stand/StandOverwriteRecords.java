package rotp.addons.twoh.overwrite.stand;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import rotp.addons.twoh.overwrite.stand.StandOverwriteMarks.Key;
import rotp.addons.twoh.overwrite.stand.StandOverwrites.Operation;
import rotp.addons.twoh.overwrite.stand.StandOverwrites.Row;

/** The authoritative Stand rows live across player respawn, logout, chunk unload and server restart. */
final class StandOverwriteRecords extends SavedData {
    private static final String FILE = "rotp_twoh_stand_overwrites";
    private static final String ROWS = "rows";
    private static final Factory<StandOverwriteRecords> FACTORY =
            new Factory<>(StandOverwriteRecords::new, StandOverwriteRecords::load);
    private static final Codec<Operation> OPERATION = Codec.STRING.xmap(
            key -> Operation.valueOf(key.toUpperCase(Locale.ROOT)), op -> op.id().getPath());

    private static final Codec<Row> ROW = RecordCodecBuilder.create(instance -> instance.group(
            UUIDUtil.CODEC.fieldOf("id").forGetter(Row::id),
            UUIDUtil.CODEC.fieldOf("author").forGetter(Row::author),
            Codec.STRING.fieldOf("author_name").forGetter(Row::authorName),
            Key.CODEC.fieldOf("target").forGetter(Row::key),
            OPERATION.fieldOf("operation").forGetter(Row::operation),
            ResourceLocation.CODEC.fieldOf("dimension").forGetter(Row::dimension),
            ComponentSerialization.CODEC.fieldOf("target_name").forGetter(Row::targetName),
            Codec.LONG.fieldOf("created").forGetter(Row::created),
            Codec.LONG.fieldOf("paid_souls").forGetter(Row::paidSouls),
            Codec.LONG.fieldOf("expires").forGetter(Row::expires),
            UUIDUtil.CODEC.optionalFieldOf("realm").forGetter(Row::realmBinding)
    ).apply(instance, Row::new));

    record Write(Row row, int slot, int previousLevel, int writtenLevel,
            Optional<CompoundTag> stand, Optional<CompoundTag> progression) {
        private static final Codec<Write> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                ROW.fieldOf("row").forGetter(Write::row),
                Codec.INT.fieldOf("slot").forGetter(Write::slot),
                Codec.INT.fieldOf("previous_level").forGetter(Write::previousLevel),
                Codec.INT.fieldOf("written_level").forGetter(Write::writtenLevel),
                CompoundTag.CODEC.optionalFieldOf("stand").forGetter(Write::stand),
                CompoundTag.CODEC.optionalFieldOf("progression").forGetter(Write::progression)
        ).apply(instance, Write::new));
    }

    record Stored(Write write, Optional<Write> coveredPermanent) {
        private static final Codec<Stored> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Write.CODEC.fieldOf("write").forGetter(Stored::write),
                Write.CODEC.optionalFieldOf("covered_permanent").forGetter(Stored::coveredPermanent)
        ).apply(instance, Stored::new));

        Row row() {
            return write.row();
        }
    }

    private record TargetOperation(Key key, Operation operation) {}

    private static final Codec<List<Stored>> CODEC = Stored.CODEC.listOf();
    private final Map<UUID, Stored> byId = new HashMap<>();
    private final Map<UUID, Map<TargetOperation, Stored>> byUser = new HashMap<>();
    private final Map<UUID, Map<UUID, Stored>> byAuthor = new HashMap<>();
    private final Map<UUID, Stored> requiringRefresh = new HashMap<>();

    static StandOverwriteRecords get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, FILE);
    }

    static StandOverwriteRecords load(CompoundTag tag, HolderLookup.Provider registries) {
        var data = new StandOverwriteRecords();
        if (tag.contains(ROWS)) {
            CODEC.parse(RegistryOps.create(NbtOps.INSTANCE, registries), tag.get(ROWS))
                    .resultOrPartial(error -> LogUtils.getLogger().warn("Could not read all TWOH Stand overwrites: {}", error))
                    .ifPresent(records -> records.forEach(data::index));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.put(ROWS, CODEC.encodeStart(RegistryOps.create(NbtOps.INSTANCE, registries), writes()).getOrThrow());
        return tag;
    }

    List<Stored> writes() {
        return List.copyOf(byId.values());
    }

    Collection<Stored> forAuthor(UUID author) {
        return byAuthor.getOrDefault(author, Map.of()).values();
    }

    int userCount(UUID user) {
        return byUser.getOrDefault(user, Map.of()).size();
    }

    List<Stored> ticking(boolean autoEnd) {
        return autoEnd ? writes() : List.copyOf(requiringRefresh.values());
    }

    List<Stored> forUser(UUID user) {
        Map<TargetOperation, Stored> records = byUser.get(user);
        return records == null ? List.of() : List.copyOf(records.values());
    }

    @Nullable
    Stored find(UUID id) {
        return byId.get(id);
    }

    @Nullable
    Stored current(Key key, Operation operation) {
        var records = byUser.get(key.userId());
        return records == null ? null : records.get(new TargetOperation(key, operation));
    }

    void put(Stored stored) {
        index(stored);
        setDirty();
    }

    void remove(Stored stored) {
        if (unindex(stored)) {
            setDirty();
        }
    }

    private boolean unindex(Stored stored) {
        if (!byId.remove(stored.row().id(), stored)) {
            return false;
        }
        Row row = stored.row();
        var records = byUser.get(row.key().userId());
        records.remove(new TargetOperation(row.key(), row.operation()), stored);
        if (records.isEmpty()) {
            byUser.remove(row.key().userId());
        }
        var authored = byAuthor.get(row.author());
        authored.remove(row.id());
        if (authored.isEmpty()) {
            byAuthor.remove(row.author());
        }
        requiringRefresh.remove(row.id());
        return true;
    }

    private void index(Stored stored) {
        Row row = stored.row();
        Stored existing = find(row.id());
        if (existing != null) {
            unindex(existing);
        }
        Stored previous = current(row.key(), row.operation());
        if (previous != null) {
            unindex(previous);
        }
        byId.put(row.id(), stored);
        byUser.computeIfAbsent(row.key().userId(), ignored -> new HashMap<>())
                .put(new TargetOperation(row.key(), row.operation()), stored);
        byAuthor.computeIfAbsent(row.author(), ignored -> new HashMap<>()).put(row.id(), stored);
        if (row.operation() == Operation.STAND_AWAKENING || row.expires() != 0 || row.realmBinding().isPresent()) {
            requiringRefresh.put(row.id(), stored);
        }
    }
}
