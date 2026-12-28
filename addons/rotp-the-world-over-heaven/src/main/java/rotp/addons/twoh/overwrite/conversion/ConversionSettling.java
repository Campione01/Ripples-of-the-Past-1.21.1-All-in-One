package rotp.addons.twoh.overwrite.conversion;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.RedstoneTorchBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.PistonEvent;
import rotp.addons.twoh.StandProof;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohBlockPlaceProbe;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.overwrite.conversion.ConversionEvents.Change;
import rotp.addons.twoh.overwrite.conversion.ConversionLedger.Cell;
import rotp.addons.twoh.overwrite.conversion.ConversionLedger.Entry;
import rotp.addons.twoh.overwrite.conversion.ConversionLedger.Phase;
import rotp.addons.twoh.overwrite.conversion.ConversionLifecycle.Cause;
import rotp.addons.twoh.overwrite.conversion.WholeBlock.Part;
import rotp.addons.twoh.overwrite.conversion.body.BodyChest;
import rotp.addons.twoh.overwrite.conversion.body.BodyContents;
import rotp.addons.twoh.overwrite.conversion.body.BodyFooting;
import rotp.addons.twoh.overwrite.conversion.body.BodyTouch;
import rotp.addons.twoh.overwrite.conversion.body.Walkers;
import rotp.addons.twoh.overwrite.conversion.body.WalkingBody;
import rotp.addons.twoh.overwrite.conversion.body.WalkingForm;
import rotp.addons.twoh.overwrite.conversion.body.WalkingForms;
import rotp.addons.twoh.overwrite.conversion.body.mixin.FireInvoker;
import rotp.addons.twoh.overwrite.conversion.portal.PortalForm;
import rotp.core.api.history.WorldHistory;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * A walking block that stands still in a whole cell is the real block of the world there and does all that a block does. As soon as
 * the being moves it lifts off with everything in it, and what stood there before is back. The cells are in its record; while there
 * are any, what lies in the block lies in the world and nowhere else. Server side.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class ConversionSettling {
    public enum Result {
        SETTLED,
        /** There is no room now; a little later there may be some. */
        OCCUPIED,
        /** Nobody may put a block there, or not this being. */
        FORBIDDEN
    }

    /** Far longer than any rewind goes back that takes back single places instead of the whole world. */
    private static final int LEFT_KNOWN_TICKS = 6000;
    /** What a block has from the blocks and signals beside it alone. A door that was opened stays open, and a lit furnace lit. */
    private static final Set<Property<?>> FROM_AROUND = Set.of(BlockStateProperties.NORTH, BlockStateProperties.EAST,
            BlockStateProperties.SOUTH, BlockStateProperties.WEST, BlockStateProperties.UP, BlockStateProperties.DOWN,
            BlockStateProperties.NORTH_WALL, BlockStateProperties.EAST_WALL, BlockStateProperties.SOUTH_WALL, BlockStateProperties.WEST_WALL,
            BlockStateProperties.NORTH_REDSTONE, BlockStateProperties.EAST_REDSTONE, BlockStateProperties.SOUTH_REDSTONE,
            BlockStateProperties.WEST_REDSTONE, BlockStateProperties.STAIRS_SHAPE, BlockStateProperties.CHEST_TYPE,
            BlockStateProperties.RAIL_SHAPE, BlockStateProperties.RAIL_SHAPE_STRAIGHT, BlockStateProperties.IN_WALL,
            BlockStateProperties.WATERLOGGED, BlockStateProperties.SNOWY, BlockStateProperties.ATTACHED, BlockStateProperties.POWER,
            BlockStateProperties.TRIGGERED, BlockStateProperties.EXTENDED, BlockStateProperties.ENABLED, BlockStateProperties.OCCUPIED,
            BlockStateProperties.CRAFTING, BlockStateProperties.SCULK_SENSOR_PHASE, BlockStateProperties.SHRIEKING,
            BlockStateProperties.BLOOM, BlockStateProperties.TILT);
    /** Where beings lifted off, and the game time of that. */
    private static final Map<MinecraftServer, Map<GlobalPos, Long>> LEFT = new WeakHashMap<>();

    private ConversionSettling() {}

    /** Puts the block of a being into the cell it stands in. Unless it answers that it has settled, nothing has changed. */
    public static Result settle(LivingEntity being) {
        WalkingBody body = Walkers.bodyOf(being);
        Entry entry = body == null ? null : ConversionWalkers.record(being);
        if (entry == null || entry.phase != Phase.ACTIVE || entry.waits() || !entry.cells.isEmpty()) return Result.OCCUPIED;
        ServerLevel level = (ServerLevel) being.level();
        List<Part> parts = roomFor(level, body);
        if (parts.isEmpty()) return Result.OCCUPIED;
        if (being instanceof Player player && !(player.mayBuild()
                && parts.stream().allMatch(part -> level.mayInteract(player, part.pos())))) return Result.FORBIDDEN;
        if (TwohConfig.value(TwohConfig.RESPECT_LAND_PROTECTION)) {
            if (!parts.stream().allMatch(part -> TwohBlockPlaceProbe.allows(being, part.pos(), part.state(), Direction.UP))) {
                return Result.FORBIDDEN;
            }
            // Those who were asked may have done something.
            if (!being.isAlive() || being.level() != level || !parts.equals(roomFor(level, body))) return Result.OCCUPIED;
        }
        List<Cell> cells = VesselBlocks.make(level, parts, List.of());
        if (cells.isEmpty()) return Result.FORBIDDEN;
        BlockPos foot = cells.getFirst().pos();
        ConversionLedger.get(level.getServer()).become(entry, entry.thing, VesselLocations.entity(being), cells);
        WalkingForms.change(being, new WalkingForm(level.getBlockState(foot), false, foot));
        BodyContents.give(being, level, foot, entry.writes.getFirst().created());
        VesselBlocks.wake(level, cells);
        for (Cell cell : cells) {
            // A lamp beside a source of signals lights up at once.
            level.neighborChanged(cell.pos(), Blocks.AIR, cell.pos());
            VesselBlocks.tellFarther(level, cell.pos(), level.getBlockState(cell.pos()));
        }
        return Result.SETTLED;
    }

    private static List<Part> roomFor(ServerLevel level, WalkingBody body) {
        List<Part> parts = VesselBlocks.room(level, WholeBlock.parts(body.cell(), body.block()));
        return parts.stream().anyMatch(part -> isInTheWay(level, part, body)) ? List.of() : parts;
    }

    /** Whether somebody would be stuck in the block. Whoever stands on it or leans against it by now does so afterwards. */
    private static boolean isInTheWay(ServerLevel level, Part part, WalkingBody body) {
        BlockPos pos = part.pos();
        VoxelShape shape = part.state().getCollisionShape(level, pos).move(pos.getX(), pos.getY(), pos.getZ());
        return !shape.isEmpty() && !level.getEntities(body.being(), shape.bounds(), other -> other.blocksBuilding
                && !BodyTouch.isSentBy(body.being(), other) && BodyFooting.carrier(other) != body
                && Shapes.joinIsNotEmpty(shape, Shapes.create(BodyFooting.withoutLeaning(other)), BooleanOp.AND)).isEmpty();
    }

    /** The being goes on as a walking block with all that lay in it. Nothing happens to one that is not settled. */
    public static void liftOff(LivingEntity being) {
        if (!isSettled(being) || !(being.level() instanceof ServerLevel level)) return;
        MinecraftServer server = level.getServer();
        Entry entry = ConversionWalkers.record(being);
        if (entry != null) catchUp(server, entry);
        if (!isSettled(being)) return;
        List<Cell> cells = entry == null ? List.of() : entry.cells;
        walkOn(server, entry, being);
        if (cells.isEmpty()) return;
        BlockPos foot = cells.getFirst().pos();
        BlockEntity store = level.getBlockEntity(foot);
        if (store instanceof Container box) leaveStandProof(level, foot, box);
        VesselBlocks.liftOff(level, cells);
        if (store != null) {
            for (ServerPlayer player : List.copyOf(level.players())) {
                if (player.containerMenu != player.inventoryMenu && !player.containerMenu.stillValid(player)) player.closeContainer();
            }
            BodyContents.take(being, level, foot, store);
        }
        for (Cell cell : cells) {
            // Nobody who sees it walk may run against a block that is not there any more.
            level.getChunkSource().chunkMap.getPlayers(new ChunkPos(cell.pos()), false)
                    .forEach(player -> player.connection.send(new ClientboundBlockUpdatePacket(level, cell.pos())));
            noteLeft(level, cell.pos());
        }
    }

    private static boolean isSettled(LivingEntity being) {
        WalkingForm form = WalkingForms.of(being);
        return form != null && form.settled() != null;
    }

    /** @return whether a being was the block in this cell; it walks on now */
    static boolean liftOffAt(ServerLevel level, BlockPos pos) {
        LivingEntity being = Walkers.settledAt(level, pos);
        if (being == null) return false;
        liftOff(being);
        return true;
    }

    /**
     * A block that has lost its hold breaks. One that is a being lifts off instead. Asked on both sides, and a client waits for
     * its server.
     *
     * @return whether it has, so that nothing is left to be broken
     */
    public static boolean losesHold(Level world, BlockPos pos) {
        if (Walkers.in(world).isEmpty() || !(world instanceof ServerLevel level)) return false;
        LivingEntity being = Walkers.settledAt(level, pos);
        if (being == null) return false;
        BlockState block = level.getBlockState(pos);
        return block.is(WalkingForms.of(being).block().getBlock()) && !block.canSurvive(level, pos) && liftOffAt(level, pos);
    }

    /** What no silent write takes out of the world lies down where the block was. */
    private static void leaveStandProof(ServerLevel level, BlockPos foot, Container box) {
        for (int slot = 0; slot < box.getContainerSize(); slot++) {
            if (!StandProof.protects(box.getItem(slot))) continue;
            Containers.dropItemStack(level, foot.getX(), foot.getY(), foot.getZ(), box.removeItemNoUpdate(slot));
        }
    }

    /** The being has no cell any more, whatever stands there. */
    private static void walkOn(MinecraftServer server, @Nullable Entry entry, @Nullable LivingEntity being) {
        if (entry != null) {
            ConversionLedger.get(server).become(entry, entry.thing, being == null ? entry.site : VesselLocations.entity(being), List.of());
        }
        if (being == null || !isSettled(being)) return;
        BlockState block = WalkingForms.of(being).block();
        WalkingForm own = entry == null ? null : entry.walking();
        WalkingForms.change(being, new WalkingForm(own == null ? block : byItself(block, own.block()), false));
    }

    /** This block without what it had from its surroundings. */
    private static BlockState byItself(BlockState block, BlockState own) {
        BlockState left = block;
        for (Property<?> property : block.getProperties()) {
            if (isFromAround(block, property)) left = with(left, property, own);
        }
        return left;
    }

    private static <T extends Comparable<T>> BlockState with(BlockState block, Property<T> property, BlockState own) {
        return own.hasProperty(property) ? block.setValue(property, own.getValue(property)) : block;
    }

    private static boolean isFromAround(BlockState block, Property<?> property) {
        Block kind = block.getBlock();
        return FROM_AROUND.contains(property)
                || property == BlockStateProperties.POWERED && !(kind instanceof LeverBlock)
                || property == BlockStateProperties.LIT && (kind instanceof RedstoneLampBlock || kind instanceof RedstoneTorchBlock)
                // How long a fire has burnt there. It goes on as a new one.
                || property == BlockStateProperties.AGE_15 && kind instanceof FireBlock
                // The lid of a barrel, which is up while somebody looks into it.
                || property == BlockStateProperties.OPEN && BodyChest.holds(block);
    }

    /** What has become of its block in this tick comes before anything else that happens to the being. */
    private static void catchUp(MinecraftServer server, Entry entry) {
        Change change = ConversionEvents.pending(server).changed.remove(entry);
        if (change != null) changed(server, entry, change);
    }

    /** When a tick is over: it stands otherwise, goes on as another block, has nothing left of its block and walks on, or was broken. */
    static void changed(MinecraftServer server, Entry entry, Change change) {
        if (entry.phase != Phase.ACTIVE || entry.cells.isEmpty()) return;
        LivingEntity being = ConversionWalkers.being(server, entry);
        // What clears a closed arena ends nobody.
        if (ConversionService.closed(server, entry.site)) {
            walkOn(server, entry, being);
            return;
        }
        ServerLevel level = server.getLevel(entry.site.dimension());
        if (!isLoaded(level, entry)) return;
        Block was = BuiltInRegistries.BLOCK.get(entry.thing.id());
        List<BlockState> blocks = entry.cells.stream().map(cell -> level.getBlockState(cell.pos())).toList();
        BlockPos foot = entry.cells.getFirst().pos();
        BlockState now = blocks.getFirst();
        if (!blocks.stream().allMatch(block -> block.is(was))) {
            if (isBurntOut(level, foot, was, now, change.cause()) || PortalForm.Kind.of(now.getBlock()) != null) {
                walkOn(server, entry, being);
                return;
            }
            if (change.covered() || blocks.stream().anyMatch(block -> !block.is(now.getBlock()) || VesselBlockTrail.ends(was, block))) {
                broken(server, entry, change.cause(), VesselBlockTrail.endedByItself(was, blocks, change));
                return;
            }
            ConversionLifecycle.become(server, entry, ConversionResult.block(now), entry.site, entry.cells);
        }
        if (being != null) WalkingForms.change(being, new WalkingForm(now, false, foot));
    }

    private static boolean isLoaded(ServerLevel level, Entry entry) {
        return entry.cells.stream().allMatch(cell -> level.isLoaded(cell.pos()));
    }

    /** The fire found nothing more to burn there, and nobody has put it out. */
    private static boolean isBurntOut(ServerLevel level, BlockPos foot, Block was, BlockState now, Cause cause) {
        return was instanceof BaseFireBlock && now.isAir() && cause == Cause.NONE
                && !(was instanceof FireBlock fire && level.isRaining() && ((FireInvoker) fire).twoh$isNearRain(level, foot));
    }

    /**
     * Its block in the world is broken, and the being dies with it by whoever did that.
     *
     * @param byItself whether the block ended by what it is
     */
    static void broken(MinecraftServer server, Entry entry, Cause cause, boolean byItself) {
        LivingEntity being = ConversionWalkers.being(server, entry);
        List<Cell> cells = entry.cells;
        walkOn(server, entry, being);
        if (cells.size() > 1) VesselBlocks.clearRest(server.getLevel(entry.site.dimension()), entry.thing, cells);
        if (being == null) return;
        WalkingBody body = Walkers.bodyOf(being);
        if (body != null) body.heardBreaking();
        ConversionDeath.kill(being, ConversionWalkers.id(cause.by()), ConversionWalkers.id(cause.with()));
        if (byItself) ConversionWalkers.diedOfForm(being);
    }

    /** Its block has gone into another cell by itself, as a dragon egg does, and the being with it. */
    static void jumped(ServerLevel level, Entry entry, BlockPos to) {
        LivingEntity being = ConversionWalkers.being(level.getServer(), entry);
        if (being == null) return;
        BlockPos foot = to.immutable();
        Vec3 at = Vec3.atBottomCenterOf(foot);
        if (being instanceof ServerPlayer player) player.connection.teleport(at.x, at.y, at.z, player.getYRot(), player.getXRot());
        else being.moveTo(at.x, at.y, at.z, being.getYRot(), being.getXRot());
        ConversionLedger.get(level.getServer()).become(entry, entry.thing, VesselLocations.entity(being),
                List.of(new Cell(foot, VesselBlocks.AIR)));
        WalkingForms.change(being, new WalkingForm(level.getBlockState(foot), false, foot));
    }

    /** Brings a being, its record and the world in line: neither a loading nor a rewind brings all three back alike. */
    static void check(MinecraftServer server, Entry entry, LivingEntity being) {
        catchUp(server, entry);
        WalkingForm form = WalkingForms.of(being);
        if (form == null || entry.phase != Phase.ACTIVE || !being.isAlive() || form.settled() == null && entry.cells.isEmpty()) return;
        ServerLevel level = server.getLevel(entry.site.dimension());
        if (!entry.cells.isEmpty() && !isLoaded(level, entry)) return;
        Block block = BuiltInRegistries.BLOCK.get(entry.thing.id());
        if (entry.cells.isEmpty() || !entry.cells.stream().allMatch(cell -> level.getBlockState(cell.pos()).is(block))) {
            walkOn(server, entry, being);
            return;
        }
        BlockPos foot = entry.cells.getFirst().pos();
        if (foot.equals(form.settled())) return;
        BodyContents.forget(being);
        WalkingForms.change(being, new WalkingForm(level.getBlockState(foot), false, foot));
        if (!WalkingBody.isAt(foot, being.getX(), being.getY(), being.getZ())) liftOff(being);
    }

    /**
     * A rewind has brought the block back that a being was at the mark, and has left the being as it is now.
     *
     * @param walks  whether it still walks about as a block, and so has with it all that lay in that one
     * @param spared the places the rewind left alone
     */
    static void takeAway(ServerLevel level, Entry marked, boolean walks, Predicate<BlockPos> spared) {
        List<Cell> cells = marked.cells;
        if (cells.isEmpty() || !isLoaded(level, marked) || cells.stream().anyMatch(cell -> spared.test(cell.pos())
                || !marked.thing.equals(ConversionResult.block(level.getBlockState(cell.pos()))))) return;
        if (!walks) VesselContents.leave(level, cells.getFirst().pos(), VesselBlocks.AIR);
        VesselBlocks.liftOff(level, cells);
    }

    /** Whether a being lifted off here after this game time: a rewind of this place alone would make its block once more. */
    static boolean hasLeftSince(ServerLevel level, BlockPos pos, long rewindPoint) {
        Map<GlobalPos, Long> left = LEFT.get(level.getServer());
        Long when = left == null ? null : left.get(GlobalPos.of(level.dimension(), pos));
        return when != null && when > rewindPoint;
    }

    private static void noteLeft(ServerLevel level, BlockPos pos) {
        long now = level.getGameTime();
        Map<GlobalPos, Long> left = LEFT.computeIfAbsent(level.getServer(), server -> new HashMap<>());
        left.values().removeIf(when -> when < now - LEFT_KNOWN_TICKS);
        left.put(GlobalPos.of(level.dimension(), pos), now);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        liftOff(event.getEntity());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onTravel(EntityTravelToDimensionEvent event) {
        if (event.getEntity() instanceof LivingEntity being) liftOff(being);
    }

    /**
     * Whoever goes for good while his block still stands was saved or made anew elsewhere before this, so what lies in it stays
     * behind. One that is only unloaded keeps his cell: its block goes to the disk with him.
     */
    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof LivingEntity being) || !isSettled(being)
                || WorldHistory.isApplying(level.getServer())) return;
        Entity.RemovalReason reason = being.getRemovalReason();
        if (reason == null || !reason.shouldDestroy() && reason != Entity.RemovalReason.CHANGED_DIMENSION) return;
        liftOff(being);
        BodyContents.empty(being);
    }

    /** What it throws or shoots out of a solid block would be stuck in that from the beginning. */
    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        Entity sent = event.getEntity();
        if (event.loadedFromDisk() || !(event.getLevel() instanceof ServerLevel) || sent instanceof StandEntity) return;
        WalkingBody body = Walkers.settledAround(sent);
        if (body != null && body.being() != sent && body.encloses(sent)) liftOff(body.being());
    }

    /** No piston moves its block without it. Before one looks at what stands in its way the being is a body again. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onPiston(PistonEvent.Pre event) {
        if (!(event.getLevel() instanceof ServerLevel level) || Walkers.in(level).isEmpty()) return;
        var push = event.getStructureHelper();
        if (push == null || !push.resolve()) return;
        Stream.concat(push.getToPush().stream(), push.getToDestroy().stream()).map(pos -> Walkers.settledAt(level, pos))
                .filter(Objects::nonNull).distinct().toList().forEach(ConversionSettling::liftOff);
    }
}
