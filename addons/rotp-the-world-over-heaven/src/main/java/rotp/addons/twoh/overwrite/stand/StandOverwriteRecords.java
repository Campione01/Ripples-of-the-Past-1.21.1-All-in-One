package rotp.addons.twoh.overwrite.stand;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import rotp.addons.twoh.overwrite.LedgerData;
import rotp.addons.twoh.overwrite.SavedNames;
import rotp.addons.twoh.overwrite.stand.StandOverwriteMarks.Key;
import rotp.addons.twoh.overwrite.stand.StandOverwrites.Operation;
import rotp.addons.twoh.overwrite.stand.StandOverwrites.Row;
import rotp.core.subsystems.uniqueness.PlayerStandRegistry;

/** The authoritative Stand rows live across player respawn, logout, chunk unload and server restart. */
final class StandOverwriteRecords extends LedgerData<StandOverwriteRecords.Stored> {
    private static final String FILE = "rotp_twoh_stand_overwrites";
    private static final String ROWS = "rows";
    private static final String GONE = "gone";
    private static final String OTHERS = "other_ids";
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
            BlockPos.CODEC.optionalFieldOf("position", BlockPos.ZERO).forGetter(Row::position),
            SavedNames.CODEC.fieldOf("target_name").forGetter(Row::targetName),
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

