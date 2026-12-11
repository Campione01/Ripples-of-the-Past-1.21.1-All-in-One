package rotp.addons.twoh.overwrite.race;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.core.api.history.HistoryPreservation;

/** Server-thread archive indexed by logical holder, independent of who wrote the current race. */
public final class RaceArchives extends SavedData {
    public static final String DATA_NAME = "rotp_twoh_race_archives";
    private static final Factory<RaceArchives> FACTORY = new Factory<>(RaceArchives::new, RaceArchives::load);
    private static final View EMPTY = new View(0, Map.of(), Optional.empty());

    private final Map<UUID, View> holders = new HashMap<>();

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

    public record Rewrite(UUID id, UUID author, Slot original, @Nullable ResourceLocation current, long paid,
            Optional<Slot> installed) {}

    /** Archives exposed to the holder; the initial restore point belongs to its active rewrite. */
    public record View(long revision, Map<ResourceLocation, Slot> archived, Optional<Rewrite> rewrite) {
        public View { archived = Map.copyOf(archived); }
    }

    public record Change(UUID holder, long revision, UUID author, @Nullable ResourceLocation expectedCurrent,
            @Nullable ResourceLocation destination, Optional<Slot> archiveToInstall) {}

    public record Restore(UUID holder, long revision, UUID rewriteId, @Nullable ResourceLocation expectedCurrent,
            Slot original) {}

    public View view(UUID holder) {
        return holders.getOrDefault(holder, EMPTY);
    }

    Set<UUID> activeHolders() {
        var active = new java.util.HashSet<UUID>();
        holders.forEach((holder, view) -> { if (view.rewrite().isPresent()) active.add(holder); });
        return Set.copyOf(active);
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
        return commitChange(change, outgoing, paid, Optional.empty());
    }

    boolean commitChange(Change change, Slot outgoing, long paid, Optional<Slot> installed) {
        if (!isCurrent(change) || !Objects.equals(change.expectedCurrent(), outgoing.power())) return false;
        if (paid < 0) throw new IllegalArgumentException("Negative race overwrite price");
        if (installed.isPresent() && !Objects.equals(installed.get().power(), change.destination())) return false;
        var prior = view(change.holder());
        var previous = prior.rewrite().filter(rewrite -> Objects.equals(rewrite.current(), outgoing.power()));
        var original = previous.map(Rewrite::original).orElse(outgoing);
        long paidTotal = OverwriteCost.sumAssignmentSouls(previous.map(Rewrite::paid).orElse(0L), paid);
        var rewrite = new Rewrite(UUID.randomUUID(), change.author(), original, change.destination(), paidTotal, installed);
        store(change.holder(), prior, exchanged(prior, change.destination(), outgoing), Optional.of(rewrite));
        return true;
    }

    public boolean commitRestore(Restore restore, Slot outgoing) {
        if (!isCurrent(restore) || !Objects.equals(restore.expectedCurrent(), outgoing.power())) return false;
        var prior = view(restore.holder());
        store(restore.holder(), prior, exchanged(prior, restore.original().power(), outgoing), Optional.empty());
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
        if (prior.rewrite().filter(rewrite -> rewrite.id().equals(rewriteId)).isEmpty()) return false;
        store(holder, prior, prior.archived(), Optional.empty());
        return true;
    }

    /** The caller supplies the requesting holder's identity, never the original writer's. */
    public boolean discardArchive(UUID holder, ResourceLocation power) {
        var prior = view(holder);
        if (!prior.archived().containsKey(power)) return false;
        var archives = new HashMap<>(prior.archived());
        archives.remove(power);
        store(holder, prior, archives, prior.rewrite());
        return true;
    }

    private void store(UUID holder, View prior, Map<ResourceLocation, Slot> archives, Optional<Rewrite> rewrite) {
        // Keep the revision even when empty, so a previously issued ticket cannot become current again.
        holders.put(holder, new View(Math.incrementExact(prior.revision()), archives, rewrite));
        setDirty();
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var saved = new ListTag();
        holders.forEach((holder, view) -> {
            var row = new CompoundTag();
            row.putUUID("holder", holder);
            row.putLong("revision", view.revision());
            var archived = new ListTag();
            view.archived().values().forEach(slot -> archived.add(slot.save()));
            row.put("archived", archived);
            view.rewrite().ifPresent(rewrite -> {
                var active = new CompoundTag();
                active.putUUID("id", rewrite.id());
                active.putUUID("author", rewrite.author());
                active.put("original", rewrite.original().save());
                active.putLong("paid", rewrite.paid());
                rewrite.installed().ifPresent(slot -> active.put("installed", slot.save()));
                if (rewrite.current() != null) active.putString("current", rewrite.current().toString());
                row.put("rewrite", active);
            });
            saved.add(row);
        });
        tag.put("holders", saved);
        return tag;
    }

    static RaceArchives load(CompoundTag tag, HolderLookup.Provider registries) {
        var data = new RaceArchives();
        for (Tag item : tag.getList("holders", Tag.TAG_COMPOUND)) {
            var row = (CompoundTag) item;
            long revision = row.getLong("revision");
            if (!row.hasUUID("holder") || revision <= 0) continue;
            var slots = new HashMap<ResourceLocation, Slot>();
            for (Tag entry : row.getList("archived", Tag.TAG_COMPOUND)) {
                Slot.load((CompoundTag) entry).filter(slot -> slot.power() != null).ifPresent(slot -> slots.put(slot.power(), slot));
            }
            data.holders.put(row.getUUID("holder"), new View(revision, slots, loadRewrite(row.getCompound("rewrite"))));
        }
        return data;
    }

    private static Optional<Rewrite> loadRewrite(CompoundTag tag) {
        if (!tag.hasUUID("id") || !tag.hasUUID("author") || !tag.contains("original", Tag.TAG_COMPOUND)) return Optional.empty();
        var current = parseId(tag, "current");
        if (tag.contains("current") && current == null) return Optional.empty();
        return Slot.load(tag.getCompound("original")).map(original -> new Rewrite(tag.getUUID("id"), tag.getUUID("author"),
                original, current, Math.max(0, tag.getLong("paid")),
                Slot.load(tag.getCompound("installed")).filter(slot -> Objects.equals(slot.power(), current))));
    }

    private static @Nullable ResourceLocation parseId(CompoundTag tag, String key) {
        if (!tag.contains(key, Tag.TAG_STRING)) return null;
        var id = ResourceLocation.tryParse(tag.getString(key));
        return id != null && !id.getPath().isEmpty() ? id : null;
    }
}
