package rotp.addons.oasis.building;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.BlockAttachedEntity;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.event.entity.living.LivingDestroyBlockEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.OasisConfig;
import rotp.addons.oasis.OasisSpec;
import rotp.addons.oasis.building.ColumnLedger.Patch;
import rotp.addons.oasis.ground.Domain;
import rotp.core.api.history.AreaHistory;
import rotp.core.api.history.AreaMemory;
import rotp.core.api.history.SilentBlocks;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.time.TimeFlowFields;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.api.world.FinishedChunks;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.util.functions.JojoModUtil;

/**
 * The buildings in a domain: they go down one row at a time and rise again when it is over. Server only. What has sunk stands in
 * the {@link ColumnLedger} of each chunk; here is only which domains are open, so whatever no open domain holds rises.
 */
@EventBusSubscriber(modid = OasisAddon.MOD_ID)
public final class SunkenBuildings {
    /** So the first look at a domain, and all that is asked about each block, does not fall into one tick. */
    private static final int COLUMNS_PER_TICK = 100;
    /** How many columns in a row that hang on one another are followed; whatever hangs on more stays up. */
    private static final int HANGS_ON_EACH_OTHER = 3;
    private static final int LOOKS_AGAIN_TICKS = 100;
    /** No rewind that brings back the blocks alone goes further. */
    private static final int REMEMBERED_TICKS = AreaMemory.MAX_TICKS;
    /** x and z from the corner of a domain, in the lower and the higher byte, the middle first. */
    private static final int[] FROM_THE_MIDDLE = IntStream.range(0, OasisSpec.DOMAIN_SIDE_BLOCKS * OasisSpec.DOMAIN_SIDE_BLOCKS)
            .map(i -> i % OasisSpec.DOMAIN_SIDE_BLOCKS | i / OasisSpec.DOMAIN_SIDE_BLOCKS << 8).boxed()
            .sorted(Comparator.comparingDouble(at -> Mth.lengthSquared((at & 255) - (OasisSpec.DOMAIN_SIDE_BLOCKS - 1) / 2.0,
                    (at >> 8) - (OasisSpec.DOMAIN_SIDE_BLOCKS - 1) / 2.0)))
            .mapToInt(Integer::intValue).toArray();

    private static final Map<ServerLevel, Land> LANDS = new HashMap<>();
    /** While a column is written, and while it is asked whether it may be: neither is a rewind's nor anybody's blow. */
    private static boolean writing;
    private static boolean asking;

    private static final class Opened {
        final Domain domain;
        final UUID id = UUID.randomUUID();
        int age;
        /** The next of {@link #FROM_THE_MIDDLE} that goes down; at its end until the next row is due. */
        int next = FROM_THE_MIDDLE.length;

        Opened(Domain domain) {
            this.domain = domain;
        }
    }

    /** What is known of one world while the server runs. */
    private static final class Land {
        final List<Opened> domains = new ArrayList<>();
        /** Every chunk that has had a ledger. A rewind gives one back without a word, so none is taken out. */
        final LongSet chunks = new LongOpenHashSet();
        final RewrittenColumns rewritten = new RewrittenColumns();
        /** Whether something may have to rise. */
        boolean rising;
        /** Where something may have lost its hold. */
        final Set<BlockPos> unsettled = new LinkedHashSet<>();

        boolean holds(Patch patch) {
            return domains.stream().anyMatch(opened -> opened.id.equals(patch.domain));
        }
    }

    private record Rising(LevelChunk chunk, Patch patch, BlockPos base, Column column) {
        double fromTheMiddle() {
            return Mth.lengthSquared(base.getX() - patch.middle.getX(), (double) base.getZ() - patch.middle.getZ());
        }
    }

    private SunkenBuildings() {}

    private static Land land(ServerLevel level) {
        return LANDS.computeIfAbsent(level, key -> new Land());
    }

