package rotp.addons.twoh.overwrite.undo;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.piston.MovingPistonBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.overwrite.BornWith;
import rotp.addons.twoh.overwrite.KeptBodies;
import rotp.addons.twoh.overwrite.Riders;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.rewind.TwohRewindJournal;
import rotp.addons.twoh.overwrite.slots.Pockets;
import rotp.addons.twoh.overwrite.undo.CoveredCells.Cover;
import rotp.addons.twoh.overwrite.undo.CoveredCells.Taken;
import rotp.addons.twoh.overwrite.undo.WriteLog.Made;
import rotp.addons.twoh.overwrite.undo.WriteLog.Write;
import rotp.core.api.entity.EntityStateRestore;
import rotp.core.api.history.SilentBlocks;
import rotp.core.api.history.WorldCopies;
import rotp.core.api.history.WorldHistory;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * Takes one write back, a share of it each tick, in chunks loaded only for the moment they are needed. What is back
 * leaves the store at once, so a server that was stopped goes on where it was. One that died goes on from its last full
 * save, and finds some of it there already.
 */
public final class WriteUndo {
    public enum Result {
        DONE,
        /** More of it comes back with the next ticks. */
        RUNNING,
        /** Its dimension is not there now. */
        AWAY,
        /** Somebody stands where a block belongs. */
        OCCUPIED,
        /** Nothing came back: something else is there now. */
        KEPT,
        /** Nothing came back: later writes lie on all of it. */
        SUPERSEDED,
        /** Something with contents has no free place nearby. It stays recorded. */
        NO_ROOM,
        FINISHED
    }

    private enum Step { DONE, LOADING, OCCUPIED, DISPLACED }

    private static final int CELLS_A_TICK = 512;
    private static final int CHUNKS_A_TICK = 8;
    private static final int RETRY_TICKS = 20;
    static final int SEARCH = 8;
    private static final TicketType<ChunkPos> TICKET =
            TicketType.create(WriteLog.FILES, Comparator.comparingLong(ChunkPos::toLong), 60);

    private final ServerLevel level;
    private final WriteLog log;
    private final UUID id;
    /** The game time in ticks. */
    private final long created;
    private final Map<Long, List<BlockPos>> cells = new LinkedHashMap<>();
    /** Cells whose block has contents and cannot go back there. */
    private final List<BlockPos> displaced = new ArrayList<>();
    private final List<Taken> things = new ArrayList<>();
    /** Chunks where only cells with somebody in them are left. Loaded for the undo alone, nobody could walk out of one. */
    private final Set<Long> occupied = new HashSet<>();
    private final List<BlockPos> wake = new ArrayList<>();
    /** Blocks that stayed and have their earlier state again, with the one before that. */
    private final Map<BlockPos, BlockState> turned = new LinkedHashMap<>();
    /** Blocks that hold again what they held. Whoever keeps an account of items hears of a tick's together. */
    private final List<BlockPos> filled = new ArrayList<>();
    /** Writes on how something was that this one had put there. It is gone now, and so is what they wrote. */
    private final Set<UUID> moot = new HashSet<>();
    private final List<Entity> riders = new ArrayList<>();
    private boolean loading;
    private boolean beneath;
    private int asked;
    private int back;
    private int kept;
    private Result last = Result.RUNNING;
    private int again;

    private WriteUndo(ServerLevel level, WriteLog log, Write write) {
        this.level = level;
        this.log = log;
        id = write.id();
        created = write.created();
        for (long region : write.regions()) {
            var stored = CoveredCells.at(level, region);
            cells.putAll(stored.cells(id));
            things.addAll(stored.things(id));
        }
    }

