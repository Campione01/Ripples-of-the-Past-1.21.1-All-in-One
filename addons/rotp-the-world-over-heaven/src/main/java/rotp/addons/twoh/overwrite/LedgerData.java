package rotp.addons.twoh.overwrite;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import rotp.addons.twoh.overwrite.mixin.DataStorageAccessor;

/**
 * Records of what an overwrite took out of the world or changed in it. The game saves these, the players, the chunks and
 * the beings one after the other, and a server can die in between. So a new record is on the disk at the end of its tick,
 * and one that is over stays in the file until the whole world has been saved with what it gave back: a server that died
 * finds it there again.
 *
 * <p>Server thread. A rewind puts another object in the place of this one, so it is fetched anew for every use.
 *
 * @param <R> what is held back when a record gives something back
 */
public abstract class LedgerData<R> extends SavedData {
    /** The game calls a world saved while its own threads are still writing it. */
    private static final int WRITING_TICKS = 200;
    private static final int CHECK_TICKS = 20;
    private static final String UNSURE = "unsure";
    /** Levels saved in the same tick. All of them are a full save, and in that one the players come first. */
    private static final Set<ServerLevel> SAVED = new HashSet<>();
    private static int savedTick;
    private static boolean anythingDue;
    private static boolean anythingLeaving;

    /** @param back null when the record stays among the live ones */
    private record Change<R>(UUID id, @Nullable R back) {}

    private record Stored(ServerLevel level, String name, LedgerData<?> data) {}

    /** What the world on the disk does not know yet, oldest first. */
    private final List<Change<R>> unsaved = new ArrayList<>();
    /** What the last full save had with it. The game may still be writing that one. */
    private final List<Change<R>> leaving = new ArrayList<>();
    private final Set<UUID> unsure = new HashSet<>();
    private int leavingSince;
    private boolean due;
    private boolean toDisk;

    public static void register(IEventBus bus) {
        bus.addListener(LevelEvent.Save.class, event -> {
            if (event.getLevel() instanceof ServerLevel level) saved(level);
        });
        bus.addListener(EventPriority.LOWEST, ServerTickEvent.Post.class, event -> endTick(event.getServer()));
        bus.addListener(ServerStoppedEvent.class, event -> SAVED.clear());
    }

    /** The file goes to the disk at the end of this tick, and not only with the next full save. */
    protected final void writeSoon() {
        setDirty();
        due = true;
        anythingDue = true;
    }

    /** What this record says now. Should the server die soon, its world is one from before it. */
    protected final void changed(UUID id) {
        unsaved.add(new Change<>(id, null));
        setDirty();
    }

    /** This went back into the world and is no longer among the live records. */
    protected final void givenBack(UUID id, R back) {
        unsure.remove(id);
        unsaved.add(new Change<>(id, back));
        setDirty();
    }

    /** Nothing of this record is left to wait for. */
    protected final void forget(UUID id) {
        unsure.remove(id);
        unsaved.removeIf(change -> change.id().equals(id));
        leaving.removeIf(change -> change.id().equals(id));
        setDirty();
    }

    /** Whether the world on the disk is still one from before a change of this record. */
    protected final boolean isUnsaved(UUID id) {
        return unsaved.stream().anyMatch(change -> change.id().equals(id));
    }

    /** What the file has to hold beside the live records, newest first; empty while nothing is written to the disk. */
    protected final List<R> heldBack() {
        return !toDisk ? List.of() : Stream.concat(unsaved.reversed().stream(), leaving.reversed().stream())
                .map(Change::back).filter(Objects::nonNull).toList();
    }

    /** Whether the server died before the world was saved with this record, or with what it had given back. */
    protected final boolean isUnsure(UUID id) {
        return unsure.contains(id);
    }

    protected final void sure(UUID id) {
        if (unsure.remove(id)) setDirty();
    }

    /** A ledger that asks {@link #isUnsure} calls it from {@link #save(CompoundTag, HolderLookup.Provider)}. */
    protected final void saveUnsure(CompoundTag tag) {
        if (!toDisk) return;
        var ids = new HashSet<>(unsure);
        Stream.concat(unsaved.stream(), leaving.stream()).forEach(change -> ids.add(change.id()));
        if (ids.isEmpty()) return;
        var list = new ListTag();
        ids.forEach(id -> list.add(new IntArrayTag(UUIDUtil.uuidToIntArray(id))));
        tag.put(UNSURE, list);
    }

