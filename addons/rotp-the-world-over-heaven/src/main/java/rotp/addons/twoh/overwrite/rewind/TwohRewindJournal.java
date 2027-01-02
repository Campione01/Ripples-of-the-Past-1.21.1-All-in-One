package rotp.addons.twoh.overwrite.rewind;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohOperatorOverwrites;
import rotp.addons.twoh.overwrite.undo.BlockHalves;
import rotp.addons.twoh.overwrite.undo.PlacedBlocks;

/**
 * Server-thread overwrite history. The overworld owns storage, and each record of a body or a block carries its dimension.
 * The file keeps the last time of each target. While the server runs, the earlier ones are known as well, whose write it was
 * where that was said, and which block each cell was given.
 */
public final class TwohRewindJournal extends SavedData {
    public static final int DEFAULT_MAX_ENTRIES = 100_000;
    public static final String DATA_NAME = "rotp_twoh_rewind_journal";
    public static final Factory<TwohRewindJournal> FACTORY =
            new Factory<>(TwohRewindJournal::new, TwohRewindJournal::load);

    /** Instead of the time of a write that nobody can say. */
    public static final long NOT_KNOWN = Long.MIN_VALUE;

    /** So many touches of one target are told apart. */
    private static final int MAX_TOUCHES = 16;
    private static final Comparator<Touch> BY_TIME = Comparator.comparingLong(Touch::at).thenComparingLong(Touch::number);
    /** When the write was made that is being taken back just now, in ticks; see {@link #takingBack}. Server thread. */
    private static long takenBack = NOT_KNOWN;

    private final Map<Target, Long> latest = new HashMap<>();
    private final TreeMap<Long, LinkedHashSet<Target>> byTime = new TreeMap<>();
    /** Oldest first. Not saved: no Return to Zero goes back beyond the start of the server. */
    private final Map<Target, List<Touch>> touches = new HashMap<>();
    /** Not saved, for the same reason. A cell without an entry was given nothing that can be broken, or it is not known. */
    private final Map<BlockTarget, Given> given = new HashMap<>();
    /** Cells whose block is read at the end of the tick: some writes tell of a cell before they change it. */
    private final Set<BlockTarget> unread = new HashSet<>();
    /** Creatures that the journal knows and that have become others, each with the body it got then. Not saved either. */
    private final Map<UUID, EntityTarget> turned = new HashMap<>();
    /** Those of this tick, whether the journal knows them or not: the write that has turned one may still have to be noted. */
    private final List<UUID> justTurned = new ArrayList<>();
    private long touchCount;
    /** The number of the first touch that the write being made can have left. */
    private long ownFrom;
    /** What the undos of a Return to Zero have touched so far; null while none is undoing anything. */
    @Nullable
    private Set<Target> undone;
    /** The last time of the latest target that was forgotten to make room. */
    private long forgottenUntil = Long.MIN_VALUE;

    /**
     * @param number  counts all touches: in one tick it tells those of a write from an undo before it
     * @param writer  null where nobody said whose write it was, as after an undo
     * @param lasts   whether it left a state on a creature, which its image holds then
     * @param place   where a being was then, as it may be gone by now; null where nobody said it
     * @param follows when the write was made that an undo has taken back, or the first one in the arena that somebody came home
     *                from; {@link #NOT_KNOWN} for a write itself, and where nobody said it
     */
    private record Touch(long number, long at, @Nullable UUID writer, boolean lasts, @Nullable BlockPos place, long follows) {
        private Touch(long number, long at, @Nullable UUID writer, boolean lasts, @Nullable BlockPos place) {
            this(number, at, writer, lasts, place, NOT_KNOWN);
        }
    }

    /**
     * The block that a write or an undo gave to a cell, or that was written on there. What was in it is not known.
     *
     * @param drops what the game has let fall for it since; empty while it was not broken, or if nothing fell
     */
    record Given(BlockState block, List<Drop> drops) {}

    /** @param count how many of the item fell */
    record Drop(UUID thing, int count) {}

    private TwohRewindJournal() {}

    public static void recordEntity(ServerLevel level, UUID entityId, int maxEntries) {
        record(level, new EntityTarget(level.dimension().location(), entityId), maxEntries, null, null);
    }

