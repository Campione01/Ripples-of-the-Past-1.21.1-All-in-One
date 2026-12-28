package rotp.addons.madeinheaven.state;

import java.util.IdentityHashMap;
import java.util.Map;

import it.unimi.dsi.fastutil.HashCommon;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.BambooStalkBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.PointedDripstoneBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.WeatheringCopper;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.DripstoneThickness;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.common.DataMapHooks;
import rotp.addons.madeinheaven.AgingConfig;
import rotp.addons.madeinheaven.MadeInHeavenAddon;
import rotp.core.api.time.TimeImmunities;

/** Direct, no-loot changes only. The underlying time field still runs vanilla random ticks. */
final class BlockAging {
    private static final TagKey<Block> IMMUNE = TagKey.create(Registries.BLOCK, MadeInHeavenAddon.id("aging_immune"));
    private static final Direction[] DIRECTIONS = Direction.values();
    // Game time. A rule that keeps a block from being turned back answers for blocks younger than the point.
    private static final long BEFORE_EVERY_BLOCK = -1L;
    // Leaves fall and grass withers only in the last third of the climb, a little after this phase and all of it at the top.
    private static final int LAST_GREEN_PHASE = 20;
    // The part of a crown or a hedge that outlasts the climb. With 0 all leaves fall.
    private static final double LEAVES_LEFT = 0.25D;
    // A leaf of a crown stays only if it also hangs on others that stay: so many times that part has to be meant to stay.
    private static final double MEANT_TO_STAY = 1.7D;
    // How much of a leaf's turn comes from how far out it is, the rest from its place alone.
    private static final double OUTER_FIRST = 0.25D;
    // The square of the withering by which all have had their turn; the rest of the climb is for those not looked at yet.
    private static final double LAST_TURN = 0.8D;
    // Up to this part of the radius round a player everything withers alike, from there to its end less and less.
    private static final double WITHERS_ALIKE = 2.0D / 3.0D;
    private static final Map<Block, Block> FADED = colors();
    private static final Map<Block, Block> STONE = Map.ofEntries(
            Map.entry(Blocks.STONE, Blocks.COBBLESTONE),
            Map.entry(Blocks.COBBLESTONE, Blocks.MOSSY_COBBLESTONE),
            Map.entry(Blocks.STONE_BRICKS, Blocks.CRACKED_STONE_BRICKS),
            Map.entry(Blocks.CRACKED_STONE_BRICKS, Blocks.MOSSY_STONE_BRICKS),
            Map.entry(Blocks.DEEPSLATE, Blocks.COBBLED_DEEPSLATE),
            Map.entry(Blocks.DEEPSLATE_BRICKS, Blocks.CRACKED_DEEPSLATE_BRICKS),
            Map.entry(Blocks.DEEPSLATE_TILES, Blocks.CRACKED_DEEPSLATE_TILES),
            Map.entry(Blocks.NETHER_BRICKS, Blocks.CRACKED_NETHER_BRICKS),
            Map.entry(Blocks.POLISHED_BLACKSTONE_BRICKS, Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS),
            Map.entry(Blocks.STONE_BRICK_SLAB, Blocks.MOSSY_STONE_BRICK_SLAB),
            Map.entry(Blocks.STONE_BRICK_STAIRS, Blocks.MOSSY_STONE_BRICK_STAIRS),
            Map.entry(Blocks.STONE_BRICK_WALL, Blocks.MOSSY_STONE_BRICK_WALL),
            Map.entry(Blocks.COBBLESTONE_SLAB, Blocks.MOSSY_COBBLESTONE_SLAB),
            Map.entry(Blocks.COBBLESTONE_STAIRS, Blocks.MOSSY_COBBLESTONE_STAIRS),
            Map.entry(Blocks.COBBLESTONE_WALL, Blocks.MOSSY_COBBLESTONE_WALL));
    private final BlockPos.MutableBlockPos neighbor = new BlockPos.MutableBlockPos();
    private final ItemAging items;
    private int maxChecks;
    private int maxChanges;
    // 0 while everything still grows, 1 at the top of the climb
    double withering;
    int checks;
    int changes;

    BlockAging(ItemAging items) {
        this.items = items;
    }