    /**
     * Call every tick as long as it is RUNNING or OCCUPIED.
     *
     * @param tell     hears where a thing went that had to move
     * @param returned hears of every thing that is in the world again
     */
    public static Result step(MinecraftServer server, UUID id, Consumer<Component> tell, Consumer<Entity> returned) {
        var write = WriteLog.find(server, id);
        if (write == null) return Result.FINISHED;
        var level = server.getLevel(write.place().dimension());
        if (level == null) return Result.AWAY;
        var log = WriteLog.get(server);
        var undo = log.undos.computeIfAbsent(id, ignored -> new WriteUndo(level, log, write));
        if (undo.last != Result.OCCUPIED || server.getTickCount() >= undo.again) {
            undo.last = undo.step(tell, returned);
            undo.again = server.getTickCount() + RETRY_TICKS;
        }
        return undo.last;
    }

    /**
     * Takes back all that ends with this arena, while its ground is still there. What has no room to come back to goes with that.
     *
     * @return whether nothing of it is left; else call it again later
     */
    public static boolean endRealm(MinecraftServer server, UUID realm) {
        boolean done = true;
        for (var write : WriteLog.all(server)) {
            if (write.realm().filter(realm::equals).isEmpty()) continue;
            if (step(server, write.id(), where -> {}, thing -> {}) == Result.RUNNING) done = false;
            else WriteLog.forget(server, left -> left.id().equals(write.id()));
        }
        return done;
    }

    /**
     * Takes back what this write did to how the one block here is, at once and in its other half too. Whatever else the
     * write did stays.
     *
     * @return whether there was something to take back
     */
    static boolean turnBack(ServerLevel level, UUID id, BlockPos pos) {
        var log = WriteLog.get(level.getServer());
        var write = WriteLog.find(level.getServer(), id);
        if (write == null) return false;
        var undo = new WriteUndo(level, log, write);
        var cover = undo.new Covers(pos).own();
        if (cover == null || !cover.stateOnly() || undo.putBack(pos) != Step.DONE) return false;
        // an upper half that came or went with it
        var rest = BlockHalves.rest(pos, cover.written());
        if (rest != null) undo.putBack(rest);
        undo.tell();
        log.lessen(write.withoutOne());
        log.lost(level, id);
        return true;
    }

    private Result step(Consumer<Component> tell, Consumer<Entity> returned) {
        loading = false;
        asked = 0;
        takeMadeAway();
        boolean waits = putCellsBack();
        boolean crowded = false;
        // Only when every cell has had its turn is it known which places stay free.
        if (!loading) {
            for (var pos : List.copyOf(displaced)) {
                var step = putNearby(pos, tell);
                if (step == Step.DONE) displaced.remove(pos);
                crowded |= step == Step.DISPLACED;
            }
            for (var thing : List.copyOf(things)) {
                var step = bringBack(thing, tell, returned);
                if (step == Step.DONE) things.remove(thing);
                crowded |= step == Step.DISPLACED;
            }
        }
        SilentBlocks.wake(level, wake);
        wake.clear();
        tell();
        Riders.stepAside(riders);
        riders.clear();
        var write = Objects.requireNonNull(WriteLog.find(level.getServer(), id)).progressed(back, kept);
        back = 0;
        kept = 0;
        log.lessen(write);
        if (loading) return Result.RUNNING;
        if (waits) return Result.OCCUPIED;
        if (crowded) {
            log.lessen(rest(write));
            log.undos.remove(id);
            return Result.NO_ROOM;
        }
        log.remove(id);
        if (write.back() == 0) {
            return write.kept() > 0 ? Result.KEPT : beneath ? Result.SUPERSEDED : Result.FINISHED;
        }
        if (write.kept() > 0) tell.accept(Component.translatable("gui.rotp_twoh.external.kept_some", write.kept()));
        return Result.DONE;
    }

    private void tell() {
        Neighbours.tell(level, turned);
        turned.clear();
        moot.forEach(write -> log.lost(level, write));
        moot.clear();
        if (!filled.isEmpty()) WorldHistory.tellWritten(level, filled, created);
        filled.clear();
    }

    /** What the write put into the world goes first, wherever it is by now. */
    private void takeMadeAway() {
        var server = level.getServer();
        for (var made : Objects.requireNonNull(WriteLog.find(server, id)).made().entrySet()) {
            var thing = find(server, made.getKey());
            var place = made.getValue().place();
            var there = server.getLevel(place.dimension());
            if (thing != null) {
                takeAway(thing, made.getValue());
            } else if (there != null && !there.areEntitiesLoaded(ChunkPos.asLong(place.pos()))) {
                ask(there, new ChunkPos(place.pos()));
            } else {
                log.release(id, made.getKey());
            }
        }
    }

