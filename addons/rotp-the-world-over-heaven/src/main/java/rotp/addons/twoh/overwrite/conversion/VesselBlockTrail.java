package rotp.addons.twoh.overwrite.conversion;

import java.util.List;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BubbleColumnBlock;
import net.minecraft.world.level.block.IceBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.overwrite.conversion.ConversionEvents.Change;
import rotp.addons.twoh.overwrite.conversion.ConversionEvents.Pending;
import rotp.addons.twoh.overwrite.conversion.ConversionEvents.Use;
import rotp.addons.twoh.overwrite.conversion.ConversionLedger.Cell;
import rotp.addons.twoh.overwrite.conversion.ConversionLedger.Entry;
import rotp.addons.twoh.overwrite.conversion.ConversionLedger.Phase;
import rotp.addons.twoh.overwrite.conversion.ConversionLifecycle.Cause;
import rotp.addons.twoh.overwrite.conversion.VesselLocations.Kind;
import rotp.addons.twoh.overwrite.conversion.VesselLocations.Presence;
import rotp.addons.twoh.overwrite.conversion.body.BodyCell;
import rotp.addons.twoh.overwrite.conversion.body.Walkers;
import rotp.core.api.history.WorldHistory;

/**
 * Follows a being that is a block. Whoever breaks it kills it; whatever moves it takes it along; a change blocks go
 * through by themselves or by a tool changes what it is. The hooks run on both sides and do nothing on the client.
 */
public final class VesselBlockTrail {
    private VesselBlockTrail() {}

    /** Every change of a block in the world, silent ones too. What it means is seen when the tick is over. */
    public static void blockChanged(ServerLevel level, BlockPos pos, BlockState now) {
        MinecraftServer server = level.getServer();
        Entry entry = ConversionLedger.get(server).block(level, pos);
        // One that walks takes along how its block stands and what has grown on it.
        if (entry != null && (entry.walks() || !entry.thing.equals(ConversionResult.block(now))) && !WorldHistory.isApplying(server)) {
            note(server, entry, false, now.isAir() && pos.equals(ConversionEvents.pending(server).perishing));
        }
    }

    private static void note(MinecraftServer server, Entry entry, boolean covered, boolean perished) {
        Pending pending = ConversionEvents.pending(server);
        pending.changed.merge(entry, new Change(pending.cause, covered, perished),
                (first, next) -> first.covered() ? first : covered || perished ? next : first);
    }

    /**
     * Runs what ends the block in this cell, if it ends it, by what that block is: a fire goes out or finds nothing more to burn,
     * snow melts, water is poured over it.
     */
    public static <T> T whilePerishing(Level world, BlockPos pos, Supplier<T> course) {
        if (!(world instanceof ServerLevel level) || !ConversionLedger.get(level.getServer()).hasBlocks()) return course.get();
        Pending pending = ConversionEvents.pending(level.getServer());
        BlockPos before = pending.perishing;
        pending.perishing = pos;
        try {
            return course.get();
        }
        finally {
            pending.perishing = before;
        }
    }

    /** Whether a block that is no more ended by what it is. Not told by nobody being named: many a power takes a block away in silence. */
    static boolean endedByItself(Block was, List<BlockState> cells, Change change) {
        return change.perished() || cells.stream().anyMatch(now -> isFlooded(was, now));
    }

    private static boolean isFlooded(Block was, BlockState now) {
        return now.getBlock() instanceof LiquidBlock && now.getFluidState().is(FluidTags.WATER) && !now.is(was)
                && was.defaultBlockState().canBeReplaced(Fluids.WATER)
                // Water washes none of these away, and a broken one leaves its own.
                && !(was instanceof LiquidBlockContainer);
    }