        private Write of(UUID user) {
            return new Write(row.of(user), slot, previousLevel, writtenLevel, stand, progression);
        }
    }

    record Stored(Write write, Optional<Write> coveredPermanent) {
        private static final Codec<Stored> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Write.CODEC.fieldOf("write").forGetter(Stored::write),
                Write.CODEC.optionalFieldOf("covered_permanent").forGetter(Stored::coveredPermanent)
        ).apply(instance, Stored::new));

        Row row() {
            return write.row();
        }

        private Stored of(UUID user) {
            return new Stored(write.of(user), coveredPermanent.map(covered -> covered.of(user)));
        }
    }

    private record TargetOperation(Key key, Operation operation) {
        private static TargetOperation of(Row row) {
            return new TargetOperation(row.key(), row.operation());
        }
    }

    private static final Codec<List<Stored>> CODEC = Stored.CODEC.listOf();
    private static final Codec<List<UUID>> USERS = UUIDUtil.CODEC.listOf();
    private static final Codec<Map<UUID, List<UUID>>> OTHER_IDS = Codec.unboundedMap(UUIDUtil.STRING_CODEC, USERS);
    private final Map<UUID, Stored> byId = new HashMap<>();
    private final Map<UUID, Map<TargetOperation, Stored>> byUser = new HashMap<>();
    private final Map<UUID, Map<UUID, Stored>> byAuthor = new HashMap<>();
    private final Map<UUID, Stored> requiringRefresh = new HashMap<>();
    /** Users that died or were taken out of the world. A rewind or an undo can bring them back, so their rows stay. */
    private final Set<UUID> gone = new HashSet<>();
    /**
     * By a user with rows, the ids under which that creature was another one: before it turned, or after it if the turn was
     * taken back. A rewind, an undo or a server that died can have it be that one again.
     */
    private final Map<UUID, Set<UUID>> otherIds = new HashMap<>();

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
        USERS.parse(NbtOps.INSTANCE, tag.getList(GONE, Tag.TAG_INT_ARRAY)).result().ifPresent(data.gone::addAll);
        data.gone.retainAll(data.byUser.keySet());
        OTHER_IDS.parse(NbtOps.INSTANCE, tag.getCompound(OTHERS)).result().ifPresent(data::knowOthers);
        data.loadUnsure(tag);
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var rows = new HashMap<TargetOperation, Stored>();
        byId.values().forEach(stored -> rows.put(TargetOperation.of(stored.row()), stored));
        heldBack().forEach(stored -> rows.putIfAbsent(TargetOperation.of(stored.row()), stored));
        tag.put(ROWS, CODEC.encodeStart(RegistryOps.create(NbtOps.INSTANCE, registries), List.copyOf(rows.values())).getOrThrow());
        tag.put(GONE, USERS.encodeStart(NbtOps.INSTANCE, List.copyOf(gone)).getOrThrow());
        if (!otherIds.isEmpty()) {
            var others = new HashMap<UUID, List<UUID>>();
            otherIds.forEach((user, ids) -> others.put(user, List.copyOf(ids)));
            tag.put(OTHERS, OTHER_IDS.encodeStart(NbtOps.INSTANCE, others).getOrThrow());
        }
        saveUnsure(tag);
        return tag;
    }

    private void knowOthers(Map<UUID, ? extends Collection<UUID>> others) {
        others.forEach((user, ids) -> {
            if (byUser.containsKey(user)) otherIds.computeIfAbsent(user, ignored -> new HashSet<>()).addAll(ids);
        });
    }

    /** An erased Stand stays its user's by a reservation in there. */
    @Override
    public Collection<String> writtenAlong() {
        return List.of(PlayerStandRegistry.FILE_NAME);
    }

    List<Stored> writes() {
        return List.copyOf(byId.values());
    }

    /** Without the rows of users that are gone. */
    Collection<Stored> forAuthor(UUID author) {
        var records = byAuthor.getOrDefault(author, Map.of()).values();
        return gone.isEmpty() ? records
                : records.stream().filter(stored -> !isGone(stored.row().key().userId())).toList();
    }

    boolean isGone(UUID user) {
        return gone.contains(user);
    }

    /** Whether this changed what the authors of the user's rows can reach. */
    boolean setGone(UUID user, boolean left) {
        if (!(left ? byUser.containsKey(user) && gone.add(user) : gone.remove(user))) {
            return false;
        }
        setDirty();
        return true;
    }

    /**
     * This user is another creature from now on, or again.
     *
     * @param goes which of their rows go with them; the others stay with the old body
     * @return whether any did
     */
    boolean goOnAs(UUID user, UUID now, Predicate<Row> goes) {
        var rows = forUser(user).stream().filter(stored -> goes.test(stored.row())).toList();
        if (rows.isEmpty()) {
            return false;
        }
        var others = new HashSet<>(otherIds.getOrDefault(user, Set.of()));
        for (Stored stored : rows) {
            unindex(stored);
            index(stored.of(now));
        }
        others.add(user);
        others.remove(now);
        knowOthers(Map.of(now, others));
        writeSoon();
        return true;
    }

    /** The user with rows who has been this one, or was it once; null if there is none. */
    @Nullable
    UUID userAlsoKnownAs(UUID id) {
        return otherIds.entrySet().stream().filter(entry -> entry.getValue().contains(id)).map(Map.Entry::getKey).findFirst().orElse(null);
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
        boolean taken = stored.row().operation() == Operation.STAND_ERASE && find(stored.row().id()) == null;
        index(stored);
        if (taken) {
            changed(stored.row().id());
        }
        writeSoon();
    }

    /** It is undone. A seal was nothing but its row, so nothing else has to be saved first. */
    void remove(Stored stored) {
        if (!unindex(stored)) {
            return;
        }
        if (stored.row().operation() == Operation.SEAL_ALL) {
            forget(stored.row().id());
        } else {
            givenBack(stored.row().id(), stored);
        }
        writeSoon();
    }

    /** Its user has what it says it took. */
    void drop(Stored stored) {
        if (unindex(stored)) {
            forget(stored.row().id());
        }
    }

    /** Erasures on which a server that died has left this file and their user apart. Each is asked about once. */
    List<Stored> takeUnsure(UUID user) {
        var found = forUser(user).stream().filter(stored -> stored.row().operation() == Operation.STAND_ERASE
                && isUnsure(stored.row().id())).toList();
        found.forEach(stored -> sure(stored.row().id()));
        return found;
    }

    /** After a rewind has put this in the place of {@code before} and all rows are in it. */
    void follow(StandOverwriteRecords before) {
        takeOver(before);
        knowOthers(before.otherIds);
        for (var stored : before.writes()) {
            if (find(stored.row().id()) == null && stored.row().operation() != Operation.SEAL_ALL) {
                givenBack(stored.row().id(), stored);
            }
        }
    }

    private boolean unindex(Stored stored) {
        if (!byId.remove(stored.row().id(), stored)) {
            return false;
        }
        Row row = stored.row();
        var records = byUser.get(row.key().userId());
        records.remove(TargetOperation.of(row), stored);
        if (records.isEmpty()) {
            byUser.remove(row.key().userId());
            gone.remove(row.key().userId());
            otherIds.remove(row.key().userId());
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
                .put(TargetOperation.of(row), stored);
        byAuthor.computeIfAbsent(row.author(), ignored -> new HashMap<>()).put(row.id(), stored);
        if (row.operation() == Operation.STAND_AWAKENING || row.expires() != 0 || row.realmBinding().isPresent()) {
            requiringRefresh.put(row.id(), stored);
        }
    }
}