    private void takeAway(Entity thing, Made made) {
        log.release(id, thing.getUUID());
        if (thing instanceof ItemEntity drop && drop.getItem().getCount() > made.items()) {
            // Other items of the kind joined this drop, and they are not the write's.
            drop.setItem(drop.getItem().copyWithCount(drop.getItem().getCount() - made.items()));
        } else if (thing instanceof ItemEntity || !holdsGiven(thing)) {
            if (thing instanceof Leashable leashed) leashed.dropLeash(true, true);
            riders.addAll(Riders.letOff(thing));
            thing.discard();
        } else {
            // Somebody keeps his things in it.
            kept++;
            return;
        }
        TwohRewindJournal.recordEntity((ServerLevel) thing.level(), thing.getUUID(), journalLimit());
        back++;
    }

    private static boolean holdsGiven(Entity thing) {
        return thing instanceof LivingEntity body ? BornWith.holdsGiven(body)
                : Contents.count(EntityStateRestore.capture(thing).tag()) != 0;
    }

    /** Whether some cells wait for somebody to leave them. */
    private boolean putCellsBack() {
        int budget = CELLS_A_TICK;
        boolean waits = false;
        for (var chunks = cells.entrySet().iterator(); chunks.hasNext(); ) {
            var entry = chunks.next();
            var chunk = new ChunkPos(entry.getKey());
            var places = entry.getValue();
            if (!loaded(chunk)) {
                if (occupied.contains(entry.getKey())) {
                    waits = true;
                } else {
                    ask(level, chunk);
                }
                continue;
            }
            int standing = 0;
            for (var place = places.iterator(); place.hasNext() && budget > 0; budget--) {
                var pos = place.next();
                var step = putBack(pos);
                if (step == Step.OCCUPIED) standing++;
                if (step == Step.DISPLACED) displaced.add(pos);
                if (step == Step.DONE || step == Step.DISPLACED) place.remove();
            }
            if (places.isEmpty()) {
                chunks.remove();
            } else if (standing == places.size()) {
                occupied.add(entry.getKey());
                waits = true;
            } else {
                loading = true;
            }
        }
        return waits;
    }

    private Step putBack(BlockPos pos) {
        var covers = new Covers(pos);
        var cover = covers.own();
        if (cover == null) return Step.DONE;
        if (cover.stateOnly()) return turnBack(covers);
        if (!covers.onTop()) return covers.passOn();
        var now = level.getBlockState(pos);
        if (now == cover.before() && Objects.equals(data(pos), cover.data())) {
            if (cover.marks() != null) BlockOverwrites.writeBack(level, pos, cover.marks());
            return settle(covers, null, true);
        }
        var other = BlockHalves.other(pos, cover.before());
        if (other != null && !loaded(new ChunkPos(other))) {
            ask(level, new ChunkPos(other));
            return Step.LOADING;
        }
        var beside = other == null ? null : new Covers(other);
        if (beside != null && beside.own() != null && beside.own().stateOnly()) {
            // The upper half it lost stands only on a lower one that is tall again.
            turnBack(beside);
            beside = null;
        }
        var partner = beside == null ? null : beside.halfOf(pos, cover);
        boolean stands = other == null || partner != null
                || BlockHalves.belong(pos, cover.before(), other, level.getBlockState(other));
        if (!stands || !free(pos, cover) || partner != null && !free(other, partner.own())) {
            boolean contents = !Contents.bare(cover.data()) || partner != null && !Contents.bare(partner.own().data());
            return contents ? Step.DISPLACED : settle(covers, partner, false);
        }
        if (now.getBlock() instanceof MovingPistonBlock || stoodIn(pos, cover.before())
                || partner != null && stoodIn(other, partner.own().before())) return Step.OCCUPIED;
        return place(pos, cover, other, partner) ? settle(covers, partner, true) : Step.DISPLACED;
    }