    /** What somebody has done to this being that no other record says: only by its name here can a Return to Zero tell whose it was. */
    public static void recordEntity(ServerLevel level, Entity entity, int maxEntries, UUID writer) {
        record(level, new EntityTarget(level.dimension().location(), entity.getUUID()), maxEntries, writer, entity.blockPosition());
    }

    /** The same for the write of another add-on, which may have left a state on it. */
    public static void recordLasting(ServerLevel level, UUID entityId, int maxEntries, UUID writer) {
        Entity being = TwohOperatorOverwrites.loaded(level.getServer(), entityId);
        record(level, new EntityTarget(level.dimension().location(), entityId), maxEntries, writer, true,
                being == null ? null : being.blockPosition());
    }

    /**
     * Somebody is home again out of an arena in which he was written on. Every rewind at home leaves him alone for that from now
     * on. A Return to Zero goes by what was noted of him in there, and only if all of it was done since its moment.
     *
     * @param realm    the level of the arena
     * @param openedAt the game time in ticks from which on it counts
     */
    public static void recordHome(ServerLevel realm, Entity home, long openedAt, int maxEntries) {
        TwohRewindJournal journal = storage(realm).get(FACTORY, DATA_NAME);
        Target inThere = new EntityTarget(realm.dimension().location(), home.getUUID());
        if (journal == null || !journal.isLaterThan(inThere, openedAt - 1)) return;
        ServerLevel level = (ServerLevel) home.level();
        List<Touch> noted = journal.touchesOf(inThere).stream().filter(touch -> touch.at() >= openedAt).toList();
        List<Touch> known = journal.touchesOf(new EntityTarget(level.dimension().location(), home.getUUID()));
        for (Touch touch : noted) {
            known.add(new Touch(touch.number(), touch.at(), touch.writer(), touch.lasts(), home.blockPosition(), touch.follows()));
        }
        known.sort(BY_TIME);
        takingBack(noted.stream().mapToLong(Touch::at).min().orElse(NOT_KNOWN), () -> {
            recordEntity(level, home.getUUID(), maxEntries);
            return null;
        });
    }

    /**
     * Takes a write back. What that touches is known as the undo of this write.
     *
     * @param writtenAt when the write was made, in ticks; {@link #NOT_KNOWN} where nobody can say it
     */
    public static <T> T takingBack(long writtenAt, Supplier<T> undo) {
        long before = takenBack;
        takenBack = writtenAt;
        try {
            return undo.get();
        } finally {
            takenBack = before;
        }
    }

    public static void recordBlock(ServerLevel level, BlockPos pos, int maxEntries) {
        record(level, new BlockTarget(level.dimension().location(), pos.asLong()), maxEntries, null, null);
    }

    /** As {@link #recordEntity(ServerLevel, Entity, int, UUID)}, for a block. {@code writer} is null if it is an undo. */
    public static void recordBlock(ServerLevel level, BlockPos pos, int maxEntries, @Nullable UUID writer) {
        record(level, new BlockTarget(level.dimension().location(), pos.asLong()), maxEntries, writer, null);
    }

    public static void recordBlock(ServerLevel level, BlockPos pos) {
        recordBlock(level, pos, TwohConfig.value(TwohConfig.REWIND_JOURNAL_MAX_ENTRIES));
    }

    /** A being that was erased, changed or brought back, or a write that was undone: known by its id alone, wherever it is. */
    public static void recordTouched(MinecraftServer server, UUID id) {
        recordTouched(server, id, null);
    }

    /** @param writer who did it, if no other record says so; else null */
    public static void recordTouched(MinecraftServer server, UUID id, @Nullable UUID writer) {
        record(server.overworld(), new Touched(id), TwohConfig.value(TwohConfig.REWIND_JOURNAL_MAX_ENTRIES), writer, null);
    }

    /**
     * A thing or body that is used up, because the being that was it is back.
     *
     * @param filled whether others had put something into it, which is laid down
     */
    public static void recordFormer(MinecraftServer server, UUID thing, boolean filled) {
        record(server.overworld(), filled ? new FilledFormer(thing) : new Former(thing),
                TwohConfig.value(TwohConfig.REWIND_JOURNAL_MAX_ENTRIES), null, null);
    }

