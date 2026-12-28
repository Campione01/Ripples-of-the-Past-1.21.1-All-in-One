package rotp.addons.twoh.overwrite.undo;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.ContainerEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.overwrite.ArenaHold;
import rotp.addons.twoh.overwrite.KeptBodies;
import rotp.addons.twoh.overwrite.KindNames;
import rotp.addons.twoh.overwrite.Riders;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.conversion.WholeBlock;
import rotp.addons.twoh.overwrite.rewind.TwohRewindJournal;
import rotp.addons.twoh.overwrite.slots.Cells;
import rotp.addons.twoh.overwrite.undo.CoveredCells.Cover;
import rotp.addons.twoh.overwrite.undo.CoveredCells.Taken;
import rotp.addons.twoh.overwrite.undo.WriteLog.Made;
import rotp.addons.twoh.overwrite.undo.WriteLog.Write;
import rotp.core.api.entity.EntityStateRestore;
import rotp.core.api.history.SilentBlocks;

/**
 * Changes blocks and things so that {@link WriteUndo} can put them back. All that goes through one run is one row of
 * its author's list. Nothing drops, breaks or dies by the writing; what a block does once it is there begins with {@link #finish}.
 */
public final class WriteRun {
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();

    private final ServerLevel level;
    private final UUID author;
    private final ResourceLocation operation;
    private final Optional<Component> result;
    private final int seconds;
    private final long end;
    private final @Nullable UUID realm;
    private final Map<BlockPos, BlockState> covered = new LinkedHashMap<>();
    /** Cells with a new block in them, with the one before. */
    private final Map<BlockPos, BlockState> made = new LinkedHashMap<>();
    /** Blocks that stayed and only have another state, with the one before. */
    private final Map<BlockPos, BlockState> turned = new LinkedHashMap<>();
    private final List<Entity> riders = new ArrayList<>();
    private @Nullable UUID id;

    /** @param result what everything becomes, null for an erasure */
    public WriteRun(ServerPlayer author, ResourceLocation operation, @Nullable Component result) {
        this(author, operation, result, 0, null);
    }

    /**
     * @param result  what everything becomes, null for an erasure
     * @param seconds how long it stays so before it is taken back by itself; 0 until an undo
     * @param realm   the arena of the Dark Dimension that it is taken back with, null when it lasts
     */
    public WriteRun(ServerPlayer author, ResourceLocation operation, @Nullable Component result, int seconds, @Nullable UUID realm) {
        level = author.serverLevel();
        this.author = author.getUUID();
        this.operation = operation;
        this.result = Optional.ofNullable(result).map(WriteRun::writable);
        this.seconds = seconds;
        end = seconds == 0 ? 0 : level.getGameTime() + 20L * seconds;
        this.realm = realm;
    }

    /** How long what it writes stays, in seconds; 0 until an undo. */
    public int seconds() {
        return seconds;
    }

    /** The arena that what it writes ends with; null when it lasts. */
    public @Nullable UUID realm() {
        return realm;
    }

    /** An item it is about to make. One with a time or an arena is gone when that is over, wherever it has got to by then. */
    public ItemStack timed(ItemStack made) {
        if (end != 0) TimedItems.mark(made, end);
        if (realm != null) ArenaHold.make(made, realm);
        return made;
    }

    /** Whether the block changed. One that is a being in another form belongs to that being and stays. */
    public boolean set(BlockPos cell, BlockState state) {
        return write(cell, state, true);
    }

    public boolean erase(BlockPos cell) {
        return write(cell, AIR, true);
    }

    /** Into a free place. The grass or water there comes back too, but it is not what the write was made for. */
    public boolean fill(BlockPos cell, BlockState state) {
        return write(cell, state, false);
    }