    /** Once, as a domain opens. */
    public static void begin(Domain domain) {
        land(domain.level()).domains.add(new Opened(domain));
    }

    /** Every tick of a domain, the first one too. */
    public static void tick(Domain domain) {
        Land land = land(domain.level());
        Opened opened = land.domains.stream().filter(one -> one.domain == domain).findFirst().orElse(null);
        if (opened == null) {
            return;
        }
        if (++opened.age % OasisSpec.BUILDING_STEP_TICKS == 0 && opened.next == FROM_THE_MIDDLE.length) {
            opened.next = 0;
        }
        if (opened.next < FROM_THE_MIDDLE.length) {
            sink(land, opened);
        }
    }

    /** Once, as a domain ends, for whatever reason but the end of the server. */
    public static void end(Domain domain) {
        Land land = land(domain.level());
        land.rising |= land.domains.removeIf(opened -> opened.domain == domain);
    }

    /** Whether a building has gone down where this box is, at whatever height, and is not back yet. */
    public static boolean isSunkAt(ServerLevel level, AABB box) {
        return BlockPos.betweenClosedStream(box.setMaxY(box.minY)).anyMatch(pos -> ColumnLedger.find(level, pos) instanceof ColumnLedger ledger
                && ledger.isSunk(ColumnLedger.key(pos.getX(), pos.getZ())));
    }

    // ---- down

    private static void sink(Land land, Opened opened) {
        Domain domain = opened.domain;
        ServerLevel level = domain.level();
        LivingEntity wearer = domain.wearer();
        if (!OasisConfig.buildingsSink() || !JojoModUtil.breakingBlocksEnabled(level, wearer)
                || wearer instanceof Player player && !JojoModUtil.mayBuildConsiderPossessing(player)) {
            opened.next = FROM_THE_MIDDLE.length;
            return;
        }
        land.rising |= land.rewritten.followBlocks(level);
        LongSet decorated = decorated(domain);
        ColumnMove.Permission permission = (pos, state) -> {
            asking = true;
            try {
                return JojoModUtil.canEntityDestroy(level, pos, state, wearer);
            }
            finally {
                asking = false;
            }
        };
        Bystanders bodies = new Bystanders(level);
        int written = 0;
        for (int columns = 0; columns < COLUMNS_PER_TICK && written < OasisSpec.BUILDING_WRITES_PER_TICK
                && opened.next < FROM_THE_MIDDLE.length; columns++) {
            int at = FROM_THE_MIDDLE[opened.next++];
            BlockPos base = new BlockPos(domain.minX() + (at & 255), domain.middle().getY(), domain.minZ() + (at >> 8));
            ColumnMove move = nextRow(opened, base, decorated, permission, HANGS_ON_EACH_OTHER);
            if (move != null) {
                bodies.look(base, move, -1);
                written += sink(land, opened, base, move);
            }
        }
        bodies.settle();
    }

    private static int sink(Land land, Opened opened, BlockPos base, ColumnMove move) {
        ServerLevel level = opened.domain.level();
        long now = level.getGameTime();
        int written = move.lower(now);
        if (written > 0) {
            LevelChunk chunk = level.getChunkAt(base);
            ColumnLedger ledger = chunk.getData(OasisAddon.COLUMNS);
            Patch patch = ledger.of(opened.id);
            if (patch == null) {
                patch = new Patch(opened.id, opened.domain.middle());
                ledger.patches.add(patch);
                land.chunks.add(chunk.getPos().toLong());
            }
            patch.columns.put(ColumnLedger.key(base.getX(), base.getZ()), move.column());
            patch.changedAt = now;
            chunk.setUnsaved(true);
        }
        return written;
    }