    /** A block that could hold something and is used up, because the being that was it is back. What was in it is laid down. */
    public static void recordFormerBlock(ServerLevel level, BlockPos pos) {
        record(level, new FormerBlock(level.dimension().location(), pos.asLong()),
                TwohConfig.value(TwohConfig.REWIND_JOURNAL_MAX_ENTRIES), null, null);
    }

    /**
     * The game, or a write, has made another creature of this one. The new body is known from now on by all that the old one
     * was known by, with the same times, and the old one by all that is noted of the new one: so a rewind leaves both alone or
     * neither, and one of them is there after it.
     *
     * @param level where it happened, and where the new body is or will be
     */
    static void turned(ServerLevel level, UUID former, UUID body) {
        if (former.equals(body)) return;
        TwohRewindJournal journal = storage(level).computeIfAbsent(FACTORY, DATA_NAME);
        EntityTarget now = new EntityTarget(level.dimension().location(), body);
        // The one that it is now has not turned. Without this a chain could lead back to its beginning.
        journal.turned.remove(body);
        journal.turned.put(former, now);
        journal.justTurned.add(former);
        for (ServerLevel place : level.getServer().getAllLevels()) {
            journal.handOn(new EntityTarget(place.dimension().location(), former), now);
        }
        journal.handOn(new Touched(former), new Touched(body));
        journal.evictOldest(TwohConfig.value(TwohConfig.REWIND_JOURNAL_MAX_ENTRIES));
    }

    private void handOn(Target former, Target body) {
        Long at = latest.get(former);
        if (at == null) return;
        List<Touch> known = new ArrayList<>(touchesOf(former));
        // Told of the same turn once more, the new body has those of before already.
        if (latest.containsKey(body)) touchesOf(body).stream().filter(touch -> !known.contains(touch)).forEach(known::add);
        known.sort(BY_TIME);
        while (known.size() > MAX_TOUCHES) forgetFirst(known);
        touches.put(body, known);
        put(body, Math.max(at, latest.getOrDefault(body, at)));
        setDirty();
    }

    /** The same target for the body that this creature got when it turned; null if it has not, or is back as itself. */
    @Nullable
    private Target ofNewBody(MinecraftServer server, Target target) {
        UUID being = target.being();
        EntityTarget now = being == null ? null : turned.get(being);
        if (now == null) return null;
        if (TwohOperatorOverwrites.loaded(server, being) == null) return target instanceof Touched ? new Touched(now.id()) : now;
        // While it turns it can still be there. Later on a rewind or an undo has brought it back.
        if (!justTurned.contains(being)) turned.remove(being);
        return null;
    }

    private boolean knows(MinecraftServer server, UUID being) {
        if (latest.containsKey(new Touched(being))) return true;
        for (ServerLevel level : server.getAllLevels()) {
            if (latest.containsKey(new EntityTarget(level.dimension().location(), being))) return true;
        }
        return false;
    }

    /** Whether a cell is as good as empty: what was in it is gone, whatever has run into it since. */
    static boolean isEmpty(BlockState block) {
        return block.isAir() || block.getBlock() instanceof LiquidBlock;
    }

    /** What stands in this cell at the end of the tick is what it was given, if the journal knows of a block there. */
    static void readAgain(ServerLevel level, BlockPos pos) {
        TwohRewindJournal journal = storage(level).get(FACTORY, DATA_NAME);
        if (journal == null || journal.given.isEmpty()) return;
        BlockTarget cell = new BlockTarget(level.dimension().location(), pos.asLong());
        if (journal.given.containsKey(cell)) journal.unread.add(cell);
    }