    private boolean write(BlockPos cell, BlockState state, boolean named) {
        var pos = cell.immutable();
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null || ConversionService.holds(level, pos)) return false;
        var before = chunk.getBlockState(pos);
        var data = chunk.getBlockEntityNbtForSaving(pos, level.registryAccess());
        var marks = BlockOverwrites.writtenOn(level, pos);
        Optional<Component> name = named ? Optional.of(KindNames.of(before.getBlock())) : Optional.empty();
        try {
            if (!SilentBlocks.set(level, pos, state)) return false;
        } catch (RuntimeException | LinkageError failure) {
            // Other mods hear of the change and can break off after it. An undo needs its record then too.
            if (chunk.getBlockState(pos) != before) cover(pos, before, data, marks, state, false, name);
            throw failure;
        }
        cover(pos, before, data, marks, state, false, name);
        covered.put(pos, before);
        if (!state.isAir()) made.putIfAbsent(pos, before);
        return true;
    }

    /**
     * Another state for a block that stays what it is and keeps what it holds, in all the cells it stands in or in none.
     *
     * @param values for what the first of them saves of itself, null to leave that alone
     */
    public boolean turn(Map<BlockPos, BlockState> thing, @Nullable CompoundTag values) {
        var before = new LinkedHashMap<BlockPos, BlockState>();
        var marks = new HashMap<BlockPos, Tag>();
        for (var pos : thing.keySet()) {
            var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            if (chunk == null || ConversionService.holds(level, pos)) return false;
            before.put(pos, chunk.getBlockState(pos));
            marks.put(pos, BlockOverwrites.writtenOn(level, pos));
        }
        try {
            for (var cell : thing.entrySet()) {
                if (SilentBlocks.set(level, cell.getKey(), cell.getValue())) continue;
                // Half a door or a bed would break.
                before.forEach((pos, state) -> SilentBlocks.set(level, pos, state));
                return false;
            }
            return true;
        } finally {
            var first = values;
            boolean named = true;
            for (var cell : before.entrySet()) {
                var pos = cell.getKey();
                var state = cell.getValue();
                var now = level.getBlockState(pos);
                if (now == state) continue;
                // A tall plant can gain or lose its upper half by it.
                boolean stays = now.is(state.getBlock());
                cover(pos, state, stays && first != null ? Contents.exchange(level, pos, first) : null,
                        stays ? null : marks.get(pos), now, stays, named ? Optional.of(state.getBlock().getName()) : Optional.empty());
                if (stays) TurnedBlocks.wrote(level, pos, id, author, state, now, first);
                turned.putIfAbsent(pos, state);
                first = null;
                named = false;
            }
        }
    }

    /** Takes a thing out of the world with all it holds. Whoever rides on it gets off. */
    public boolean take(Entity thing) {
        if (ConversionService.holds(level, thing)) return false;
        var before = EntityStateRestore.capture(thing);
        var place = thing.blockPosition();
        var name = name(thing);
        var aboard = Riders.letOff(thing);
        // Some spill what they hold or drop their lead, however they leave the world.
        if (thing instanceof ContainerEntity holder) {
            holder.setLootTable(null);
            holder.clearItemStacks();
        } else if (thing instanceof Container holder) {
            holder.clearContent();
        } else {
            var items = Cells.handler(thing);
            for (int slot = 0; items != null && slot < items.getSlots(); slot++) items.setStackInSlot(slot, ItemStack.EMPTY);
        }
        if (thing instanceof Leashable leashed) leashed.dropLeash(true, false);
        // The map in it would go on showing where it hung.
        if (thing instanceof ItemFrame frame) frame.removeFramedMap(frame.getItem());
        thing.discard();
        if (!thing.isRemoved()) {
            EntityStateRestore.restore(thing, before);
            aboard.forEach(rider -> rider.startRiding(thing, true));
            return false;
        }
        KeptBodies.hold(thing, before.tag());
        riders.addAll(aboard);
        took(place, before.tag(), name, null);
        TwohRewindJournal.recordEntity(level, thing.getUUID(), journalLimit());
        return true;
    }

    /** One item of a drop went into the write; the rest of the drop is still there. */
    public void spent(ItemEntity drop, ItemStack one) {
        var item = new ItemEntity(level, drop.getX(), drop.getY(), drop.getZ(), one, 0, 0, 0);
        took(drop.blockPosition(), EntityStateRestore.capture(item).tag(), name(item), null);
    }

    /** One item out of somebody's hand went into the write. It goes back to him; while he cannot take it, it lies where he stood. */
    public void spent(ServerPlayer holder, ItemStack one) {
        var item = new ItemEntity(level, holder.getX(), holder.getY(), holder.getZ(), one, 0, 0, 0);
        item.setTarget(holder.getUUID());
        item.setUnlimitedLifetime();
        took(holder.blockPosition(), EntityStateRestore.capture(item).tag(), name(item), holder.getUUID());
        TwohRewindJournal.recordEntity(level, holder.getUUID(), journalLimit());
    }

    /** A thing the write put into the world. It goes again when the write is taken back. */
    public void made(Entity thing) {
        var write = row(thing.blockPosition());
        var things = new HashMap<>(write.made());
        things.put(thing.getUUID(), new Made(GlobalPos.of(level.dimension(), thing.blockPosition()),
                thing instanceof ItemEntity drop ? drop.getItem().getCount() : 0));
        WriteLog.get(level.getServer()).put(write.making(things));
        TwohRewindJournal.recordEntity(level, thing.getUUID(), journalLimit());
    }

    /**
     * After the last change. Half a bed or a door would break and drop at the next push, so the other half goes with it.
     * What was made wakes now: water flows, fire burns, sand falls. What stands around a block that only has another state
     * hears of that. Where something was erased nobody hears of it.
     */
    public void finish() {
        for (var half : Map.copyOf(covered).entrySet()) {
            var pos = half.getKey();
            var before = half.getValue();
            var other = BlockHalves.other(pos, before);
            if (other != null) {
                if (BlockHalves.belong(pos, before, other, standing(other))) clearRest(other);
                continue;
            }
            BlockHalves.part(level, pos, before);
            for (var part : WholeBlock.parts(pos, before)) {
                if (!part.pos().equals(pos) && standing(part.pos()) == part.state()) clearRest(part.pos());
            }
        }
        covered.clear();
        PlacedBlocks.wake(level, made);
        made.clear();
        Neighbours.tell(level, turned);
        turned.clear();
        Riders.stepAside(riders);
        riders.clear();
    }

    /** What is there; air where nothing is loaded. */
    private BlockState standing(BlockPos pos) {
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        return chunk == null ? AIR : chunk.getBlockState(pos);
    }

    private void clearRest(BlockPos pos) {
        if (ConversionService.holds(level, pos)) return;
        var left = level.getBlockState(pos);
        var data = level.getChunkAt(pos).getBlockEntityNbtForSaving(pos, level.registryAccess());
        var marks = BlockOverwrites.writtenOn(level, pos);
        if (SilentBlocks.set(level, pos, AIR)) cover(pos, left, data, marks, AIR, false, Optional.empty());
    }

    /**
     * Instead of {@link #finish} for a run that is taken back: the other half of a bed or a door stays, its half returns.
     *
     * @return the row to take back; null when nothing was changed
     */
    public @Nullable UUID breakOff() {
        covered.clear();
        made.clear();
        turned.clear();
        riders.clear();
        return id;
    }

    private void cover(BlockPos pos, BlockState before, @Nullable CompoundTag data, @Nullable Tag marks, BlockState written,
            boolean stateOnly, Optional<Component> name) {
        var write = row(pos);
        long region = CoveredCells.region(pos);
        CoveredCells.at(level, region).cover(pos, new Cover(write.id(), before, data, marks, written, stateOnly));
        WriteLog.get(level.getServer()).put(write.covering(region, name));
        // A rewind that left a container alone would lose or double what was moved in or out of it since.
        if (!stateOnly || level.getBlockEntity(pos) == null) TwohRewindJournal.recordBlock(level, pos, journalLimit());
    }

    private void took(BlockPos place, CompoundTag body, Component name, @Nullable UUID holder) {
        var write = row(place);
        long region = CoveredCells.region(place);
        CoveredCells.at(level, region).add(new Taken(write.id(), place, body, holder));
        WriteLog.get(level.getServer()).put(write.covering(region, Optional.of(name)));
        // Things are saved apart from their chunk, but its records go to disk with it.
        var chunk = level.getChunkSource().getChunkNow(place.getX() >> 4, place.getZ() >> 4);
        if (chunk != null) chunk.setUnsaved(true);
    }

    /** A row he takes back while the run goes on is over; what follows gets one of its own. */
    private Write row(BlockPos place) {
        var server = level.getServer();
        if (id != null && WriteLog.get(server).open(id)) return Objects.requireNonNull(WriteLog.find(server, id));
        id = UUID.randomUUID();
        return new Write(id, author, operation, GlobalPos.of(level.dimension(), place.immutable()), level.getGameTime(), end,
                Optional.ofNullable(realm), Optional.empty(), result, 0, true, Set.of(), Map.of(), 0, 0);
    }

    public static Component name(ItemStack stack) {
        return stack.getCount() == 1 ? KindNames.of(stack)
                : Component.translatable("gui.rotp_twoh.page.ledger.count", KindNames.of(stack), stack.getCount());
    }

    private static Component name(Entity thing) {
        return thing instanceof ItemEntity drop ? name(drop.getItem()) : thing.getName();
    }

    /** A name as it can be saved and sent. Another mod's can hold what no save takes, and the world's save would stop at it. */
    public static Component writable(Component name) {
        return ComponentSerialization.CODEC.encodeStart(NbtOps.INSTANCE, name).isSuccess() ? name : Component.literal(name.getString());
    }

    private static int journalLimit() {
        return TwohConfig.value(TwohConfig.REWIND_JOURNAL_MAX_ENTRIES);
    }
}
