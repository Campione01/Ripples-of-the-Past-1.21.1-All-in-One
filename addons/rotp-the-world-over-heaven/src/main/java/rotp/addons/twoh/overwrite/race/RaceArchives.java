package rotp.addons.twoh.overwrite.race;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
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

    /** A detached copy of one native power. The power's own codec interprets the payload. */
    public record Slot(ResourceLocation power, CompoundTag data) {
        public Slot {
            Objects.requireNonNull(power);
            data = data.copy();
        }

        @Override public CompoundTag data() { return data.copy(); }

        private CompoundTag save() {
            var tag = new CompoundTag();
            tag.putString("power", power.toString());
            tag.put("data", data.copy());
            return tag;
        }

        private static Optional<Slot> load(CompoundTag tag) {
            var id = parseId(tag, "power");
            return id != null && tag.contains("data", Tag.TAG_COMPOUND)
                    ? Optional.of(new Slot(id, tag.getCompound("data"))) : Optional.empty();
        }
    }

    /**
     * What the changes of somebody's race have come to since the first one that can still be undone.
     *
     * @param original  what they took from him, each as it was when it went; an undo gives exactly these back
     * @param alone     which of the original ones were taken by themselves, and not for another race
     * @param written   what they gave him and he still has, oldest first; an undo takes these away
     * @param installed those written as they were when they came, as far as that is known
     * @param main      his main power before the first of them, null without any
     * @param created   the game time in ticks of the last change; 0 in a world saved before it was kept
     * @param arena     set while it is to end with his Dark Dimension
     */
    public record Rewrite(UUID id, UUID author, List<Slot> original, Set<ResourceLocation> alone, List<ResourceLocation> written,
            List<Slot> installed, @Nullable ResourceLocation main, long paid, long created, Optional<ArenaBound<Rewrite>> arena) {
        public Rewrite {
            original = List.copyOf(original);
            alone = Set.copyOf(alone);
            written = List.copyOf(written);
            installed = List.copyOf(installed);
        }

        /** Whether all of it can be given to him once more. */
        boolean resumable() {
            return powers(installed).containsAll(written);
        }

        /** Whether it took the place of what he held: he has another body for it, or none. */
        private boolean replaced() {
            return !alone.containsAll(powers(original)) || written.stream().anyMatch(RaceRule::replaces);
        }

        /** What of these he would have to give up for it if he held them. */
        List<ResourceLocation> displaced(RaceHeld held) {
            var replaced = replaced() ? RaceRule.outgoing(held, null) : List.<ResourceLocation>of();
            return held.types().stream().filter(power -> alone.contains(power) || replaced.contains(power))
                    .filter(power -> !written.contains(power)).toList();
        }

        /** Whether he holds all that was written, and nothing has come in the place of what was taken. */
        boolean standsWhole(RaceHeld held) {
            return remaining(held).equals(Optional.of(this));
        }

        /**
         * What can still be undone, seeing what he holds now. A power that was written and that he has lost since is nothing
         * to undo any more. When it had taken the place of others, or when a human has come by such a power himself, those
         * others stay in his archive for good; so does one that was taken by itself once he has got it again, and not only
         * along with what was written. Of a change that has nothing left, the one it covered goes on.
         */
        Optional<Rewrite> remaining(RaceHeld held) {
            var still = written.stream().filter(held::has).toList();
            boolean human = written.stream().noneMatch(RaceRule::replaces);
            boolean stands = human ? RaceRule.outgoing(held, null).isEmpty() : still.stream().anyMatch(RaceRule::replaces);
            var back = original.stream().filter(slot -> !alone.contains(slot.power()) ? stands
                    : written.contains(slot.power()) ? held.has(slot.power())
                            : !held.has(slot.power()) || RaceRule.comesAlong(slot.power(), still)).toList();
            if (still.equals(written) && back.equals(original)) return Optional.of(this);
            if (still.isEmpty() && back.isEmpty()) {
                return arena.flatMap(ArenaBound::covered).flatMap(covered -> covered.remaining(held));
            }
            var backAlone = alone.stream().filter(powers(back)::contains).collect(Collectors.toSet());
            return Optional.of(new Rewrite(id, author, back, backAlone, still,
                    installed.stream().filter(slot -> still.contains(slot.power())).toList(), main, paid, created, arena));
        }

        /** Every power it has to do with. */
        private Stream<ResourceLocation> powersOfIt() {
            return Stream.of(written.stream(), powers(original).stream(),
                    arena.flatMap(ArenaBound::covered).stream().flatMap(Rewrite::powersOfIt)).flatMap(each -> each);
        }
    }

    /** Several changes one after the other, as if they had been one. */
    private static final class Sum {
        private final List<Slot> original = new ArrayList<>();
        private final Set<ResourceLocation> alone = new HashSet<>();
        private final List<ResourceLocation> written = new ArrayList<>();
        private final List<Slot> installed = new ArrayList<>();

        void add(Rewrite change) {
            add(change.original(), change.alone(), change.written(), change.installed());
        }

        void add(List<Slot> taken, Set<ResourceLocation> takenAlone, List<ResourceLocation> given, List<Slot> asGiven) {
            for (var slot : taken) {
                installed.removeIf(mine -> mine.power().equals(slot.power()));
                // What an earlier change had given him was never his own, and of his own the first state counts.
                if (written.remove(slot.power()) || powers(original).contains(slot.power())) continue;
                var own = RaceRule.comesAlong(slot.power(), written) ? hamonBeforeUltimate(slot) : Optional.of(slot);
                if (own.isEmpty()) continue;
                original.add(own.get());
                if (takenAlone.contains(slot.power())) alone.add(slot.power());
            }
            written.addAll(given);
            installed.addAll(asGiven);
        }

        /**
         * His own Hamon under the one that the written Ultimate Lifeform had lent him, by what rotp_ul's UltimateLifeformData
         * keeps of it; empty if he had none. An Ultimate Lifeform that keeps nothing of it has lent nothing.
         */
        private Optional<Slot> hamonBeforeUltimate(Slot taken) {
            var ultimate = installed.stream().filter(slot -> RaceChange.ULTIMATE.equals(slot.power())).map(Slot::data)
                    .filter(data -> data.contains("HamonBefore")).findFirst();
            if (ultimate.isEmpty()) return Optional.of(taken);
            var before = ultimate.get().getCompound("HamonBefore");
            return before.getBoolean("Held") ? Optional.of(new Slot(taken.power(), before.getCompound("Data"))) : Optional.empty();
        }

        boolean isNothing() {
            return original.isEmpty() && written.isEmpty();
        }
    }

    /** Archives exposed to the holder; the initial restore point belongs to its active rewrite. */
    public record View(long revision, Map<ResourceLocation, Slot> archived, Optional<Rewrite> rewrite) {
        public View { archived = Map.copyOf(archived); }
    }

    /** What was kept for the holder until his powers changed, and those he held then. */
    record Earlier(UUID holder, View view, Set<ResourceLocation> held) {
        Earlier {
            held = Set.copyOf(held);
        }

        /** Of two such states only the later one is ever asked for. */
        private boolean sameAs(Earlier other) {
            return held.equals(other.held) && view.rewrite().map(Rewrite::written).equals(other.view.rewrite().map(Rewrite::written));
        }
    }

    /**
     * @param outgoing what goes for the new one, in this order
     * @param alone    the one that goes is taken by itself, and not for another race
     */
    public record Change(UUID holder, long revision, UUID author, RaceHeld held, List<ResourceLocation> outgoing,
            @Nullable ResourceLocation destination, Optional<Slot> archiveToInstall, boolean alone) {}

    /**
     * @param written  what goes, the last one written first: an earlier one can be what a later one stands on
     * @param original what comes back
     * @param alone    see {@link Rewrite}
     * @param main     his main power once it is undone, null without any
     */
    public record Restore(UUID holder, long revision, UUID rewriteId, List<ResourceLocation> written, List<Slot> original,
            Set<ResourceLocation> alone, @Nullable ResourceLocation main) {}

    private static List<ResourceLocation> powers(List<Slot> slots) {
        return slots.stream().map(Slot::power).toList();
    }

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
        var active = new HashSet<UUID>();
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

    public Optional<Change> planChange(UUID holder, UUID author, RaceHeld held, @Nullable ResourceLocation destination) {
        if (!RaceRule.changes(held, destination)) return Optional.empty();
        var view = view(holder);
        Slot archive = destination != null ? view.archived().get(destination) : null;
        return Optional.of(new Change(holder, view.revision(), author, held, RaceRule.outgoing(held, destination), destination,
                Optional.ofNullable(archive), false));
    }

    /** Takes this one power and leaves the others; empty if he does not hold it. */
    public Optional<Change> planTaking(UUID holder, UUID author, RaceHeld held, ResourceLocation power) {
        return !held.has(power) ? Optional.empty() : Optional.of(new Change(holder, view(holder).revision(), author, held,
                List.of(power), null, Optional.empty(), true));
    }

    public Optional<Restore> planAuthorRestore(UUID holder, UUID author, RaceHeld held) {
        return standing(holder, held).filter(rewrite -> rewrite.author().equals(author))
                .flatMap(rewrite -> planSystemRestore(holder, held));
    }

    /** Call only from an authoritative lifecycle event. No target self-withdrawal action is exposed. */
    public Optional<Restore> planSystemRestore(UUID holder, RaceHeld held) {
        return standing(holder, held).map(rewrite -> new Restore(holder, view(holder).revision(), rewrite.id(),
                List.copyOf(rewrite.written().reversed()), rewrite.original(), rewrite.alone(), rewrite.main()));
    }

    private Optional<Rewrite> standing(UUID holder, RaceHeld held) {
        return view(holder).rewrite().flatMap(rewrite -> rewrite.remaining(held));
    }

    public boolean isCurrent(Change change) {
        var now = change.alone() ? planTaking(change.holder(), change.author(), change.held(), change.outgoing().getFirst())
                : planChange(change.holder(), change.author(), change.held(), change.destination());
        return now.filter(change::equals).isPresent();
    }

    public boolean isCurrent(Restore restore, RaceHeld held) {
        return planSystemRestore(restore.holder(), held).filter(restore::equals).isPresent();
    }

    /** Apply only after native exchange succeeds and returns what went. A failed exchange changes no archive. */
    public boolean commitChange(Change change, List<Slot> outgoing) {
        return commitChange(change, outgoing, 0);
    }

    public boolean commitChange(Change change, List<Slot> outgoing, long paid) {
        return commitChange(change, outgoing, paid, Optional.empty(), 0, Optional.empty());
    }

    /**
     * @param created the game time in ticks
     * @param session the Dark Dimension it is to end with; empty if it lasts
     */
    boolean commitChange(Change change, List<Slot> outgoing, long paid, Optional<Slot> installed, long created,
            Optional<UUID> session) {
        if (!isCurrent(change) || !powers(outgoing).equals(change.outgoing())) return false;
        if (paid < 0) throw new IllegalArgumentException("Negative race overwrite price");
        if (installed.isPresent() && !installed.get().power().equals(change.destination())) return false;
        var prior = view(change.holder());
        var there = standing(change.holder(), change.held());
        var over = ArenaBound.over(there, Rewrite::arena, session);
        var sum = new Sum();
        over.former().ifPresent(sum::add);
        // The new one lasts, and what was to end with an arena has come between it and the last one that does.
        if (over.former().isPresent() && !over.former().equals(there)) there.ifPresent(sum::add);
        sum.add(outgoing, change.alone() ? Set.copyOf(change.outgoing()) : Set.of(),
                change.destination() != null ? List.of(change.destination()) : List.of(), installed.stream().toList());
        long paidTotal = OverwriteCost.sumAssignmentSouls(over.added().map(Rewrite::paid).orElse(0L), paid);
        var main = over.former().isPresent() ? over.former().get().main() : change.held().main();
        var rewrite = sum.isNothing() ? over.bound().flatMap(ArenaBound::covered)
                : Optional.of(new Rewrite(UUID.randomUUID(), change.author(), sum.original, sum.alone, sum.written, sum.installed,
                        main, paidTotal, created, over.bound()));
        store(change.holder(), prior, change.held().types(), exchanged(prior, Optional.ofNullable(change.destination()).stream().toList(),
                outgoing), rewrite);
        return true;
    }

    public boolean commitRestore(Restore restore, RaceHeld held, List<Slot> outgoing) {
        return commitRestore(restore, held, outgoing, powers(restore.original()));
    }

    /**
     * @param held      what he held before it was undone
     * @param givenBack those of the original ones that have come back; any other stays in his archive
     */
    boolean commitRestore(Restore restore, RaceHeld held, List<Slot> outgoing, List<ResourceLocation> givenBack) {
        if (!isCurrent(restore, held) || !powers(outgoing).equals(restore.written())) return false;
        var prior = view(restore.holder());
        store(restore.holder(), prior, held.types(), exchanged(prior, givenBack, outgoing),
                standing(restore.holder(), held).flatMap(Rewrite::arena).flatMap(ArenaBound::covered));
        return true;
    }

    private static Map<ResourceLocation, Slot> exchanged(View prior, List<ResourceLocation> installed, List<Slot> outgoing) {
        var archives = new HashMap<>(prior.archived());
        archives.keySet().removeAll(installed);
        outgoing.forEach(slot -> archives.put(slot.power(), slot));
        return archives;
    }

    /** Ends the active rewrite and leaves every dormant slot intact. */
    public boolean endNativeChange(UUID holder, UUID rewriteId) {
        var prior = view(holder);
        var ended = prior.rewrite().filter(rewrite -> rewrite.id().equals(rewriteId));
        if (ended.isEmpty()) return false;
        store(holder, prior, ended.get().written(), prior.archived(), Optional.empty());
        return true;
    }

    /** After he has got or lost a power by himself: only what of his rewrite can still be undone goes on. */
    void observe(UUID holder, RaceHeld held) {
        var prior = view(holder);
        var left = standing(holder, held);
        if (prior.rewrite().isEmpty() || left.equals(prior.rewrite())) return;
        store(holder, prior, prior.rewrite().get().written(), prior.archived(), left);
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
     * The server died, and the disk may have the holder from before the last changes in here. The powers he holds tell which
     * state is his. One with a rewrite comes first: undoing that once more loses nothing, forgetting it would.
     */
    void settle(UUID holder, RaceHeld held) {
        if (!isUnsure(holder)) return;
        sure(holder);
        var live = view(holder);
        var before = earlier.getOrDefault(holder, List.of());
        var states = Stream.concat(Stream.of(live), before.stream().map(Earlier::view)).toList();
        var written = states.stream().filter(view -> view.rewrite().filter(rewrite -> rewrite.standsWhole(held)).isPresent()).findFirst();
        // He can have learned something else in the meantime.
        var concerned = states.stream().flatMap(view -> view.rewrite().stream()).flatMap(Rewrite::powersOfIt)
                .collect(Collectors.toSet());
        var his = written.or(() -> live.rewrite().isEmpty() ? Optional.of(live)
                : before.stream().filter(state -> concerned.stream().allMatch(power -> state.held().contains(power) == held.has(power)))
                        .map(Earlier::view).findFirst()).orElse(live);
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
        if (now.rewrite().equals(then.rewrite())) return;
        var until = now.rewrite().isPresent() ? now.rewrite().get().written() : powers(then.rewrite().orElseThrow().original());
        var again = then.rewrite().isPresent() ? then.rewrite().get().written() : powers(now.rewrite().orElseThrow().original());
        var archives = new HashMap<>(now.archived());
        archives.keySet().removeAll(again);
        archives.putAll(then.archived());
        store(holder, now, until, archives, then.rewrite());
    }

    /** @param held what the holder had until now; the disk has him like that until the world is saved */
    private void store(UUID holder, View prior, Collection<ResourceLocation> held, Map<ResourceLocation, Slot> archives,
            Optional<Rewrite> rewrite) {
        givenBack(holder, new Earlier(holder, prior, Set.copyOf(held)));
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
                entry.put("held", saveIds(state.held()));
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
        row.put("archived", saveSlots(view.archived().values()));
        view.rewrite().ifPresent(rewrite -> row.put("rewrite", saveRewrite(rewrite)));
        return row;
    }

    private static CompoundTag saveRewrite(Rewrite rewrite) {
        var active = new CompoundTag();
        active.putUUID("id", rewrite.id());
        active.putUUID("author", rewrite.author());
        active.put("original", saveSlots(rewrite.original()));
        active.put("alone", saveIds(rewrite.alone()));
        active.put("written", saveIds(rewrite.written()));
        active.put("installed", saveSlots(rewrite.installed()));
        if (rewrite.main() != null) active.putString("main", rewrite.main().toString());
        active.putLong("paid", rewrite.paid());
        active.putLong("created", rewrite.created());
        rewrite.arena().ifPresent(arena -> arena.save(active, RaceArchives::saveRewrite));
        return active;
    }

    private static ListTag saveSlots(Collection<Slot> slots) {
        var saved = new ListTag();
        slots.forEach(slot -> saved.add(slot.save()));
        return saved;
    }

    private static ListTag saveIds(Collection<ResourceLocation> ids) {
        var saved = new ListTag();
        ids.forEach(id -> saved.add(StringTag.valueOf(id.toString())));
        return saved;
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
                loadIds(state, "held", "race").ifPresent(held -> states.add(new Earlier(holder, loadView(state), Set.copyOf(held))));
            }
            if (!states.isEmpty()) data.earlier.put(holder, states);
        }
        data.loadUnsure(tag);
        return data;
    }

    private static View loadView(CompoundTag row) {
        var slots = new HashMap<ResourceLocation, Slot>();
        for (Tag entry : row.getList("archived", Tag.TAG_COMPOUND)) {
            Slot.load((CompoundTag) entry).ifPresent(slot -> slots.put(slot.power(), slot));
        }
        return new View(row.getLong("revision"), slots, loadRewrite(row.getCompound("rewrite")));
    }

    private static Optional<Rewrite> loadRewrite(CompoundTag tag) {
        if (!tag.hasUUID("id") || !tag.hasUUID("author")) return Optional.empty();
        var original = loadSlots(tag.get("original"));
        var written = loadIds(tag, "written", "current");
        var alone = loadIds(tag, "alone");
        if (original.isEmpty() || written.isEmpty() || alone.isEmpty()) return Optional.empty();
        var installed = loadSlots(tag.get("installed")).orElse(List.of()).stream()
                .filter(slot -> written.get().contains(slot.power())).toList();
        // While somebody could hold only one power, that one was the main one.
        var main = tag.contains("written") || original.get().isEmpty() ? parseId(tag, "main") : original.get().getFirst().power();
        return Optional.of(new Rewrite(tag.getUUID("id"), tag.getUUID("author"), original.get(), Set.copyOf(alone.get()), written.get(),
                installed, main, Math.max(0, tag.getLong("paid")), tag.getLong("created"), ArenaBound.load(tag, RaceArchives::loadRewrite)));
    }

    /**
     * Empty when one of them cannot be read. While somebody could hold only one power the world kept a single slot in the
     * place of the list, marked "empty" for a human.
     */
    private static Optional<List<Slot>> loadSlots(@Nullable Tag saved) {
        if (saved instanceof CompoundTag one) {
            return one.getBoolean("empty") ? !one.contains("power") && !one.contains("data") ? Optional.of(List.of()) : Optional.empty()
                    : Slot.load(one).map(List::of);
        }
        if (!(saved instanceof ListTag rows)) return Optional.empty();
        var slots = new ArrayList<Slot>();
        for (Tag row : rows) {
            if (!(row instanceof CompoundTag each)) return Optional.empty();
            var slot = Slot.load(each);
            if (slot.isEmpty()) return Optional.empty();
            slots.add(slot.get());
        }
        return Optional.of(slots);
    }

    /**
     * Empty when one of them cannot be read.
     *
     * @param single the key of the one power that worlds saved before the list have in its place, absent for a human
     */
    private static Optional<List<ResourceLocation>> loadIds(CompoundTag tag, String key, String single) {
        if (tag.contains(key)) return loadIds(tag, key);
        var id = parseId(tag, single);
        return id != null ? Optional.of(List.of(id)) : tag.contains(single) ? Optional.empty() : Optional.of(List.of());
    }

    private static Optional<List<ResourceLocation>> loadIds(CompoundTag tag, String key) {
        var ids = new ArrayList<ResourceLocation>();
        for (Tag saved : tag.getList(key, Tag.TAG_STRING)) {
            var id = parseId(saved.getAsString());
            if (id == null) return Optional.empty();
            ids.add(id);
        }
        return Optional.of(ids);
    }

    private static @Nullable ResourceLocation parseId(CompoundTag tag, String key) {
        return tag.contains(key, Tag.TAG_STRING) ? parseId(tag.getString(key)) : null;
    }

    private static @Nullable ResourceLocation parseId(String saved) {
        var id = ResourceLocation.tryParse(saved);
        return id != null && !id.getPath().isEmpty() ? id : null;
    }
}