    /** When all writes of a tick are made. */
    static void endTick(MinecraftServer server) {
        TwohRewindJournal journal = storage(server.overworld()).get(FACTORY, DATA_NAME);
        if (journal == null) return;
        for (UUID former : journal.justTurned) {
            if (!journal.knows(server, former)) journal.turned.remove(former);
        }
        journal.justTurned.clear();
        for (BlockTarget cell : journal.unread) {
            ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, cell.dimension()));
            BlockPos pos = BlockPos.of(cell.pos());
            var chunk = level == null ? null : level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            BlockState block = chunk == null ? Blocks.AIR.defaultBlockState() : chunk.getBlockState(pos);
            // Fire goes out and a piston comes to rest by themselves.
            if (isEmpty(block) || block.getBlock() instanceof BaseFireBlock || block.is(Blocks.MOVING_PISTON)) {
                journal.given.remove(cell);
            } else {
                journal.given.put(cell, new Given(block, List.of()));
            }
        }
        journal.unread.clear();
    }

    /** The cells of this level that were given a block since the rewind point, but for those of this very tick. */
    static List<BlockPos> givenSince(ServerLevel level, long rewindPoint) {
        TwohRewindJournal journal = storage(level).get(FACTORY, DATA_NAME);
        if (journal == null || journal.given.isEmpty()) return List.of();
        ResourceLocation dimension = level.dimension().location();
        List<BlockPos> cells = new ArrayList<>();
        for (Set<Target> bucket : journal.byTime.tailMap(rewindPoint, false).values()) {
            for (Target target : bucket) {
                if (target instanceof BlockTarget cell && cell.dimension().equals(dimension) && journal.given.containsKey(cell)
                        && !journal.unread.contains(cell)) cells.add(BlockPos.of(cell.pos()));
            }
        }
        return cells;
    }

    /** Null if no block that this cell was given is known. */
    @Nullable
    static Given given(ServerLevel level, BlockPos pos) {
        TwohRewindJournal journal = storage(level).get(FACTORY, DATA_NAME);
        BlockTarget cell = new BlockTarget(level.dimension().location(), pos.asLong());
        return journal == null || journal.unread.contains(cell) ? null : journal.given.get(cell);
    }

    /** These things are about to fall for a block that was just broken. For one that stands in two cells they count for both. */
    static void noteDrops(ServerLevel level, BlockPos pos, BlockState broken, List<ItemEntity> things) {
        TwohRewindJournal journal = storage(level).get(FACTORY, DATA_NAME);
        if (journal == null || journal.given.isEmpty() || things.isEmpty()) return;
        ResourceLocation dimension = level.dimension().location();
        journal.noteDrops(new BlockTarget(dimension, pos.asLong()), block -> block.is(broken.getBlock()), things);
        BlockPos rest = BlockHalves.rest(pos, broken);
        if (rest != null) {
            journal.noteDrops(new BlockTarget(dimension, rest.asLong()), block -> PlacedBlocks.isRest(pos, broken, rest, block), things);
        }
    }

    private void noteDrops(BlockTarget cell, Predicate<BlockState> isBroken, List<ItemEntity> things) {
        given.computeIfPresent(cell, (ignored, known) -> !isBroken.test(known.block()) ? known : new Given(known.block(),
                things.stream().map(thing -> new Drop(thing.getUUID(), thing.getItem().getCount())).toList()));
    }

    /** Somebody's write begins. What is touched from now until {@link #nameWriter} is its doing, and nothing before. */
    static void beginWrite(MinecraftServer server) {
        TwohRewindJournal journal = storage(server.overworld()).get(FACTORY, DATA_NAME);
        if (journal != null) journal.ownFrom = journal.touchCount;
    }

    /**
     * Says who has just written on this being.
     *
     * @param lasts whether the write left a state on a creature
     */
    static void nameWriter(ServerLevel level, Entity being, UUID writer, boolean lasts) {
        TwohRewindJournal journal = storage(level).get(FACTORY, DATA_NAME);
        if (journal == null) return;
        Target target = new EntityTarget(level.dimension().location(), being.getUUID());
        for (; target != null; target = journal.ofNewBody(level.getServer(), target)) {
            journal.nameWriter(target, level.getGameTime(), writer, lasts, being.blockPosition());
        }
    }

    private void nameWriter(Target target, long now, UUID writer, boolean lasts, BlockPos place) {
        List<Touch> known = touches.get(target);
        if (known == null) return;
        Touch own = known.getLast();
        if (own.number() < ownFrom || own.at() != now || own.writer() != null && !own.writer().equals(writer)) return;
        known.removeLast();
        addNamed(known, new Touch(own.number(), own.at(), writer, lasts, place));
    }

    /** Of one writer the first state and the last write say enough. */
    private static void addNamed(List<Touch> known, Touch named) {
        Touch firstState = known.stream().filter(touch -> named.writer().equals(touch.writer()) && touch.lasts()).findFirst().orElse(null);
        known.removeIf(touch -> named.writer().equals(touch.writer()) && touch != firstState);
        known.add(named);
    }

    /**
     * From now until {@link #endUndo} everything that is touched counts as touched by the undos of a Return to Zero.
     *
     * @return false if nothing was touched after the rewind point; then nothing begins
     */
    static boolean beginUndo(MinecraftServer server, long rewindPoint) {
        TwohRewindJournal journal = storage(server.overworld()).get(FACTORY, DATA_NAME);
        if (journal == null || journal.byTime.isEmpty() || journal.byTime.lastKey() <= rewindPoint) return false;
        journal.undone = new HashSet<>();
        return true;
    }

    /** @return the targets that the undos have touched, for {@link ZeroedWrites} to keep */
    static Set<?> endUndo(MinecraftServer server) {
        TwohRewindJournal journal = storage(server.overworld()).get(FACTORY, DATA_NAME);
        Set<Target> touched = journal == null ? null : journal.undone;
        if (touched == null) return Set.of();
        journal.undone = null;
        return touched;
    }

    /**
     * As {@link #exemptsEntity}, but a Return to Zero may take the being along.
     *
     * @param zeroed what that has undone; null for any other rewind
     */
    static boolean holdsEntity(ServerLevel level, UUID entityId, long rewindPoint, @Nullable ZeroedWrites zeroed) {
        return holds(level, new EntityTarget(level.dimension().location(), entityId), rewindPoint, zeroed);
    }

    /** As {@link #exemptsBlock}, but a Return to Zero may take the block along; {@code zeroed} as for a being. */
    static boolean holdsBlock(ServerLevel level, BlockPos pos, long rewindPoint, @Nullable ZeroedWrites zeroed) {
        return holds(level, new BlockTarget(level.dimension().location(), pos.asLong()), rewindPoint, zeroed);
    }

    /** As {@link #touchedSince}, but a Return to Zero may take the being along; {@code zeroed} as for a being where it stands. */
    static boolean holdsTouched(ServerLevel level, UUID id, long rewindPoint, @Nullable ZeroedWrites zeroed) {
        return holds(level, new Touched(id), rewindPoint, zeroed);
    }

    private static boolean holds(ServerLevel level, Target target, long rewindPoint, @Nullable ZeroedWrites zeroed) {
        TwohRewindJournal journal = storage(level).get(FACTORY, DATA_NAME);
        if (journal == null) return false;
        MinecraftServer server = level.getServer();
        // The undos know a creature that has turned by the body it has now.
        for (Target now = target; now != null; now = journal.ofNewBody(server, now)) target = now;
        if (!journal.isLaterThan(target, rewindPoint)) return false;
        if (zeroed == null) return true;
        Entity body = target.being() == null ? null : TwohOperatorOverwrites.loaded(server, target.being());
        return !journal.mayGoBack(target, body, rewindPoint, zeroed);
    }

    /**
     * Whether everything that was written on it since the rewind point is undone by now, or was written by somebody whose
     * writes this user may take back. Anything that cannot be explained that way keeps it as it is: an undo of an older write
     * may have given it back since, or something that it holds, and that would be gone for good.
     */
    private boolean mayGoBack(Target target, @Nullable Entity body, long rewindPoint, ZeroedWrites zeroed) {
        UUID being = target.being();
        List<Touch> known = touches.get(target);
        if (known == null || forgottenUntil > rewindPoint || being != null && zeroed.isStillWrittenOn(being)) return false;
        boolean isUndone = zeroed.hasTouched(target);
        // The last touch was the undo itself. What has no other since was laid down by it.
        List<Touch> written = isUndone ? known.subList(0, known.size() - 1) : known;
        boolean isThing = being == null || body != null && !(body instanceof LivingEntity);
        boolean isPlayer = body instanceof Player || being != null && zeroed.isPlayer(being);
        return !written.isEmpty() && written.getLast().at() > rewindPoint && written.stream().allMatch(touch -> {
            if (touch.at() <= rewindPoint) {
                // A rewind neither takes a player away nor gives them a state back that their records no longer know.
                return isPlayer || touch.writer() != null && !touch.lasts();
            }
            if (touch.writer() != null) return zeroed.mayTakeBack(touch.writer());
            if (touch.follows() != NOT_KNOWN) return touch.follows() > rewindPoint && wasThereBefore(target, touch);
            // Of a living body each write is named. What has no name there is an undo.
            return (isThing || target instanceof Touched) && (zeroed.undid(being, touch.at(), isUndone && isThing)
                    || written.stream().anyMatch(undo -> undo.follows() == touch.at()));
        });
    }

    /** Whether the write that this undo has taken back had touched it. If not, the undo has laid it down, and it would be lost. */
    private boolean wasThereBefore(Target target, Touch undo) {
        // A form, an erasure and a revival are noted under the id alone.
        Target byId = target.being() == null ? target : new Touched(target.being());
        return Stream.of(target, byId).flatMap(known -> touches.getOrDefault(known, List.of()).stream()).anyMatch(touch ->
                touch.follows() == NOT_KNOWN && touch.at() >= undo.follows() && touch.number() < undo.number());
    }

    /**
     * Whether one of these writers has touched something since the rewind point that would go back: a block of the region, or a
     * being that is there or is one of those given, wherever it is. One that is gone by now counts where it was touched. A touch
     * without a name does not count: it is an undo, or another record names the writer. It only asks. Server thread.
     */
    public static boolean isTouchedSince(ServerLevel level, AABB region, Set<UUID> beings, long rewindPoint, Predicate<UUID> writers) {
        TwohRewindJournal journal = storage(level).get(FACTORY, DATA_NAME);
        if (journal == null) return false;
        return journal.byTime.tailMap(rewindPoint, false).values().stream().flatMap(Set::stream).anyMatch(target ->
                journal.touches.getOrDefault(target, List.of()).stream().anyMatch(touch -> touch.at() > rewindPoint
                        && touch.writer() != null && writers.test(touch.writer()) && isAmong(level, region, beings, target, touch)));
    }

    private static boolean isAmong(ServerLevel level, AABB region, Set<UUID> beings, Target target, Touch touch) {
        if (target instanceof BlockTarget cell) return isIn(level, region, cell.dimension(), BlockPos.of(cell.pos()));
        UUID being = target.being();
        if (being == null || beings.contains(being)) return being != null;
        Entity body = TwohOperatorOverwrites.loaded(level.getServer(), being);
        if (body != null) return body.level() == level && region.intersects(body.getBoundingBox());
        return target instanceof EntityTarget gone && touch.place() != null && isIn(level, region, gone.dimension(), touch.place());
    }

    private static boolean isIn(ServerLevel level, AABB region, ResourceLocation dimension, BlockPos pos) {
        return dimension.equals(level.dimension().location()) && region.contains(Vec3.atCenterOf(pos));
    }

    public static boolean touchedSince(MinecraftServer server, UUID id, long rewindPoint) {
        return isLater(server, new Touched(id), rewindPoint);
    }

    /** Whether an empty thing is used up since. */
    public static boolean formerSince(MinecraftServer server, UUID thing, long rewindPoint) {
        return isLater(server, new Former(thing), rewindPoint);
    }

    /** Whether a thing is used up since and what was in it laid down. */
    static boolean filledFormerSince(MinecraftServer server, UUID thing, long rewindPoint) {
        return isLater(server, new FilledFormer(thing), rewindPoint);
    }

    public static boolean formerBlockSince(ServerLevel level, BlockPos pos, long rewindPoint) {
        return isLater(level.getServer(), new FormerBlock(level.dimension().location(), pos.asLong()), rewindPoint);
    }

    private static boolean isLater(MinecraftServer server, Target target, long rewindPoint) {
        TwohRewindJournal journal = storage(server.overworld()).get(FACTORY, DATA_NAME);
        return journal != null && journal.isLaterThan(target, rewindPoint);
    }

    /** C5 entity rule. Requires only the recorded UUID, including after removal. */
    public static boolean exemptsEntity(ServerLevel level, UUID entityId, long rewindPoint) {
        TwohRewindJournal journal = storage(level).get(FACTORY, DATA_NAME);
        return journal != null && journal.isLaterThan(new EntityTarget(level.dimension().location(), entityId), rewindPoint);
    }

    /** C5 block rule. The rewind point is expressed in the queried level's game time. */
    public static boolean exemptsBlock(ServerLevel level, BlockPos pos, long rewindPoint) {
        TwohRewindJournal journal = storage(level).get(FACTORY, DATA_NAME);
        return journal != null && journal.isLaterThan(new BlockTarget(level.dimension().location(), pos.asLong()), rewindPoint);
    }

    private static DimensionDataStorage storage(ServerLevel level) {
        return level.getServer().overworld().getDataStorage();
    }

    private static void record(ServerLevel level, Target target, int maxEntries, @Nullable UUID writer, @Nullable BlockPos place) {
        record(level, target, maxEntries, writer, false, place);
    }

    private static void record(ServerLevel level, Target target, int maxEntries, @Nullable UUID writer, boolean lasts,
            @Nullable BlockPos place) {
        if (maxEntries < 0) {
            throw new IllegalArgumentException("Negative rewind journal entry limit");
        }
        TwohRewindJournal journal = storage(level).computeIfAbsent(FACTORY, DATA_NAME);
        for (Target noted = target; noted != null; noted = journal.ofNewBody(level.getServer(), noted)) {
            journal.follow(noted, level.getGameTime(), writer, lasts, place);
            journal.put(noted, level.getGameTime());
        }
        if (target instanceof BlockTarget cell) journal.unread.add(cell);
        journal.evictOldest(maxEntries);
        journal.setDirty();
    }

    private boolean isLaterThan(Target target, long rewindPoint) {
        Long completedAt = latest.get(target);
        return completedAt != null && completedAt > rewindPoint;
    }

    private void follow(Target target, long now, @Nullable UUID writer, boolean lasts, @Nullable BlockPos place) {
        // These are held whoever asks.
        if (target instanceof Former || target instanceof FilledFormer || target instanceof FormerBlock) return;
        List<Touch> known = touchesOf(target);
        // All undos of a Return to Zero count as one touch, and so does what one write does to it in one tick. A name is never lost.
        boolean isToldAlready = undone != null ? !undone.add(target) : writer == null
                && !known.isEmpty() && known.getLast().at() == now && known.getLast().writer() == null;
        if (isToldAlready) {
            // Of the undos of one tick the one of the oldest write counts, and before all one of which that is not known.
            if (undone == null && takenBack < known.getLast().follows()) {
                Touch last = known.removeLast();
                known.add(new Touch(last.number(), last.at(), null, last.lasts(), last.place(), takenBack));
            }
            return;
        }
        if (writer == null) known.add(new Touch(touchCount++, now, null, false, place, takenBack));
        else addNamed(known, new Touch(touchCount++, now, writer, lasts, place));
        while (known.size() > MAX_TOUCHES) forgetFirst(known);
    }

    /** What is known of a target, to be added to. Of one that is only in the file that is its last time. */
    private List<Touch> touchesOf(Target target) {
        return touches.computeIfAbsent(target, first -> {
            List<Touch> known = new ArrayList<>(1);
            Long saved = latest.get(first);
            if (saved != null) known.add(new Touch(touchCount++, saved, null, false, null));
            return known;
        });
    }

    /** The second stands for both from now on. */
    private static void forgetFirst(List<Touch> known) {
        known.removeFirst();
        Touch second = known.getFirst();
        known.set(0, new Touch(second.number(), second.at(), null, false, null));
    }

    private void put(Target target, long completedAt) {
        Long previous = latest.put(target, completedAt);
        if (previous != null) {
            LinkedHashSet<Target> oldBucket = byTime.get(previous);
            oldBucket.remove(target);
            if (oldBucket.isEmpty()) {
                byTime.remove(previous);
            }
        }
        byTime.computeIfAbsent(completedAt, ignored -> new LinkedHashSet<>()).add(target);
    }

    private void evictOldest(int maxEntries) {
        while (latest.size() > maxEntries) {
            var oldest = byTime.firstEntry();
            LinkedHashSet<Target> bucket = oldest.getValue();
            Target forgotten = bucket.removeFirst();
            latest.remove(forgotten);
            touches.remove(forgotten);
            if (forgotten.being() != null) turned.remove(forgotten.being());
            if (forgotten instanceof BlockTarget cell) {
                given.remove(cell);
                unread.remove(cell);
            }
            forgottenUntil = Math.max(forgottenUntil, oldest.getKey());
            if (bucket.isEmpty()) {
                byTime.pollFirstEntry();
            }
        }
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag rows = new ListTag();
        // Keep completion order for records that share the same game tick across a reload.
        for (var bucket : byTime.entrySet()) {
            for (Target target : bucket.getValue()) {
                CompoundTag row = new CompoundTag();
                row.putLong("completedAt", bucket.getKey());
                switch (target) {
                    case EntityTarget entity -> {
                        row.putString("dimension", entity.dimension().toString());
                        row.putUUID("entity", entity.id());
                    }
                    case BlockTarget block -> {
                        row.putString("dimension", block.dimension().toString());
                        row.putLong("block", block.pos());
                    }
                    case Touched touched -> row.putUUID("touched", touched.id());
                    case Former former -> row.putUUID("former", former.id());
                    case FilledFormer former -> row.putUUID("former_filled", former.id());
                    case FormerBlock former -> {
                        row.putString("dimension", former.dimension().toString());
                        row.putLong("former_block", former.pos());
                    }
                }
                rows.add(row);
            }
        }
        tag.put("entries", rows);
        return tag;
    }

    private static TwohRewindJournal load(CompoundTag tag, HolderLookup.Provider registries) {
        TwohRewindJournal journal = new TwohRewindJournal();
        for (Tag entry : tag.getList("entries", Tag.TAG_COMPOUND)) {
            CompoundTag row = (CompoundTag) entry;
            if (!row.contains("completedAt", Tag.TAG_LONG)) {
                continue;
            }
            long completedAt = row.getLong("completedAt");
            ResourceLocation dimension = ResourceLocation.tryParse(row.getString("dimension"));
            if (row.hasUUID("touched")) {
                journal.put(new Touched(row.getUUID("touched")), completedAt);
            } else if (row.hasUUID("former")) {
                journal.put(new Former(row.getUUID("former")), completedAt);
            } else if (row.hasUUID("former_filled")) {
                journal.put(new FilledFormer(row.getUUID("former_filled")), completedAt);
            } else if (dimension == null) {
                continue;
            } else if (row.hasUUID("entity")) {
                journal.put(new EntityTarget(dimension, row.getUUID("entity")), completedAt);
            } else if (row.contains("block", Tag.TAG_LONG)) {
                journal.put(new BlockTarget(dimension, row.getLong("block")), completedAt);
            } else if (row.contains("former_block", Tag.TAG_LONG)) {
                journal.put(new FormerBlock(dimension, row.getLong("former_block")), completedAt);
            }
        }
        return journal;
    }

    private sealed interface Target permits EntityTarget, BlockTarget, Touched, Former, FilledFormer, FormerBlock {
        /** Whom or what a write was made on, if it has an id and may still be there; else null. */
        @Nullable
        default UUID being() {
            return null;
        }
    }

    private record EntityTarget(ResourceLocation dimension, UUID id) implements Target {
        @Override
        public UUID being() {
            return id;
        }
    }

    private record BlockTarget(ResourceLocation dimension, long pos) implements Target {}

    private record Touched(UUID id) implements Target {
        @Override
        public UUID being() {
            return id;
        }
    }

    private record Former(UUID id) implements Target {}
    private record FilledFormer(UUID id) implements Target {}
    private record FormerBlock(ResourceLocation dimension, long pos) implements Target {}
}
