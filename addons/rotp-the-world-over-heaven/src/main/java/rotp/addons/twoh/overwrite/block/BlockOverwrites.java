package rotp.addons.twoh.overwrite.block;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.GameMasterBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.living.LivingDestroyBlockEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.level.PistonEvent;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Shape;
import rotp.addons.twoh.overwrite.block.BlockPropertyData.Cell;
import rotp.addons.twoh.overwrite.block.BlockPropertyData.Property;
import rotp.addons.twoh.overwrite.block.BlockPropertyData.Write;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Limits;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** Plans and enforces persistent block properties, with no changes to the block's saved state or NBT. */
public final class BlockOverwrites {
    private static final double CONTACT_REACH = 2;
    private static final ThreadLocal<BlockEvent.BreakEvent> PERMISSION_CHECK = new ThreadLocal<>();

    public record Target(ResourceKey<Level> dimension, BlockPos pos, Block block) {
        public Target {
            pos = pos.immutable();
        }
    }

    public record ActiveWrite(UUID id, UUID author, ResourceLocation operation, long originalSouls) {}

    public record ListedWrite(UUID id, ResourceLocation operation, ResourceLocation dimension, BlockPos position) {}

    public record Quote(Code code, long souls, @Nullable Plan plan) {}

    public static final class Plan {
        private final UUID author;
        private final Target target;
        private final OverwriteOperationDefinition definition;
        private final Property property;
        private final String shape;
        private final int maxBlocks;
        private final double multiplier;
        private final long souls;
        private final List<Cell> cells;

        private Plan(UUID author, Target target, OverwriteOperationDefinition definition, Property property,
                String shape, int maxBlocks, double multiplier, long souls, List<Cell> cells) {
            this.author = author;
            this.target = target;
            this.definition = definition;
            this.property = property;
            this.shape = shape;
            this.maxBlocks = maxBlocks;
            this.multiplier = multiplier;
            this.souls = souls;
            this.cells = List.copyOf(cells);
        }

        public BlockPos center() {
            return target.pos();
        }

        public int blocks() {
            return cells.size();
        }
    }

    private BlockOverwrites() {}

