package rotp.addons.twoh.overwrite.block;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Stream;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.WorldlyContainerHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.HorseInventoryMenu;
import net.minecraft.world.inventory.MerchantContainer;
import net.minecraft.world.inventory.PlayerEnderChestContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.GameMasterBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.DataMapHooks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.living.LivingDestroyBlockEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.level.PistonEvent;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.SlotItemHandler;
import net.neoforged.neoforge.items.wrapper.InvWrapper;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.api.EraseProbe;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Shape;
import rotp.addons.twoh.overwrite.OverwriteReach;
import rotp.addons.twoh.overwrite.block.BlockPropertyData.Cell;
import rotp.addons.twoh.overwrite.block.BlockPropertyData.Property;
import rotp.addons.twoh.overwrite.block.BlockPropertyData.Write;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Limits;
import rotp.addons.twoh.overwrite.rewind.OverwriteRewind.Left;
import rotp.addons.twoh.overwrite.rewind.TwohRewindJournal;
import rotp.core.api.history.event.WorldRewindEvent;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.entity_opencontainer.OpenContainerAsNonPlayer.ContainerOpenedAsNonPlayer;
import rotp.core.subsystems.entity_playerwrapper.EntityAsPlayerWrapper;

/**
 * Plans and enforces persistent block properties, with no changes to the block's saved state or NBT. The looks among them are
 * planned by {@link BlockLooks}; here they are listed, undone, kept and dropped like all others.
 */
public final class BlockOverwrites {
    private static final ThreadLocal<BlockEvent.BreakEvent> PERMISSION_CHECK = new ThreadLocal<>();
    private static final ThreadLocal<Look> LOOK = new ThreadLocal<>();
    private static final Map<ResourceKey<Level>, List<Write>> SEALS_BEFORE_REWIND = new HashMap<>();

    /** @param reachBlocks how near to it the Stand has to be, as it is asked and as it is written */
    public record Target(ResourceKey<Level> dimension, BlockPos pos, Block block, double reachBlocks) {
        public Target {
            pos = pos.immutable();
        }

        public Target(ResourceKey<Level> dimension, BlockPos pos, Block block) {
            this(dimension, pos, block, OverwriteReach.objectReach());
        }
    }

    /**
     * @param look what a look shows; null for every other write
     * @param end  when it is over by itself, in ticks of the overworld's game time; 0 = when it is undone
     */
    public record ActiveWrite(UUID id, UUID author, ResourceLocation operation, long originalSouls, @Nullable Block look, long end) {}

    /**
     * {@code block} stands at {@code position}, the first of {@code count} places; {@code alike}: all hold that block.
     * {@code look} is what a look shows, null for every other write.
     */
    public record ListedWrite(UUID id, UUID author, ResourceLocation operation, ResourceLocation dimension, BlockPos position,
            Block block, int count, boolean alike, long created, @Nullable Block look) {}

    public record Quote(Code code, long souls, @Nullable Plan plan) {}

    /** Who looks into blocks just now: the block itself, or a player's hand. Without a look it is a machine, which has no author. */
    private record Look(@Nullable BlockPos self, @Nullable UUID hand, Set<Shown> shown) {}

