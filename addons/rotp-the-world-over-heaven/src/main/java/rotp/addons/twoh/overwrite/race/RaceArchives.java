package rotp.addons.twoh.overwrite.race;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import rotp.addons.twoh.overwrite.LedgerData;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.core.api.history.HistoryPreservation;

/** Server-thread archive indexed by logical holder, independent of who wrote the current race. */
public final class RaceArchives extends LedgerData<RaceArchives.Earlier> {
    public static final String DATA_NAME = "rotp_twoh_race_archives";
    private static final Factory<RaceArchives> FACTORY = new Factory<>(RaceArchives::new, RaceArchives::load);
    private static final View EMPTY = new View(0, Map.of(), Optional.empty());

    private final Map<UUID, View> holders = new HashMap<>();
    /** Of holders who have not been seen since the server died, newest first. */
    private final Map<UUID, List<Earlier>> earlier = new HashMap<>();

    public static RaceArchives get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    static @Nullable RaceArchives existing(MinecraftServer server) {
        return server.overworld().getDataStorage().get(FACTORY, DATA_NAME);
    }

    public static void registerForHistory() {
        HistoryPreservation.keepWorldData(DATA_NAME);
    }

    /** A detached native power slot. The selected power's own codec interprets the payload. */
    public record Slot(@Nullable ResourceLocation power, CompoundTag data) {
        public Slot {
            data = data.copy();
            if (power == null && !data.isEmpty()) throw new IllegalArgumentException("An empty slot cannot carry power data");
        }

        public static Slot empty() { return new Slot(null, new CompoundTag()); }

        @Override public CompoundTag data() { return data.copy(); }

        private CompoundTag save() {
            var tag = new CompoundTag();
            if (power == null) tag.putBoolean("empty", true);
            else {
                tag.putString("power", power.toString());
                tag.put("data", data.copy());
            }
            return tag;
        }

        private static Optional<Slot> load(CompoundTag tag) {
            if (tag.getBoolean("empty")) {
                return !tag.contains("power") && !tag.contains("data") ? Optional.of(empty()) : Optional.empty();
            }
            var id = parseId(tag, "power");
            return id != null && tag.contains("data", Tag.TAG_COMPOUND)
                    ? Optional.of(new Slot(id, tag.getCompound("data"))) : Optional.empty();
        }
    }

    /**
     * @param created the game time in ticks of the last change; 0 in a world saved before it was kept
     * @param arena   set while it is to end with his Dark Dimension
     */
    public record Rewrite(UUID id, UUID author, Slot original, @Nullable ResourceLocation current, long paid,
            Optional<Slot> installed, long created, Optional<ArenaBound<Rewrite>> arena) {}

    /** Archives exposed to the holder; the initial restore point belongs to its active rewrite. */
    public record View(long revision, Map<ResourceLocation, Slot> archived, Optional<Rewrite> rewrite) {
        public View { archived = Map.copyOf(archived); }
    }

    /** What was kept for the holder until his race changed, and the race he had then. */
    record Earlier(UUID holder, View view, @Nullable ResourceLocation race) {
        /** Of two such states only the later one is ever asked for. */
        private boolean sameAs(Earlier other) {
            return Objects.equals(race, other.race) && view.rewrite().isPresent() == other.view.rewrite().isPresent();
        }
    }

    public record Change(UUID holder, long revision, UUID author, @Nullable ResourceLocation expectedCurrent,
            @Nullable ResourceLocation destination, Optional<Slot> archiveToInstall) {}

    public record Restore(UUID holder, long revision, UUID rewriteId, @Nullable ResourceLocation expectedCurrent,
            Slot original) {}

    public View view(UUID holder) {
        return holders.getOrDefault(holder, EMPTY);
    }

    public boolean knows(UUID holder) {
        return holders.containsKey(holder);
    }

    /** Ends what is kept for a holder who will not come back, with the revision his tickets are held against. */
    public void drop(UUID holder) {
        if (holders.remove(holder) == null) return;
        earlier.remove(holder);
        forget(holder);
    }

    Set<UUID> activeHolders() {
        var active = new java.util.HashSet<UUID>();
        holders.forEach((holder, view) -> { if (view.rewrite().isPresent()) active.add(holder); });
        return Set.copyOf(active);
    }