    /** When a tick is over: did the block end, or did it only turn into another one? What clears a closed arena ends nobody. */
    static void settle(MinecraftServer server, Entry entry, Change change) {
        if (entry.walks()) {
            ConversionSettling.changed(server, entry, change);
            return;
        }
        if (entry.phase != Phase.ACTIVE || entry.site.kind() != Kind.BLOCK || ConversionService.closed(server, entry.site)
                || ConversionService.observe(server, entry).presence() != Presence.ABSENT) return;
        ServerLevel level = server.getLevel(entry.site.dimension());
        Block was = BuiltInRegistries.BLOCK.get(entry.thing.id());
        List<BlockState> cells = entry.cells.stream().map(Cell::pos).filter(level::isLoaded).map(level::getBlockState).toList();
        BlockState next = cells.getFirst();
        if (change.covered() || cells.stream().anyMatch(now -> !now.is(next.getBlock()) || ends(was, now))) {
            ConversionLifecycle.destroyed(server, entry, change.cause(), endedByItself(was, cells, change));
        }
        else ConversionLifecycle.become(server, entry, ConversionResult.block(next), entry.site, entry.cells);
    }

    /** Logs are stripped, copper rusts, ice melts, lava hardens. Washed away, burnt or gone is an end. */
    static boolean ends(Block was, BlockState now) {
        return now.isAir() || now.is(Blocks.MOVING_PISTON)
                || now.getBlock() instanceof LiquidBlock
                        && !(was instanceof IceBlock || was instanceof LiquidBlock || was instanceof BubbleColumnBlock)
                || now.getBlock() instanceof BaseFireBlock && !(was instanceof BaseFireBlock);
    }

    /**
     * Whether a portal here may stand without a frame, because it is a being. A client does not know that and waits for its
     * server, which says at once when one is broken.
     */
    public static boolean needsNoFrame(LevelAccessor world, BlockPos pos) {
        return world.isClientSide() || world instanceof ServerLevel level && ConversionLedger.get(level.getServer()).block(level, pos) != null;
    }

    /**
     * The block here is broken, whatever stands in its place afterwards.
     *
     * @param breaker null when the game names none; then it is whoever is breaking or using something meanwhile
     */
    public static boolean whileBroken(Level world, BlockPos pos, @Nullable Entity breaker, Supplier<Boolean> destroy) {
        if (!(world instanceof ServerLevel level)) return destroy.get();
        return whileBroken(level, pos, breaker == null ? Cause.NONE : new Cause(breaker, breaker), destroy);
    }

    /** An explosion breaks a block only if it takes it away. */
    public static void whileExploded(ServerLevel level, BlockPos pos, DamageSource source, Runnable explode) {
        if (!ConversionLedger.get(level.getServer()).hasBlocks()) {
            explode.run();
            return;
        }
        whileBroken(level, pos, Cause.of(source), () -> {
            BlockState before = level.getBlockState(pos);
            explode.run();
            return !level.getBlockState(pos).is(before.getBlock());
        });
    }

    private static boolean whileBroken(ServerLevel level, BlockPos pos, Cause cause, Supplier<Boolean> destroy) {
        MinecraftServer server = level.getServer();
        ConversionLedger ledger = ConversionLedger.get(server);
        if (!ledger.hasBlocks()) return destroy.get();
        Entry entry = ledger.block(level, pos);
        Pending pending = ConversionEvents.pending(server);
        Cause before = pending.cause;
        if (cause != Cause.NONE) pending.cause = cause;
        try {
            boolean broken = destroy.get();
            if (broken && entry != null && ledger.block(level, pos) == entry) {
                if (entry.realm() != null) {
                    entry.cells.forEach(cell -> pending.brokenInArena.add(GlobalPos.of(level.dimension(), cell.pos())));
                }
                boolean byItself = pos.equals(pending.perishing);
                if (entry.walks()) ConversionSettling.broken(server, entry, pending.cause, byItself);
                else ConversionLifecycle.destroyed(server, entry, pending.cause, byItself);
            }
            return broken;
        }
        finally {
            pending.cause = before;
        }
    }

