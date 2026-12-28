package rotp.addons.twoh.overwrite.undo;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingConversionEvent;
import net.neoforged.neoforge.event.level.ChunkDataEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.addons.twoh.overwrite.LedgerData;
import rotp.addons.twoh.overwrite.rewind.TwohRewindJournal;
import rotp.addons.twoh.overwrite.undo.CoveredCells.Taken;
import rotp.core.api.history.WorldHistory;

/** Every write that changed blocks or things: what a list needs to show it, and where an undo finds what it covered. */
public final class WriteLog extends LedgerData<WriteLog.Write> {
    /** Every file of the undo starts with it. */
    public static final String FILES = "rotp_twoh_undo";
    static final String NAME = FILES + "_index";
    private static final int VERSION = 1;
    static final Factory<WriteLog> FACTORY = new Factory<>(WriteLog::new, WriteLog::load);

    /** A thing a write put into the world: where it was last seen, and how many items it is if it is a drop. */
    record Made(GlobalPos place, int items) {
        private static final Codec<Made> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                GlobalPos.CODEC.fieldOf("place").forGetter(Made::place),
                Codec.INT.optionalFieldOf("items", 0).forGetter(Made::items)
        ).apply(instance, Made::new));
    }

    /**
     * @param place   the first cell or thing it changed
     * @param end     the game time in ticks at which it is taken back by itself; 0 while only an undo does that
     * @param realm   the arena of the Dark Dimension that it is taken back with; empty when it lasts
     * @param first   what was there; empty when it made something out of nothing
     * @param result  what it became; empty for an erasure
     * @param count   how many blocks and things it covered
     * @param alike   whether all of them had the first one's name
     * @param regions the files of the level that hold what it covered
     * @param back    how much an undo that is under way has put back
     * @param kept    how much of it stays away because something else is there now
     */
    public record Write(UUID id, UUID author, ResourceLocation operation, GlobalPos place, long created, long end, Optional<UUID> realm,
            Optional<Component> first, Optional<Component> result, int count, boolean alike, Set<Long> regions,
            Map<UUID, Made> made, int back, int kept) {
        private static final Codec<Write> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("id").forGetter(Write::id),
                UUIDUtil.CODEC.fieldOf("author").forGetter(Write::author),
                ResourceLocation.CODEC.fieldOf("operation").forGetter(Write::operation),
                GlobalPos.CODEC.fieldOf("place").forGetter(Write::place),
                Codec.LONG.fieldOf("created").forGetter(Write::created),
                Codec.LONG.optionalFieldOf("end", 0L).forGetter(Write::end),
                UUIDUtil.CODEC.optionalFieldOf("realm").forGetter(Write::realm),
                ComponentSerialization.CODEC.optionalFieldOf("first").forGetter(Write::first),
                ComponentSerialization.CODEC.optionalFieldOf("result").forGetter(Write::result),
                Codec.INT.fieldOf("count").forGetter(Write::count),
                Codec.BOOL.fieldOf("alike").forGetter(Write::alike),
                Codec.LONG.listOf().xmap(Set::copyOf, List::copyOf).fieldOf("regions").forGetter(Write::regions),
                Codec.unboundedMap(UUIDUtil.STRING_CODEC, Made.CODEC).optionalFieldOf("made", Map.of()).forGetter(Write::made),
                Codec.INT.optionalFieldOf("back", 0).forGetter(Write::back),
                Codec.INT.optionalFieldOf("kept", 0).forGetter(Write::kept)
        ).apply(instance, Write::new));

        /** One more block or thing; {@code name} is empty for a cell that held nothing. */
        Write covering(long region, Optional<Component> name) {
            var all = regions;
            if (!all.contains(region)) {
                all = new HashSet<>(all);
                all.add(region);
            }
            return new Write(id, author, operation, place, created, end, realm,
                    first.isEmpty() ? name.map(WriteRun::writable) : first, result,
                    count + (name.isPresent() ? 1 : 0), alike && (first.isEmpty() || name.isEmpty() || name.equals(first)),
                    Set.copyOf(all), made, back, kept);
        }

        Write making(Map<UUID, Made> things) {
            return new Write(id, author, operation, place, created, end, realm, first, result, count, alike, regions,
                    Map.copyOf(things), back, kept);
        }

        Write progressed(int moreBack, int moreKept) {
            return new Write(id, author, operation, place, created, end, realm, first, result, count, alike, regions, made,
                    back + moreBack, kept + moreKept);
        }

        /** After one block of it was taken back by itself. */
        Write withoutOne() {
            return new Write(id, author, operation, place, created, end, realm, first, result, Math.max(0, count - 1), alike,
                    regions, made, back, kept);
        }

        /** What an undo could not bring back yet, as a row that can be tried again by hand. */
        Write remaining(Component name, int number, boolean same) {
            return new Write(id, author, operation, place, created, 0, realm, Optional.of(WriteRun.writable(name)), result, number,
                    same, regions, made, 0, 0);
        }

        private Write untilUndone() {
            return new Write(id, author, operation, place, created, 0, realm, first, result, count, alike, regions, made, back,
                    kept);
        }

        /** At {@code home}, with all that it made in the same level; {@code files} hold what it took. */
        private Write at(GlobalPos home, Set<Long> files) {
            var things = new HashMap<>(made);
            things.replaceAll((thing, was) -> was.place().dimension() == place.dimension() ? new Made(home, was.items()) : was);
            return new Write(id, author, operation, home, created, end, realm, first, result, count, alike, files,
                    Map.copyOf(things), back, kept);
        }

        private boolean empty() {
            return regions.isEmpty() && made.isEmpty();
        }
    }

    private final Map<UUID, Write> writes = new LinkedHashMap<>();
    /** Those of them that end by themselves. */
    private final Set<UUID> timed = new HashSet<>();
    /** The write that made a thing. */
    private final Map<UUID, UUID> makers = new HashMap<>();
    /** Undos under way. A restarted server starts them again from what is still covered. */
    final Map<UUID, WriteUndo> undos = new HashMap<>();

    public static void register(IEventBus bus) {
        ArenaBlocks.register(bus);
        bus.addListener(EntityLeaveLevelEvent.class, event -> {
            if (event.getLevel() instanceof ServerLevel level) get(level.getServer()).left(level, event.getEntity());
        });
        bus.addListener(LivingConversionEvent.Post.class, event -> {
            if (event.getOutcome().level() instanceof ServerLevel level) {
                get(level.getServer()).turned(event.getEntity().getUUID(), level, event.getOutcome());
            }
        });
        bus.addListener(ServerStoppingEvent.class, event -> get(event.getServer()).locate(event.getServer()));
        bus.addListener(ChunkDataEvent.Save.class, event -> {
            if (event.getLevel() instanceof ServerLevel level) saveWith(level, event.getChunk().getPos());
        });
    }

    static WriteLog get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    public static List<Write> all(MinecraftServer server) {
        return List.copyOf(get(server).writes.values());
    }

    public static @Nullable Write find(MinecraftServer server, UUID id) {
        return get(server).writes.get(id);
    }

    /** The writes whose time is over. */
    public static List<Write> runOut(MinecraftServer server) {
        var log = get(server);
        long now = server.overworld().getGameTime();
        return log.timed.stream().map(log.writes::get).filter(write -> now >= write.end()).toList();
    }

    /** From now on only an undo ends it. */
    public static void endsNoMore(MinecraftServer server, UUID id) {
        var log = get(server);
        var write = log.writes.get(id);
        if (write != null) log.put(write.untilUndone());
    }

    /** The writes that changed something in this part of a level. */
    public static Set<UUID> within(ServerLevel level, AABB area) {
        var found = CoveredCells.writes(level, area);
        for (var write : get(level.getServer()).writes.values()) {
            if (write.place().dimension() == level.dimension() && area.intersects(new AABB(write.place().pos()))) found.add(write.id());
        }
        return found;
    }

    /** Ends writes without putting anything back. */
    public static void forget(MinecraftServer server, Predicate<Write> gone) {
        var log = get(server);
        for (var write : all(server)) {
            if (!gone.test(write)) continue;
            var level = server.getLevel(write.place().dimension());
            if (level != null) write.regions().forEach(region -> CoveredCells.at(level, region).drop(write.id()));
            log.remove(write.id());
            log.forget(write.id());
        }
    }

    /** The write that made this thing; null when none did. */
    static @Nullable Write maker(MinecraftServer server, UUID thing) {
        var log = get(server);
        return log.writes.get(log.makers.get(thing));
    }

    /** Whether a write that does not end with an arena made this thing. Server side. */
    public static boolean madeToLast(MinecraftServer server, UUID thing) {
        var log = get(server);
        var maker = log.makers.get(thing);
        return maker != null && log.writes.get(maker).realm().isEmpty();
    }

    /**
     * This thing leaves an arena that closes. The write that made it goes to {@code home} with all it made and took, and so does
     * the one that had made what it took; what they covered of the arena's ground is forgotten. A write that is not in the arena
     * any more stays as it is. Server side.
     */
    public static void goesHome(ServerLevel arena, UUID thing, GlobalPos home) {
        var log = get(arena.getServer());
        log.bringHome(arena, log.makers.get(thing), home);
    }

    /**
     * An arena is over. Of what was to last in there, a write goes home if its undo still has something to do beside the ground: it
     * took a thing, or one that it made is still somewhere. Every other one is forgotten. Server side.
     *
     * @param ground whether a place in the level of {@code arena} lies in it
     * @param homes  the home of whoever wrote it
     */
    public static void groundGone(ServerLevel arena, Predicate<BlockPos> ground, Function<UUID, GlobalPos> homes) {
        var server = arena.getServer();
        var log = get(server);
        Predicate<Write> inside = write -> write.realm().isEmpty() && write.place().dimension() == arena.dimension()
                && ground.test(write.place().pos());
        for (var write : all(server)) {
            if (inside.test(write) && log.reachesOut(arena, write)) log.bringHome(arena, write.id(), homes.apply(write.author()));
        }
        forget(server, inside);
    }

    private boolean reachesOut(ServerLevel arena, Write write) {
        return write.regions().stream().anyMatch(region -> !CoveredCells.at(arena, region).things(write.id()).isEmpty())
                || write.made().entrySet().stream().anyMatch(made -> made.getValue().place().dimension() != arena.dimension()
                        || WriteUndo.find(arena.getServer(), made.getKey()) != null);
    }

    private void bringHome(ServerLevel arena, @Nullable UUID id, GlobalPos home) {
        var write = id == null ? null : writes.get(id);
        if (write == null || write.realm().isPresent() || write.place().dimension() != arena.dimension()) return;
        var taken = new ArrayList<Taken>();
        for (long region : write.regions()) taken.addAll(CoveredCells.at(arena, region).giveUp(id));
        long region = CoveredCells.region(home.pos());
        var level = Objects.requireNonNull(arena.getServer().getLevel(home.dimension()));
        var store = CoveredCells.at(level, region);
        for (var thing : taken) {
            var there = new Taken(id, home.pos(), thing.body(), thing.holder());
            // After a crash it can be in that file already.
            if (!store.things(id).contains(there)) store.add(there);
        }
        // An undo that is under way would go on in the arena.
        undos.remove(id);
        lessen(write.at(home, taken.isEmpty() ? Set.of() : Set.of(region)));
        for (var thing : taken) {
            // The journal that keeps a rewind from making it anew has it for the arena's level alone.
            TwohRewindJournal.recordEntity(level, thing.id(), TwohConfig.value(TwohConfig.REWIND_JOURNAL_MAX_ENTRIES));
            bringHome(arena, makers.get(thing.id()), home);
        }
    }

    void put(Write write) {
        var before = writes.put(write.id(), write);
        if (before != null) makers.keySet().removeAll(before.made().keySet());
        write.made().keySet().forEach(thing -> makers.put(thing, write.id()));
        if (write.end() == 0) timed.remove(write.id());
        else timed.add(write.id());
        setDirty();
    }

    /** What is left of a write. */
    void lessen(Write left) {
        var before = writes.get(left.id());
        put(left);
        if (!left.equals(before)) keepOnDisk(before);
    }

    /** A cell of the write went with something else that was taken back. Without any left it is over. */
    void lost(ServerLevel level, UUID id) {
        var write = writes.get(id);
        if (write == null || !write.made().isEmpty()) return;
        for (long region : write.regions()) {
            var stored = CoveredCells.at(level, region);
            if (!stored.cells(id).isEmpty() || !stored.things(id).isEmpty()) return;
        }
        remove(id);
    }

    void remove(UUID id) {
        var write = writes.remove(id);
        if (write == null) return;
        makers.keySet().removeAll(write.made().keySet());
        timed.remove(id);
        undos.remove(id);
        keepOnDisk(write);
    }

    /** The file goes on with the row that the world on the disk knows. */
    private void keepOnDisk(Write before) {
        if (!isUnsaved(before.id())) givenBack(before.id(), before);
        setDirty();
    }

    /** Whether a run may go on adding to this write. Nobody has begun to take it back. */
    boolean open(UUID id) {
        return writes.containsKey(id) && !undos.containsKey(id) && !isUnsaved(id);
    }

    /** The write has no say over a thing it made any more. If that was all there was of it, it is over. */
    void release(UUID id, UUID thing) {
        var write = writes.get(id);
        if (write == null) return;
        var things = new HashMap<>(write.made());
        things.remove(thing);
        write = write.making(things);
        if (write.empty() && !undos.containsKey(id)) {
            remove(id);
        } else {
            lessen(write);
        }
    }

    /**
     * A made thing that is picked up, broken or killed is out of reach, and a write that did nothing else is over. One
     * with more to take back still looks for the thing then: a rewind can have returned it.
     */
    private void left(ServerLevel level, Entity entity) {
        var maker = makers.get(entity.getUUID());
        if (maker == null) return;
        var reason = entity.getRemovalReason();
        // It is in another level by now, and was seen here last.
        if (reason == Entity.RemovalReason.CHANGED_DIMENSION) return;
        // A rewind takes out every thing it changes and adds it again.
        if (reason != null && reason.shouldDestroy() && writes.get(maker).regions().isEmpty()
                && !WorldHistory.isApplying(level.getServer())) {
            release(maker, entity.getUUID());
        } else {
            seen(level, entity);
        }
    }

    /** The game makes another creature of one by itself, as of a zombie that drowns. The write has made that one then. */
    private void turned(UUID before, ServerLevel level, LivingEntity now) {
        var maker = makers.get(before);
        if (maker == null) return;
        var write = writes.get(maker);
        var things = new HashMap<>(write.made());
        things.remove(before);
        things.put(now.getUUID(), new Made(GlobalPos.of(level.dimension(), now.blockPosition()), 0));
        put(write.making(things));
        write.realm().ifPresent(arena -> TwohSoulEnergy.markRealmBound(now, arena));
    }

    private void seen(ServerLevel level, Entity entity) {
        var write = writes.get(makers.get(entity.getUUID()));
        var things = new HashMap<>(write.made());
        things.put(entity.getUUID(), new Made(GlobalPos.of(level.dimension(), entity.blockPosition()),
                write.made().get(entity.getUUID()).items()));
        put(write.making(things));
    }

    /** A stopping server unloads things after its data is saved. */
    private void locate(MinecraftServer server) {
        for (var level : server.getAllLevels()) {
            for (var thing : List.copyOf(makers.keySet())) {
                var entity = level.getEntity(thing);
                if (entity != null) seen(level, entity);
            }
        }
    }

    /** An unloading chunk goes to disk at once. Without its records a crash would take what was erased for good. */
    private static void saveWith(ServerLevel level, ChunkPos chunk) {
        var server = level.getServer();
        if (!server.isSameThread()) return;
        CoveredCells.saved(level, chunk);
        if (!CoveredCells.unsaved(level, chunk)) return;
        write(level, CoveredCells.name(CoveredCells.region(chunk.getWorldPosition())));
        write(server.overworld(), NAME);
    }

    private static WriteLog load(CompoundTag tag, HolderLookup.Provider registries) {
        var log = new WriteLog();
        var ops = RegistryOps.create(NbtOps.INSTANCE, registries);
        for (Tag entry : tag.getList("writes", Tag.TAG_COMPOUND)) {
            Write.CODEC.parse(ops, entry)
                    .resultOrPartial(reason -> LogUtils.getLogger().warn("Dropping an unreadable write: {}", reason))
                    .ifPresent(log::put);
        }
        log.setDirty(false);
        return log;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var rows = new LinkedHashMap<>(writes);
        // The oldest comes last.
        for (var write : heldBack()) rows.put(write.id(), write);
        tag.putInt("version", VERSION);
        tag.put("writes", Write.CODEC.listOf().encodeStart(RegistryOps.create(NbtOps.INSTANCE, registries),
                List.copyOf(rows.values())).getOrThrow());
        return tag;
    }
}