    /** Only what the write changed of the block's state goes back, in both halves at once. The block keeps what it holds. */
    private Step turnBack(Covers covers) {
        var rest = BlockHalves.rest(covers.pos, covers.own().written());
        if (rest != null && !loaded(new ChunkPos(rest))) {
            ask(level, new ChunkPos(rest));
            return Step.LOADING;
        }
        switch (covers.turnBack()) {
            case DONE -> back++;
            case SUPERSEDED -> beneath = true;
            default -> kept++;
        }
        var other = rest == null ? null : new Covers(rest);
        if (other != null && other.own() != null && other.own().stateOnly()) other.turnBack();
        return Step.DONE;
    }

    private Step settle(Covers covers, @Nullable Covers partner, boolean isBack) {
        covers.drop(isBack);
        if (partner != null) partner.drop(isBack);
        if (isBack) {
            back++;
        } else {
            kept++;
        }
        return Step.DONE;
    }

    /** A block with contents whose place is taken goes to the nearest free one, and its author hears where. */
    private Step putNearby(BlockPos pos, Consumer<Component> tell) {
        if (!loaded(new ChunkPos(pos))) {
            ask(level, new ChunkPos(pos));
            return Step.LOADING;
        }
        var covers = new Covers(pos);
        var cover = covers.own();
        if (cover == null) return Step.DONE;
        var other = BlockHalves.other(pos, cover.before());
        var partner = other == null ? null : new Covers(other).halfOf(pos, cover);
        if (other != null && partner == null) return Step.DISPLACED;
        for (var near : BlockPos.withinManhattan(pos, SEARCH, SEARCH, SEARCH)) {
            var at = near.immutable();
            var otherAt = other == null ? null : at.offset(other.subtract(pos));
            if (!roomy(at, cover.before()) || !cover.before().canSurvive(level, at)
                    || partner != null && !roomy(otherAt, partner.own().before())) continue;
            if (!place(at, cover, otherAt, partner)) return Step.DISPLACED;
            tell.accept(moved(cover.before().getBlock().getName(), at));
            covers.home = at;
            if (partner != null) partner.home = otherAt;
            return settle(covers, partner, true);
        }
        return Step.DISPLACED;
    }

    private Step bringBack(Taken thing, Consumer<Component> tell, Consumer<Entity> returned) {
        var chunk = new ChunkPos(thing.place());
        if (!loaded(chunk) || !level.areEntitiesLoaded(chunk.toLong())) {
            ask(level, chunk);
            return Step.LOADING;
        }
        // It can be there already, for example after a rewind.
        if (find(level.getServer(), thing.id()) == null && !handBack(thing)) {
            var over = new ArrayList<ItemStack>();
            var entity = create(thing, over);
            if (entity == null) return Step.DISPLACED;
            boolean home = fits(entity);
            if (!home && !findRoom(entity, thing.place()) || !level.addFreshEntity(entity)) {
                KeptBodies.putAway(entity);
                return Step.DISPLACED;
            }
            WorldCopies.lay(level, entity.position(), over);
            if (!home) tell.accept(moved(entity.getName(), entity.blockPosition()));
            TwohRewindJournal.recordEntity(level, entity.getUUID(), journalLimit());
            returned.accept(entity);
        }
        CoveredCells.at(level, CoveredCells.region(thing.place())).remove(thing);
        back++;
        return Step.DONE;
    }

    /** Whether he from whose hand it came has it again. */
    private boolean handBack(Taken thing) {
        var holder = thing.holder() == null ? null : level.getServer().getPlayerList().getPlayer(thing.holder());
        if (holder == null || !holder.isAlive() || !(create(thing, new ArrayList<>()) instanceof ItemEntity drop)
                || !Pockets.fits(holder.getInventory(), List.of(drop.getItem()))) return false;
        Pockets.give(holder.getInventory(), drop.getItem());
        TwohRewindJournal.recordEntity(holder.serverLevel(), holder.getUUID(), journalLimit());
        return true;
    }

