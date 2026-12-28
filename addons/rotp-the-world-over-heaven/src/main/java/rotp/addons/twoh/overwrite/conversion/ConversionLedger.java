package rotp.addons.twoh.overwrite.conversion;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.overwrite.LedgerData;
import rotp.addons.twoh.overwrite.conversion.VesselLocations.Kind;
import rotp.addons.twoh.overwrite.conversion.VesselLocations.Site;
import rotp.addons.twoh.overwrite.conversion.VesselLocations.Token;
import rotp.addons.twoh.overwrite.conversion.body.WalkingForm;
import rotp.addons.twoh.realm.RealmRecovery.ReturnPoint;

/**
 * The overworld owns conversion identity even when the representation changes level. An overwrite and its undo are on the
 * disk at the end of their tick. Where a thing is by now is only saved with the world: things move all the time.
 */
final class ConversionLedger extends LedgerData<ConversionLedger.Entry> {
    static final String NAME = "rotp_twoh_conversions";
    /** The file of the core that says which player is in a thing. */
    private static final String BINDINGS = "jojo_ripples_player_vessels";
    static final Factory<ConversionLedger> FACTORY = new Factory<>(ConversionLedger::new, ConversionLedger::load, null);

    private final Map<UUID, Entry> records = new LinkedHashMap<>();
    private final Map<UUID, Entry> newest = new HashMap<>();
    private final Map<UUID, Entry> subjects = new HashMap<>();
    private final Map<UUID, Entry> bodies = new HashMap<>();
    private final Map<GlobalPos, Entry> blocks = new HashMap<>();
    private final Map<UUID, List<Entry>> carriers = new HashMap<>();

    static ConversionLedger get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    @Nullable Entry get(UUID id) { return records.get(id); }
    /** The being whose newest overwrite this is. One that lies under another can only be undone after that. */
    @Nullable Entry written(UUID write) { return newest.get(write); }
    @Nullable Entry subject(UUID id) { return subjects.get(id); }
    @Nullable Entry body(UUID id) { return bodies.get(id); }
    boolean hasBlocks() { return !blocks.isEmpty(); }
    /** Asked at every block change of the world. */
    @Nullable Entry block(ServerLevel level, BlockPos pos) {
        return hasBlocks() ? blocks.get(GlobalPos.of(level.dimension(), pos)) : null;
    }
    List<Entry> carriedBy(UUID carrier) { return List.copyOf(carriers.getOrDefault(carrier, List.of())); }
    List<Entry> entries() { return List.copyOf(records.values()); }

    void add(Entry entry) {
        insert(entry);
        writeSoon();
    }

    /**
     * @param cells the blocks the thing consists of, the one at its site first; empty while it does not stand as a block. Those of
     *              a being that walks about as a block are where that is settled, and its site is still the being's
     */
    void become(Entry entry, ConversionResult thing, Site site, List<Cell> cells) {
        requireFitting(site, cells, entry.walks());
        if (entry.misses == 0 && entry.thing.equals(thing) && entry.site.equals(site) && entry.cells.equals(cells)) return;
        unindexSite(entry);
        entry.thing = thing;
        entry.site = site;
        entry.cells = List.copyOf(cells);
        entry.misses = 0;
        indexSite(entry);
        setDirty();
    }

    private static void requireFitting(Site site, List<Cell> cells, boolean walks) {
        boolean fitting = site.kind() == Kind.BLOCK ? !cells.isEmpty() : cells.isEmpty() || walks && site.kind() == Kind.ENTITY;
        if (!fitting) throw new IllegalArgumentException(site + " with " + cells);
    }

    void phase(Entry entry, Phase phase) {
        unindexSite(entry);
        entry.phase = phase;
        indexSite(entry);
        if (phase == Phase.DEAD) changed(entry.id);
        setDirty();
    }

    /** Whether the world on the disk is one from before this being died. */
    boolean isDeathUnsaved(Entry entry) {
        return isUnsaved(entry.id);
    }