    /**
     * The next row of a column, or null if it stays as it is.
     *
     * @param chain how many columns may still hang on one another
     */
    @Nullable
    private static ColumnMove nextRow(Opened opened, BlockPos base, LongSet decorated, ColumnMove.Permission permission, int chain) {
        Domain domain = opened.domain;
        ServerLevel level = domain.level();
        LevelChunk chunk = isInside(domain, base) && !domain.land().test(base)
                && !decorated.contains(RewrittenColumns.column(base.getX(), base.getZ())) ? ColumnLedger.chunk(level, base) : null;
        if (chunk == null || isStill(level, chunk)) {
            return null;
        }
        ColumnLedger ledger = ColumnLedger.find(level, base);
        if (ledger != null && ledger.isSunkByAnother(opened.id, ColumnLedger.key(base.getX(), base.getZ()))) {
            return null;
        }
        Column column = known(opened, base);
        if (column == null) {
            column = ColumnMove.measure(level, chunk, base);
        }
        ColumnMove move = column != null ? new ColumnMove(level, chunk, base, column) : null;
        if (move == null || !move.canLower(permission)) {
            return null;
        }
        // What hangs on a wall that stays has to stay with it: a torch over a door, a ladder on a tower.
        for (Direction side : move.holds()) {
            BlockPos beside = base.relative(side);
            boolean goesAhead = known(opened, beside) instanceof Column hold && hold.depth() > column.depth();
            if (!goesAhead && (chain == 0 || nextRow(opened, beside, decorated, permission, chain - 1) == null)) {
                return null;
            }
        }
        return move;
    }

    private static boolean isInside(Domain domain, BlockPos pos) {
        int side = OasisSpec.DOMAIN_SIDE_BLOCKS;
        return pos.getX() >= domain.minX() && pos.getX() < domain.minX() + side && pos.getZ() >= domain.minZ() && pos.getZ() < domain.minZ() + side;
    }

    /** The column as this domain has it in its ledger; null if it has not moved yet. */
    @Nullable
    private static Column known(Opened opened, BlockPos base) {
        ColumnLedger ledger = ColumnLedger.find(opened.domain.level(), base);
        Patch patch = ledger != null ? ledger.of(opened.id) : null;
        return patch != null ? patch.columns.get(ColumnLedger.key(base.getX(), base.getZ())) : null;
    }

    /** The columns with a picture, a frame or a leash knot, and those these hang on: they would come off. */
    private static LongSet decorated(Domain domain) {
        LongSet columns = new LongOpenHashSet();
        int side = OasisSpec.DOMAIN_SIDE_BLOCKS;
        int groundY = domain.middle().getY();
        AABB all = new AABB(domain.minX(), groundY, domain.minZ(), domain.minX() + side, groundY + OasisSpec.BUILDING_HEIGHT_BLOCKS,
                domain.minZ() + side).inflate(1);
        for (BlockAttachedEntity thing : domain.level().getEntitiesOfClass(BlockAttachedEntity.class, all)) {
            AABB box = thing.getBoundingBox();
            if (thing instanceof HangingEntity hanging) {
                box = box.expandTowards(Vec3.atLowerCornerOf(hanging.getDirection().getOpposite().getNormal()).scale(0.5));
            }
            for (int x = Mth.floor(box.minX); x < box.maxX; x++) {
                for (int z = Mth.floor(box.minZ); z < box.maxZ; z++) {
                    columns.add(RewrittenColumns.column(x, z));
                }
            }
        }
        return columns;
    }

    // ---- up