    private @Nullable Entity create(Taken thing, List<ItemStack> over) {
        try {
            var entity = KeptBodies.make(level, thing.body(), over);
            // Its write has come home from the arena where it was taken.
            if (entity != null && !entity.blockPosition().closerThan(thing.place(), 2)) {
                entity.setPos(Vec3.atBottomCenterOf(thing.place()));
                entity.setOldPosAndRot();
            }
            return entity;
        } catch (RuntimeException failure) {
            LogUtils.getLogger().warn("Could not bring back the thing taken at {}", thing.place(), failure);
            return null;
        }
    }

    private boolean findRoom(Entity entity, BlockPos place) {
        for (var near : BlockPos.withinManhattan(place, SEARCH, SEARCH, SEARCH)) {
            if (!loaded(new ChunkPos(near)) || !level.getWorldBorder().isWithinBounds(near)) continue;
            entity.setPos(Vec3.atBottomCenterOf(near));
            if (fits(entity)) {
                entity.setOldPosAndRot();
                return true;
            }
        }
        return false;
    }

    private boolean fits(Entity entity) {
        if (entity instanceof HangingEntity hanging) return hanging.survives();
        var centre = entity.getBoundingBox().getCenter();
        var pos = BlockPos.containing(centre);
        if (level.isOutsideBuildHeight(pos)) return false;
        var state = level.getBlockState(pos);
        return !state.getFluidState().is(FluidTags.LAVA) && !state.is(BlockTags.FIRE)
                && state.getCollisionShape(level, pos).toAabbs().stream().noneMatch(box -> box.move(pos).contains(centre));
    }

    /** Nobody built here since: the cell is empty, or it still holds what the write put there and nothing else. */
    private boolean free(BlockPos pos, Cover cover) {
        if (ConversionService.holds(level, pos)) return false;
        var now = level.getBlockState(pos);
        return now.canBeReplaced() || now.getBlock() instanceof MovingPistonBlock
                || cover.put(now) && Contents.count(data(pos)) == 0;
    }

    private boolean roomy(BlockPos pos, BlockState state) {
        if (level.isOutsideBuildHeight(pos) || !loaded(new ChunkPos(pos)) || !level.getWorldBorder().isWithinBounds(pos)) {
            return false;
        }
        var now = level.getBlockState(pos);
        return now.canBeReplaced() && now.getFluidState().isEmpty() && !now.is(BlockTags.FIRE)
                && !CoveredCells.covered(level, pos) && !ConversionService.holds(level, pos) && !stoodIn(pos, state);
    }

    private boolean stoodIn(BlockPos pos, BlockState state) {
        var shape = state.getCollisionShape(level, pos);
        return !shape.isEmpty() && !level.getEntities((Entity) null, shape.bounds().move(pos).deflate(1.0E-3),
                being -> being instanceof LivingEntity && being.isAlive() && !being.isSpectator()
                        && !(being instanceof ArmorStand) && !(being instanceof StandEntity)).isEmpty();
    }

    /** With the other half, if that one comes back too: a half left behind would be there twice after the next try. */
    private boolean place(BlockPos pos, Cover cover, @Nullable BlockPos other, @Nullable Covers partner) {
        var now = level.getBlockState(pos);
        if (!place(pos, cover)) return false;
        if (partner != null && !place(other, partner.own())) {
            SilentBlocks.set(level, pos, now);
            return false;
        }
        if (!Contents.bare(cover.data())) filled.add(pos);
        if (partner != null && !Contents.bare(partner.own().data())) filled.add(other);
        return true;
    }

    private boolean place(BlockPos pos, Cover cover) {
        var now = level.getBlockState(pos);
        var state = BlockHalves.fitting(level, pos, cover.before());
        if (now != state && !SilentBlocks.set(level, pos, state)) return false;
        if (!Contents.bare(cover.data()) && !SilentBlocks.loadBlockEntity(level, pos, cover.data())) {
            SilentBlocks.set(level, pos, now);
            return false;
        }
        BlockHalves.join(level, pos, state);
        if (cover.marks() != null) BlockOverwrites.writeBack(level, pos, cover.marks());
        // Fluid that ran into the cell has to stop, and fluid that comes back has to flow.
        if (!now.getFluidState().isEmpty() || !state.getFluidState().isEmpty()) wake.add(pos);
        TwohRewindJournal.recordBlock(level, pos, journalLimit());
        return true;
    }