    private record Shown(ServerLevel level, BlockPos pos) {}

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
            if (withstands(event.getEntity().level(), event.getPos(), event.getState(), event.getEntity())) {
                event.setCanceled(true);
            }
        });
        bus.addListener(EventPriority.LOWEST, ExplosionEvent.Detonate.class, event -> {
            event.getAffectedBlocks().removeIf(pos -> unbreakable(event.getLevel(), pos));
        });
        bus.addListener(EventPriority.LOWEST, PistonEvent.Pre.class, BlockOverwrites::protectPistonDestruction);
        bus.addListener(EventPriority.LOWEST, BlockEvent.EntityPlaceEvent.class, BlockOverwrites::keepSealedStoreWhole);
        bus.addListener(EventPriority.LOWEST, PlayerInteractEvent.RightClickBlock.class, BlockOverwrites::protectContainer);
        bus.addListener(EventPriority.LOWEST, PlayerInteractEvent.LeftClickBlock.class, event -> {
            // Storage blocks hand items out when struck. Only that answer is refused, the block can still be broken.
            if (event.getLevel() instanceof ServerLevel level && containerSealedFor(level, event.getPos(), event.getEntity())) {
                event.setUseBlock(TriState.FALSE);
            }
        });
        bus.addListener(WorldRewindEvent.Pre.class, event -> {
            SEALS_BEFORE_REWIND.clear();
            for (ServerLevel level : event.getServer().getAllLevels()) {
                SEALS_BEFORE_REWIND.put(level.dimension(), seals(level));
            }
        });
        bus.addListener(WorldRewindEvent.Post.class, event -> {
            for (ServerLevel level : event.getServer().getAllLevels()) {
                SEALS_BEFORE_REWIND.getOrDefault(level.dimension(), List.of()).forEach(seal -> forgetHandlers(level, seal));
            }
            SEALS_BEFORE_REWIND.clear();
            refreshSeals(event.getServer());
        });
    }

    public static Code contact(ServerPlayer player, StandEntity stand, Target target) {
        var level = player.serverLevel();
        if (!player.isAlive() || player.isSpectator() || !stand.isAlive()
                || stand.getUser() != player || stand.level() != level || !matches(level, target)) {
            return Code.TARGET_LOST;
        }
        return OverwriteReach.reaches(stand, new AABB(target.pos()), target.reachBlocks()) ? Code.OK : Code.OUT_OF_REACH;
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
        if (definition.handler() != Handler.BLOCK_PROPERTY || property == null || property == Property.LOOK
                || !definition.acceptsParameters(0, "", shape)) {
            return refused(Code.WRONG_TARGET);
        }
        int remaining = remaining(author, property, limits);
        if (remaining <= 0 || maxBlocks <= 0) {
            return refused(Code.LIMIT_REACHED);
        }
        List<Cell> selected = new ArrayList<>();
        var cost = new OverwriteCost(OverwriteDefinitions.current().tuning());
        double targetFactor;
        double dearestFactor = 0;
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
                    double factor = cost.blockFactor(state.getDestroySpeed(level, pos));
                    targetFactor += factor;
                    dearestFactor = Math.max(dearestFactor, factor);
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
        var further = definition.furtherBlockBaseCost();
        // The dearest one in full, whichever was pointed at: a chest among stones is not cheaper than a chest alone.
        var price = multiple && further.isPresent()
                ? cost.price(definition.baseCost(), 1, dearestFactor, 1, false, 1, multiplier)
                        .plus(cost.price(further.getAsDouble(), 1, targetFactor - dearestFactor, 1, false, 1, multiplier))
                : cost.price(definition.baseCost(), 1, targetFactor, 1, multiple, 1, multiplier);
        long souls = price.souls();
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
        var write = new Write(UUID.randomUUID(), plan.author, plan.definition.id(), plan.property, plan.souls, plan.cells,
                level.getServer().overworld().getGameTime());
        if (!BlockPropertyData.get(level).write(write)) {
            return false;
        }
        keepThroughRewinds(level, write.cells());
        if (plan.property == Property.SEAL) {
            closeSealed(level, write);
        }
        return true;
    }

    static void keepThroughRewinds(ServerLevel level, List<Cell> cells) {
        for (Cell cell : cells) {
            // A rewind that left a container alone would lose or double what was moved in or out of it since.
            if (level.getBlockEntity(cell.pos()) == null) {
                TwohRewindJournal.recordBlock(level, cell.pos());
            }
        }
    }

    /** For seals that begin or end without being written or lifted: by the add-on's switch, or because the world went back. */
    public static void refreshSeals(MinecraftServer server) {
        for (ServerLevel level : server.getAllLevels()) {
            seals(level).forEach(seal -> closeSealed(level, seal));
        }
    }

    private static List<Write> seals(ServerLevel level) {
        return BlockPropertyData.get(level).records().filter(write -> write.property() == Property.SEAL).toList();
    }

    private static void closeSealed(ServerLevel level, Write seal) {
        forgetHandlers(level, seal);
        for (ServerPlayer player : List.copyOf(level.getServer().getPlayerList().getPlayers())) {
            if (player.containerMenu != player.inventoryMenu && showsSealed(level, seal, player)) {
                player.closeContainer();
            }
        }
    }

    private static boolean showsSealed(ServerLevel level, Write seal, ServerPlayer viewer) {
        boolean named = viewer.containerMenu instanceof HorseInventoryMenu;
        for (Slot slot : viewer.containerMenu.slots) {
            Container shown = slot instanceof SlotItemHandler handled && handled.getItemHandler() instanceof InvWrapper wrapper
                    ? wrapper.getInv() : slot.container;
            if (shown instanceof BlockEntity block) {
                named = true;
                if (block.getLevel() == level && containerSealedFor(level, block.getBlockPos(), viewer)) {
                    return true;
                }
            } else if (shown instanceof CompoundContainer chest) {
                named = true;
                if (seal.cells().stream().anyMatch(cell -> containerSealedFor(level, cell.pos(), viewer)
                        && level.getBlockEntity(cell.pos()) instanceof Container half && chest.contains(half))) {
                    return true;
                }
            } else if (shown instanceof PlayerEnderChestContainer own) {
                named = true;
                if (seal.cells().stream().anyMatch(cell -> containerSealedFor(level, cell.pos(), viewer)
                        && level.getBlockEntity(cell.pos()) instanceof EnderChestBlockEntity chest && own.isActiveChest(chest))) {
                    return true;
                }
            } else if (shown instanceof Entity || shown instanceof MerchantContainer) {
                named = true;
            }
        }
        // The slots of a lectern or of many other mods' blocks do not say where they are, so the distance decides.
        return !named && seal.cells().stream().anyMatch(cell ->
                containerSealedFor(level, cell.pos(), viewer) && withinReach(level, cell.pos(), viewer));
    }

    private static boolean withinReach(ServerLevel level, BlockPos pos, ServerPlayer viewer) {
        double reach = viewer.blockInteractionRange() + 4;
        var block = new AABB(pos);
        var opener = ((ContainerOpenedAsNonPlayer) viewer.containerMenu).jojo_ripples$getActualEntity();
        return viewer.level() == level && block.distanceToSqr(viewer.getEyePosition()) < reach * reach
                || opener != null && opener.level() == level && block.distanceToSqr(opener.getEyePosition()) < reach * reach;
    }

    // Pipes and machines keep the handler they once got until the level tells them to ask again.
    private static void forgetHandlers(ServerLevel level, Write seal) {
        for (Cell cell : seal.cells()) {
            forgetHandler(level, cell.pos());
            var other = loaded(level, cell.pos()) ? otherChestHalf(level, cell.pos(), level.getBlockState(cell.pos())) : null;
            if (other != null) {
                forgetHandler(level, other);
            }
        }
    }

    private static void forgetHandler(ServerLevel level, BlockPos pos) {
        level.invalidateCapabilities(pos);
        wakeHopper(level, pos);
        for (Direction side : Direction.values()) {
            BlockPos beside = pos.relative(side);
            wakeHopper(level, beside);
            // Create's funnels keep a handler in a way of their own and ask again only when the block beside them changes.
            if (loaded(level, pos) && loaded(level, beside) && level.getBlockEntity(beside) != null) {
                level.neighborChanged(beside, level.getBlockState(pos).getBlock(), pos);
            }
        }
    }

    // Lithium lets a hopper without work sleep until something around it changes, and a seal changes no block.
    private static void wakeHopper(ServerLevel level, BlockPos pos) {
        if (loaded(level, pos) && level.getBlockEntity(pos) instanceof HopperBlockEntity hopper && !hopper.isOnCustomCooldown()) {
            hopper.setCooldown(1);
        }
    }

    public static Consumer<Left> beforeRewind(MinecraftServer server) {
        var before = new HashMap<ServerLevel, BlockPropertyData>();
        server.getAllLevels().forEach(level -> before.put(level, BlockPropertyData.get(level)));
        return left -> before.forEach((level, present) -> {
            var data = BlockPropertyData.get(level);
            data.merge(level, present, left);
            BlockLooks.refresh(level, present, data);
        });
    }

    public static List<ActiveWrite> restorable(ServerPlayer author, BlockPos pos) {
        var level = author.serverLevel();
        if (!loaded(level, pos)) {
            return List.of();
        }
        return writesAt(level, pos).stream().filter(record -> record.author().equals(author.getUUID()))
                .map(BlockOverwrites::describe).toList();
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

    /** Ends what is written on the blocks of a place that is given up. */
    public static void forget(ServerLevel level, Predicate<BlockPos> gone) {
        BlockPropertyData.get(level).records().filter(write -> gone.test(write.cells().getFirst().pos())).map(Write::id).toList()
                .forEach(id -> remove(level, id));
    }

    /** The writes whose time is over. They go on until they are undone. */
    public static List<ActiveWrite> runOut(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        var over = new ArrayList<ActiveWrite>();
        for (ServerLevel level : server.getAllLevels()) {
            BlockPropertyData.get(level).runOut(now).forEach(write -> over.add(describe(write)));
        }
        return over;
    }

    public static List<ListedWrite> list(ServerLevel level, @Nullable UUID author, @Nullable AABB area) {
        return BlockPropertyData.get(level).records()
                .filter(write -> author == null || write.author().equals(author))
                .flatMap(write -> write.cells().stream()
                        .filter(cell -> area == null || area.intersects(new AABB(cell.pos())))
                        .findFirst().stream().map(cell -> listed(level, write, cell)))
                .sorted(Comparator.comparing(ListedWrite::id))
                .toList();
    }

    public static @Nullable ListedWrite listed(ServerLevel level, UUID id) {
        Write write = BlockPropertyData.get(level).resolve(id);
        return write == null ? null : listed(level, write, write.cells().getFirst());
    }

    private static ListedWrite listed(ServerLevel level, Write write, Cell cell) {
        return new ListedWrite(write.id(), write.author(), write.operation(), level.dimension().location(), cell.pos(), cell.block(),
                write.units(), write.cells().stream().allMatch(other -> other.block() == cell.block()), write.created(), write.look());
    }

    private static boolean remove(ServerLevel level, UUID id) {
        Write removed = BlockPropertyData.get(level).remove(id);
        if (removed == null) {
            return false;
        }
        TwohRewindJournal.recordTouched(level.getServer(), id);
        if (removed.property() == Property.LOOK) {
            BlockLooks.tell(level, BlockPropertyData.get(level), removed.cells().stream().map(Cell::pos), false);
        }
        if (removed.property() == Property.SEAL) {
            forgetHandlers(level, removed);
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
        return new ActiveWrite(write.id(), write.author(), write.operation(), write.souls(), write.look(), write.end());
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

    static boolean loaded(ServerLevel level, BlockPos pos) {
        return level.isInWorldBounds(pos) && level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null;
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
        if (!opensOrHolds(level, pos, state)) {
            return Code.WRONG_TARGET;
        }
        if (partOfWhole(level, pos, state)) {
            return Code.PART_OF_WHOLE;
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

    private static boolean opensOrHolds(ServerLevel level, BlockPos pos, BlockState state) {
        return level.getBlockEntity(pos) instanceof MenuProvider || state.is(Blocks.ENDER_CHEST)
                || state.getMenuProvider(level, pos) != null || holds(level, pos, state);
    }

    /** Whether the block here keeps stacks that somebody can put in or take out. Server side. */
    public static boolean holds(ServerLevel level, BlockPos pos, BlockState state) {
        return level.getBlockEntity(pos) instanceof Container || state.getBlock() instanceof WorldlyContainerHolder
                || !itemHandlers(level, pos, state).isEmpty();
    }

    /** Some stores span many blocks and hand out one and the same item handler through each of them. */
    private static boolean partOfWhole(ServerLevel level, BlockPos pos, BlockState state) {
        for (Direction side : Direction.values()) {
            BlockPos beside = pos.relative(side);
            if (loaded(level, beside) && level.getBlockState(beside).is(state.getBlock()) && sameStore(level, pos, beside)) {
                return true;
            }
        }
        return false;
    }

    private static boolean sameStore(ServerLevel level, BlockPos one, BlockPos other) {
        var opened = itemHandlers(level, one, level.getBlockState(one));
        opened.removeIf(handler -> handler.getSlots() == 0);
        return !opened.isEmpty() && itemHandlers(level, other, level.getBlockState(other)).stream().anyMatch(opened::contains);
    }

    private static Set<IItemHandler> itemHandlers(ServerLevel level, BlockPos pos, BlockState state) {
        Set<IItemHandler> found = Collections.newSetFromMap(new IdentityHashMap<>());
        var blockEntity = level.getBlockEntity(pos);
        found.add(itemHandler(level, pos, state, blockEntity, null));
        for (Direction side : Direction.values()) {
            found.add(itemHandler(level, pos, state, blockEntity, side));
        }
        found.remove(null);
        return found;
    }

    /** What this add-on itself finds in a block: a seal keeps others out, not the search for a vessel or a proof. */
    public static @Nullable IItemHandler itemHandler(ServerLevel level, BlockPos pos, BlockState state,
            @Nullable BlockEntity blockEntity, @Nullable Direction side) {
        return looking(new Look(pos, null, Set.of()),
                () -> level.getCapability(Capabilities.ItemHandler.BLOCK, pos, state, blockEntity, side));
    }

    /** A block that explodes may still drop what is in it: a seal keeps others out, not the block itself. */
    public static void withOwnContents(Level level, BlockPos pos, BlockState state, Runnable action) {
        if (!contentsSealed(level, pos, state)) {
            action.run();
            return;
        }
        looking(new Look(pos, null, Set.of()), () -> {
            action.run();
            return null;
        });
    }

    /** Menus and clicks of many mods reach the contents as a machine does, so the author's own hand has to be known. */
    public static <T> T byHand(Player player, Supplier<T> action) {
        if (player.level().isClientSide()) {
            return action.get();
        }
        var look = new Look(null, opener(player), new HashSet<>());
        try {
            return looking(look, action);
        } finally {
            // A machine beside the block may have asked at the same moment. What it was given is taken back.
            look.shown().forEach(shown -> forgetHandler(shown.level(), shown.pos()));
        }
    }

    private static <T> T looking(Look look, Supplier<T> action) {
        Look outer = LOOK.get();
        LOOK.set(look);
        try {
            return action.get();
        } finally {
            if (outer == null) {
                LOOK.remove();
            } else {
                LOOK.set(outer);
            }
        }
    }

    /** The other half of a large chest; null for a single one and while that half is not loaded. */
    public static @Nullable BlockPos otherChestHalf(ServerLevel level, BlockPos pos, BlockState state) {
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

    /** Whether he may change the block here. Whoever protects land is asked with events that change nothing. */
    public static boolean mayWrite(ServerPlayer author, BlockPos pos, BlockState state) {
        var level = author.serverLevel();
        if (!level.mayInteract(author, pos) || !author.mayBuild()
                || state.getBlock() instanceof GameMasterBlock && !author.canUseGameMasterBlocks()) {
            return false;
        }
        if (!TwohConfig.value(TwohConfig.RESPECT_LAND_PROTECTION)) return true;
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

    static boolean enforcing() {
        return TwohConfig.enabled() || TwohConfig.disabledKeepsEnforcing();
    }

    private static boolean has(LevelAccessor level, BlockPos pos, Property property) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return false;
        }
        var data = BlockPropertyData.get(serverLevel);
        return !data.isEmpty() && data.contains(property, pos) && enforcing() && loaded(serverLevel, pos)
                && data.at(property, pos, serverLevel.getBlockState(pos).getBlock()) != null;
    }

    private static boolean has(LevelAccessor level, BlockPos pos, BlockState state, Property property) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return false;
        }
        var data = BlockPropertyData.get(serverLevel);
        return !data.isEmpty() && data.at(property, pos, state.getBlock()) != null && enforcing();
    }

    public static boolean containerSealedFor(ServerLevel level, BlockPos pos, Player viewer) {
        return sealed(level, pos, null, opener(viewer));
    }

    /** A Stand opens for its user. Any other stand-in player is never the author, whatever name it carries. */
    private static @Nullable UUID opener(Player viewer) {
        if (viewer instanceof EntityAsPlayerWrapper posed && posed.getEntity() instanceof StandEntity stand) {
            return stand.getUser() instanceof Player user ? opener(user) : null;
        }
        return viewer.isFakePlayer() ? null : viewer.getUUID();
    }

    /** Whether nothing may be taken out of this block or put into it by whoever looks into it just now. */
    public static boolean contentsSealed(@Nullable Level level, BlockPos pos, @Nullable BlockState state) {
        if (!(level instanceof ServerLevel serverLevel) || !sealed(serverLevel, pos, state, null)) {
            return false;
        }
        Look look = LOOK.get();
        if (look == null) {
            return true;
        }
        if (pos.equals(look.self())) {
            return false;
        }
        if (look.hand() == null || sealed(serverLevel, pos, state, look.hand())) {
            return true;
        }
        look.shown().add(new Shown(serverLevel, pos.immutable()));
        return false;
    }

    /** Whether a machine beside this cell has to wait. A sealed table holds nothing, so to a machine it is what an open one is. */
    public static boolean storeSealed(@Nullable Level level, BlockPos pos) {
        return contentsSealed(level, pos, null) && holds((ServerLevel) level, pos, level.getBlockState(pos));
    }

    /** A seal on one half of a double chest closes both, also a half that was placed later. */
    private static boolean sealed(ServerLevel level, BlockPos pos, @Nullable BlockState known, @Nullable UUID opener) {
        var data = BlockPropertyData.get(level);
        if (!data.contains(Property.SEAL) || !enforcing() || !loaded(level, pos)) {
            return false;
        }
        var state = known == null ? level.getBlockState(pos) : known;
        if (!shutsOut(data.at(Property.SEAL, pos, state.getBlock()), opener)) {
            BlockPos other = otherChestHalf(level, pos, state);
            if (other == null || !shutsOut(data.at(Property.SEAL, other, state.getBlock()), opener)) {
                return false;
            }
        }
        // A block that is asked for its contents after it has gone is dropping them.
        return known == null || level.getBlockState(pos).is(known.getBlock());
    }

    private static boolean shutsOut(@Nullable Write seal, @Nullable UUID opener) {
        return seal != null && !seal.author().equals(opener);
    }

    /** What is written on the block in this cell, to keep beside a block that is taken away; null if nothing is. */
    public static @Nullable Tag writtenOn(ServerLevel level, BlockPos pos) {
        var writes = BlockPropertyData.get(level).on(pos, level.getBlockState(pos).getBlock());
        return writes.isEmpty() ? null : BlockPropertyData.CODEC.encodeStart(NbtOps.INSTANCE, writes).getOrThrow();
    }

    /** The block these writes were on is back, in this cell. */
    public static void writeBack(ServerLevel level, BlockPos pos, Tag writes) {
        var data = BlockPropertyData.get(level);
        long now = level.getServer().overworld().getGameTime();
        for (Write write : BlockPropertyData.CODEC.parse(NbtOps.INSTANCE, writes).result().orElse(List.of())) {
            var cell = write.cells().getFirst().with(pos, level.getBlockState(pos).getBlock());
            if (write.isOver(now) || !data.regain(write, cell)) {
                continue;
            }
            if (write.property() == Property.SEAL) {
                closeSealed(level, write.over(List.of(cell)));
            }
            if (write.property() == Property.LOOK) {
                BlockLooks.tell(level, data, Stream.of(pos), true);
            }
        }
    }

    /**
     * An ordinary change in the world, before {@link #blockChanged} hears of it: a look stays where a block turns into another
     * one. What he makes of a block by himself lies over its look.
     */
    public static void blockTurned(ServerLevel level, BlockPos pos, BlockState oldState, BlockState newState) {
        if (oldState.getBlock() == newState.getBlock()) {
            return;
        }
        var data = BlockPropertyData.get(level);
        Write look = data.isEmpty() ? null : data.at(Property.LOOK, pos, oldState.getBlock());
        if (look != null && ChunkLooks.stays(oldState.getBlock(), newState)) {
            data.replaceBlock(look, pos, newState.getBlock());
            BlockLooks.tell(level, data, Stream.of(pos), true);
        }
    }

    public static void blockChanged(ServerLevel level, BlockPos pos, BlockState oldState, BlockState newState) {
        if (oldState.getBlock() == newState.getBlock() || oldState.isAir()) {
            return;
        }
        var data = BlockPropertyData.get(level);
        if (!data.isEmpty()) {
            carrySeal(level, data, pos, oldState, newState);
            if (data.at(Property.LOOK, pos, oldState.getBlock()) != null) {
                BlockLooks.tell(level, data, Stream.of(pos), true);
            }
            data.discardCell(pos, oldState.getBlock());
        }
    }

    /** Worn by use, weathered, waxed or scraped, the block is still the one that was sealed. */
    private static void carrySeal(ServerLevel level, BlockPropertyData data, BlockPos pos, BlockState oldState, BlockState newState) {
        Write seal = data.at(Property.SEAL, pos, oldState.getBlock());
        if (seal != null && (oldState.is(BlockTags.ANVIL) && newState.is(BlockTags.ANVIL)
                || bareForm(oldState.getBlock()) == bareForm(newState.getBlock()))) {
            forgetHandlers(level, data.replaceBlock(seal, pos, newState.getBlock()));
        }
    }

    /** Copper without its wax and its patina. Every other block is its own bare form. */
    private static Block bareForm(Block block) {
        var seen = new HashSet<Block>();
        while (seen.add(block)) {
            Block unwaxed = DataMapHooks.getBlockUnwaxed(block);
            Block earlier = unwaxed != null ? unwaxed : DataMapHooks.getPreviousOxidizedStage(block);
            if (earlier != null) {
                block = earlier;
            }
        }
        return block;
    }

    private static void protectBreak(BlockEvent.BreakEvent event) {
        if (event != PERMISSION_CHECK.get()
                && withstands(event.getLevel(), event.getPos(), event.getState(), event.getPlayer())) {
            event.setCanceled(true);
        }
    }

    /** A hardened block gives way to the writes of the one who hardened it, and to nothing else. */
    private static boolean withstands(LevelAccessor level, BlockPos pos, BlockState state, Entity breaker) {
        return unbreakable(level, pos, state) && !(EraseProbe.isWriting() && BlockPropertyData.get((ServerLevel) level)
                .at(Property.UNBREAKABLE, pos, state.getBlock()).author().equals(breaker.getUUID()));
    }

    private static void keepSealedStoreWhole(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        Block joined = joinedSealed(level, event instanceof BlockEvent.EntityMultiPlaceEvent several
                ? several.getReplacedBlockSnapshots() : List.of(event.getBlockSnapshot()));
        if (joined != null) {
            event.setCanceled(true);
            tellLocked(event.getEntity(), joined);
        }
    }

    /**
     * For stores that close up in {@code onPlace}, which the game calls only after the event. If one of the blocks placed just now
     * has joined a sealed store, all of them go back and the stack is again what it was before; returns whether that was so.
     */
    public static boolean takeBackJoined(ServerLevel level, @Nullable Player placer, List<BlockSnapshot> placed, ItemStack stack,
            ItemStack before) {
        Block joined = joinedSealed(level, placed);
        if (joined == null) {
            return false;
        }
        boolean restoring = level.restoringBlockSnapshots;
        // Without it the other half of a door would drop as an item.
        level.restoringBlockSnapshots = true;
        try {
            for (BlockSnapshot snapshot : placed.reversed()) {
                snapshot.restore(snapshot.getFlags() | Block.UPDATE_CLIENTS);
            }
        } finally {
            level.restoringBlockSnapshots = restoring;
        }
        stack.setCount(before.getCount());
        stack.applyComponents(before.getComponentsPatch());
        tellLocked(placer, joined);
        return true;
    }

    /** A cell that joins a sealed store would open it for everybody. The two need not touch: a store may close up as a square. */
    private static @Nullable Block joinedSealed(ServerLevel level, List<BlockSnapshot> placed) {
        if (!BlockPropertyData.get(level).contains(Property.SEAL) || !enforcing()) {
            return null;
        }
        var sealed = seals(level).stream().flatMap(seal -> seal.cells().stream()).filter(cell -> loaded(level, cell.pos())).toList();
        for (BlockSnapshot snapshot : placed) {
            BlockPos pos = snapshot.getPos();
            Block block = level.getBlockState(pos).getBlock();
            if (sealed.stream().anyMatch(cell -> cell.block() == block && !cell.pos().equals(pos) && sameStore(level, cell.pos(), pos))) {
                return block;
            }
        }
        return null;
    }

    private static void tellLocked(@Nullable Entity placer, Block block) {
        if (placer instanceof ServerPlayer player) {
            player.displayClientMessage(Component.translatable("container.isLocked", block.getName()), true);
            // The client has already taken the block out of the hand.
            player.containerMenu.sendAllDataToRemote();
        }
    }

    private static void protectPistonDestruction(PistonEvent.Pre event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !event.getPistonMoveType().isExtend
                || !BlockPropertyData.get(level).contains(Property.UNBREAKABLE) || !enforcing()) {
            return;
        }
        var resolver = event.getStructureHelper();
        if (resolver != null && resolver.resolve() && resolver.getToDestroy().stream().anyMatch(pos -> unbreakable(level, pos))) {
            event.setCanceled(true);
        }
    }

    private static void protectContainer(PlayerInteractEvent.RightClickBlock event) {
        if (event.getLevel() instanceof ServerLevel level && containerSealedFor(level, event.getPos(), event.getEntity())) {
            if (event.getEntity().isSpectator()) {
                event.setCancellationResult(InteractionResult.FAIL);
                event.setCanceled(true);
            } else {
                event.setUseBlock(TriState.FALSE);
            }
        }
    }
}