    protected final void loadUnsure(CompoundTag tag) {
        for (Tag id : tag.getList(UNSURE, Tag.TAG_INT_ARRAY)) {
            unsure.add(UUIDUtil.uuidFromIntArray(((IntArrayTag) id).getAsIntArray()));
        }
    }

    /** A rewind has put this in the place of {@code before}, but the disk still has the world that the other one told of. */
    protected final void takeOver(LedgerData<R> before) {
        unsaved.addAll(0, before.unsaved);
        unsaved.addAll(0, before.leaving);
        unsure.addAll(before.unsure);
        writeSoon();
    }

    /** Asked after a full save: whether that one had this with it. */
    protected boolean isSaved(R back) {
        return true;
    }

    /** All that was new in it is on its way to the disk. */
    protected void onWritten() {}

    /** Files of the overworld that must not be older than this one. */
    public Collection<String> writtenAlong() {
        return List.of();
    }

    @Override
    public final void save(File file, HolderLookup.Provider registries) {
        boolean writes = isDirty();
        due = false;
        toDisk = true;
        try {
            super.save(file, registries);
        } finally {
            toDisk = false;
        }
        if (writes) onWritten();
    }

    /** Writes this one file of a level, if it has changed. */
    protected static void write(ServerLevel level, String name) {
        var storage = (DataStorageAccessor) level.getDataStorage();
        var data = storage.rotpTwoh$cache().get(name);
        if (data == null || !data.isDirty()) return;
        data.save(storage.rotpTwoh$file(name), storage.rotpTwoh$registries());
        // The game only logs a file that it could not write. So the next full save writes this one once more.
        data.setDirty();
    }

    private static void saved(ServerLevel level) {
        var server = level.getServer();
        int now = server.getTickCount();
        if (savedTick != now) SAVED.clear();
        savedTick = now;
        SAVED.add(level);
        for (var each : server.getAllLevels()) {
            if (!SAVED.contains(each)) return;
        }
        SAVED.clear();
        if (server.isStopped()) {
            stopped(server);
            return;
        }
        var ledgers = all(server);
        // What belongs to one record leaves all files together.
        var open = new HashSet<UUID>();
        for (var ledger : ledgers) ledger.data().addOpen(open);
        for (var ledger : ledgers) ledger.data().leave(open, now);
    }

    private void addOpen(Set<UUID> open) {
        for (var change : unsaved) {
            if (change.back() != null && !isSaved(change.back())) open.add(change.id());
        }
    }

    private void leave(Set<UUID> open, int now) {
        var waiting = new ArrayList<Change<R>>();
        for (var change : unsaved) (open.contains(change.id()) ? waiting : leaving).add(change);
        if (waiting.size() == unsaved.size()) return;
        unsaved.clear();
        unsaved.addAll(waiting);
        leavingSince = now;
        anythingLeaving = true;
    }

    /** A stopping server has written all of its worlds, and nothing has to be held back for them. */
    public static void stopped(MinecraftServer server) {
        for (var ledger : all(server)) {
            var data = ledger.data();
            if (data.unsaved.isEmpty() && data.leaving.isEmpty()) continue;
            data.unsaved.clear();
            data.letGo();
        }
        writeDue(server);
    }

    private void letGo() {
        leaving.clear();
        writeSoon();
    }

    private static void endTick(MinecraftServer server) {
        int now = server.getTickCount();
        if (anythingLeaving && now % CHECK_TICKS == 0) {
            anythingLeaving = false;
            for (var ledger : all(server)) {
                var data = ledger.data();
                if (data.leaving.isEmpty()) continue;
                if (now - data.leavingSince < WRITING_TICKS) {
                    anythingLeaving = true;
                } else {
                    data.letGo();
                }
            }
        }
        writeDue(server);
    }

    private static void writeDue(MinecraftServer server) {
        if (!anythingDue) return;
        anythingDue = false;
        for (var ledger : all(server)) {
            if (!ledger.data().due) continue;
            write(ledger.level(), ledger.name());
            for (var other : ledger.data().writtenAlong()) write(server.overworld(), other);
        }
    }

    private static List<Stored> all(MinecraftServer server) {
        var found = new ArrayList<Stored>();
        for (var level : server.getAllLevels()) {
            ((DataStorageAccessor) level.getDataStorage()).rotpTwoh$cache().forEach((name, data) -> {
                if (data instanceof LedgerData<?> ledger) found.add(new Stored(level, name, ledger));
            });
        }
        return found;
    }
}