    /** Whether the block that is or was broken here is a being whose form ends with an arena, so that nothing of it stays. */
    public static boolean leavesNothing(ServerLevel level, BlockPos pos) {
        MinecraftServer server = level.getServer();
        BodyCell walking = BodyCell.writing(level, pos);
        Entry entry = walking != null ? ConversionWalkers.record(walking.being()) : ConversionLedger.get(server).block(level, pos);
        return entry != null ? entry.realm() != null
                : ConversionEvents.pending(server).brokenInArena.contains(GlobalPos.of(level.dimension(), pos));
    }

    /** The block of a thing is here from now on. What else this sets off is looked at when the tick is over. */
    private static void stand(ServerLevel level, Entry entry, BlockPos pos, BlockState block) {
        BlockPos at = pos.immutable();
        ConversionLifecycle.become(level.getServer(), entry, ConversionResult.block(block), VesselLocations.block(level, at),
                List.of(new Cell(at, VesselBlocks.AIR)));
        note(level.getServer(), entry, false, false);
    }

    /** What moves a block takes it along whole. A thing of several blocks is torn apart by that. */
    @Nullable
    private static Entry alone(ServerLevel level, BlockPos pos) {
        Entry entry = ConversionLedger.get(level.getServer()).block(level, pos);
        return entry != null && entry.cells.size() == 1 ? entry : null;
    }

    public static void moved(Level world, BlockPos from, BlockPos to, BlockState block) {
        Entry entry = world instanceof ServerLevel level ? alone(level, from) : null;
        if (entry == null) return;
        if (entry.walks()) ConversionSettling.jumped((ServerLevel) world, entry, to);
        else stand((ServerLevel) world, entry, to, block);
    }

    public static FallingBlockEntity whileFalling(Level world, BlockPos pos, Supplier<FallingBlockEntity> fall) {
        Entry entry = world instanceof ServerLevel level ? alone(level, pos) : null;
        if (entry != null && entry.walks()) {
            // The being falls itself, and the game goes on with a body that is in no world.
            return ConversionSettling.liftOffAt((ServerLevel) world, pos) ? new FallingBlockEntity(EntityType.FALLING_BLOCK, world) : fall.get();
        }
        FallingBlockEntity body = fall.get();
        // A block that is held in its place gives out a body that is in no world.
        if (entry != null && body.isAddedToLevel()) {
            ConversionService.stamp(body, entry);
            ConversionLifecycle.become(body.getServer(), entry, ConversionResult.block(body.getBlockState()),
                    VesselLocations.entity(body), List.of());
        }
        return body;
    }

    public static boolean whileLanding(Level world, BlockPos pos, FallingBlockEntity body, Supplier<Boolean> land) {
        if (!(world instanceof ServerLevel level)) return land.get();
        ConversionLedger ledger = ConversionLedger.get(level.getServer());
        Entry under = ledger.block(level, pos);
        boolean landed = land.get();
        if (landed && under != null) note(level.getServer(), under, true, false);
        Entry entry = landed ? ledger.body(body.getUUID()) : null;
        if (entry != null) stand(level, entry, pos, body.getBlockState());
        return landed;
    }

    public static boolean whileTaken(Level world, BlockPos pos, EnderMan taker, Supplier<Boolean> take) {
        Entry entry = world instanceof ServerLevel level ? alone(level, pos) : null;
        boolean taken = take.get();
        if (taken && entry != null && !entry.walks()) {
            ConversionLifecycle.become(taker.getServer(), entry, entry.thing, VesselLocations.carrier(taker), List.of());
        }
        return taken;
    }

    public static boolean whileSetDown(Level world, BlockPos pos, EnderMan holder, Supplier<Boolean> set) {
        boolean done = set.get();
        if (done && world instanceof ServerLevel level) {
            for (Entry entry : ConversionLedger.get(level.getServer()).carriedBy(holder.getUUID())) {
                if (entry.thing.kind() == ConversionResult.Kind.BLOCK) stand(level, entry, pos, level.getBlockState(pos));
            }
        }
        return done;
    }