    // After the ground has let go of its wearer: he then goes up with the roof he stands on.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(LANDS.get(level) instanceof Land land)) {
            return;
        }
        land.rising |= land.rewritten.followBlocks(level);
        land.rising |= land.domains.removeIf(opened -> opened.domain.stand().isRemoved());
        if (level.getGameTime() % LOOKS_AGAIN_TICKS == 0) {
            lookAgain(level, land);
        }
        if (land.rising) {
            land.rising = raise(level, land, OasisSpec.BUILDING_WRITES_PER_TICK, false);
        }
        if (!land.rising && !land.unsettled.isEmpty()) {
            settle(level, land);
        }
    }

    /**
     * Raises what no open domain holds, the middle first, in the chunks that are there.
     *
     * @return whether some of it has to wait for the next tick
     */
    private static boolean raise(ServerLevel level, Land land, int writes, boolean inStillTime) {
        List<Rising> columns = new ArrayList<>();
        boolean waits = false;
        for (long at : land.chunks) {
            BlockPos corner = new ChunkPos(at).getWorldPosition();
            LevelChunk chunk = ColumnLedger.chunk(level, corner);
            ColumnLedger ledger = ColumnLedger.find(level, corner);
            if (ledger == null) {
                continue;
            }
            boolean still = !inStillTime && isStill(level, chunk);
            for (Patch patch : ledger.patches) {
                if (land.holds(patch)) {
                    continue;
                }
                waits |= still && patch.isSunk();
                for (Int2ObjectMap.Entry<Column> entry : patch.columns.int2ObjectEntrySet()) {
                    if (!still && entry.getValue().depth() > 0) {
                        columns.add(new Rising(chunk, patch, ColumnLedger.base(chunk.getPos(), patch, entry.getIntKey()), entry.getValue()));
                    }
                }
            }
        }
        columns.sort(Comparator.comparingDouble(Rising::fromTheMiddle));
        Bystanders bodies = new Bystanders(level);
        long now = level.getGameTime();
        int written = 0;
        for (Rising one : columns) {
            if (written >= writes) {
                waits = true;
                break;
            }
            ColumnMove move = new ColumnMove(level, one.chunk, one.base, one.column);
            bodies.look(one.base, move, one.column.depth());
            written += move.raise(now, land.unsettled);
            one.patch.changedAt = now;
            one.chunk.setUnsaved(true);
        }
        bodies.settle();
        return waits;
    }

    /** Only when all have risen, or a torch would fall that is back before its wall. */
    private static void settle(ServerLevel level, Land land) {
        List<BlockPos> places = land.unsettled.stream().filter(pos -> FinishedChunks.isReadyWithNeighbours(level, pos)).toList();
        land.unsettled.clear();
        for (BlockPos pos : places) {
            for (Direction side : Direction.values()) {
                BlockPos beside = pos.relative(side);
                level.neighborShapeChanged(side, level.getBlockState(beside), pos, beside, Block.UPDATE_ALL, Block.UPDATE_LIMIT);
                level.neighborShapeChanged(side.getOpposite(), level.getBlockState(pos), beside, pos, Block.UPDATE_ALL, Block.UPDATE_LIMIT);
            }
        }
        SilentBlocks.wake(level, places);
    }

    /** Forgets what no rewind can ask for any more, and finds what was given back unnoticed. */
    private static void lookAgain(ServerLevel level, Land land) {
        long now = level.getGameTime();
        for (long at : land.chunks) {
            BlockPos corner = new ChunkPos(at).getWorldPosition();
            LevelChunk chunk = ColumnLedger.chunk(level, corner);
            ColumnLedger ledger = ColumnLedger.find(level, corner);
            if (ledger == null) {
                continue;
            }
            boolean forgotten = ledger.patches.removeIf(patch -> !land.holds(patch) && !patch.isSunk()
                    && now - patch.changedAt > REMEMBERED_TICKS && !(patch.rewritten && canBeUndone(level, chunk)) && !isMarked(level, chunk));
            if (forgotten) {
                if (ledger.patches.isEmpty()) {
                    chunk.removeData(OasisAddon.COLUMNS);
                }
                chunk.setUnsaved(true);
            }
            land.rising |= ledger.patches.stream().anyMatch(patch -> !land.holds(patch) && patch.isSunk());
        }
    }

    // A zero into the domain asks who has taken something out of the building since.
    private static boolean isMarked(ServerLevel level, LevelChunk chunk) {
        return WorldHistory.sessions(level.getServer()).stream()
                .anyMatch(session -> session instanceof WholeWorldSession mark && mark.reaches(level.dimension(), chunk.getPos()));
    }

    private static boolean canBeUndone(ServerLevel level, LevelChunk chunk) {
        ChunkPos pos = chunk.getPos();
        return AreaHistory.writes(level.getServer()).stream().anyMatch(write -> write.dimension().equals(level.dimension())
                && write.shape().bounds().intersects(pos.getMinBlockX(), level.getMinBuildHeight(), pos.getMinBlockZ(),
                        pos.getMaxBlockX() + 1, level.getMaxBuildHeight(), pos.getMaxBlockZ() + 1));
    }

    // ---- what writes blocks past the game's own way

    /** The one way in which a column is written. @return false if the block was not taken */
    static boolean write(ServerLevel level, BlockPos pos, BlockState state) {
        writing = true;
        try {
            return SilentBlocks.set(level, pos, state);
        }
        finally {
            writing = false;
        }
    }

    @EventBusSubscriber(modid = OasisAddon.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
    public static final class Setup {
        private Setup() {}

        @SubscribeEvent
        public static void onCommonSetup(FMLCommonSetupEvent event) {
            event.enqueueWork(() -> SilentBlocks.listen(OasisAddon.id("sunken_buildings"), (level, pos) -> {
                if (!writing && LANDS.get(level) instanceof Land land && land.chunks.contains(ChunkPos.asLong(pos))) {
                    land.rewritten.note(level, pos);
                }
            }));
        }
    }

    @SubscribeEvent
    public static void onRewind(RewindAppliedEvent event) {
        if (LANDS.get(event.getLevel()) instanceof Land land) {
            PlayerList players = event.getLevel().getServer().getPlayerList();
            land.rewritten.follow(event.getLevel(), event.getRewindPoint(), event.getRegion(),
                    id -> players.getPlayer(id) instanceof ServerPlayer player && event.isExcluded(player));
            land.rising = true;
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBreak(BlockEvent.BreakEvent event) {
        taken(event.getPlayer(), event.getPos(), event.getState());
    }

    // The game asks it before a Stand or a creature breaks a block, and right before that block goes.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDestroy(LivingDestroyBlockEvent event) {
        taken(StandUtil.getStandUser(event.getEntity()), event.getPos(), event.getState());
    }

    private static void taken(LivingEntity who, BlockPos pos, BlockState state) {
        if (!asking && who.level() instanceof ServerLevel level && LANDS.get(level) instanceof Land land && land.chunks.contains(ChunkPos.asLong(pos))
                && ColumnLedger.find(level, pos) instanceof ColumnLedger ledger) {
            ledger.takenBy(who.getUUID(), pos, state);
        }
    }

    // ---- chunks and servers that come and go

    // After the core, which first brings a chunk in line that was away during a rewind.
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onChunkLoad(ChunkEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level && event.getChunk() instanceof LevelChunk chunk && chunk.hasData(OasisAddon.COLUMNS)) {
            Land land = land(level);
            land.chunks.add(chunk.getPos().toLong());
            land.rising = true;
        }
    }

    /** Before the worlds are saved: nobody is there to open a domain again. */
    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        LANDS.forEach((level, land) -> {
            if (level.getServer() == event.getServer()) {
                land.rewritten.followBlocks(level);
                land.domains.clear();
                raise(level, land, Integer.MAX_VALUE, true);
                settle(level, land);
            }
        });
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        LANDS.clear();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            LANDS.remove(level);
        }
    }

    private static boolean isStill(ServerLevel level, LevelChunk chunk) {
        return TimeFlowFields.isStill(level, chunk.getPos()) || level.hasData(ModDataAttachmentTypes.TIME_STOP.get())
                && level.getData(ModDataAttachmentTypes.TIME_STOP.get()).isTimeStopped(chunk.getPos());
    }
}