    /**
     * Adds the newest overwrite. One that lasts takes the place of those before it that would have ended with an arena: its undo
     * gives back what the being was before them.
     */
    void write(Entry entry, Write next) {
        newest.remove(entry.last().id(), entry);
        UUID arena = next.realm() == null ? entry.realm() : null;
        if (arena != null) {
            var ending = entry.writes.subList(entry.outlasting(arena), entry.writes.size());
            next = next.over(ending.getFirst().former());
            ending.clear();
        }
        entry.writes.add(next);
        entry.undoTo = Entry.NO_UNDO;
        newest.put(next.id(), entry);
        writeSoon();
    }

    /** @param kept how many overwrites stay, the oldest ones; at least one */
    void takeBack(Entry entry, int kept) {
        newest.remove(entry.last().id(), entry);
        entry.writes.subList(kept, entry.writes.size()).clear();
        entry.undoTo = Entry.NO_UNDO;
        newest.put(entry.last().id(), entry);
        writeSoon();
    }

    /** The oldest overwrites stay, this many of them; with none left the being is itself again. */
    void keep(Entry entry, int kept) {
        if (kept == 0) remove(entry);
        else takeBack(entry, kept);
    }

    /** Notes an undo for later. Of two it is the one that goes further back. */
    void waitForUndo(Entry entry, int kept) {
        if (entry.waits() && entry.undoTo <= kept) return;
        entry.undoTo = kept;
        writeSoon();
    }

    /** An undo that was noted is given up. */
    void cancelUndo(Entry entry) {
        if (!entry.waits()) return;
        entry.undoTo = Entry.NO_UNDO;
        writeSoon();
    }

    /** The being is itself again. */
    void remove(Entry entry) {
        if (!take(entry)) return;
        givenBack(entry.id, entry);
        writeSoon();
    }

    /** The being is dead for good, or something else than this record says. */
    void drop(Entry entry) {
        if (take(entry)) forget(entry.id);
    }

    private boolean take(Entry entry) {
        if (!records.remove(entry.id, entry)) return false;
        newest.remove(entry.last().id(), entry);
        subjects.remove(entry.subject, entry);
        unindexSite(entry);
        return true;
    }

    /** After a rewind has put this in the place of {@code before} and all records are in it. */
    void follow(ConversionLedger before) {
        takeOver(before);
        for (Entry entry : before.records.values()) {
            if (!subjects.containsKey(entry.subject)) givenBack(entry.id, entry);
        }
    }

    @Override
    public Collection<String> writtenAlong() {
        return List.of(BINDINGS);
    }

    private void insert(Entry entry) {
        if (records.containsKey(entry.id) || subjects.containsKey(entry.subject)) {
            throw new IllegalStateException("Duplicate conversion " + entry.id);
        }
        records.put(entry.id, entry);
        newest.put(entry.last().id(), entry);
        subjects.put(entry.subject, entry);
        indexSite(entry);
    }

    private void indexSite(Entry entry) {
        if (entry.phase != Phase.ACTIVE) return;
        if (entry.site.kind() == Kind.ENTITY) bodies.put(entry.site.entity(), entry);
        for (Cell cell : entry.cells) blocks.put(GlobalPos.of(entry.site.dimension(), cell.pos()), entry);
        if (entry.site.kind() == Kind.CARRIER) carriers.computeIfAbsent(entry.site.entity(), key -> new ArrayList<>()).add(entry);
    }

    private void unindexSite(Entry entry) {
        if (entry.site.kind() == Kind.ENTITY) bodies.remove(entry.site.entity(), entry);
        for (Cell cell : entry.cells) blocks.remove(GlobalPos.of(entry.site.dimension(), cell.pos()), entry);
        if (entry.site.kind() == Kind.CARRIER) {
            carriers.computeIfPresent(entry.site.entity(), (key, held) -> held.remove(entry) && held.isEmpty() ? null : held);
        }
    }

    enum Phase { ACTIVE, DEAD, PENDING_DEATH, WAITING_RESPAWN }