    /** The Dark Dimension that the change of this holder's race is to end with. */
    Optional<UUID> arena(UUID holder) {
        return view(holder).rewrite().flatMap(Rewrite::arena).map(ArenaBound::session);
    }

    /** Everybody whose change of race is to end with a Dark Dimension, and with which. */
    Map<UUID, UUID> arenas() {
        var bound = new HashMap<UUID, UUID>();
        for (UUID holder : holders.keySet()) arena(holder).ifPresent(session -> bound.put(holder, session));
        return bound;
    }

    public Optional<Change> planChange(UUID holder, UUID author, @Nullable ResourceLocation expectedCurrent,
            @Nullable ResourceLocation destination) {
        var view = view(holder);
        Slot archive = destination != null ? view.archived().get(destination) : null;
        if (archive == null && Objects.equals(expectedCurrent, destination)) return Optional.empty();
        return Optional.of(new Change(holder, view.revision(), author, expectedCurrent, destination, Optional.ofNullable(archive)));
    }

    public Optional<Restore> planAuthorRestore(UUID holder, UUID author, @Nullable ResourceLocation expectedCurrent) {
        return view(holder).rewrite().filter(rewrite -> rewrite.author().equals(author))
                .flatMap(rewrite -> planSystemRestore(holder, expectedCurrent));
    }

    /** Call only from an authoritative lifecycle event. No target self-withdrawal action is exposed. */
    public Optional<Restore> planSystemRestore(UUID holder, @Nullable ResourceLocation expectedCurrent) {
        var view = view(holder);
        return view.rewrite().filter(rewrite -> Objects.equals(rewrite.current(), expectedCurrent))
                .map(rewrite -> new Restore(holder, view.revision(), rewrite.id(), expectedCurrent, rewrite.original()));
    }

    public boolean isCurrent(Change change) {
        return planChange(change.holder(), change.author(), change.expectedCurrent(), change.destination())
                .filter(change::equals).isPresent();
    }

    public boolean isCurrent(Restore restore) {
        return planSystemRestore(restore.holder(), restore.expectedCurrent()).filter(restore::equals).isPresent();
    }

    /** Apply only after native exchange succeeds and returns the previous slot. A failed exchange changes no archive. */
    public boolean commitChange(Change change, Slot outgoing) {
        return commitChange(change, outgoing, 0);
    }

    public boolean commitChange(Change change, Slot outgoing, long paid) {
        return commitChange(change, outgoing, paid, Optional.empty(), 0, Optional.empty());
    }

    /**
     * @param created the game time in ticks
     * @param session the Dark Dimension it is to end with; empty if it lasts
     */
    boolean commitChange(Change change, Slot outgoing, long paid, Optional<Slot> installed, long created, Optional<UUID> session) {
        if (!isCurrent(change) || !Objects.equals(change.expectedCurrent(), outgoing.power())) return false;
        if (paid < 0) throw new IllegalArgumentException("Negative race overwrite price");
        if (installed.isPresent() && !Objects.equals(installed.get().power(), change.destination())) return false;
        var prior = view(change.holder());
        var over = ArenaBound.over(prior.rewrite().filter(rewrite -> Objects.equals(rewrite.current(), outgoing.power())),
                Rewrite::arena, session);
        var original = over.former().map(Rewrite::original).orElse(outgoing);
        long paidTotal = OverwriteCost.sumAssignmentSouls(over.added().map(Rewrite::paid).orElse(0L), paid);
        var rewrite = new Rewrite(UUID.randomUUID(), change.author(), original, change.destination(), paidTotal, installed, created,
                over.bound());
        store(change.holder(), prior, outgoing.power(), exchanged(prior, change.destination(), outgoing), Optional.of(rewrite));
        return true;
    }

    public boolean commitRestore(Restore restore, Slot outgoing) {
        if (!isCurrent(restore) || !Objects.equals(restore.expectedCurrent(), outgoing.power())) return false;
        var prior = view(restore.holder());
        store(restore.holder(), prior, outgoing.power(), exchanged(prior, restore.original().power(), outgoing),
                prior.rewrite().flatMap(Rewrite::arena).flatMap(ArenaBound::covered));
        return true;
    }