    private static Map<Block, Block> colors() {
        Map<Block, Block> colors = new IdentityHashMap<>();
        for (String family : new String[] {"wool", "carpet", "concrete", "concrete_powder",
                "terracotta", "stained_glass", "stained_glass_pane", "candle"}) {
            Block white = BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace("white_" + family));
            for (DyeColor dye : DyeColor.values()) {
                if (dye != DyeColor.WHITE) {
                    colors.put(BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace(
                            dye.getName() + "_" + family)), white);
                }
            }
        }
        return colors;
    }

    /** @param dayTicksPerTick how fast the date runs now: how much withers depends on it */
    void begin(int positions, int writes, long dayTicksPerTick) {
        checks = changes = 0;
        maxChecks = positions;
        maxChanges = writes;
        double green = TimeAccelerationRates.dayTicksPerTick(LAST_GREEN_PHASE);
        withering = Math.clamp(Math.log(dayTicksPerTick / green)
                / Math.log(TimeAccelerationRates.dayTicksPerTick(TimeAccelerationRates.TOP_PHASE) / green), 0.0D, 1.0D);
    }

    boolean available() {
        return checks < maxChecks && changes < maxChanges;
    }

    void examine(ServerLevel level, BlockPos pos, boolean onlyFire) {
        if (available()) {
            examine(level, level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4), pos, onlyFire);
        }
    }

    void examine(ServerLevel level, LevelChunk chunk, BlockPos pos, boolean onlyFire) {
        checks++;
        if (chunk == null) {
            return;
        }
        BlockState state = chunk.getBlockState(pos);
        if (state.isAir() || state.is(IMMUNE) || onlyFire && !WorldAging.fire(state)) {
            return;
        }
        // Updating the shape of a border block must not pull an absent neighbor into memory.
        if (!loadedAround(level, pos, 1)) {
            return;
        }
        Block block = state.getBlock();
        if (state.hasBlockEntity()) {
            BlockEntity entity = chunk.getBlockEntity(pos);
            if (entity instanceof Container inventory) {
                items.container(inventory);
            }
            else if (entity instanceof SignBlockEntity sign && AgingConfig.SIGNS.get() && !spared(level, pos)) {
                erode(sign, true);
                erode(sign, false);
            }
            return;
        }
        if (WorldAging.fire(state) && AgingConfig.FIRE.get()) {
            write(level, pos, Blocks.AIR.defaultBlockState());
        }
        else if (block instanceof CropBlock crop && AgingConfig.CROPS.get()) {
            write(level, pos, crop.getStateForAge(crop.isMaxAge(state) ? 0 : crop.getMaxAge()));
        }
        else if (state.is(Blocks.TORCHFLOWER) && AgingConfig.CROPS.get() && available()
                && read(level, neighbor.setWithOffset(pos, Direction.DOWN)).is(Blocks.FARMLAND)) {
            write(level, pos, Blocks.TORCHFLOWER_CROP.defaultBlockState());
        }
        else if (state.is(Blocks.PITCHER_CROP) && AgingConfig.CROPS.get()) {
            pitcher(level, pos, state);
        }
        else if ((state.is(Blocks.NETHER_WART) || state.is(Blocks.SWEET_BERRY_BUSH) || state.is(Blocks.COCOA))
                && AgingConfig.CROPS.get()) {
            IntegerProperty age = state.is(Blocks.COCOA) ? BlockStateProperties.AGE_2 : BlockStateProperties.AGE_3;
            int full = state.is(Blocks.COCOA) ? 2 : 3;
            write(level, pos, state.setValue(age, state.getValue(age) == full ? 0 : full));
        }
        else if (block instanceof LeavesBlock && AgingConfig.LEAVES.get()) {
            if (falls(level, state, pos)) {
                write(level, pos, state.getFluidState().createLegacyBlock());
            }
        }
        else if ((state.is(Blocks.SHORT_GRASS) || state.is(Blocks.FERN)) && AgingConfig.GRASS.get()) {
            if (withers(level, pos)) {
                write(level, pos, Blocks.AIR.defaultBlockState());
            }
        }
        else if ((state.is(Blocks.TALL_GRASS) || state.is(Blocks.LARGE_FERN)) && AgingConfig.GRASS.get()) {
            if (withers(level, pos) && changes + 2 <= maxChanges && available()) {
                boolean top = state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER;
                if (!read(level, neighbor.setWithOffset(pos, top ? Direction.DOWN : Direction.UP)).is(block)) {
                    return;
                }
                // The matching upper half goes away with the lower half.
                changes++;
                write(level, top ? neighbor : pos, Blocks.AIR.defaultBlockState());
            }
        }
        else if (STONE.containsKey(block) && AgingConfig.STONE.get()) {
            write(level, pos, STONE.get(block).withPropertiesOf(state));
        }
        else if (FADED.containsKey(block) && AgingConfig.DYE.get()) {
            write(level, pos, FADED.get(block).withPropertiesOf(state));
        }
        else if ((state.is(Blocks.REDSTONE_WIRE) || state.is(Blocks.REDSTONE_TORCH)
                || state.is(Blocks.REDSTONE_WALL_TORCH)) && AgingConfig.REDSTONE.get()) {
            // Removal updates the neighbors' neighbors and runs on along up to 15 dust and 8 powered rails.
            if (loadedAround(level, pos, 32)) {
                write(level, pos, Blocks.AIR.defaultBlockState());
            }
        }
        else if (state.is(Blocks.WATER_CAULDRON) && AgingConfig.WATER.get()) {
            int fill = state.getValue(LayeredCauldronBlock.LEVEL);
            write(level, pos, fill == 1 ? Blocks.CAULDRON.defaultBlockState()
                    : state.setValue(LayeredCauldronBlock.LEVEL, fill - 1));
        }
        else if (state.is(Blocks.WATER) && state.getFluidState().isSource() && AgingConfig.WATER.get()
                && smallPool(level, pos)) {
            write(level, pos, Blocks.AIR.defaultBlockState());
        }
        else if (block instanceof WeatheringCopper && AgingConfig.COPPER.get()) {
            Block next = DataMapHooks.getNextOxidizedStage(block);
            if (next != null) {
                if (block instanceof DoorBlock) {
                    if (changes + 2 > maxChanges || !available()) {
                        return;
                    }
                    changes++;
                    checks++;
                }
                write(level, pos, next.withPropertiesOf(state));
            }
        }
        else if (state.is(Blocks.POINTED_DRIPSTONE) && AgingConfig.DRIPSTONE.get()) {
            dripstone(level, pos, state);
        }
        else if (AgingConfig.GROWTH.get()) {
            grow(level, pos, state);
        }
    }

    /** How much withers at this place, 0 to 1: as the climb has come near a player, softly down to nothing at the radius's end. */
    private double witheringAt(ServerLevel level, BlockPos pos) {
        if (withering <= 0.0D) {
            return 0.0D;
        }
        double nearest = Double.MAX_VALUE;
        for (ServerPlayer player : level.players()) {
            nearest = Math.min(nearest, pos.distToCenterSqr(player.position()));
        }
        double end = AgingConfig.radius() + 1.0D;
        return withering * Math.clamp((end - Math.sqrt(nearest)) / (end * (1.0D - WITHERS_ALIKE)), 0.0D, 1.0D);
    }

    /**
     * Whether this leaf has gone by now. Its place decides when, and whether it goes at all, so that nothing has to be kept of
     * it: holes come everywhere in a crown, only a little sooner further out, and what is left at the top hangs loosely on the
     * wood. A leaf that has lost its wood goes at once, or the game would let it decay with its loot. Leaves that somebody has
     * set go by their place alone.
     */
    private boolean falls(ServerLevel level, BlockState state, BlockPos pos) {
        double withering = witheringAt(level, pos);
        double gone = Math.min(1.0D, withering * withering / LAST_TURN);
        double turn = (place(pos) & 0xFFFF) / 65536.0D;
        int distance = distanceFromWood(state);
        if (distance == 0) {
            return turn < gone && !meantToStay(pos, LEAVES_LEFT);
        }
        if (distance == LeavesBlock.DECAY_DISTANCE) {
            return gone > 0.0D;
        }
        return Mth.lerp(OUTER_FIRST, turn, Math.max(0.0D, (4 - distance) / 3.0D)) < gone && !hangsOn(level, pos, distance);
    }

    /** How far a leaf of a crown is from its wood, 0 for one that somebody has set or that does not count it. */
    private static int distanceFromWood(BlockState state) {
        return state.hasProperty(LeavesBlock.DISTANCE)
                && !(state.hasProperty(LeavesBlock.PERSISTENT) && state.getValue(LeavesBlock.PERSISTENT))
                ? state.getValue(LeavesBlock.DISTANCE) : 0;
    }

    // The game's own seed of a place goes up in even steps within a column, and whole strips of a crown would share their lot.
    private static long place(BlockPos pos) {
        return HashCommon.murmurHash3(pos.asLong());
    }

    // other bits of the place than those that decide its turn
    private static boolean meantToStay(BlockPos pos, double part) {
        return (place(pos) >>> 16 & 0xFFFF) / 65536.0D < part;
    }

    /**
     * Whether the leaf outlasts the climb: it is meant to, and so is one beside it that is nearer to the wood, and so on. One
     * right on top of a trunk always does, or the cut wood would show.
     */
    private static boolean hangsOn(ServerLevel level, BlockPos pos, int distance) {
        if (LEAVES_LEFT > 0.0D && distance == 1 && uncounted(level, pos.below()).is(BlockTags.LOGS)) {
            return true;
        }
        if (!meantToStay(pos, LEAVES_LEFT * MEANT_TO_STAY)) {
            return false;
        }
        if (distance == 1) {
            return true;
        }
        for (Direction direction : DIRECTIONS) {
            BlockPos beside = pos.relative(direction);
            if (distanceFromWood(uncounted(level, beside)) == distance - 1 && hangsOn(level, beside, distance - 1)) {
                return true;
            }
        }
        return false;
    }

    // Crowns are looked at again and again: counted, these reads would take the turn of everything else that ages.
    private static BlockState uncounted(ServerLevel level, BlockPos pos) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        return chunk == null ? Blocks.BARRIER.defaultBlockState() : chunk.getBlockState(pos);
    }

    private boolean withers(ServerLevel level, BlockPos pos) {
        double here = witheringAt(level, pos);
        return level.random.nextDouble() < here * here;
    }

    private static boolean loadedAround(ServerLevel level, BlockPos pos, int reach) {
        for (int cx = (pos.getX() - reach) >> 4; cx <= (pos.getX() + reach) >> 4; cx++) {
            for (int cz = (pos.getZ() - reach) >> 4; cz <= (pos.getZ() + reach) >> 4; cz++) {
                if (level.getChunkSource().getChunkNow(cx, cz) == null) {
                    return false;
                }
            }
        }
        return true;
    }

    private BlockState read(ServerLevel level, BlockPos pos) {
        checks++;
        LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        return chunk == null ? Blocks.BARRIER.defaultBlockState() : chunk.getBlockState(pos);
    }

    /** A block that no power may turn back, however far, does not weather either. */
    private static boolean spared(ServerLevel level, BlockPos pos) {
        return TimeImmunities.exemptFromRewind(level, pos.immutable(), BEFORE_EVERY_BLOCK);
    }

    private void write(ServerLevel level, BlockPos pos, BlockState next) {
        if (spared(level, pos)) {
            return;
        }
        changes++;
        level.setBlock(pos.immutable(), next, Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
    }

    // Only one- and two-cell pools can dry. An unknown border, flowing or waterlogged
    // neighbor, or contact with a larger body keeps the source intact.
    private boolean smallPool(ServerLevel level, BlockPos pos) {
        Direction other = null;
        for (Direction direction : DIRECTIONS) {
            if (!available()) {
                return false;
            }
            BlockState adjacent = read(level, neighbor.setWithOffset(pos, direction));
            if (adjacent.is(Blocks.BARRIER)) {
                return false;
            }
            if (!adjacent.getFluidState().isEmpty()) {
                if (other != null || !adjacent.is(Blocks.WATER) || !adjacent.getFluidState().isSource()) {
                    return false;
                }
                other = direction;
            }
        }
        if (other != null) {
            for (Direction direction : DIRECTIONS) {
                if (direction != other.getOpposite()) {
                    if (!available()) {
                        return false;
                    }
                    BlockState adjacent = read(level, neighbor.setWithOffset(pos, other).move(direction));
                    if (adjacent.is(Blocks.BARRIER) || !adjacent.getFluidState().isEmpty()) {
                        return false;
                    }
                }
            }
        }
        var biome = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4)
                .getNoiseBiome(pos.getX() >> 2, pos.getY() >> 2, pos.getZ() >> 2);
        return !biome.is(BiomeTags.IS_OCEAN) && !biome.is(BiomeTags.IS_RIVER);
    }

    private void pitcher(ServerLevel level, BlockPos pos, BlockState state) {
        if (!available() || changes + 2 > maxChanges) {
            return;
        }
        boolean top = state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER;
        BlockState other = read(level, neighbor.setWithOffset(pos, top ? Direction.DOWN : Direction.UP));
        if (other.is(IMMUNE) || !(other.is(Blocks.PITCHER_CROP) || !top && other.isAir())) {
            return;
        }
        BlockPos base = top ? neighbor : pos;
        BlockPos upper = top ? pos : neighbor;
        BlockState seed = Blocks.PITCHER_CROP.defaultBlockState();
        if (state.getValue(BlockStateProperties.AGE_4) == 4) {
            write(level, base, seed);
            write(level, upper, Blocks.AIR.defaultBlockState());
        }
        else {
            BlockState ripe = seed.setValue(BlockStateProperties.AGE_4, 4);
            write(level, base, ripe);
            write(level, upper, ripe.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER));
        }
    }

    private void grow(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.getBlock() instanceof SaplingBlock && state.getValue(SaplingBlock.STAGE) == 0) {
            // Leave tree placement to the field's vanilla tick. A tree can exceed our entire write allowance.
            write(level, pos, state.setValue(SaplingBlock.STAGE, 1));
            return;
        }
        if (!available() || !(state.is(Blocks.SUGAR_CANE) || state.is(Blocks.BAMBOO) || state.is(Blocks.KELP))) {
            return;
        }
        BlockState above = read(level, neighbor.setWithOffset(pos, Direction.UP));
        if (above.is(IMMUNE)) {
            return;
        }
        if (state.is(Blocks.KELP)) {
            int age = state.getValue(BlockStateProperties.AGE_25);
            if (age < 25 && above.is(Blocks.WATER) && above.getFluidState().isSource() && changes + 2 <= maxChanges) {
                changes++;
                write(level, neighbor, state.setValue(BlockStateProperties.AGE_25, age + 1));
            }
            return;
        }
        if (!above.isAir()) {
            return;
        }
        boolean cane = state.is(Blocks.SUGAR_CANE);
        int max = cane ? 3 : 16;
        if (!cane && state.getValue(BambooStalkBlock.STAGE) != 0) {
            return;
        }
        for (int depth = 1; depth < max && available(); depth++) {
            if (!read(level, neighbor.setWithOffset(pos, 0, -depth, 0)).is(state.getBlock())) {
                write(level, neighbor.setWithOffset(pos, Direction.UP), state.getBlock().defaultBlockState());
                return;
            }
        }
    }

    private void dripstone(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.getValue(PointedDripstoneBlock.TIP_DIRECTION) != Direction.DOWN
                || state.getValue(PointedDripstoneBlock.THICKNESS) != DripstoneThickness.TIP
                || changes + 2 > maxChanges || !available()) {
            return;
        }
        BlockState support = read(level, neighbor.setWithOffset(pos, Direction.UP));
        if (support.is(Blocks.POINTED_DRIPSTONE)) {
            if (spared(level, pos)) {
                return;
            }
            changes += 2;
            FallingBlockEntity falling = FallingBlockEntity.fall(level, pos.immutable(), state);
            falling.dropItem = false;
            falling.disableDrop();
        }
        else if (available() && read(level, neighbor.setWithOffset(pos, Direction.DOWN)).isAir()
                && !level.isOutsideBuildHeight(neighbor)) {
            changes++;
            // the tip's water stays where it is: a dry stone grows below
            write(level, neighbor, state.setValue(BlockStateProperties.WATERLOGGED, false));
        }
    }

    private void erode(SignBlockEntity sign, boolean front) {
        if (changes >= maxChanges) {
            return;
        }
        SignText text = sign.getText(front);
        for (int line = SignText.LINES - 1; line >= 0; line--) {
            Component original = text.getMessage(line, false);
            Component filtered = text.getMessage(line, true);
            Component next = shorter(original);
            Component nextFiltered = original == filtered ? next : shorter(filtered);
            if (next != original || nextFiltered != filtered) {
                sign.setText(text.setMessage(line, next, nextFiltered), front);
                changes++;
                return;
            }
        }
    }

    private static Component shorter(Component message) {
        String value = message.getString();
        if (value.isEmpty()) {
            return message;
        }
        int end = value.offsetByCodePoints(value.length(), -1);
        return end == 0 ? Component.empty() : Component.literal(value.substring(0, end)).withStyle(message.getStyle());
    }
}