    /** A block of a thing, and what stood there before. */
    record Cell(BlockPos pos, BlockState stood) {
        private CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.put("Pos", NbtUtils.writeBlockPos(pos));
            tag.put("Stood", NbtUtils.writeBlockState(stood));
            return tag;
        }

        private static Cell load(CompoundTag tag, HolderLookup.Provider registries) {
            return new Cell(NbtUtils.readBlockPos(tag, "Pos").orElseThrow(() -> new IllegalArgumentException("A cell without a place")),
                    NbtUtils.readBlockState(registries.lookupOrThrow(Registries.BLOCK), tag.getCompound("Stood")));
        }
    }

    /**
     * A thing down to the state of the block or the components of the item, null and empty for a thing that is neither or whose
     * mod is missing. An entity is made anew.
     *
     * @param body what a creature was as it was given up, to be that one again; null for one that is made anew
     */
    record Shape(ConversionResult thing, @Nullable BlockState block, ItemStack item, @Nullable CompoundTag body) {
        Shape(ConversionResult thing, @Nullable BlockState block, ItemStack item) {
            this(thing, block, item, null);
        }

        static Shape of(ConversionResult thing) {
            return new Shape(thing, thing.blockState().orElse(null), thing.kind() == ConversionResult.Kind.ITEM
                    ? thing.itemStack().orElse(ItemStack.EMPTY) : ItemStack.EMPTY);
        }

        boolean isCreature() {
            return thing.kind() == ConversionResult.Kind.CREATURE;
        }

        private CompoundTag save(HolderLookup.Provider registries) {
            CompoundTag tag = saveThing(thing);
            if (block != null) tag.put("Block", NbtUtils.writeBlockState(block));
            if (!item.isEmpty()) tag.put("Item", item.save(registries));
            if (body != null) tag.put("Body", body.copy());
            return tag;
        }

        private static Shape load(CompoundTag tag, HolderLookup.Provider registries) {
            BlockState block = NbtUtils.readBlockState(registries.lookupOrThrow(Registries.BLOCK), tag.getCompound("Block"));
            return new Shape(loadThing(tag), block.isAir() ? null : block, ItemStack.parseOptional(registries, tag.getCompound("Item")),
                    tag.contains("Body") ? tag.getCompound("Body") : null);
        }
    }

    /**
     * One overwrite of the being.
     *
     * @param answers what was asked of it beside the result, as it was granted
     * @param realm   the arena it ends with
     * @param created the game time
     * @param former  the thing the being was before it, null when it was itself
     */
    record Write(UUID id, UUID author, ConversionResult result, FormAnswers answers, @Nullable UUID realm, long created,
            @Nullable Shape former) {
        private Write over(@Nullable Shape earlier) {
            return new Write(id, author, result, answers, realm, created, earlier);
        }

        private CompoundTag save(HolderLookup.Provider registries) {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("Id", id);
            tag.putUUID("Author", author);
            tag.put("Result", saveThing(result));
            tag.put("Answers", FormAnswers.CODEC.encodeStart(NbtOps.INSTANCE, answers).getOrThrow());
            if (realm != null) tag.putUUID("Realm", realm);
            tag.putLong("Created", created);
            if (former != null) tag.put("Former", former.save(registries));
            return tag;
        }

        private static Write load(CompoundTag tag, HolderLookup.Provider registries) {
            return new Write(tag.getUUID("Id"), tag.getUUID("Author"), loadThing(tag.getCompound("Result")),
                    FormAnswers.CODEC.parse(NbtOps.INSTANCE, tag.getCompound("Answers")).getOrThrow(), uuid(tag, "Realm"),
                    tag.getLong("Created"), tag.contains("Former") ? Shape.load(tag.getCompound("Former"), registries) : null);
        }
    }

    /** One being in another form. */
    static final class Entry {
        private static final int NO_UNDO = -1;

        final UUID id;
        final UUID subject;
        final boolean player;
        /** What the overwrite of the being itself cost. A thing that is overwritten has the price of any other thing. */
        final long paidSouls;
        /** Where it was when it was changed. */
        final Site changedAt;
        /** Never empty, changed by the ledger. An undo takes the newest back, and a being that died comes back as its result. */
        final List<Write> writes = new ArrayList<>();
        CompoundTag original;
        /** What it is by now. A block goes on as another one when it is stripped, melts or rusts. */
        ConversionResult thing;
        List<Cell> cells = List.of();
        Site site;
        Phase phase = Phase.ACTIVE;
        long generation;
        UUID bindingToken;
        int misses;
        /** How many overwrites the undo leaves that waits until the thing can be reached; {@link #NO_UNDO} while none does. */
        int undoTo = NO_UNDO;
        /** The way out of the realm, for a being whose thing was last seen inside it. */
        @Nullable ReturnPoint exit;
        GameType savedMode = GameType.SURVIVAL;
        @Nullable UUID destroyer;
        @Nullable UUID direct;
        /** Something of another mod did not let itself be changed, and the log says so. */
        boolean obstructed;
        /** The creature it gave up last, without what others had given that one. Not saved: the overwrite that follows keeps it. */
        @Nullable CompoundTag givenUp;

        Entry(UUID subject, boolean player, long paidSouls, Write first, CompoundTag original, Site changedAt) {
            this(first.id(), subject, player, paidSouls, List.of(first), original, changedAt);
        }

        private Entry(UUID id, UUID subject, boolean player, long paidSouls, List<Write> writes, CompoundTag original, Site changedAt) {
            this.id = id;
            this.subject = subject;
            this.player = player;
            this.paidSouls = paidSouls;
            this.changedAt = changedAt;
            this.original = original.copy();
            this.writes.addAll(writes);
            thing = last().result();
            site = changedAt;
            bindingToken = UUID.randomUUID();
        }

        Write last() {
            return writes.getLast();
        }

        /** Who made a player a thing, out of himself or out of the creature he was. The binding to every thing since is his. */
        UUID owner() {
            return owner(writes.size());
        }

        /** The same of its {@code among} oldest overwrites. */
        UUID owner(int among) {
            int made = among - 1;
            while (made > 0 && !writes.get(made).former().isCreature()) made--;
            return writes.get(made).author();
        }

        /** The arena that its newest overwrites end with, null when all of them last. */
        @Nullable UUID realm() {
            return realm(writes.size());
        }

        /** The same of its {@code among} oldest overwrites. */
        @Nullable UUID realm(int among) {
            return writes.stream().limit(among).map(Write::realm).filter(Objects::nonNull).findFirst().orElse(null);
        }

        /**
         * How many of its overwrites the undo of the newest leaves. Things come back one at a time; the creatures its author had
         * made of it in between do not, for what he takes back is that it was changed.
         */
        int beforeNewest() {
            int kept = writes.size() - 1;
            while (kept > 0 && writes.get(kept).former().isCreature() && writes.get(kept - 1).author().equals(last().author())) kept--;
            return kept;
        }

        /** How many of its overwrites outlast that arena: those before the first one that ends with it. */
        int outlasting(UUID arena) {
            int kept = 0;
            while (kept < writes.size() && !arena.equals(writes.get(kept).realm())) kept++;
            return kept;
        }

        /** The game time in ticks at which one of its overwrites is over by itself, 0 while only an undo ends that one. */
        long end(Write write) {
            int asked = write.answers().seconds();
            // What others wrote on a player ends after the server's time as well, as every other state of his does.
            int most = player && write.realm() == null && !write.author().equals(subject) ? TwohConfig.playerStateAutoEndSeconds() : 0;
            int seconds = asked == 0 || most == 0 ? Math.max(asked, most) : Math.min(asked, most);
            return seconds == 0 ? 0 : write.created() + 20L * seconds;
        }

        /** How many of its {@code among} oldest overwrites stay when all above them is gone: one that is over then goes too. */
        int lasting(int among, long gameTime) {
            int kept = among;
            while (kept > 0 && isOver(writes.get(kept - 1), gameTime)) kept--;
            return kept;
        }

        private boolean isOver(Write write, long gameTime) {
            long end = end(write);
            return end != 0 && gameTime >= end;
        }

        boolean waits() {
            return undoTo != NO_UNDO;
        }

        Token token() {
            return new Token(id, generation);
        }

        /** Whether the being stays itself and walks about as a block. */
        boolean walks() {
            return last().answers().walks();
        }

        /** As what it walks about by now; null for every other form, and while the mod is missing that the block comes from. */
        @Nullable WalkingForm walking() {
            return ConversionWalkers.form(thing, last().answers());
        }

        boolean vessel() {
            return !walks() && thing.kind() != ConversionResult.Kind.CREATURE;
        }

        private CompoundTag save(HolderLookup.Provider registries) {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("Id", id);
            tag.putUUID("Subject", subject);
            tag.putBoolean("Player", player);
            tag.putLong("Paid", paidSouls);
            tag.put("ChangedAt", VesselLocations.save(changedAt));
            ListTag written = new ListTag();
            writes.forEach(write -> written.add(write.save(registries)));
            tag.put("Writes", written);
            tag.put("Original", original.copy());
            tag.put("Thing", saveThing(thing));
            ListTag stands = new ListTag();
            cells.forEach(cell -> stands.add(cell.save()));
            tag.put("Cells", stands);
            tag.put("Site", VesselLocations.save(site));
            tag.putString("Phase", phase.name());
            tag.putLong("Generation", generation);
            tag.putUUID("BindingToken", bindingToken);
            tag.putInt("Misses", misses);
            if (waits()) tag.putInt("UndoTo", undoTo);
            if (exit != null) tag.put("Exit", ReturnPoint.CODEC.encodeStart(NbtOps.INSTANCE, exit).getOrThrow());
            tag.putInt("SavedMode", savedMode.getId());
            if (destroyer != null) tag.putUUID("Destroyer", destroyer);
            if (direct != null) tag.putUUID("Direct", direct);
            return tag;
        }

        /** As if its undo still waited. A server that died does it once more then. */
        private CompoundTag saveUndone(HolderLookup.Provider registries) {
            CompoundTag tag = save(registries);
            tag.putString("Phase", Phase.ACTIVE.name());
            tag.putInt("UndoTo", 0);
            return tag;
        }

        /** @throws RuntimeException when anything the record cannot do without is missing or wrong */
        private static Entry load(CompoundTag tag, HolderLookup.Provider registries) {
            if (!tag.contains("Writes")) return loadOfR774(tag);
            Site changedAt = VesselLocations.load(tag.getCompound("ChangedAt"));
            Site site = VesselLocations.load(tag.getCompound("Site"));
            List<Write> writes = tag.getList("Writes", Tag.TAG_COMPOUND).stream()
                    .map(write -> Write.load((CompoundTag) write, registries)).toList();
            if (changedAt == null || site == null || writes.isEmpty() || tag.getLong("Generation") < 0
                    || writes.stream().skip(1).anyMatch(write -> write.former() == null)) {
                throw new IllegalArgumentException("No place or no overwrite");
            }
            var entry = new Entry(tag.getUUID("Id"), tag.getUUID("Subject"), tag.getBoolean("Player"), tag.getLong("Paid"), writes,
                    tag.getCompound("Original"), changedAt);
            entry.thing = loadThing(tag.getCompound("Thing"));
            entry.site = site;
            entry.cells = tag.getList("Cells", Tag.TAG_COMPOUND).stream()
                    .map(cell -> Cell.load((CompoundTag) cell, registries)).toList();
            requireFitting(site, entry.cells, entry.walks());
            entry.loadState(tag);
            if (tag.contains("UndoTo")) entry.undoTo = Math.clamp(tag.getInt("UndoTo"), 0, writes.size() - 1);
            entry.exit = ReturnPoint.CODEC.parse(NbtOps.INSTANCE, tag.getCompound("Exit")).result().orElse(null);
            return entry;
        }

        private void loadState(CompoundTag tag) {
            phase = Phase.valueOf(tag.getString("Phase"));
            generation = tag.getLong("Generation");
            bindingToken = tag.getUUID("BindingToken");
            misses = Math.clamp(tag.getInt("Misses"), 0, 3);
            savedMode = GameType.byId(tag.getInt("SavedMode"));
            destroyer = uuid(tag, "Destroyer");
            direct = uuid(tag, "Direct");
        }

        /**
         * A form as R774, a public version, saved it: one overwrite, and for a block the one cell it stood in. A being whose
         * cell cannot be put back as it was, or whose thing went where R774 could not follow it (an ender chest), is given back
         * as soon as it can be reached.
         */
        private static Entry loadOfR774(CompoundTag tag) {
            Site seen = VesselLocations.load(tag.getCompound("Site"));
            if (seen == null || tag.getLong("Generation") < 0) throw new IllegalArgumentException("No place");
            BlockPos pos = BlockPos.containing(seen.position());
            // A block and a chest had their lower corner for a place, and a chest is known again by exactly that.
            Site site = seen.kind() == Kind.BLOCK || seen.kind() == Kind.CONTAINER
                    ? new Site(seen.kind(), seen.dimension(), Vec3.atBottomCenterOf(pos), null) : seen;
            var result = new ConversionResult(ConversionResult.Kind.valueOf(tag.getString("ResultKind")),
                    ResourceLocation.parse(tag.getString("ResultId")));
            // When it was written was not saved, only when the thing was seen last.
            var write = new Write(tag.getUUID("Id"), tag.getUUID("Author"), result, FormAnswers.NONE, uuid(tag, "Realm"),
                    tag.getLong("LastSeen"), null);
            var entry = new Entry(tag.getUUID("Subject"), tag.getBoolean("Player"), tag.getLong("Paid"), write,
                    tag.getCompound("Original"), site);
            entry.loadState(tag);
            String lost = site.kind() == Kind.UNTRACKED ? "Site" : null;
            if (site.kind() == Kind.BLOCK) {
                BlockState stood = BlockState.CODEC.parse(NbtOps.INSTANCE, tag.getCompound("ReplacedBlock")).result().orElse(null);
                entry.cells = List.of(new Cell(pos, stood != null ? stood : VesselBlocks.AIR));
                if (stood == null) lost = "ReplacedBlock";
            }
            if (lost != null && entry.phase == Phase.ACTIVE) {
                entry.undoTo = 0;
                LogUtils.getLogger().warn("Gives {} back at {}, because \"{}\" of its form from R774 cannot be carried over: {}",
                        entry.subject, site, lost, tag);
            }
            return entry;
        }
    }

    @Nullable
    private static UUID uuid(CompoundTag tag, String key) {
        return tag.hasUUID(key) ? tag.getUUID(key) : null;
    }

    private static CompoundTag saveThing(ConversionResult thing) {
        CompoundTag tag = new CompoundTag();
        tag.putString("Kind", thing.kind().name());
        tag.putString("Id", thing.id().toString());
        return tag;
    }

    private static ConversionResult loadThing(CompoundTag tag) {
        return new ConversionResult(ConversionResult.Kind.valueOf(tag.getString("Kind")), ResourceLocation.parse(tag.getString("Id")));
    }

    private static ConversionLedger load(CompoundTag tag, HolderLookup.Provider registries) {
        ConversionLedger ledger = new ConversionLedger();
        ListTag records = tag.getList("Conversions", Tag.TAG_COMPOUND);
        for (int i = 0; i < records.size(); i++) {
            try {
                ledger.insert(Entry.load(records.getCompound(i), registries));
            }
            catch (RuntimeException invalid) {
                // One bad record must not cost the world all the others. What was in it can still be read from the log.
                LogUtils.getLogger().error("Left out a form that cannot be read: {}", records.getCompound(i), invalid);
            }
        }
        return ledger;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        records.values().forEach(entry -> list.add(entry.save(registries)));
        Set<UUID> beings = new HashSet<>(subjects.keySet());
        for (Entry undone : heldBack()) {
            if (beings.add(undone.subject)) list.add(undone.saveUndone(registries));
        }
        tag.put("Conversions", list);
        return tag;
    }
}