    /**
     * A bucket takes up the whole block, and is the thing until it is emptied again. A sponge leaves nothing of it. A being that
     * walks goes into no bucket.
     */
    public static ItemStack whileScooped(LevelAccessor world, BlockPos pos, @Nullable Player player, Supplier<ItemStack> scoop) {
        Entry entry = world instanceof ServerLevel level ? alone(level, pos) : null;
        if (entry != null && entry.walks()) {
            Pending pending = ConversionEvents.pending(((ServerLevel) world).getServer());
            if (pending.soaking) {
                ItemStack soaked = scoop.get();
                if (!soaked.isEmpty()) ConversionSettling.broken(((ServerLevel) world).getServer(), entry, pending.cause, false);
                return soaked;
            }
            // His client has filled it already.
            if (player instanceof ServerPlayer scooper) scooper.inventoryMenu.sendAllDataToRemote();
            return ItemStack.EMPTY;
        }
        ItemStack filled = scoop.get();
        if (entry == null || filled.isEmpty()) return filled;
        ServerLevel level = (ServerLevel) world;
        Pending pending = ConversionEvents.pending(level.getServer());
        if (pending.soaking) {
            ConversionLifecycle.destroyed(level.getServer(), entry, pending.cause);
            return filled;
        }
        VesselLocations.tag(filled, entry.token());
        ConversionLifecycle.become(level.getServer(), entry,
                new ConversionResult(ConversionResult.Kind.ITEM, BuiltInRegistries.ITEM.getKey(filled.getItem())),
                VesselLocations.untracked(level, Vec3.atBottomCenterOf(pos)), List.of());
        // A dispenser fills a bucket of its own instead, which ends nobody.
        if (player != null) pending.used.put(entry.token(), new Use(player, null, null));
        return filled;
    }

    public static void whileSoaking(Level world, Runnable soak) {
        if (!(world instanceof ServerLevel level)) {
            soak.run();
            return;
        }
        Pending pending = ConversionEvents.pending(level.getServer());
        boolean before = pending.soaking;
        pending.soaking = true;
        try {
            soak.run();
        }
        finally {
            pending.soaking = before;
        }
    }

    /** A block or a fluid is put here out of this stack: over whatever was here, and as the thing if the stack is one. */
    public static boolean whilePlaced(Level world, BlockPos pos, BlockState block, @Nullable Player player, @Nullable ItemStack stack,
            Supplier<Boolean> place) {
        if (!(world instanceof ServerLevel level)) return place.get();
        ConversionLedger ledger = ConversionLedger.get(level.getServer());
        // Nobody buries himself: what he puts where he stands as a block himself comes into his place.
        if (player != null && Walkers.settledAt(level, pos) == player) ConversionSettling.liftOff(player);
        Entry under = ledger.block(level, pos);
        BlockPos otherHalf = VesselBlocks.otherHalf(pos, block);
        Entry beside = otherHalf == null ? null : ledger.block(level, otherHalf);
        boolean placed = place.get();
        if (placed) {
            if (under != null) note(level.getServer(), under, true, false);
            if (beside != null) note(level.getServer(), beside, true, false);
            if (stack != null) VesselLocations.token(stack).ifPresent(token -> ConversionEvents.pending(level.getServer()).used.put(token,
                    new Use(player, GlobalPos.of(level.dimension(), pos.immutable()), null)));
        }
        return placed;
    }

    /** @return whether the block that was put here out of the thing's stack is the thing now */
    static boolean putDown(MinecraftServer server, Entry entry, GlobalPos cell) {
        ServerLevel level = server.getLevel(cell.dimension());
        BlockState block = level == null ? VesselBlocks.AIR : level.getBlockState(cell.pos());
        if (block.isAir()) return false;
        ConversionLifecycle.become(server, entry, ConversionResult.block(block), VesselLocations.block(level, cell.pos()),
                VesselBlocks.cells(level, cell.pos(), block));
        return true;
    }
}
