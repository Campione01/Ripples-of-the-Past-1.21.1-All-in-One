package rotp.addons.twoh.overwrite.block;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BubbleColumnBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.piston.PistonHeadBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.FormTrials;
import rotp.addons.twoh.overwrite.Looks;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.block.BlockPropertyData.Cell;
import rotp.addons.twoh.overwrite.block.BlockPropertyData.Property;
import rotp.addons.twoh.overwrite.block.BlockPropertyData.Write;
import rotp.addons.twoh.overwrite.conversion.WholeBlock;
import rotp.addons.twoh.overwrite.conversion.WholeBlock.Part;
import rotp.addons.twoh.overwrite.conversion.body.Walkers;
import rotp.addons.twoh.overwrite.undo.BlockHalves;
import rotp.addons.twoh.overwrite.undo.PlacedBlocks;

/**
 * Another block's picture where a block stands; in everything else that stays what it is. A look belongs to its place: it stays
 * when the block there turns into another one and ends when the place is emptied. One that is written over another takes its place.
 * {@link BlockPropertyData} keeps them, {@link ChunkLooks} is what clients know of them. Server side.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class BlockLooks {
    private static final Set<Block> UNPLACEABLE = new HashSet<>();

    /** Every cell that would look like something else. Two are equal when they would write the same. */
    public record Plan(List<Cell> cells) {
        public Plan {
            cells = List.copyOf(cells);
        }

        /** How many things that is. A door, a bed and a double chest are one each. */
        public int things() {
            return BlockPropertyData.things(cells);
        }
    }

    /** @param plan null unless the code is {@link Code#OK} */
    public record Quote(Code code, @Nullable Plan plan) {
        private Quote(Code refusal) {
            this(refusal, null);
        }
    }

    private BlockLooks() {}

    /**
     * What a look would cover. Whoever asks has made sure that he may write there at all; land that is not his is left out here.
     *
     * @param places loaded cells, the one he aims at first
     */
    public static Quote quote(ServerPlayer author, Collection<BlockPos> places, Block look) {
        if (!Looks.isVisible(look.defaultBlockState()) || !FormTrials.makes(author.server, look)) return new Quote(Code.FORM_FORBIDDEN);
        var cells = new ArrayList<Cell>();
        var asked = new HashSet<BlockPos>();
        Code refusal = null;
        for (BlockPos pos : places) {
            if (asked.contains(pos)) continue;
            List<BlockPos> thing = thing(author.serverLevel(), pos);
            asked.addAll(thing);
            Code code = refusal(author, thing, look);
            if (code == Code.OK) cells.addAll(dressed(author, thing, look));
            else if (refusal == null) refusal = code;
        }
        if (!cells.isEmpty()) return new Quote(Code.OK, new Plan(cells));
        return new Quote(refusal == null ? Code.TARGET_LOST : refusal);
    }

    /** The cells of what stands here, its foot or lower half first. A piston's head is another thing than the piston to whoever sees it. */
    private static List<BlockPos> thing(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        BlockPos rest = state.getBlock() instanceof PistonBaseBlock || state.getBlock() instanceof PistonHeadBlock ? null
                : BlockHalves.rest(pos, state);
        if (rest == null || !BlockOverwrites.loaded(level, rest)
                || !BlockHalves.oneThing(pos, state, rest, level.getBlockState(rest))) return List.of(pos);
        return WholeBlock.foot(pos, state).equals(pos) ? List.of(pos, rest) : List.of(rest, pos);
    }

    private static Code refusal(ServerPlayer author, List<BlockPos> thing, Block look) {
        ServerLevel level = author.serverLevel();
        for (BlockPos pos : thing) {
            BlockState state = level.getBlockState(pos);
            if (state.isAir() || state.getBlock() instanceof LiquidBlock || state.getBlock() instanceof BubbleColumnBlock
                    || state.is(Blocks.MOVING_PISTON) || Walkers.settledAt(level, pos) != null) return Code.WRONG_TARGET;
        }
        if (thing.stream().allMatch(pos -> isSeenAs(author, level, pos, look))) return Code.ALREADY_EXISTS;
        return thing.stream().allMatch(pos -> BlockOverwrites.mayWrite(author, pos, level.getBlockState(pos))) ? Code.OK : Code.NO_PERMISSION;
    }

    /** Whether this look would change nothing here, not even for how long. */
    private static boolean isSeenAs(ServerPlayer author, ServerLevel level, BlockPos pos, Block look) {
        Block block = level.getBlockState(pos).getBlock();
        Write now = BlockPropertyData.get(level).at(Property.LOOK, pos, block);
        return now == null ? block == look : now.look() == look && now.end() == 0 && now.author().equals(author.getUUID());
    }

    /** What each cell of this thing would show. */
    private static List<Cell> dressed(ServerPlayer author, List<BlockPos> thing, Block look) {
        ServerLevel level = author.serverLevel();
        BlockPos first = thing.getFirst();
        BlockState shown = shown(author, first, look);
        if (WholeBlock.other(first, shown) == null) {
            return thing.stream().map(pos -> cell(level, pos, shown(author, pos, look), !pos.equals(first))).toList();
        }
        if (thing.size() == 1) return List.of(cell(level, first, foot(author, first, shown), false));
        BlockPos second = thing.getLast();
        for (List<Part> way : PlacedBlocks.layouts(level, first, level.getBlockState(first), shown, author.getDirection()).toList()) {
            if (way.getFirst().pos().equals(first) && way.getLast().pos().equals(second)) {
                return List.of(cell(level, first, way.getFirst().state(), false), cell(level, second, way.getLast().state(), true));
            }
        }
        // A bed in place of a door lies on the ground and nothing is over it; doors in place of a bed stand side by side.
        return List.of(cell(level, first, foot(author, first, shown), false), cell(level, second,
                second.getY() > first.getY() ? Blocks.AIR.defaultBlockState() : foot(author, second, shown), true));
    }

    private static Cell cell(ServerLevel level, BlockPos pos, BlockState shown, boolean second) {
        BlockState real = level.getBlockState(pos);
        return new Cell(pos, real.getBlock(), PlacedBlocks.fitting(shown, real), second);
    }

    /** The first half of a block of two cells, lying where there is room for the other one if it can. */
    private static BlockState foot(ServerPlayer author, BlockPos pos, BlockState shown) {
        ServerLevel level = author.serverLevel();
        var ways = PlacedBlocks.layouts(pos, shown, author.getDirection()).toList();
        return ways.stream().filter(way -> BlockOverwrites.loaded(level, way.getLast().pos())
                && level.getBlockState(way.getLast().pos()).isAir()).findFirst().orElse(ways.getFirst()).getFirst().state();
    }

    /** As he would put it there from where he stands, but turned like the block it lies on where both are put down the same way. */
    private static BlockState shown(ServerPlayer author, BlockPos pos, Block look) {
        BlockState real = author.serverLevel().getBlockState(pos);
        BlockState shown = WholeBlock.withASide(placed(author, pos, look)).trySetValue(BlockStateProperties.CHEST_TYPE, ChestType.SINGLE);
        BlockState alike = placed(author, pos, real.getBlock());
        for (var way : List.copyOf(shown.getProperties())) {
            if (ChunkLooks.isWay(way) && real.hasProperty(way) && alike.getValue(way).equals(shown.getValue(way))) {
                shown = ChunkLooks.with(shown, real, way);
            }
        }
        return shown;
    }

    private static BlockState placed(ServerPlayer author, BlockPos pos, Block block) {
        BlockState state = null;
        try {
            state = block.getStateForPlacement(new InPlace(author, pos, block));
        }
        catch (RuntimeException failure) {
            if (UNPLACEABLE.add(block)) {
                LogUtils.getLogger().warn("{} cannot say how it is put down; it is shown as it is by itself", block, failure);
            }
        }
        return state != null && state.is(block) ? state : block.defaultBlockState()
                .trySetValue(BlockStateProperties.HORIZONTAL_FACING, author.getDirection().getOpposite());
    }

    /** A block put down from above into the very cell in which another one stands. */
    private static final class InPlace extends BlockPlaceContext {
        private InPlace(ServerPlayer author, BlockPos pos, Block block) {
            super(author, InteractionHand.MAIN_HAND, new ItemStack(block), new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
            replaceClicked = true;
        }
    }

    /**
     * Writes what a quote of this moment has planned, all of it or nothing.
     *
     * @param operation the operation of a change of form
     * @param seconds   how long it is seen; 0 = until it is undone
     * @return false if nothing was changed
     */
    public static boolean write(ServerPlayer author, ResourceLocation operation, Plan plan, long soulsPaid, int seconds) {
        ServerLevel level = author.serverLevel();
        for (Cell cell : plan.cells()) {
            if (!BlockOverwrites.loaded(level, cell.pos()) || !level.getBlockState(cell.pos()).is(cell.block())) return false;
        }
        var data = BlockPropertyData.get(level);
        long now = level.getServer().overworld().getGameTime();
        data.discard(Property.LOOK, plan.cells().stream().map(Cell::pos).collect(Collectors.toSet()));
        if (!data.write(new Write(UUID.randomUUID(), author.getUUID(), operation, Property.LOOK, soulsPaid, plan.cells(), now,
                seconds == 0 ? 0 : now + 20L * seconds))) {
            throw new IllegalStateException("The look of " + plan.cells().size() + " cells could not be recorded");
        }
        BlockOverwrites.keepThroughRewinds(level, plan.cells());
        tell(level, data, plan.cells().stream().map(Cell::pos), false);
        return true;
    }

    /**
     * Whoever sees these cells hears of what they look like now.
     *
     * @param later with a change of a block: that is sent in the next tick, and its look must not come before it
     */
    static void tell(ServerLevel level, BlockPropertyData data, Stream<BlockPos> cells, boolean later) {
        int tick = level.getServer().getTickCount() + (later ? 1 : 0);
        cells.mapToLong(ChunkPos::asLong).forEach(chunk -> data.news.putIfAbsent(chunk, tick));
    }

    /** Looks begin or end without being written or undone: by the add-on's switch. */
    public static void refresh(MinecraftServer server) {
        for (ServerLevel level : server.getAllLevels()) {
            var data = BlockPropertyData.get(level);
            tell(level, data, seen(data), false);
        }
    }

    /** The same for a world that went back. */
    static void refresh(ServerLevel level, BlockPropertyData before, BlockPropertyData now) {
        if (before != now) now.news.putAll(before.news);
        tell(level, now, Stream.concat(seen(before), seen(now)), true);
    }

    private static Stream<BlockPos> seen(BlockPropertyData data) {
        return data.records().filter(write -> write.property() == Property.LOOK).flatMap(write -> write.cells().stream()).map(Cell::pos);
    }

    @SubscribeEvent
    public static void tellNews(ServerTickEvent.Post event) {
        int tick = event.getServer().getTickCount();
        for (ServerLevel level : event.getServer().getAllLevels()) {
            var data = BlockPropertyData.get(level);
            data.news.long2IntEntrySet().removeIf(news -> {
                if (news.getIntValue() > tick) return false;
                var chunk = new ChunkPos(news.getLongKey());
                LevelChunk loaded = level.getChunkSource().getChunkNow(chunk.x, chunk.z);
                if (loaded != null) ChunkLooks.show(loaded, now(data, chunk));
                return true;
            });
        }
    }

    @SubscribeEvent
    public static void onChunkLoaded(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getChunk() instanceof LevelChunk chunk)) return;
        var data = BlockPropertyData.get(level);
        if (data.contains(Property.LOOK)) ChunkLooks.load(chunk, now(data, chunk.getPos()));
    }

    private static ChunkLooks now(BlockPropertyData data, ChunkPos chunk) {
        return BlockOverwrites.enforcing() ? ChunkLooks.of(data.looks(chunk.toLong())) : ChunkLooks.NONE;
    }
}