    private static Map<ResourceLocation, Slot> exchanged(View prior, @Nullable ResourceLocation installed, Slot outgoing) {
        var archives = new HashMap<>(prior.archived());
        if (installed != null) archives.remove(installed);
        if (outgoing.power() != null) archives.put(outgoing.power(), outgoing);
        return archives;
    }

    /** Native acquisition ends the active rewrite and leaves every dormant slot intact. */
    public boolean endNativeChange(UUID holder, UUID rewriteId) {
        var prior = view(holder);
        var ended = prior.rewrite().filter(rewrite -> rewrite.id().equals(rewriteId));
        if (ended.isEmpty()) return false;
        store(holder, prior, ended.get().current(), prior.archived(), Optional.empty());
        return true;
    }

    /** The caller supplies the requesting holder's identity, never the original writer's. */
    public boolean discardArchive(UUID holder, ResourceLocation power) {
        var prior = view(holder);
        if (!prior.archived().containsKey(power)) return false;
        var archives = new HashMap<>(prior.archived());
        archives.remove(power);
        put(holder, prior, archives, prior.rewrite());
        return true;
    }

    /**
     * The server died, and the disk may have the holder from before the last changes in here. The race he has tells which
     * state is his. One with a rewrite comes first: undoing that once more loses nothing, forgetting it would.
     */
    void settle(UUID holder, @Nullable ResourceLocation race) {
        if (!isUnsure(holder)) return;
        sure(holder);
        var live = view(holder);
        var before = earlier.getOrDefault(holder, List.of());
        var written = Stream.concat(Stream.of(live), before.stream().map(Earlier::view))
                .filter(view -> view.rewrite().filter(rewrite -> Objects.equals(rewrite.current(), race)).isPresent()).findFirst();
        var his = written.or(() -> live.rewrite().isEmpty() ? Optional.of(live)
                : before.stream().filter(state -> Objects.equals(state.race(), race)).map(Earlier::view).findFirst()).orElse(live);
        put(holder, live, his.archived(), written.flatMap(View::rewrite));
    }

    /**
     * A rewind has put the holder back to a mark, and it leaves these archives alone. So the rewrite of that time goes on
     * with him, or the one written since ends if he had none. What was put away for him since stays.
     *
     * @param marked what {@link #saveActive} kept at the mark
     */
    void rewindTo(RaceArchives marked, UUID holder) {
        var now = view(holder);
        var then = marked.view(holder);
        if (now.rewrite().map(Rewrite::id).equals(then.rewrite().map(Rewrite::id))) return;
        var until = now.rewrite().isPresent() ? now.rewrite().get().current() : then.rewrite().orElseThrow().original().power();
        var again = then.rewrite().isPresent() ? then.rewrite().get().current() : now.rewrite().orElseThrow().original().power();
        var archives = new HashMap<>(now.archived());
        if (again != null) archives.remove(again);
        archives.putAll(then.archived());
        store(holder, now, until, archives, then.rewrite());
    }

    /** @param race what the holder was until now; the disk has him like that until the world is saved */
    private void store(UUID holder, View prior, @Nullable ResourceLocation race, Map<ResourceLocation, Slot> archives,
            Optional<Rewrite> rewrite) {
        givenBack(holder, new Earlier(holder, prior, race));
        put(holder, prior, archives, rewrite);
    }

    private void put(UUID holder, View prior, Map<ResourceLocation, Slot> archives, Optional<Rewrite> rewrite) {
        // Keep the revision even when empty, so a previously issued ticket cannot become current again.
        holders.put(holder, new View(Math.incrementExact(prior.revision()), archives, rewrite));
        earlier.remove(holder);
        writeSoon();
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var before = new HashMap<>(earlier);
        for (var state : heldBack()) {
            var states = before.computeIfAbsent(state.holder(), id -> new ArrayList<>());
            if (states.stream().noneMatch(state::sameAs)) states.add(state);
        }
        tag.put("holders", saveRows(holders.keySet(), before));
        saveUnsure(tag);
        return tag;
    }