    public static void register() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(EventPriority.LOWEST, BlockEvent.BreakEvent.class, BlockOverwrites::protectBreak);
        bus.addListener(EventPriority.LOWEST, LivingDestroyBlockEvent.class, event -> {
            if (unbreakable(event.getEntity().level(), event.getPos(), event.getState())) {
                event.setCanceled(true);
            }
        });
        bus.addListener(EventPriority.LOWEST, ExplosionEvent.Detonate.class, event -> {
            event.getAffectedBlocks().removeIf(pos -> unbreakable(event.getLevel(), pos));
        });
        bus.addListener(EventPriority.LOWEST, PistonEvent.Pre.class, BlockOverwrites::protectPistonDestruction);
        bus.addListener(EventPriority.LOWEST, PlayerInteractEvent.RightClickBlock.class, BlockOverwrites::protectContainer);
    }

    public static @Nullable Target findTarget(ServerPlayer player, StandEntity stand) {
        LivingEntity eye = stand.aimsWithoutUser() ? stand : player;
        double scan = eye.getEyePosition().distanceTo(stand.getEyePosition()) + CONTACT_REACH;
        var hit = eye.pick(scan, 1, false);
        if (hit instanceof net.minecraft.world.phys.BlockHitResult blockHit && hit.getType() == HitResult.Type.BLOCK) {
            var level = player.serverLevel();
            var pos = blockHit.getBlockPos();
            var target = new Target(level.dimension(), pos, level.getBlockState(pos).getBlock());
            if (contact(player, stand, target) == Code.OK) {
                return target;
            }
        }
        return null;
    }

    public static Code contact(ServerPlayer player, StandEntity stand, Target target) {
        var level = player.serverLevel();
        if (!player.isAlive() || player.isSpectator() || !stand.isAlive()
                || stand.getUser() != player || stand.level() != level || !matches(level, target)) {
            return Code.TARGET_LOST;
        }
        Vec3 eye = stand.getEyePosition();
        if (new AABB(target.pos()).distanceToSqr(eye) > CONTACT_REACH * CONTACT_REACH) {
            return Code.OUT_OF_REACH;
        }
        var hit = level.clip(new ClipContext(eye, Vec3.atCenterOf(target.pos()), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, stand));
        return hit.getType() == HitResult.Type.BLOCK && !hit.getBlockPos().equals(target.pos())
                ? Code.OUT_OF_REACH : Code.OK;
    }

    public static Quote quote(ServerPlayer author, StandEntity stand, Target target, OverwriteOperationDefinition definition,
            String shape, int maxBlocks, double multiplier) {
        Code contact = contact(author, stand, target);
        return contact == Code.OK
                ? quoteAt(author, target, definition, shape, maxBlocks, multiplier, TwohCorpseLimits.limitsFor(author, definition.id()))
                : refused(contact);
    }

    static Quote quoteAt(ServerPlayer author, Target target, OverwriteOperationDefinition definition,
            String shape, int maxBlocks, double multiplier, Limits limits) {
        var level = author.serverLevel();
        if (!matches(level, target)) {
            return refused(Code.TARGET_LOST);
        }
        shape = shape == null ? "" : shape;
        Property property = Property.forOption(definition.defaultOption());
        if (definition.handler() != Handler.BLOCK_PROPERTY || property == null || !definition.acceptsParameters(0, "", shape)) {
            return refused(Code.WRONG_TARGET);
        }
        int remaining = remaining(author, property, limits);
        if (remaining <= 0 || maxBlocks <= 0) {
            return refused(Code.LIMIT_REACHED);
        }
        List<Cell> selected = new ArrayList<>();
        var cost = new OverwriteCost(OverwriteDefinitions.current().tuning());
        double targetFactor;
        boolean multiple;
        if (property == Property.SEAL) {
            Code status = selectContainer(author, target.pos(), maxBlocks, selected);
            if (status != Code.OK) {
                return refused(status);
            }
            targetFactor = cost.blockFactor(level.getBlockState(target.pos()).getDestroySpeed(level, target.pos()));
            multiple = false;
        } else {
            int capacity = Math.min(remaining, maxBlocks);
            var candidates = positions(level, target, shape, limits);
            var data = BlockPropertyData.get(level);
            boolean existing = false;
            targetFactor = 0;
            for (BlockPos pos : candidates) {
                if (!loaded(level, pos)) {
                    continue;
                }
                BlockState state = level.getBlockState(pos);
                if (state.isAir()) {
                    continue;
                }
                if (data.at(property, pos, state.getBlock()) != null) {
                    existing = true;
                    continue;
                }
                if (mayWrite(author, pos, state)) {
                    selected.add(new Cell(pos, state.getBlock()));
                    targetFactor += cost.blockFactor(state.getDestroySpeed(level, pos));
                    if (selected.size() == capacity) {
                        break;
                    }
                }
            }
            if (selected.isEmpty()) {
                return refused(existing ? Code.ALREADY_EXISTS : Code.NO_PERMISSION);
            }
            multiple = selected.size() > 1;
        }
        long souls = cost.price(definition.baseCost(), 1, targetFactor, 1, multiple, 1, multiplier).souls();
        return new Quote(Code.OK, souls, new Plan(author.getUUID(), target, definition, property, shape,
                maxBlocks, multiplier, souls, selected));
    }

    /** Call with the plan from the release-time quote. A refused commit has no persistent effect. */
    public static boolean apply(ServerPlayer author, StandEntity stand, Plan plan, long originalSouls) {
        return originalSouls == plan.souls && contact(author, stand, plan.target) == Code.OK
                && applyAt(author, plan, TwohCorpseLimits.limitsFor(author, plan.definition.id()));
    }

    static boolean applyAt(ServerPlayer author, Plan plan, Limits limits) {
        if (!plan.author.equals(author.getUUID())) {
            return false;
        }
        var quote = quoteAt(author, plan.target, plan.definition, plan.shape, plan.maxBlocks, plan.multiplier, limits);
        if (quote.plan() == null || quote.souls() != plan.souls || !quote.plan().cells.equals(plan.cells)) {
            return false;
        }
        var level = author.serverLevel();
        int units = plan.property == Property.SEAL ? 1 : plan.cells.size();
        if (units > remaining(author, plan.property, limits) || !matches(level, plan.target)) {
            return false;
        }
        // A protection callback for a later cell can change an earlier target. Check the snapshot again before committing.
        for (Cell cell : plan.cells) {
            if (!loaded(level, cell.pos()) || !level.getBlockState(cell.pos()).is(cell.block())) {
                return false;
            }
        }
        return BlockPropertyData.get(level).write(new Write(UUID.randomUUID(), plan.author, plan.definition.id(),
                plan.property, plan.souls, plan.cells));
    }

    public static List<ActiveWrite> restorable(ServerPlayer author, BlockPos pos) {
        var level = author.serverLevel();
        if (!loaded(level, pos)) {
            return List.of();
        }
        return writesAt(level, pos).stream().filter(record -> record.author().equals(author.getUUID()))
                .map(BlockOverwrites::describe).toList();
    }

    public static long restorePrice(ActiveWrite write, double multiplier) {
        return new OverwriteCost(OverwriteDefinitions.current().tuning())
                .restoreTruth(write.originalSouls(), 1, multiplier).souls();
    }

    /** The caller must have verified reach for the selected position before restoring. */
    public static boolean restore(ServerPlayer author, BlockPos pos, UUID id) {
        var level = author.serverLevel();
        if (!loaded(level, pos)) {
            return false;
        }
        return writesAt(level, pos).stream().anyMatch(write -> write.id().equals(id) && write.author().equals(author.getUUID()))
                && remove(level, id);
    }

    /** Entry for an operator command after its permission check. */
    public static boolean revoke(MinecraftServer server, UUID id) {
        for (ServerLevel level : server.getAllLevels()) {
            if (revoke(level, id)) {
                return true;
            }
        }
        return false;
    }

    public static boolean revoke(ServerLevel level, UUID id) {
        return remove(level, id);
    }

    public static List<ListedWrite> list(ServerLevel level, @Nullable UUID author, @Nullable AABB area) {
        var dimension = level.dimension().location();
        return BlockPropertyData.get(level).records()
                .filter(write -> author == null || write.author().equals(author))
                .flatMap(write -> write.cells().stream()
                        .filter(cell -> area == null || area.intersects(new AABB(cell.pos())))
                        .findFirst().stream()
                        .map(cell -> new ListedWrite(write.id(), write.operation(), dimension, cell.pos())))
                .sorted(Comparator.comparing(ListedWrite::id))
                .toList();
    }

    private static boolean remove(ServerLevel level, UUID id) {
        Write removed = BlockPropertyData.get(level).remove(id);
        if (removed == null) {
            return false;
        }
        if (removed.property() == Property.NO_FALL || removed.property() == Property.STASIS) {
            for (Cell cell : removed.cells()) {
                if (loaded(level, cell.pos()) && level.getBlockState(cell.pos()).is(cell.block())) {
                    level.scheduleTick(cell.pos(), cell.block(), 1);
                    if (removed.property() == Property.STASIS) {
                        for (Direction side : Direction.values()) {
                            BlockPos neighbor = cell.pos().relative(side);
                            if (loaded(level, neighbor)) {
                                level.neighborChanged(cell.pos(), level.getBlockState(neighbor).getBlock(), neighbor);
                            }
                        }
                    }
                }
            }
        }
        return true;
    }

    private static ActiveWrite describe(Write write) {
        return new ActiveWrite(write.id(), write.author(), write.operation(), write.souls());
    }

    private static List<Write> writesAt(ServerLevel level, BlockPos pos) {
        var rows = new ArrayList<Write>();
        var state = level.getBlockState(pos);
        var data = BlockPropertyData.get(level);
        for (Property property : Property.values()) {
            Write write = data.at(property, pos, state.getBlock());
            if (write != null) {
                rows.add(write);
            }
        }
        return rows;
    }

    private static int remaining(ServerPlayer author, Property property, Limits limits) {
        int cap = (int) limits.number("total", property == Property.SEAL ? 4 : 256);
        int remaining = cap;
        for (ServerLevel level : author.serverLevel().getServer().getAllLevels()) {
            remaining -= BlockPropertyData.get(level).count(author.getUUID(), property);
            if (remaining <= 0) {
                return 0;
            }
        }
        return remaining;
    }

    private static boolean matches(ServerLevel level, Target target) {
        return level.dimension().equals(target.dimension()) && loaded(level, target.pos())
                && level.getBlockState(target.pos()).is(target.block()) && !level.getBlockState(target.pos()).isAir();
    }

    private static boolean loaded(ServerLevel level, BlockPos pos) {
        return level.isInWorldBounds(pos) && level.hasChunkAt(pos);
    }

    private static Quote refused(Code code) {
        return new Quote(code, 0, null);
    }

    private static List<BlockPos> positions(ServerLevel level, Target target, String shape, Limits limits) {
        int requestedRadius = switch (shape) {
            case "cube1" -> 1;
            case "cube2" -> 2;
            case "cube3" -> 3;
            default -> 0;
        };
        if ("vein".equals(shape) && limits.enabled("vein")) {
            int size = Math.clamp((int) limits.number("vein_blocks", 64), 1, 64);
            return vein(level, target, size);
        }
        int radius = Math.clamp((int) limits.number("cube_radius", 1), 0, requestedRadius);
        var center = target.pos();
        List<BlockPos> ordered = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-radius, -radius, -radius), center.offset(radius, radius, radius))) {
            ordered.add(pos.immutable());
        }
        ordered.sort(Comparator.comparingDouble(center::distSqr));
        return ordered;
    }

    private static List<BlockPos> vein(ServerLevel level, Target target, int size) {
        var queue = new ArrayDeque<BlockPos>();
        var visited = new HashSet<BlockPos>();
        var result = new ArrayList<BlockPos>();
        queue.add(target.pos());
        visited.add(target.pos());
        while (!queue.isEmpty() && result.size() < size) {
            BlockPos pos = queue.removeFirst();
            if (loaded(level, pos) && level.getBlockState(pos).is(target.block())) {
                result.add(pos);
                for (Direction direction : Direction.values()) {
                    BlockPos adjacent = pos.relative(direction);
                    if (visited.add(adjacent)) {
                        queue.addLast(adjacent);
                    }
                }
            }
        }
        return result;
    }

    private static Code selectContainer(ServerPlayer author, BlockPos pos, int maxBlocks, List<Cell> selected) {
        var level = author.serverLevel();
        var state = level.getBlockState(pos);
        if (!(level.getBlockEntity(pos) instanceof Container) && !state.is(Blocks.ENDER_CHEST)) {
            return Code.WRONG_TARGET;
        }
        var other = otherChestHalf(level, pos, state);
        if (other != null && maxBlocks < 2) {
            return Code.LIMIT_REACHED;
        }
        List<BlockPos> positions = other == null ? List.of(pos) : List.of(pos, other);
        var data = BlockPropertyData.get(level);
        for (BlockPos part : positions) {
            var current = level.getBlockState(part);
            if (data.at(Property.SEAL, part, current.getBlock()) != null) {
                return Code.ALREADY_EXISTS;
            }
            if (!mayWrite(author, part, current)) {
                return Code.NO_PERMISSION;
            }
            selected.add(new Cell(part, current.getBlock()));
        }
        return Code.OK;
    }

    private static @Nullable BlockPos otherChestHalf(ServerLevel level, BlockPos pos, BlockState state) {
        if (!(state.getBlock() instanceof ChestBlock) || state.getValue(ChestBlock.TYPE) == ChestType.SINGLE) {
            return null;
        }
        var other = pos.relative(ChestBlock.getConnectedDirection(state));
        if (!loaded(level, other)) {
            return null;
        }
        var candidate = level.getBlockState(other);
        return candidate.is(state.getBlock()) && candidate.getValue(ChestBlock.TYPE) != ChestType.SINGLE
                && candidate.getValue(ChestBlock.TYPE) != state.getValue(ChestBlock.TYPE)
                && candidate.getValue(ChestBlock.FACING) == state.getValue(ChestBlock.FACING)
                && other.relative(ChestBlock.getConnectedDirection(candidate)).equals(pos) ? other : null;
    }

    private static boolean mayWrite(ServerPlayer author, BlockPos pos, BlockState state) {
        var level = author.serverLevel();
        if (!level.mayInteract(author, pos) || !author.mayBuild()
                || state.getBlock() instanceof GameMasterBlock && !author.canUseGameMasterBlocks()) {
            return false;
        }
        var event = new BlockEvent.BreakEvent(level, pos, state, author);
        var previous = PERMISSION_CHECK.get();
        PERMISSION_CHECK.set(event);
        try {
            if (NeoForge.EVENT_BUS.post(event).isCanceled()) {
                return false;
            }
        } finally {
            if (previous == null) {
                PERMISSION_CHECK.remove();
            } else {
                PERMISSION_CHECK.set(previous);
            }
        }
        return !EventHooks.onBlockPlace(author, BlockSnapshot.create(level.dimension(), level, pos), Direction.UP);
    }

    public static boolean unbreakable(LevelAccessor level, BlockPos pos) {
        return has(level, pos, Property.UNBREAKABLE);
    }

    public static boolean unbreakable(LevelAccessor level, BlockPos pos, BlockState state) {
        return has(level, pos, state, Property.UNBREAKABLE);
    }

    public static boolean fireproof(LevelAccessor level, BlockPos pos) {
        return has(level, pos, Property.FIREPROOF);
    }

    public static boolean fireproof(LevelAccessor level, BlockPos pos, BlockState state) {
        return has(level, pos, state, Property.FIREPROOF);
    }

    public static boolean noFall(LevelAccessor level, BlockPos pos, BlockState state) {
        return has(level, pos, state, Property.NO_FALL);
    }

    public static boolean stasis(LevelAccessor level, BlockPos pos) {
        return has(level, pos, Property.STASIS);
    }

    public static boolean stasis(LevelAccessor level, BlockPos pos, BlockState state) {
        return has(level, pos, state, Property.STASIS);
    }

    private static boolean enforcing() {
        return TwohConfig.enabled() || TwohConfig.disabledKeepsEnforcing();
    }

    private static boolean has(LevelAccessor level, BlockPos pos, Property property) {
        if (!(level instanceof ServerLevel serverLevel) || !enforcing()) {
            return false;
        }
        var data = BlockPropertyData.get(serverLevel);
        return data.contains(property, pos) && loaded(serverLevel, pos)
                && data.at(property, pos, serverLevel.getBlockState(pos).getBlock()) != null;
    }

    private static boolean has(LevelAccessor level, BlockPos pos, BlockState state, Property property) {
        return level instanceof ServerLevel serverLevel && enforcing()
                && BlockPropertyData.get(serverLevel).at(property, pos, state.getBlock()) != null;
    }

    public static boolean containerSealedFor(ServerLevel level, BlockPos pos, UUID viewer) {
        if (!enforcing()) {
            return false;
        }
        var data = BlockPropertyData.get(level);
        var state = level.getBlockState(pos);
        var seal = data.at(Property.SEAL, pos, state.getBlock());
        if (seal != null && !seal.author().equals(viewer)) {
            return true;
        }
        BlockPos other = otherChestHalf(level, pos, state);
        if (other == null) {
            return false;
        }
        seal = data.at(Property.SEAL, other, state.getBlock());
        return seal != null && !seal.author().equals(viewer);
    }

    public static void blockChanged(ServerLevel level, BlockPos pos, BlockState oldState, BlockState newState) {
        if (oldState.getBlock() != newState.getBlock() && !oldState.isAir()) {
            BlockPropertyData.get(level).discardCell(pos, oldState.getBlock());
        }
    }

    private static void protectBreak(BlockEvent.BreakEvent event) {
        if (event != PERMISSION_CHECK.get() && unbreakable(event.getLevel(), event.getPos(), event.getState())) {
            event.setCanceled(true);
        }
    }

    private static void protectPistonDestruction(PistonEvent.Pre event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !event.getPistonMoveType().isExtend
                || !enforcing() || !BlockPropertyData.get(level).contains(Property.UNBREAKABLE)) {
            return;
        }
        var resolver = event.getStructureHelper();
        if (resolver != null && resolver.resolve() && resolver.getToDestroy().stream().anyMatch(pos -> unbreakable(level, pos))) {
            event.setCanceled(true);
        }
    }

    private static void protectContainer(PlayerInteractEvent.RightClickBlock event) {
        if (event.getLevel() instanceof ServerLevel level && containerSealedFor(level, event.getPos(), event.getEntity().getUUID())) {
            if (event.getEntity().isSpectator()) {
                event.setCancellationResult(InteractionResult.FAIL);
                event.setCanceled(true);
            } else {
                event.setUseBlock(TriState.FALSE);
            }
        }
    }
}