    private @Nullable CompoundTag data(BlockPos pos) {
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        return chunk == null ? null : chunk.getBlockEntityNbtForSaving(pos, level.registryAccess());
    }

    static @Nullable Entity find(MinecraftServer server, UUID thing) {
        for (var there : server.getAllLevels()) {
            var found = there.getEntity(thing);
            if (found != null) return found;
        }
        return null;
    }

    private boolean loaded(ChunkPos chunk) {
        return level.getChunkSource().getChunkNow(chunk.x, chunk.z) != null;
    }

    private void ask(ServerLevel there, ChunkPos chunk) {
        loading = true;
        if (asked++ < CHUNKS_A_TICK) there.getChunkSource().addRegionTicket(TICKET, chunk, 1, chunk);
    }

    /** The row for what found no room. */
    private Write rest(Write write) {
        var names = new ArrayList<Component>();
        for (var pos : displaced) {
            var cover = new Covers(pos).own();
            if (cover != null) names.add(cover.before().getBlock().getName());
        }
        for (var thing : things) {
            var type = EntityType.by(thing.body()).map(EntityType::getDescription).orElse(null);
            if (type != null) names.add(type);
        }
        return names.isEmpty() ? write : write.remaining(names.getFirst(), names.size(), Set.copyOf(names).size() == 1);
    }

    private static Component moved(Component name, BlockPos at) {
        return Component.translatable("gui.rotp_twoh.external.moved", WriteRun.writable(name), at.getX(), at.getY(), at.getZ());
    }

    private static int journalLimit() {
        return TwohConfig.value(TwohConfig.REWIND_JOURNAL_MAX_ENTRIES);
    }

    /** What lies in one cell, seen from this write. */
    private final class Covers {
        private final BlockPos pos;
        private final CoveredCells store;
        private final List<Cover> covers;
        private final int index;
        /** Where its block comes back to. */
        private BlockPos home;

        private Covers(BlockPos pos) {
            this.pos = pos;
            home = pos;
            store = CoveredCells.at(level, CoveredCells.region(pos));
            covers = new ArrayList<>(store.covers(pos));
            int own = covers.size() - 1;
            while (own >= 0 && !covers.get(own).write().equals(id)) own--;
            index = own;
        }

        private @Nullable Cover own() {
            return index < 0 ? null : covers.get(index);
        }

        /** Whether nothing else was put here later. Writes on how this one's block is go with that block. */
        private boolean onTop() {
            return later() < 0;
        }

        /** The next write that put something here; those before it only changed how the block is. Below 0: there is none. */
        private int later() {
            for (int i = index + 1; i < covers.size(); i++) {
                if (!covers.get(i).stateOnly()) return i;
            }
            return -1;
        }

        /** This cell, if the block that comes back in {@code otherPos} has its other half here. */
        private @Nullable Covers halfOf(BlockPos otherPos, Cover other) {
            return own() != null && !own().stateOnly() && onTop()
                    && BlockHalves.belong(otherPos, other.before(), pos, own().before()) ? this : null;
        }

