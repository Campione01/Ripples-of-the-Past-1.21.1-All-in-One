package rotp.addons.twoh.blackhole;

import java.util.HashSet;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;

import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.StandProof;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.overwrite.OverwriteTuning;
import rotp.addons.twoh.overwrite.conversion.VesselBlockTrail;
import rotp.addons.twoh.overwrite.rewind.TwohRewindJournal;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.stand.StandBlockBreaking;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.util.functions.JojoModUtil;

final class BlackHoleTerrain {
    private static final int TICKS_PER_SECOND = 20;
    private static final int GLOBAL_WRITE_RATE = 48;
    private static final int MAX_GLOBAL_WRITES = 4;
    private static final int MAX_HOLE_WRITES = 2;
    private static final int MAX_SECTIONS = 2;
    private static final int MAX_CANDIDATES = 64;
    private static final int MAX_PROBES = 8;
    private static final int MAX_NEIGHBORS = 96;
    private static final long SOFT_PROBE_NANOS = 1_500_000;
    private static final TagKey<Block> IMMUNE = TagKey.create(Registries.BLOCK,
            TheWorldOverHeavenAddon.id("overwrite/immune"));
    private static final TagKey<Block> HISTORY_EXEMPT = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "history_exempt"));

    private final BlockPos centreBlock;
    private final long openedTick;
    private final LongLinkedOpenHashSet neighbors = new LongLinkedOpenHashSet();
    private final LongOpenHashSet seen = new LongOpenHashSet();
    private int shell;
    private int faceOffset;
    private int removed;
    private long lastScan = Long.MIN_VALUE;

    BlackHoleTerrain(BlackHoleEntity hole, long openedTick) {
        this.centreBlock = hole.blockPosition();
        this.openedTick = openedTick;
    }

    double radius(BlackHoleEntity hole, OverwriteTuning.BlackHole tuning) {
        return Math.min(hole.pullRadius(), Math.min(tuning.blockRadius(),
                TwohConfig.value(TwohConfig.BLACK_HOLE_TERRAIN_RADIUS)));
    }

    int removed() {
        return removed;
    }

    void tick(ServerLevel level, ServerPlayer owner, BlackHoleEntity hole, OverwriteTuning.BlackHole tuning,
            Budget budget, BooleanSupplier active, BiConsumer<BlockPos, BlockState> ripped) {
        int rate = TwohConfig.value(TwohConfig.BLACK_HOLE_TERRAIN_BLOCKS_PER_SECOND);
        double radius = radius(hole, tuning);
        long cap = Math.min(tuning.blockCap(), (long) rate * TwohConfig.value(TwohConfig.BLACK_HOLE_MAX_SECONDS));
        int allowed = Math.min(Math.min(MAX_HOLE_WRITES, tuning.blocksPerTick()),
                slots(budget.tick - openedTick, rate));
        if (radius <= 0 || allowed <= 0 || removed >= cap || lastScan == budget.tick || !budget.canProbe()
                || !TwohConfig.value(TwohConfig.BLACK_HOLE_BREAKS_BLOCKS)
                || !JojoModUtil.breakingBlocksEnabled(level, owner) || WorldHistory.isApplying(level.getServer())) {
            return;
        }
        lastScan = budget.tick;
        seen.clear();
        int limit = (int) Math.ceil(radius);
        Vec3 centre = hole.position();
        double strength = BlackHolePhysics.strength(hole.age());
        boolean fromNeighbors = !neighbors.isEmpty();
        LongOpenHashSet cracked = null;
        while (allowed > 0 && removed < cap && active.getAsBoolean() && budget.canProbe()) {
            BlockPos pos = fromNeighbors && !neighbors.isEmpty()
                    ? BlockPos.of(neighbors.removeFirstLong()) : next(limit);
            fromNeighbors = !fromNeighbors;
            budget.takeCandidate();
            if (!seen.add(pos.asLong())) {
                continue;
            }
            double fraction = 1.0 - pos.distToCenterSqr(centre) / (radius * radius);
            if (fraction <= 0 || !level.getWorldBorder().isWithinBounds(pos)) {
                continue;
            }
            BlockState state = loadedState(level, pos);
            if (state == null || !material(level, pos, state, Math.min(tuning.maxHardness(),
                    6.0 * strength * fraction * fraction))) {
                continue;
            }
            long section = SectionPos.asLong(pos);
            if (!budget.canWrite(level, section) || level.getData(ModDataAttachmentTypes.TIME_STOP.get())
                    .isTimeStopped(new ChunkPos(pos)) || !visible(level, centre, pos) || !safeNeighbors(level, pos)) {
                continue;
            }
            budget.probes--;
            if (!BlackHoleTerrainProtection.allows(level, pos, state, owner, hole) || !active.getAsBoolean()
                    || !budget.canWrite(level, section) || loadedState(level, pos) != state
                    || level.getData(ModDataAttachmentTypes.TIME_STOP.get()).isTimeStopped(new ChunkPos(pos))
                    || !safeNeighbors(level, pos) || !visible(level, centre, pos)
                    || !StandBlockBreaking.canBreak(level, pos, owner)) {
                continue;
            }
            if (!StandBlockBreaking.hit(level, pos, owner)) {
                // Spend this pull on the cracked block and keep it in the next scan.
                allowed--;
                if (cracked == null) cracked = new LongOpenHashSet();
                cracked.add(pos.asLong());
                continue;
            }
            if (VesselBlockTrail.whileBroken(level, pos, owner, () -> level.setBlock(pos, Blocks.AIR.defaultBlockState(),
                    Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS))) {
                TwohRewindJournal.recordBlock(level, pos, TwohConfig.value(TwohConfig.REWIND_JOURNAL_MAX_ENTRIES), owner.getUUID());
                budget.written(level, section);
                allowed--;
                removed++;
                for (Direction direction : Direction.values()) {
                    if (neighbors.size() < MAX_NEIGHBORS) {
                        long neighbor = pos.relative(direction).asLong();
                        if (!seen.contains(neighbor)) {
                            neighbors.add(neighbor);
                        }
                    }
                }
                ripped.accept(pos, state);
            }
        }
        if (cracked != null) {
            for (long pos : cracked) {
                if (neighbors.size() < MAX_NEIGHBORS) neighbors.add(pos);
            }
        }
    }

    private static boolean material(ServerLevel level, BlockPos pos, BlockState state, double limit) {
        if (state.isAir() || state.is(Blocks.BEDROCK) || state.is(Blocks.BARRIER) || state.is(Blocks.END_PORTAL_FRAME)
                || state.is(IMMUNE) || state.is(HISTORY_EXEMPT) || state.hasBlockEntity()
                || !state.getFluidState().isEmpty() || StandProof.protects(state.getBlock().asItem().getDefaultInstance())
                || !ordinary(state.getBlock()) || !state.isCollisionShapeFullBlock(level, pos)) {
            return false;
        }
        float hardness = state.getDestroySpeed(level, pos);
        return Float.isFinite(hardness) && hardness >= 0 && hardness <= limit;
    }

    private static boolean ordinary(Block block) {
        return block.getClass() == Block.class || block == Blocks.GRASS_BLOCK || block == Blocks.MYCELIUM
                || block == Blocks.PODZOL || block == Blocks.SAND || block == Blocks.RED_SAND || block == Blocks.GRAVEL;
    }

    private static boolean safeNeighbors(ServerLevel level, BlockPos pos) {
        for (Direction direction : Direction.values()) {
            BlockState neighbor = loadedState(level, pos.relative(direction));
            if (neighbor == null || direction == Direction.UP && neighbor.getBlock() instanceof FallingBlock) {
                return false;
            }
            Block block = neighbor.getBlock();
            if (!neighbor.isAir() && !ordinary(block) && !(block instanceof LiquidBlock)) {
                // Shape-sensitive, inventory-bearing and unknown neighboring blocks could fall or drop.
                return false;
            }
        }
        return level.getEntitiesOfClass(HangingEntity.class, new AABB(pos).inflate(1)).isEmpty();
    }

    private static boolean visible(ServerLevel level, Vec3 centre, BlockPos pos) {
        if (pos.equals(BlockPos.containing(centre))) {
            return true;
        }
        return BlockGetter.traverseBlocks(centre, Vec3.atCenterOf(pos), pos, (target, cell) -> {
            if (cell.equals(target)) return true;
            BlockState state = loadedState(level, cell);
            return state == null || !state.isAir() ? Boolean.FALSE : null;
        }, target -> false);
    }

    static @Nullable BlockState loadedState(ServerLevel level, BlockPos pos) {
        if (level.isOutsideBuildHeight(pos)) {
            return Blocks.AIR.defaultBlockState();
        }
        LevelChunk chunk = level.getChunkSource().getChunkNow(
                SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
        return chunk == null ? null : chunk.getBlockState(pos);
    }

    /** Emits only one cubical shell cell at a time, with no up-front allocation or sort. */
    private BlockPos next(int limit) {
        if (shell > limit) {
            shell = 0;
            faceOffset = 0;
        }
        if (shell == 0) {
            shell = 1;
            return centreBlock;
        }
        int r = shell;
        int side = 2 * r + 1;
        int inner = side - 2;
        int index = faceOffset++;
        if (faceOffset == 24 * r * r + 2) {
            shell++;
            faceOffset = 0;
        }
        int xy = side * side;
        if (index < 2 * xy) {
            return centreBlock.offset(index < xy ? -r : r, index % xy / side - r, index % side - r);
        }
        index -= 2 * xy;
        int yz = inner * side;
        if (index < 2 * yz) {
            return centreBlock.offset(index % yz / side - r + 1, index < yz ? -r : r, index % side - r);
        }
        index -= 2 * yz;
        int zx = inner * inner;
        return centreBlock.offset(index % zx / inner - r + 1, index % inner - r + 1, index < zx ? -r : r);
    }

    static int slots(long tick, int blocksPerSecond) {
        int i = Math.floorMod(tick, TICKS_PER_SECOND);
        return ((i + 1) * blocksPerSecond + TICKS_PER_SECOND - 1) / TICKS_PER_SECOND
                - (i * blocksPerSecond + TICKS_PER_SECOND - 1) / TICKS_PER_SECOND;
    }

    private record WrittenSection(ServerLevel level, long section) {}

    static final class Budget {
        private final Set<WrittenSection> sections = new HashSet<>();
        private final long tick;
        private long due;
        private int writes;
        private int candidates = MAX_CANDIDATES;
        private int probes = MAX_PROBES;

        Budget(long tick) {
            this.tick = tick;
            this.writes = Math.min(MAX_GLOBAL_WRITES, slots(tick, GLOBAL_WRITE_RATE));
        }

        boolean canProbe() {
            return writes > 0 && candidates > 0 && probes > 0
                    && (candidates > MAX_CANDIDATES / 2 || System.nanoTime() < due);
        }

        void takeCandidate() {
            if (candidates == MAX_CANDIDATES) due = System.nanoTime() + SOFT_PROBE_NANOS;
            candidates--;
        }

        boolean canWrite(ServerLevel level, long section) {
            return writes > 0 && (sections.size() < MAX_SECTIONS || sections.contains(new WrittenSection(level, section)));
        }

        void written(ServerLevel level, long section) {
            writes--;
            sections.add(new WrittenSection(level, section));
        }
    }
}