    /** Everybody whose race is overwritten now, in the form that {@link #load} reads; null if there is nobody. */
    @Nullable CompoundTag saveActive() {
        var active = activeHolders();
        if (active.isEmpty()) return null;
        var tag = new CompoundTag();
        tag.put("holders", saveRows(active, Map.of()));
        return tag;
    }

    private ListTag saveRows(Set<UUID> of, Map<UUID, List<Earlier>> before) {
        var saved = new ListTag();
        for (UUID holder : of) {
            var row = saveView(view(holder));
            row.putUUID("holder", holder);
            var states = new ListTag();
            for (var state : before.getOrDefault(holder, List.of())) {
                var entry = saveView(state.view());
                if (state.race() != null) entry.putString("race", state.race().toString());
                states.add(entry);
            }
            if (!states.isEmpty()) row.put("earlier", states);
            saved.add(row);
        }
        return saved;
    }

    private static CompoundTag saveView(View view) {
        var row = new CompoundTag();
        row.putLong("revision", view.revision());
        var archived = new ListTag();
        view.archived().values().forEach(slot -> archived.add(slot.save()));
        row.put("archived", archived);
        view.rewrite().ifPresent(rewrite -> row.put("rewrite", saveRewrite(rewrite)));
        return row;
    }

    private static CompoundTag saveRewrite(Rewrite rewrite) {
        var active = new CompoundTag();
        active.putUUID("id", rewrite.id());
        active.putUUID("author", rewrite.author());
        active.put("original", rewrite.original().save());
        active.putLong("paid", rewrite.paid());
        active.putLong("created", rewrite.created());
        rewrite.installed().ifPresent(slot -> active.put("installed", slot.save()));
        if (rewrite.current() != null) active.putString("current", rewrite.current().toString());
        rewrite.arena().ifPresent(arena -> arena.save(active, RaceArchives::saveRewrite));
        return active;
    }

    static RaceArchives load(CompoundTag tag, HolderLookup.Provider registries) {
        var data = new RaceArchives();
        for (Tag item : tag.getList("holders", Tag.TAG_COMPOUND)) {
            var row = (CompoundTag) item;
            if (!row.hasUUID("holder") || row.getLong("revision") <= 0) continue;
            var holder = row.getUUID("holder");
            data.holders.put(holder, loadView(row));
            var states = new ArrayList<Earlier>();
            for (Tag entry : row.getList("earlier", Tag.TAG_COMPOUND)) {
                var state = (CompoundTag) entry;
                states.add(new Earlier(holder, loadView(state), parseId(state, "race")));
            }
            if (!states.isEmpty()) data.earlier.put(holder, states);
        }
        data.loadUnsure(tag);
        return data;
    }

    private static View loadView(CompoundTag row) {
        var slots = new HashMap<ResourceLocation, Slot>();
        for (Tag entry : row.getList("archived", Tag.TAG_COMPOUND)) {
            Slot.load((CompoundTag) entry).filter(slot -> slot.power() != null).ifPresent(slot -> slots.put(slot.power(), slot));
        }
        return new View(row.getLong("revision"), slots, loadRewrite(row.getCompound("rewrite")));
    }

    private static Optional<Rewrite> loadRewrite(CompoundTag tag) {
        if (!tag.hasUUID("id") || !tag.hasUUID("author") || !tag.contains("original", Tag.TAG_COMPOUND)) return Optional.empty();
        var current = parseId(tag, "current");
        if (tag.contains("current") && current == null) return Optional.empty();
        return Slot.load(tag.getCompound("original")).map(original -> new Rewrite(tag.getUUID("id"), tag.getUUID("author"),
                original, current, Math.max(0, tag.getLong("paid")),
                Slot.load(tag.getCompound("installed")).filter(slot -> Objects.equals(slot.power(), current)), tag.getLong("created"),
                ArenaBound.load(tag, RaceArchives::loadRewrite)));
    }

    private static @Nullable ResourceLocation parseId(CompoundTag tag, String key) {
        if (!tag.contains(key, Tag.TAG_STRING)) return null;
        var id = ResourceLocation.tryParse(tag.getString(key));
        return id != null && !id.getPath().isEmpty() ? id : null;
    }
}