        /**
         * The old values go up through what later writes covered and wrote, each until one of them wrote the same itself. Those
         * that come through go into the block, whatever it has there by now.
         *
         * @return DONE, SUPERSEDED when none came through, KEPT when the block is not there any more
         */
        private Result turnBack() {
            var own = own();
            var old = own.before();
            // Differs from it in what is still on its way up.
            var way = own.written();
            var values = own.data();
            boolean arrived = false;
            boolean gone = false;
            for (int i = index + 1; i < covers.size() && way != old && !gone; i++) {
                var next = covers.get(i);
                gone = !own.put(next.before());
                if (gone) break;
                var before = next.before();
                var written = next.written();
                var data = next.data();
                for (var property : old.getProperties()) {
                    if (same(property, old, way) || !before.hasProperty(property)) continue;
                    boolean passes = next.stateOnly() && same(property, before, written);
                    before = copy(property, old, before);
                    if (passes) {
                        written = copy(property, old, written);
                    } else {
                        way = copy(property, old, way);
                    }
                }
                if (values != null && data != null) {
                    data = data.copy().merge(values);
                    values = null;
                }
                covers.set(i, new Cover(next.write(), before, data, next.marks(), written, next.stateOnly()));
                arrived = true;
                if (!next.stateOnly()) way = old;
            }
            covers.remove(index);
            store.put(pos, covers);
            long written = TurnedBlocks.over(level, pos, id, created);
            if (way == old && !gone) return Result.SUPERSEDED;
            var now = level.getBlockState(pos);
            if (gone || ConversionService.holds(level, pos) || !own.put(now)) return arrived ? Result.SUPERSEDED : Result.KEPT;
            var state = now;
            for (var property : old.getProperties()) {
                if (!same(property, old, way) && state.hasProperty(property)) state = copy(property, old, state);
            }
            if (state != now) {
                if (!SilentBlocks.set(level, pos, state)) return Result.KEPT;
                turned.putIfAbsent(pos, now);
            }
            if (values != null) Contents.exchange(level, pos, values);
            if (level.getBlockEntity(pos) == null) TwohRewindJournal.recordBlock(level, pos, journalLimit());
            else TurnedBlocks.tookBack(level, pos, id, written, now, state, values);
            holdBack(index, own);
            return Result.DONE;
        }

        private static boolean same(Property<?> property, BlockState one, BlockState other) {
            return one.getValue(property).equals(other.getValue(property));
        }

        private static <T extends Comparable<T>> BlockState copy(Property<T> property, BlockState from, BlockState to) {
            return to.setValue(property, from.getValue(property));
        }

        /** What a cover held is in the world again. Its record waits until that chunk is saved. */
        private void holdBack(int at, Cover cover) {
            store.stands(pos, at, cover, home);
            // The block can have been there already.
            level.getChunkAt(home).setUnsaved(true);
        }

        /** A later write lies on the cell. It takes over what this one had covered, but contents do not wait for its undo. */
        private Step passOn() {
            if (!Contents.bare(own().data())) return Step.DISPLACED;
            if (nextCoveredOurs()) {
                replaceBelowNext(own().before(), own().data(), own().marks());
                beneath = true;
            } else {
                covers.remove(index);
                kept++;
            }
            store.put(pos, covers);
            return Step.DONE;
        }

        private void drop(boolean isBack) {
            if (isBack) holdBack(index, own());
            if (!onTop() && nextCoveredOurs()) {
                // What stood here before stands elsewhere now, so nothing is left beneath the later write.
                replaceBelowNext(Blocks.AIR.defaultBlockState(), null, null);
            } else if (isBack && onTop() && home.equals(pos)) {
                for (int i = index + 1; i < covers.size(); i++) holdBack(i, covers.get(i));
                endAbove(covers.size());
                covers.remove(index);
            } else {
                covers.remove(index);
            }
            store.put(pos, covers);
        }

        /** Whether the next write covered this one's block, and not one that somebody put there in between. */
        private boolean nextCoveredOurs() {
            var next = covers.get(later());
            return own().put(next.before()) && Contents.count(next.data()) == 0;
        }

        private void replaceBelowNext(BlockState before, @Nullable CompoundTag data, @Nullable Tag marks) {
            var next = covers.get(later());
            covers.set(later(), new Cover(next.write(), before, data, marks, next.written(), false));
            endAbove(later());
            covers.remove(index);
        }

        /** What was written on how this write's block is ends with it. */
        private void endAbove(int end) {
            var ending = covers.subList(index + 1, end);
            ending.forEach(cover -> moot.add(cover.write()));
            ending.clear();
        }
    }
}
