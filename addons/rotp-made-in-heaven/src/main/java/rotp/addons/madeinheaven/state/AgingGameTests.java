package rotp.addons.madeinheaven.state;

import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.IntStream;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.vehicle.MinecartChest;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.component.Unbreakable;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.PointedDripstoneBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.madeinheaven.AgingConfig;
import rotp.addons.madeinheaven.MadeInHeavenAddon;
import rotp.addons.madeinheaven.gametest.LightSpeedDashGameTests;
import rotp.addons.madeinheaven.network.TimeAccelerationStatePayload;
import rotp.addons.madeinheaven.state.MadeInHeavenUniverseGameTests.Scene;
import rotp.core.api.time.TimeImmunities;
import rotp.core.init.ModItems;

@GameTestHolder(LightSpeedDashGameTests.NAMESPACE)
@PrefixGameTestTemplate(false)
public final class AgingGameTests {
    private static final String NS = LightSpeedDashGameTests.NAMESPACE;
    private static final long DAY = 24_000L;
    private static final long PEAK = TimeAccelerationRates.dayTicksPerTick(TimeAccelerationRates.TOP_PHASE);

    // where a player stands beside the plot, so that what withers withers there
    private static final Vec3 NEAR = new Vec3(1.5D, 2.0D, 1.5D);

    // a block a rule keeps, as if written at game time 0
    private static BlockPos writtenBlock;
    private static boolean writtenRuleRegistered;

    private AgingGameTests() {}

    private static final class Plot {
        final ServerLevel level;
        final BlockPos pos;
        final BlockAging sampler = new BlockAging(new ItemAging());

        Plot(GameTestHelper helper) {
            level = helper.getLevel();
            pos = helper.absolutePos(new BlockPos(3, 2, 3));
            sampler.begin(128, 64, PEAK);
        }

        void put(BlockState block) {
            level.setBlock(pos, block, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }

        BlockState age() {
            sampler.examine(level, pos, false);
            return level.getBlockState(pos);
        }
    }

    private static TimeAccelerationState climb(Scene scene, ServerPlayer owner) {
        TimeAccelerationState state = MadeInHeavenAddon.accelerationState(scene.level);
        state.beginMergedClimb(owner.getUUID());
        state.ownDayTime(scene.level.getDayTime());
        state.advance(31);
        return state;
    }

    private static <T> void with(ModConfigSpec.ConfigValue<T> setting, T value, Runnable body) {
        T before = setting.get();
        setting.set(value);
        try {
            body.run();
        }
        finally {
            setting.set(before);
        }
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihAgingDayRateClimbs")
    public static void dayRateClimbs(GameTestHelper helper) {
        long last = 1;
        for (int phase = 1; phase <= 31; phase++) {
            int rate = TimeAccelerationRates.dayTicksPerTick(phase);
            helper.assertTrue(rate > last, "The day clock must climb every phase");
            last = rate;
        }
        helper.assertTrue(last >= 72_000, "The peak must cover a day per frame at 60 fps");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihAgingDayRateDrivesWorld")
    public static void dayRateDrivesWorld(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            TimeAccelerationState state = climb(scene, scene.madeInHeaven("mih-day"));
            long before = scene.level.getDayTime();
            scene.level.setDayTime(before + 1);
            TimeAccelerationService.tick(scene.server);
            helper.assertTrue(scene.level.getDayTime() == before + state.dayTicksPerTick(),
                    "The real date must include vanilla's step exactly once");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihAgingDayRateReachesClient")
    public static void dayRateReachesClient(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            TimeAccelerationState state = climb(scene, scene.madeInHeaven("mih-clock"));
            RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), scene.server.registryAccess());
            try {
                TimeAccelerationStatePayload.STREAM_CODEC.encode(buf, TimeAccelerationStatePayload.from(state));
                var snapshot = TimeAccelerationStatePayload.STREAM_CODEC.decode(buf);
                helper.assertTrue(snapshot.dayTicksPerTick() == TimeAccelerationRates.dayTicksPerTick(31)
                        && snapshot.climb().skyRate() == snapshot.dayTicksPerTick(), "Clock rate lost on the wire");
            }
            finally {
                buf.release();
            }
            state.pause(scene.server.getTickCount());
            helper.assertTrue(TimeAccelerationStatePayload.from(state).dayTicksPerTick() == 1L, "Pause kept a racing clock");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihAgingBlockBudgetStopsWork")
    public static void blockBudgetStopsWork(GameTestHelper helper) {
        Plot plot = new Plot(helper);
        plot.put(Blocks.WATER.defaultBlockState());
        plot.sampler.begin(3, 10, PEAK);
        helper.assertTrue(plot.age().is(Blocks.WATER) && plot.sampler.checks == 3, "Neighbor checks exceeded the budget");
        plot.put(Blocks.STONE.defaultBlockState());
        plot.sampler.begin(10, 1, PEAK);
        plot.age();
        plot.age();
        helper.assertTrue(plot.sampler.changes == 1 && plot.sampler.checks == 1, "Block work continued after the write cap");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihAgingPlacedFireGoesOut")
    public static void placedFireGoesOut(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer owner = scene.madeInHeaven("mih-fire");
            TimeAccelerationState state = climb(scene, owner);
            Plot plot = new Plot(helper);
            for (Block fire : List.of(Blocks.FIRE, Blocks.SOUL_FIRE)) {
                plot.level.setBlockAndUpdate(plot.pos.below(), Blocks.SOUL_SOIL.defaultBlockState());
                BlockSnapshot snapshot = BlockSnapshot.create(plot.level.dimension(), plot.level, plot.pos);
                plot.put(fire.defaultBlockState());
                WorldAging.placed(new BlockEvent.EntityPlaceEvent(snapshot, Blocks.SOUL_SOIL.defaultBlockState(), owner));
                state.aging.tick(scene.server, state, 257);
                helper.assertTrue(plot.level.getBlockState(plot.pos).isAir(), "New fire survived the placement tick");
            }
        }
        helper.succeed();
    }

    // Two fires placed in one tick early in the climb, on a budget of one change: the second goes out a tick later.
    @GameTest(template = "empty", templateNamespace = NS, batch = "mihAgingFiresPastTheBudgetWait")
    public static void firesPastTheBudgetWaitTheirTurn(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer owner = scene.madeInHeaven("mih-fires");
            TimeAccelerationState state = climb(scene, owner);
            ServerLevel level = helper.getLevel();
            List<BlockPos> fires = List.of(helper.absolutePos(new BlockPos(1, 2, 1)), helper.absolutePos(new BlockPos(4, 2, 4)));
            for (BlockPos pos : fires) {
                level.setBlockAndUpdate(pos.below(), Blocks.SOUL_SOIL.defaultBlockState());
                BlockSnapshot snapshot = BlockSnapshot.create(level.dimension(), level, pos);
                level.setBlock(pos, Blocks.SOUL_FIRE.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                WorldAging.placed(new BlockEvent.EntityPlaceEvent(snapshot, Blocks.SOUL_SOIL.defaultBlockState(), owner));
            }
            state.aging.tick(scene.server, state, 1);
            long out = fires.stream().filter(pos -> level.getBlockState(pos).isAir()).count();
            helper.assertTrue(out == 1, "Fixture: the first tick's budget did not put out exactly one fire: " + out);
            state.aging.tick(scene.server, state, 1);
            helper.assertTrue(fires.stream().allMatch(pos -> level.getBlockState(pos).isAir()),
                    "A fire placed past the tick's budget was forgotten");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihAgingCropsRipenThenRot")
    public static void cropsRipenThenRot(GameTestHelper helper) {
        Plot plot = new Plot(helper);
        plot.level.setBlockAndUpdate(plot.pos.below(), Blocks.FARMLAND.defaultBlockState());
        plot.put(Blocks.WHEAT.defaultBlockState());
        helper.assertTrue(plot.age().getValue(BlockStateProperties.AGE_7) == 7
                && plot.age().getValue(BlockStateProperties.AGE_7) == 0, "Wheat did not ripen and return to seed");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihAgingPlantGrowthAdvances")
    public static void plantGrowthAdvances(GameTestHelper helper) {
        Plot plot = new Plot(helper);
        plot.level.setBlockAndUpdate(plot.pos.below(), Blocks.DIRT.defaultBlockState());
        plot.put(Blocks.OAK_SAPLING.defaultBlockState());
        helper.assertTrue(plot.age().getValue(SaplingBlock.STAGE) == 1, "Sapling stayed young");
        for (Block plant : List.of(Blocks.SUGAR_CANE, Blocks.BAMBOO, Blocks.KELP)) {
            plot.level.setBlockAndUpdate(plot.pos.above(), (plant == Blocks.KELP ? Blocks.WATER : Blocks.AIR).defaultBlockState());
            plot.put(plant.defaultBlockState());
            plot.age();
            helper.assertTrue(plot.level.getBlockState(plot.pos.above()).is(plant), "Plant did not grow " + plant);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihAgingLeavesFallWithoutLoot")
    public static void leavesFallWithoutLoot(GameTestHelper helper) {
        Plot plot = new Plot(helper);
        try (Scene scene = new Scene(helper)) {
            scene.player("mih-leaves", NEAR, true);
            plot.put(Blocks.OAK_LEAVES.defaultBlockState());
            helper.assertTrue(plot.age().isAir() && plot.level.getEntitiesOfClass(ItemEntity.class, new AABB(plot.pos)).isEmpty(),
                    "Leaves remained or dropped loot");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihAgingGrassWithers")
    public static void grassWithers(GameTestHelper helper) {
        Plot plot = new Plot(helper);
        try (Scene scene = new Scene(helper)) {
            scene.player("mih-grass", NEAR, true);
            plot.level.setBlockAndUpdate(plot.pos.below(), Blocks.DIRT.defaultBlockState());
            for (Block plant : List.of(Blocks.FERN, Blocks.SHORT_GRASS, Blocks.LARGE_FERN, Blocks.TALL_GRASS)) {
                plot.put(plant.defaultBlockState());
                if (plant == Blocks.TALL_GRASS || plant == Blocks.LARGE_FERN) {
                    plot.level.setBlockAndUpdate(plot.pos.above(),
                            plant.defaultBlockState().cycle(BlockStateProperties.DOUBLE_BLOCK_HALF));
                }
                helper.assertTrue(plot.age().isAir() && plot.level.isEmptyBlock(plot.pos.above())
                        && plot.level.getEntitiesOfClass(ItemEntity.class, new AABB(plot.pos).inflate(1.0D)).isEmpty(),
                        plant + " did not wither away without loot");
            }
        }
        helper.succeed();
    }

    // The climb up to its last third: woods and meadows stay green.
    @GameTest(template = "empty", templateNamespace = NS, batch = "mihAgingGreenUntilTheEnd")
    public static void greenUntilTheFastEnd(GameTestHelper helper) {
        Plot plot = new Plot(helper);
        try (Scene scene = new Scene(helper)) {
            scene.player("mih-green", NEAR, true);
            for (int phase : new int[] {1, 10, 20}) {
                long rate = TimeAccelerationRates.dayTicksPerTick(phase);
                plot.level.setBlockAndUpdate(plot.pos.below(), Blocks.GRASS_BLOCK.defaultBlockState());
                for (Block plant : List.of(Blocks.OAK_LEAVES, Blocks.SHORT_GRASS)) {
                    plot.put(plant.defaultBlockState());
                    plot.sampler.begin(2048, 64, rate);
                    for (int i = 0; i < 200; i++) {
                        helper.assertTrue(plot.age().is(plant), plant + " withered in phase " + phase);
                    }
                }
            }
            plot.put(Blocks.AIR.defaultBlockState());
            plot.level.setBlock(plot.pos.below(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
        helper.succeed();
    }

    private static List<BlockPos> crown(Plot plot) {
        return BlockPos.betweenClosedStream(plot.pos.offset(-2, 0, -2), plot.pos.offset(2, 2, 2)).map(BlockPos::immutable).toList();
    }

    private static int away(Plot plot, BlockPos pos) {
        return Math.abs(pos.getX() - plot.pos.getX()) + Math.abs(pos.getZ() - plot.pos.getZ());
    }

    /** Each place of the crown looked at once in this phase. How many leaves are left then at 1, 2 and more blocks from the wood. */
    private static int[] leavesLeft(Plot plot, int phase) {
        int[] left = new int[3];
        for (BlockPos pos : crown(plot)) {
            plot.sampler.begin(1, 1, TimeAccelerationRates.dayTicksPerTick(phase));
            plot.sampler.examine(plot.level, pos, false);
            if (plot.level.getBlockState(pos).is(Blocks.OAK_LEAVES)) {
                left[Math.clamp(away(plot, pos), 1, 3) - 1]++;
            }
        }
        return left;
    }

    private static void putCrown(Plot plot) {
        for (BlockPos pos : crown(plot)) {
            int away = away(plot, pos);
            plot.level.setBlock(pos, away == 0 ? Blocks.OAK_LOG.defaultBlockState()
                    : Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, away),
                    Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
    }

    private static void clear(Plot plot) {
        crown(plot).forEach(pos -> plot.level.setBlock(pos, Blocks.AIR.defaultBlockState(),
                Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
    }

    // On the way up holes come everywhere in a crown. At the top a loose part of it hangs on the wood, and a part of a hedge is left.
    @GameTest(template = "empty", templateNamespace = NS, batch = "mihAgingCrownsThinOut")
    public static void crownsGetHolesAndAPartHangsOnAtTheTop(GameTestHelper helper) {
        Plot plot = new Plot(helper);
        try (Scene scene = new Scene(helper)) {
            scene.player("mih-crown", NEAR, true);
            putCrown(plot);
            int[] placed = leavesLeft(plot, 1);
            int[] half = leavesLeft(plot, 27);
            helper.assertTrue(half[0] > 0 && half[1] > 0 && half[1] < placed[1] && half[2] > 0 && half[2] < placed[2],
                    "In phase 27, of " + Arrays.toString(placed) + " leaves, nearest first, there are " + Arrays.toString(half));
            int[] top = leavesLeft(plot, TimeAccelerationRates.TOP_PHASE);
            helper.assertTrue(top[0] > 0 && top[0] < placed[0] && top[1] > 0 && Arrays.stream(top).sum() < Arrays.stream(placed).sum() / 2,
                    "At the top, of " + Arrays.toString(placed) + " leaves, nearest first, there are " + Arrays.toString(top));
            for (BlockPos pos : crown(plot)) {
                if (plot.level.getBlockState(pos).is(Blocks.OAK_LEAVES)) {
                    helper.assertTrue(Arrays.stream(Direction.values()).map(pos::relative).anyMatch(
                            beside -> away(plot, beside) < away(plot, pos) && !plot.level.isEmptyBlock(beside)),
                            "The leaf at " + pos + " hangs on nothing");
                }
            }
            crown(plot).forEach(pos -> plot.level.setBlock(pos, Blocks.OAK_LEAVES.defaultBlockState()
                    .setValue(LeavesBlock.PERSISTENT, true), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
            int hedge = Arrays.stream(leavesLeft(plot, TimeAccelerationRates.TOP_PHASE)).sum();
            helper.assertTrue(hedge > 0 && hedge < crown(plot).size() / 2, "Of a hedge of " + crown(plot).size() + " leaves "
                    + hedge + " are left at the top");
            // 25 trunks, each with one leaf right on top of it
            crown(plot).forEach(pos -> plot.level.setBlock(pos, pos.getY() == plot.pos.getY() ? Blocks.OAK_LOG.defaultBlockState()
                    : pos.getY() > plot.pos.getY() + 1 ? Blocks.AIR.defaultBlockState()
                    : Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, 1),
                    Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
            int covered = Arrays.stream(leavesLeft(plot, TimeAccelerationRates.TOP_PHASE)).sum();
            helper.assertTrue(covered == 25, "Of 25 trunks " + covered + " are still covered at the top");
        }
        finally {
            clear(plot);
        }
        helper.succeed();
    }

    // From two thirds of the radius round the player on less and less withers, at its end nothing.
    @GameTest(template = "empty", templateNamespace = NS, batch = "mihAgingWoodsThinOutTowardsTheGreen")
    public static void lessWithersTowardsTheEndOfTheRadius(GameTestHelper helper) {
        Plot plot = new Plot(helper);
        try (Scene scene = new Scene(helper)) {
            ServerPlayer player = scene.player("mih-edge", NEAR, true);
            int radius = AgingConfig.radius();
            int[] left = new int[4];
            for (int i = 0; i < left.length; i++) {
                double blocks = radius * new double[] {0.25D, 0.8D, 0.9D, 1.2D}[i];
                player.moveTo(plot.pos.getX() + 0.5D, plot.pos.getY() + 1.5D + blocks, plot.pos.getZ() + 0.5D);
                putCrown(plot);
                left[i] = Arrays.stream(leavesLeft(plot, TimeAccelerationRates.TOP_PHASE)).sum();
            }
            putCrown(plot);
            int all = Arrays.stream(leavesLeft(plot, 1)).sum();
            helper.assertTrue(left[0] < left[1] && left[1] < left[2] && left[2] < left[3] && left[3] == all,
                    "Of " + all + " leaves there are left, further and further from the player: " + Arrays.toString(left));
        }
        finally {
            clear(plot);
        }
        helper.succeed();
    }

    // The same through the climb's own step of the world: nothing at a low phase, at the top only leaves that hang on the wood.
    @GameTest(template = "empty", templateNamespace = NS, batch = "mihAgingWoodsThroughTheClimb")
    public static void theClimbBaresWoodsOnlyAtItsEnd(GameTestHelper helper) {
        List<BlockPos> leaves = BlockPos.betweenClosedStream(new BlockPos(1, 5, 1), new BlockPos(5, 6, 5))
                .map(pos -> helper.absolutePos(pos.immutable())).toList();
        int atWood = helper.absolutePos(new BlockPos(1, 5, 1)).getX();
        List<BlockPos> grass = BlockPos.betweenClosedStream(new BlockPos(0, 2, 6), new BlockPos(6, 2, 6))
                .map(pos -> helper.absolutePos(pos.immutable())).toList();
        ServerLevel level = helper.getLevel();
        int still = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
        try (Scene scene = new Scene(helper)) {
            TimeAccelerationState state = climb(scene, scene.madeInHeaven("mih-woods"));
            leaves.forEach(pos -> level.setBlock(pos, Blocks.OAK_LEAVES.defaultBlockState()
                    .setValue(LeavesBlock.DISTANCE, pos.getX() == atWood ? 1 : 2), still));
            grass.forEach(pos -> {
                level.setBlock(pos.below(), Blocks.GRASS_BLOCK.defaultBlockState(), still);
                level.setBlock(pos, Blocks.SHORT_GRASS.defaultBlockState(), still);
            });
            for (int tick = 0; tick < 600; tick++) {
                state.aging.tick(scene.server, state, TimeAccelerationRates.dayTicksPerTick(10));
            }
            helper.assertTrue(leaves.stream().allMatch(pos -> level.getBlockState(pos).is(Blocks.OAK_LEAVES))
                    && grass.stream().allMatch(pos -> level.getBlockState(pos).is(Blocks.SHORT_GRASS)), "The climb withered at phase 10");
            // the leaves of a crown share the looks between its layers
            for (int tick = 0; tick < 1200; tick++) {
                state.aging.tick(scene.server, state, PEAK);
            }
            List<BlockPos> green = leaves.stream().filter(pos -> level.getBlockState(pos).is(Blocks.OAK_LEAVES)).toList();
            long gone = grass.stream().filter(level::isEmptyBlock).count();
            boolean hanging = green.stream().allMatch(
                    pos -> pos.getX() == atWood || pos.getX() == atWood + 1 && green.contains(pos.west()));
            helper.assertTrue(!green.isEmpty() && hanging && gone > grass.size() / 2,
                    "At the top these leaves are left: " + green + ", and " + gone + " of " + grass.size() + " plants are gone");
        }
        finally {
            leaves.forEach(pos -> level.setBlock(pos, Blocks.AIR.defaultBlockState(), still));
            grass.forEach(pos -> {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), still);
                level.setBlock(pos.below(), Blocks.AIR.defaultBlockState(), still);
            });
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihAgingStoneWeathers")
    public static void stoneWeathers(GameTestHelper helper) {
        Plot plot = new Plot(helper);
        plot.put(Blocks.STONE.defaultBlockState());
        helper.assertTrue(plot.age().is(Blocks.COBBLESTONE) && plot.age().is(Blocks.MOSSY_COBBLESTONE), "Stone chain broke");
        plot.put(Blocks.STONE_BRICKS.defaultBlockState());
        helper.assertTrue(plot.age().is(Blocks.CRACKED_STONE_BRICKS) && plot.age().is(Blocks.MOSSY_STONE_BRICKS),
                "Brick chain broke");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihAgingDyesFade")
    public static void dyesFade(GameTestHelper helper) {
        Plot plot = new Plot(helper);
        plot.level.setBlockAndUpdate(plot.pos.below(), Blocks.DIRT.defaultBlockState());
        Block[] colors = {Blocks.RED_WOOL, Blocks.RED_CARPET, Blocks.RED_CONCRETE, Blocks.RED_CONCRETE_POWDER,
                Blocks.RED_TERRACOTTA, Blocks.RED_STAINED_GLASS, Blocks.RED_STAINED_GLASS_PANE};
        Block[] white = {Blocks.WHITE_WOOL, Blocks.WHITE_CARPET, Blocks.WHITE_CONCRETE, Blocks.WHITE_CONCRETE_POWDER,
                Blocks.WHITE_TERRACOTTA, Blocks.WHITE_STAINED_GLASS, Blocks.WHITE_STAINED_GLASS_PANE};
        for (int i = 0; i < colors.length; i++) {
            plot.put(colors[i].defaultBlockState());
            helper.assertTrue(plot.age().is(white[i]), "Dye did not fade on " + colors[i]);
        }
        plot.put(Blocks.RED_CANDLE.defaultBlockState().setValue(CandleBlock.CANDLES, 3));
        BlockState candle = plot.age();
        helper.assertTrue(candle.is(Blocks.WHITE_CANDLE) && candle.getValue(CandleBlock.CANDLES) == 3, "Lost candle count");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihAgingSignsLoseCharacters")
    public static void signsLoseCharacters(GameTestHelper helper) {
        Plot plot = new Plot(helper);
        for (Block type : List.of(Blocks.OAK_SIGN, Blocks.OAK_HANGING_SIGN)) {
            plot.put(type.defaultBlockState());
            SignBlockEntity sign = (SignBlockEntity) plot.level.getBlockEntity(plot.pos);
            for (boolean front : new boolean[] {true, false}) {
                sign.setText(sign.getText(front).setMessage(0, Component.literal("A\uD83C\uDF19"), Component.literal("AB")), front);
            }
            plot.age();
            helper.assertTrue(sign.getFrontText().getMessage(0, false).getString().equals("A")
                    && sign.getBackText().getMessage(0, true).getString().equals("A"), "Sign lost the wrong character");
            plot.age();
            helper.assertTrue(sign.getBackText().getMessage(0, false).getString().isEmpty(), "Back of sign was not erased");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihAgingRedstoneWearsOut")
    public static void redstoneWearsOut(GameTestHelper helper) {
        Plot plot = new Plot(helper);
        plot.level.setBlockAndUpdate(plot.pos.below(), Blocks.STONE.defaultBlockState());
        for (Block block : List.of(Blocks.REDSTONE_WIRE, Blocks.REDSTONE_TORCH, Blocks.REDSTONE_WALL_TORCH)) {
            plot.put(block.defaultBlockState());
            helper.assertTrue(plot.age().isAir(), "Redstone did not wear away");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihAgingCauldronsDry")
    public static void cauldronsDry(GameTestHelper helper) {
        Plot plot = new Plot(helper);
        plot.put(Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 2));
        helper.assertTrue(plot.age().getValue(LayeredCauldronBlock.LEVEL) == 1 && plot.age().is(Blocks.CAULDRON),
                "Cauldron failed to dry one level at a time");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihAgingOnlySmallPoolsDry")
    public static void onlySmallPoolsDry(GameTestHelper helper) {
        Plot plot = new Plot(helper);
        plot.put(Blocks.WATER.defaultBlockState());
        helper.assertTrue(plot.age().isAir(), "An isolated source stayed wet");
        plot.put(Blocks.WATER.defaultBlockState());
        plot.level.setBlockAndUpdate(plot.pos.east(), Blocks.WATER.defaultBlockState());
        plot.level.setBlockAndUpdate(plot.pos.east(2), Blocks.WATER.defaultBlockState());
        helper.assertTrue(plot.age().is(Blocks.WATER), "A connected water body lost a source");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihAgingDripstoneGrowsAndFalls")
    public static void dripstoneGrowsAndFalls(GameTestHelper helper) {
        Plot plot = new Plot(helper);
        plot.level.setBlockAndUpdate(plot.pos.above(), Blocks.DRIPSTONE_BLOCK.defaultBlockState());
        plot.put(Blocks.POINTED_DRIPSTONE.defaultBlockState().setValue(PointedDripstoneBlock.TIP_DIRECTION, Direction.DOWN));
        plot.age();
        BlockPos tip = plot.pos.below();
        helper.assertTrue(plot.level.getBlockState(tip).is(Blocks.POINTED_DRIPSTONE), "Stalactite did not lengthen");
        plot.sampler.examine(plot.level, tip, false);
        var tips = plot.level.getEntitiesOfClass(FallingBlockEntity.class, new AABB(tip));
        helper.assertTrue(plot.level.isEmptyBlock(tip) && tips.size() == 1 && !tips.getFirst().dropItem,
                "The falling tip was missing or dropped an item");
        tips.forEach(FallingBlockEntity::discard);
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihAgingUnwaxedCopperOxidizes")
    public static void unwaxedCopperOxidizes(GameTestHelper helper) {
        Plot plot = new Plot(helper);
        plot.put(Blocks.COPPER_BLOCK.defaultBlockState());
        helper.assertTrue(plot.age().is(Blocks.EXPOSED_COPPER) && plot.age().is(Blocks.WEATHERED_COPPER)
                && plot.age().is(Blocks.OXIDIZED_COPPER), "Placed copper did not step through oxidation");
        plot.put(Blocks.WAXED_COPPER_BLOCK.defaultBlockState());
        helper.assertTrue(plot.age().is(Blocks.WAXED_COPPER_BLOCK), "Wax did not protect the block");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihAgingFoodsSpoil")
    public static void foodsSpoil(GameTestHelper helper) {
        for (var meat : List.of(Items.BEEF, Items.COOKED_BEEF, Items.CHICKEN, Items.COOKED_CHICKEN, Items.PORKCHOP,
                Items.COOKED_PORKCHOP, Items.MUTTON, Items.COOKED_MUTTON, Items.RABBIT, Items.COOKED_RABBIT,
                Items.COD, Items.SALMON, Items.COOKED_COD, Items.COOKED_SALMON, Items.TROPICAL_FISH, Items.PUFFERFISH)) {
            ItemStack spoiled = ItemAging.age(new ItemStack(meat, 3), 0, DAY);
            helper.assertTrue(spoiled.is(Items.ROTTEN_FLESH) && spoiled.getCount() == 3, "Meat or fish did not spoil " + meat);
        }
        for (var potato : List.of(Items.POTATO, Items.BAKED_POTATO)) {
            helper.assertTrue(ItemAging.age(new ItemStack(potato), 0, DAY).is(Items.POISONOUS_POTATO), "Potato did not spoil");
        }
        for (var stew : List.of(Items.RABBIT_STEW, Items.MUSHROOM_STEW, Items.BEETROOT_SOUP)) {
            helper.assertTrue(ItemAging.age(new ItemStack(stew), 0, DAY).is(Items.SUSPICIOUS_STEW), "Stew did not spoil");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihAgingCopperItemsStep")
    public static void copperItemsStep(GameTestHelper helper) {
        ItemStack copper = new ItemStack(Items.CUT_COPPER_STAIRS);
        for (var item : List.of(Items.EXPOSED_CUT_COPPER_STAIRS, Items.WEATHERED_CUT_COPPER_STAIRS, Items.OXIDIZED_CUT_COPPER_STAIRS)) {
            copper = ItemAging.age(copper, 0, DAY);
            helper.assertTrue(copper.is(item), "Copper item missed a stage");
        }
        ItemStack waxed = new ItemStack(Items.WAXED_COPPER_BLOCK);
        helper.assertTrue(ItemAging.age(waxed, 0, DAY) == waxed, "Waxed copper aged");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihAgingWearStopsAtOne")
    public static void wearStopsAtOne(GameTestHelper helper) {
        ItemStack wings = new ItemStack(Items.ELYTRA);
        helper.assertTrue(ItemAging.age(wings, 0, DAY * 20).getDamageValue() == 2, "Wear ignored elapsed days");
        wings.setDamageValue(wings.getMaxDamage() - 2);
        ItemStack worn = ItemAging.age(wings, 0, DAY * 40);
        helper.assertTrue(worn.getDamageValue() == wings.getMaxDamage() - 1 && ItemAging.age(worn, 0, DAY * 20) == worn,
                "Elytra crossed the one-point floor");
        wings.set(DataComponents.UNBREAKABLE, new Unbreakable(true));
        helper.assertTrue(ItemAging.age(wings, 0, DAY * 40) == wings, "Unbreakable item wore out");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihAgingStandItemsAreImmune")
    public static void standItemsAreImmune(GameTestHelper helper) {
        for (var item : List.of(ModItems.STAND_DISC.get(), ModItems.STAND_ARROW.get())) {
            ItemStack stack = new ItemStack(item);
            stack.set(DataComponents.MAX_DAMAGE, 50);
            stack.set(DataComponents.DAMAGE, 1);
            helper.assertTrue(ItemAging.age(stack, 0, DAY * 40) == stack, "A Stand disc or arrow aged");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihAgingMusicDiscsBreak")
    public static void musicDiscsBreak(GameTestHelper helper) {
        helper.assertTrue(ItemAging.age(new ItemStack(Items.MUSIC_DISC_13), 0, DAY).is(Items.DISC_FRAGMENT_5),
                "Vanilla music disc did not fragment");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihAgingHeldGunsJam")
    public static void heldGunsJam(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer user = scene.madeInHeaven("mih-user");
            ServerPlayer player = scene.player("mih-jam", new Vec3(4.5, 2.0, 4.5), true);
            TimeAccelerationState state = climb(scene, user);
            for (ServerPlayer shooter : List.of(user, player)) {
                shooter.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(ModItems.TOMMY_GUN.get()));
            }
            helper.assertTrue(refused(player), "The tagged game item could still be used at peak speed");
            helper.assertTrue(!refused(user), "The gun of the user, whose belongings do not age, jammed");
            // As on the holder's own client, where the gun would rattle and kick on.
            Player copy = helper.makeMockPlayer(GameType.SURVIVAL);
            copy.setPos(player.position());
            copy.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(ModItems.TOMMY_GUN.get()));
            int sounds = scene.listener(player).sounds.size();
            helper.assertTrue(refused(copy) && EventHooks.onItemUseTick(copy, copy.getMainHandItem(), 40) < 0,
                    "The jammed gun went on for a player who is not the server's own");
            helper.assertTrue(scene.listener(player).sounds.size() == sounds, "The click did not come from the server alone");
            with(AgingConfig.EXEMPT_USER, false, () -> helper.assertTrue(refused(user),
                    "The user's gun worked at peak speed with the user not spared"));
            state.pause(scene.server.getTickCount());
            helper.assertTrue(!ItemAging.jammed(player, player.getMainHandItem()), "The jam outlasted acceleration");
        }
        helper.succeed();
    }

    private static boolean refused(Player player) {
        var event = new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickItem(
                player, InteractionHand.MAIN_HAND);
        ItemAging.onUse(event);
        return event.isCanceled();
    }

    // The Colt fires when the use key is let go, so a jam must also end an aim taken before it.
    @GameTest(template = "empty", templateNamespace = NS, batch = "mihAgingColtJams")
    public static void theColtJams(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer user = scene.madeInHeaven("mih-user");
            ServerPlayer player = scene.player("mih-colt", new Vec3(4.5, 2.0, 4.5), true);
            var colt = BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("rotp_d4c", "colt_custom"));
            helper.assertTrue(colt.isPresent(), "Setup: Dirty Deeds Done Dirt Cheap is not loaded");
            ItemStack gun = new ItemStack(colt.orElseThrow());
            player.setItemSlot(EquipmentSlot.MAINHAND, gun);
            helper.assertTrue(use(player).consumesAction() && player.isUsingItem(), "Setup: the Colt could not be aimed");
            TimeAccelerationState state = climb(scene, user);
            player.doTick();
            player.releaseUsingItem();
            helper.assertTrue(shots(player).isEmpty(), "The aimed Colt fired at peak speed");
            helper.assertTrue(use(player) == InteractionResult.FAIL && !player.isUsingItem(), "The Colt could be aimed at peak speed");
            state.pause(scene.server.getTickCount());
            helper.assertTrue(use(player).consumesAction(), "The Colt stayed jammed after the acceleration");
            player.releaseUsingItem();
            helper.assertTrue(shots(player).size() == 1, "The Colt did not fire after the acceleration");
            shots(player).forEach(Projectile::discard);
        }
        helper.succeed();
    }

    private static InteractionResult use(ServerPlayer player) {
        return player.gameMode.useItem(player, player.serverLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND);
    }

    private static List<Projectile> shots(ServerPlayer player) {
        return player.serverLevel().getEntitiesOfClass(Projectile.class, player.getBoundingBox().inflate(8),
                shot -> shot.getOwner() == player);
    }

    private record Ask(int tick, boolean inUse, int clicks) {}

    // A held key asks again every tick while the gun is in use, else with a new use every fourth tick. The revolver that
    // fires over a packet of its own takes a press every fifth tick, and each of these clicks.
    @GameTest(template = "empty", templateNamespace = NS, batch = "mihAgingJamClicks", timeoutTicks = 60)
    public static void aJamClicksOncePerPress(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer user = scene.madeInHeaven("mih-user");
        ServerPlayer player = scene.player("mih-click", new Vec3(3.5, 2.0, 4.5), true);
        ServerPlayer near = scene.player("mih-near", new Vec3(5.5, 2.0, 2.5), true);
        player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(ModItems.TOMMY_GUN.get()));
        List<Ask> asks = List.of(new Ask(1, true, 1), new Ask(2, true, 1), new Ask(3, true, 1), new Ask(5, true, 1),
                new Ask(9, false, 1), new Ask(13, false, 1), new Ask(21, false, 2), new Ask(26, false, 3),
                new Ask(31, true, 4), new Ask(34, true, 5), new Ask(35, true, 5));
        for (Ask ask : asks) {
            int tick = ask.tick;
            helper.runAfterDelay(tick, () -> guarded(scene, () -> {
                TimeAccelerationState state = climb(scene, user);
                try {
                    helper.assertTrue(ask.inUse ? EventHooks.onItemUseTick(player, player.getMainHandItem(), 40) < 0
                            : use(player) == InteractionResult.FAIL, "The gun was not refused in tick " + tick);
                }
                finally {
                    state.clear();
                }
                for (ServerPlayer listener : List.of(player, near)) {
                    var clicks = scene.listener(listener).sounds.stream()
                            .filter(sound -> sound.getSound().value() == SoundEvents.DISPENSER_FAIL).toList();
                    helper.assertTrue(clicks.size() == ask.clicks, listener.getScoreboardName() + " heard " + clicks.size()
                            + " clicks up to tick " + tick + ", not " + ask.clicks);
                    ClientboundSoundPacket click = clicks.getLast();
                    // The packet holds the place in floats: up to a block off at the coordinates a test may get.
                    helper.assertTrue(player.position().distanceTo(new Vec3(click.getX(), click.getY(), click.getZ())) < 1.0,
                            "The click did not come from the shooter");
                }
                if (ask == asks.getLast()) {
                    scene.close();
                    helper.succeed();
                }
            }));
        }
    }

    private static void guarded(Scene scene, Runnable step) {
        try {
            step.run();
        }
        catch (RuntimeException failure) {
            scene.close();
            throw failure;
        }
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihAgingOwnerAndEquipmentAge")
    public static void ownerAndEquipmentAge(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer owner = scene.madeInHeaven("mih-gear");
            ServerPlayer other = scene.player("mih-peer", new Vec3(5.5, 2.0, 2.5), true);
            TimeAccelerationState state = climb(scene, owner);
            owner.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.ELYTRA));
            owner.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.POTATO));
            other.getInventory().setItem(0, new ItemStack(Items.BEEF));
            with(AgingConfig.EXEMPT_USER, false, () -> state.aging.items.tick(List.of(owner, other), state, DAY * 10));
            helper.assertTrue(owner.getItemBySlot(EquipmentSlot.CHEST).getDamageValue() == 1
                    && owner.getOffhandItem().is(Items.POISONOUS_POTATO) && other.getInventory().getItem(0).is(Items.ROTTEN_FLESH),
                    "Acceleration missed the user, armor, offhand or another player");
            with(AgingConfig.EXEMPT_USER, true, () -> state.aging.items.tick(List.of(owner), state, DAY * 10));
            helper.assertTrue(owner.getItemBySlot(EquipmentSlot.CHEST).getDamageValue() == 1, "Exempt user aged");
        }
        helper.succeed();
    }

    // The settings as a new world has them. What the user wears and carries stays, and so does what is stored.
    @GameTest(template = "empty", templateNamespace = NS, batch = "mihAgingDefaults")
    public static void byDefaultTheUserAndContainersAreSpared(GameTestHelper helper) {
        MinecartChest cart = null;
        ItemEntity drop = null;
        try (Scene scene = new Scene(helper)) {
            ServerPlayer user = scene.madeInHeaven("mih-user");
            ServerPlayer other = scene.player("mih-other", new Vec3(5.5, 2.0, 2.5), true);
            // one whom a rule of the core's lets share the acceleration, as The World Over Heaven's user does
            ServerPlayer sharing = scene.player("mih-sharing", new Vec3(4.5, 2.0, 4.5), true);
            MadeInHeavenUniverseGameTests.registerC5Rule();
            sharing.addTag(MadeInHeavenUniverseGameTests.C5_ACCELERATION);
            for (ServerPlayer player : List.of(user, other, sharing)) {
                player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.ELYTRA));
                player.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.POTATO));
                player.getInventory().setItem(0, new ItemStack(Items.IRON_SWORD));
                player.getInventory().setItem(20, new ItemStack(Items.BEEF));
                player.getEnderChestInventory().setItem(0, new ItemStack(Items.MUSIC_DISC_13));
            }
            ItemStack bundle = new ItemStack(Items.BUNDLE);
            bundle.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(List.of(new ItemStack(Items.COD))));
            ItemStack shulker = new ItemStack(Items.SHULKER_BOX);
            shulker.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.COD))));
            user.getInventory().setItem(21, bundle);
            user.getInventory().setItem(22, shulker);
            var inventory = user.getInventory();
            List<ItemStack> before = IntStream.range(0, inventory.getContainerSize())
                    .mapToObj(slot -> inventory.getItem(slot).copy()).toList();
            cart = new MinecartChest(scene.level, other.getX(), other.getY(), other.getZ());
            cart.setItem(0, new ItemStack(Items.MUSIC_DISC_13));
            drop = user.drop(new ItemStack(Items.COD), false, true);
            helper.assertTrue(scene.level.addFreshEntity(cart) && drop != null, "Setup: the cart or the drop is missing");

            TimeAccelerationState state = climb(scene, user);
            state.aging.tick(scene.server, state, DAY * 10);
            for (int slot = 0; slot < before.size(); slot++) {
                helper.assertTrue(ItemStack.matches(before.get(slot), inventory.getItem(slot)), "By default the user's "
                        + before.get(slot) + " in slot " + slot + " became " + inventory.getItem(slot));
            }
            helper.assertTrue(other.getItemBySlot(EquipmentSlot.CHEST).getDamageValue() == 1
                            && other.getOffhandItem().is(Items.POISONOUS_POTATO) && other.getMainHandItem().getDamageValue() == 1
                            && other.getInventory().getItem(20).is(Items.ROTTEN_FLESH),
                    "By default another player's belongings must age");
            helper.assertTrue(sharing.getItemBySlot(EquipmentSlot.CHEST).getDamageValue() == 0
                            && sharing.getOffhandItem().is(Items.POTATO)
                            && sharing.getMainHandItem().getDamageValue() == 0
                            && sharing.getInventory().getItem(20).is(Items.BEEF),
                    "The belongings of one who shares the acceleration aged");
            helper.assertTrue(drop.getItem().is(Items.ROTTEN_FLESH), "By default what the user drops must age");
            helper.assertTrue(cart.getItem(0).is(Items.MUSIC_DISC_13)
                            && other.getEnderChestInventory().getItem(0).is(Items.MUSIC_DISC_13),
                    "A chest minecart or an ender chest aged");
        }
        finally {
            if (cart != null) {
                cart.clearContent();
                cart.discard();
            }
            if (drop != null) {
                drop.discard();
            }
        }
        Plot plot = new Plot(helper);
        ItemAging items = new ItemAging();
        BlockAging blocks = new BlockAging(items);
        Runnable day = () -> {
            items.tick(List.of(), new TimeAccelerationState(), DAY);
            blocks.begin(1, 1, PEAK);
            blocks.examine(plot.level, plot.pos, false);
        };
        for (Block box : List.of(Blocks.CHEST, Blocks.BARREL, Blocks.SHULKER_BOX, Blocks.HOPPER, Blocks.DISPENSER,
                Blocks.FURNACE, Blocks.JUKEBOX)) {
            plot.put(box.defaultBlockState());
            Container container = (Container) plot.level.getBlockEntity(plot.pos);
            container.setItem(0, new ItemStack(Items.MUSIC_DISC_13));
            day.run();
            helper.assertTrue(container.getItem(0).is(Items.MUSIC_DISC_13), "By default the disc in " + box + " broke");
            with(AgingConfig.CONTAINERS, true, day);
            helper.assertTrue(container.getItem(0).is(Items.DISC_FRAGMENT_5), "The disc in " + box
                    + " did not break with stored items aging");
            container.clearContent();
        }
        plot.put(Blocks.AIR.defaultBlockState());
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihAgingDropsAge")
    public static void dropsAge(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer owner = scene.madeInHeaven("mih-drop");
            TimeAccelerationState state = climb(scene, owner);
            ItemEntity drop = new ItemEntity(scene.level, owner.getX(), owner.getY(), owner.getZ(), new ItemStack(Items.BAKED_POTATO));
            scene.level.addFreshEntity(drop);
            try {
                state.aging.items.tick(List.of(owner), state, DAY);
                helper.assertTrue(drop.getItem().is(Items.POISONOUS_POTATO), "Dropped stack did not age");
            }
            finally {
                drop.discard();
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihAgingStorageAgesInPlace")
    public static void storageAgesInPlace(GameTestHelper helper) {
        Plot plot = new Plot(helper);
        plot.put(Blocks.BARREL.defaultBlockState());
        BarrelBlockEntity barrel = (BarrelBlockEntity) plot.level.getBlockEntity(plot.pos);
        barrel.setItem(0, new ItemStack(Items.COOKED_COD));
        ItemAging items = new ItemAging();
        items.tick(List.of(), new TimeAccelerationState(), DAY);
        BlockAging blocks = new BlockAging(items);
        blocks.begin(1, 1, PEAK);
        with(AgingConfig.CONTAINERS, true, () -> blocks.examine(plot.level, plot.pos, false));
        helper.assertTrue(plot.level.getBlockEntity(plot.pos) == barrel && barrel.getItem(0).is(Items.ROTTEN_FLESH)
                && blocks.changes == 0, "Container was replaced or its contents never aged");
        barrel.clearContent();
        helper.succeed();
    }

    // A stack carries its own time: one put in a box a tick ago is not charged for the box's last fifty days, and none
    // for a stay where nothing ages. The number keys move the ItemStack itself.
    @GameTest(template = "empty", templateNamespace = NS, batch = "mihAgingStacksKeepTheirOwnTime")
    public static void stacksKeepTheirOwnTime(GameTestHelper helper) {
        long wear = 10 * DAY;
        SimpleContainer box = new SimpleContainer(2);
        box.setItem(0, new ItemStack(Items.IRON_SWORD));
        ItemAging items = new ItemAging();
        TimeAccelerationState idle = new TimeAccelerationState();
        with(AgingConfig.CONTAINERS, true, () -> {
            items.tick(List.of(), idle, wear);
            items.container(box);
            for (int i = 0; i < 5; i++) {
                items.tick(List.of(), idle, wear);
            }
            box.setItem(1, new ItemStack(Items.IRON_SWORD));
            items.tick(List.of(), idle, 1);
            items.container(box);
            int stored = box.getItem(0).getDamageValue();
            int fresh = box.getItem(1).getDamageValue();
            helper.assertTrue(stored == 6, "The stored sword did not wear for its sixty days: " + stored);
            helper.assertTrue(fresh == 0, "A sword put in a tick ago wore for the days before it came: " + fresh);
            for (var setting : List.of(AgingConfig.CONTAINERS, AgingConfig.ENABLED)) {
                with(setting, false, () -> items.tick(List.of(), idle, wear * 40));
                items.tick(List.of(), idle, 1);
                items.container(box);
                helper.assertTrue(box.getItem(0).getDamageValue() == 6, "The stored sword wore for days with "
                        + String.join(".", setting.getPath()) + " off: " + box.getItem(0).getDamageValue());
            }
            SimpleContainer row = new SimpleContainer(5);
            row.setItem(0, new ItemStack(Items.IRON_SWORD));
            with(AgingConfig.SLOTS, 4, () -> {
                for (int i = 0; i < 5; i++) {
                    items.tick(List.of(), idle, wear);
                    items.container(row);
                }
            });
            helper.assertTrue(row.getItem(0).getDamageValue() == 5,
                    "A sword with a turn every other tick missed days: " + row.getItem(0).getDamageValue());
        });
        try (Scene scene = new Scene(helper)) {
            ServerPlayer user = scene.madeInHeaven("mih-user");
            ServerPlayer player = scene.player("mih-stay", new Vec3(5.5, 2.0, 2.5), true);
            TimeAccelerationState state = climb(scene, user);
            ItemAging carried = new ItemAging();
            ItemStack pickaxe = new ItemStack(Items.IRON_PICKAXE);
            player.getInventory().setItem(0, pickaxe);
            user.getInventory().setItem(0, new ItemStack(Items.IRON_PICKAXE));
            ChestMenu chest = ChestMenu.threeRows(1, player.getInventory(), new SimpleContainer(27));
            Consumer<Long> unspared = time -> with(AgingConfig.EXEMPT_USER, false,
                    () -> carried.tick(List.of(user, player), state, time));
            unspared.accept(DAY);
            chest.clicked(0, 0, ClickType.SWAP, player);
            helper.assertTrue(chest.getSlot(0).getItem() == pickaxe, "Setup: the number key put a copy in the chest");
            carried.tick(List.of(user, player), state, wear * 40);
            chest.clicked(0, 0, ClickType.SWAP, player);
            unspared.accept(DAY);
            int back = player.getInventory().getItem(0).getDamageValue();
            int spared = user.getInventory().getItem(0).getDamageValue();
            helper.assertTrue(back == 0, "A pickaxe back from a chest that does not age wore for its stay: " + back);
            helper.assertTrue(spared == 0, "The user's pickaxe wore for the days it was spared: " + spared);
            unspared.accept(wear);
            helper.assertTrue(player.getInventory().getItem(0).getDamageValue() == 1
                    && user.getInventory().getItem(0).getDamageValue() == 1, "The pickaxes do not wear any more");
        }
        helper.succeed();
    }

    // A budget of one slot: the carried, the stored and the dropped items all still age, in turns.
    @GameTest(template = "empty", templateNamespace = NS, batch = "mihAgingOneSlotStarvesNone")
    public static void oneSlotStarvesNoKindOfItem(GameTestHelper helper) {
        int slots = AgingConfig.SLOTS.get();
        ServerLevel level = helper.getLevel();
        Vec3 at = helper.absoluteVec(new Vec3(4.5, 2.0, 4.5));
        ItemEntity drop = new ItemEntity(level, at.x, at.y, at.z, new ItemStack(Items.COD));
        try (Scene scene = new Scene(helper)) {
            AgingConfig.SLOTS.set(1);
            ServerPlayer player = scene.player("mih-one-slot", new Vec3(5.5, 2.0, 2.5), true);
            TimeAccelerationState state = climb(scene, scene.madeInHeaven("mih-user"));
            player.getInventory().setItem(0, new ItemStack(Items.COD));
            SimpleContainer box = new SimpleContainer(new ItemStack(Items.COD));
            helper.assertTrue(level.addFreshEntity(drop), "Fixture: the drop did not join");
            ItemAging items = new ItemAging();
            for (int tick = 0; tick < 4; tick++) {
                items.tick(List.of(player), state, DAY);
                with(AgingConfig.CONTAINERS, true, () -> items.container(box));
            }
            helper.assertTrue(player.getInventory().getItem(0).is(Items.ROTTEN_FLESH) && box.getItem(0).is(Items.ROTTEN_FLESH),
                    "The drops took the only slot from the carried and the stored items");
            for (int tick = 0; tick < 256 && !drop.getItem().is(Items.ROTTEN_FLESH); tick++) {
                items.tick(List.of(player), state, DAY);
            }
            helper.assertTrue(drop.getItem().is(Items.ROTTEN_FLESH), "The drops never had their turn");
        }
        finally {
            AgingConfig.SLOTS.set(slots);
            drop.discard();
        }
        helper.succeed();
    }

    // A drop that never entered the level (a join cancelled by another listener) is not kept for aging.
    @GameTest(template = "empty", templateNamespace = NS, batch = "mihAgingRefusedDropsAreNotKept")
    public static void refusedDropsAreNotKept(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 at = helper.absoluteVec(new Vec3(2.5, 2.0, 2.5));
        ItemEntity refused = new ItemEntity(level, at.x, at.y, at.z, new ItemStack(Items.STICK));
        ItemEntity admitted = new ItemEntity(level, at.x, at.y, at.z, new ItemStack(Items.STICK));
        Consumer<EntityJoinLevelEvent> veto = event -> {
            if (event.getEntity() == refused) {
                event.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, EntityJoinLevelEvent.class, veto);
        try {
            helper.assertTrue(!level.addFreshEntity(refused) && level.addFreshEntity(admitted),
                    "Fixture: the veto did not apply");
        }
        finally {
            NeoForge.EVENT_BUS.unregister(veto);
        }
        try {
            new ItemAging().tick(List.of(), new TimeAccelerationState(), 1);
            helper.assertTrue(ItemAging.queued(admitted), "Fixture: an admitted drop was not queued");
            helper.assertTrue(!ItemAging.queued(refused), "A drop whose join was cancelled stayed queued");
        }
        finally {
            admitted.discard();
        }
        helper.succeed();
    }

    // Removing redstone notifies blocks two away and runs along dust: next to an absent chunk it waits.
    @GameTest(template = "empty", templateNamespace = NS, batch = "mihAgingRedstoneLoadsNoChunk")
    public static void redstoneAtTheFrontierLoadsNoChunk(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ChunkPos origin = new ChunkPos(helper.absolutePos(BlockPos.ZERO));
        int ax = origin.x + 400;
        int az = origin.z + 400;
        var chunks = level.getChunkSource();
        LevelChunk alone = level.getChunk(ax, az);
        helper.assertTrue(chunks.getChunkNow(ax + 1, az) == null, "Fixture: the next chunk is loaded too");
        BlockPos torch = new BlockPos(ax * 16 + 14, level.getMaxBuildHeight() - 10, az * 16 + 8);
        // written into the section: placing it the usual way would itself update the next chunk
        var section = alone.getSection(alone.getSectionIndex(torch.getY()));
        section.setBlockState(14, torch.getY() & 15, 8, Blocks.REDSTONE_TORCH.defaultBlockState());
        try {
            BlockAging sampler = new BlockAging(new ItemAging());
            sampler.begin(128, 64, PEAK);
            sampler.examine(level, torch, false);
            helper.assertTrue(chunks.getChunkNow(ax + 1, az) == null, "Wearing out redstone loaded the next chunk");
        }
        finally {
            section.setBlockState(14, torch.getY() & 15, 8, Blocks.AIR.defaultBlockState());
        }
        helper.succeed();
    }

    // The tip's water stays with the tip: a stalactite grown under it is dry.
    @GameTest(template = "empty", templateNamespace = NS, batch = "mihAgingDripstoneGrowsDry")
    public static void wetDripstoneGrowsADryTip(GameTestHelper helper) {
        Plot plot = new Plot(helper);
        plot.level.setBlockAndUpdate(plot.pos.above(), Blocks.STONE.defaultBlockState());
        plot.put(Blocks.POINTED_DRIPSTONE.defaultBlockState().setValue(PointedDripstoneBlock.TIP_DIRECTION, Direction.DOWN)
                .setValue(BlockStateProperties.WATERLOGGED, true));
        plot.age();
        BlockState grown = plot.level.getBlockState(plot.pos.below());
        helper.assertTrue(grown.is(Blocks.POINTED_DRIPSTONE), "Fixture: the stalactite did not lengthen");
        helper.assertTrue(!grown.getValue(BlockStateProperties.WATERLOGGED), "The new tip came out holding water");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihAgingItemBudgetStopsWork")
    public static void itemBudgetStopsWork(GameTestHelper helper) {
        int slots = AgingConfig.SLOTS.get();
        int changes = AgingConfig.ITEM_CHANGES.get();
        try (Scene scene = new Scene(helper)) {
            AgingConfig.SLOTS.set(3);
            AgingConfig.ITEM_CHANGES.set(1);
            ServerPlayer player = scene.player("mih-budget", new Vec3(5.5, 2.0, 2.5), true);
            TimeAccelerationState state = climb(scene, scene.madeInHeaven("mih-user"));
            var inventory = player.getInventory();
            for (int i = 0; i < 5; i++) {
                inventory.setItem(i, new ItemStack(Items.COD));
            }
            ItemAging items = new ItemAging();
            items.tick(List.of(player), state, DAY);
            helper.assertTrue(items.changes == 1 && inventory.getItem(1).is(Items.COD), "Item write cap exceeded");
            AgingConfig.ITEM_CHANGES.set(5);
            items.tick(List.of(player), state, DAY);
            helper.assertTrue(items.checks <= 3 && inventory.getItem(1).is(Items.ROTTEN_FLESH), "Slot budget or cursor failed");
        }
        finally {
            AgingConfig.SLOTS.set(slots);
            AgingConfig.ITEM_CHANGES.set(changes);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihAgingBlockImmunityTag")
    public static void blockImmunityTag(GameTestHelper helper) {
        Plot plot = new Plot(helper);
        var tag = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.BLOCK, MadeInHeavenAddon.id("aging_immune"));
        for (Block protectedBlock : List.of(Blocks.BEDROCK, Blocks.END_PORTAL_FRAME, Blocks.COMMAND_BLOCK, Blocks.STRUCTURE_BLOCK)) {
            plot.put(protectedBlock.defaultBlockState());
            helper.assertTrue(plot.age().is(protectedBlock) && plot.level.getBlockState(plot.pos).is(tag),
                    "Protected block missing from the data pack");
        }
        if (!writtenRuleRegistered) {
            TimeImmunities.registerRewindBlocks(MadeInHeavenAddon.id("aging_game_test"),
                    (level, pos, point) -> pos.equals(writtenBlock) && 0L > point);
            writtenRuleRegistered = true;
        }
        writtenBlock = plot.pos;
        try {
            plot.put(Blocks.STONE.defaultBlockState());
            helper.assertTrue(plot.age().is(Blocks.STONE), "A block that no power may turn back weathered");
            plot.put(Blocks.OAK_SIGN.defaultBlockState());
            SignBlockEntity sign = (SignBlockEntity) plot.level.getBlockEntity(plot.pos);
            sign.setText(sign.getText(true).setMessage(0, Component.literal("AB")), true);
            plot.age();
            helper.assertTrue(sign.getFrontText().getMessage(0, false).getString().equals("AB"),
                    "A sign that no power may turn back lost a letter");
        }
        finally {
            writtenBlock = null;
        }
        plot.put(Blocks.STONE.defaultBlockState());
        helper.assertTrue(plot.age().is(Blocks.COBBLESTONE), "An ordinary block no longer weathers");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihAgingCrossingKeepsStandItems")
    public static void crossingKeepsStandItems(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer owner = scene.madeInHeaven("mih-cross");
            ServerPlayer other = scene.player("mih-disc", new Vec3(4.5, 2.0, 3.5), true);
            var inventory = other.getInventory();
            inventory.setItem(0, new ItemStack(ModItems.STAND_DISC.get()));
            inventory.setItem(1, new ItemStack(ModItems.STAND_ARROW.get()));
            inventory.setItem(2, new ItemStack(Items.COBBLESTONE));
            CriticalPointService.begin(owner, scene.data, java.util.UUID.randomUUID());
            helper.assertTrue(inventory.getItem(0).is(ModItems.STAND_DISC.get()) && inventory.getItem(1).is(ModItems.STAND_ARROW.get())
                    && inventory.getItem(2).isEmpty(), "Crossing erased a Stand item or spared ordinary belongings");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihPeakCpu")
    public static void peakAgingCpu(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer player = scene.madeInHeaven("mih-timer");
            TimeAccelerationState state = climb(scene, player);
            var cpu = ManagementFactory.getThreadMXBean();
            boolean previous = AgingConfig.ENABLED.get();
            long seed = scene.level.getSeed();
            long[] nanos = new long[2];
            int writes = 0;
            int checks = 0;
            // Windows accounts CPU in coarse quanta. Accumulate enough short peak windows
            // to resolve even the much cheaper disabled pass. The time spent rebuilding
            // the fixture and returning to the same phase is outside the measurement.
            int samples = 65536;
            helper.assertTrue(cpu.isCurrentThreadCpuTimeSupported() && cpu.isThreadCpuTimeEnabled(),
                    "The server VM must provide current-thread CPU time");
            try {
                for (int pass = 0; pass < 2; pass++) {
                    AgingConfig.ENABLED.set(pass == 1);
                    if (pass == 1) {
                        ClimbTimeFlow.remove(scene.server, state);
                        climb(scene, player);
                    }
                    state.aging.reset();
                    state.aging.seed(seed);
                    // The same server thread, date, peak phase and gameplay service for both halves.
                    scene.level.setDayTime(0L);
                    state.ownDayTime(0L);
                    for (int i = 0; i < 64; i++) {
                        TimeAccelerationService.tick(scene.server);
                    }
                    for (int batch = 0; batch < samples; batch += 64) {
                        if (batch > 0 && batch % 2048 == 0) {
                            ClimbTimeFlow.remove(scene.server, state);
                            climb(scene, player);
                            state.aging.seed(seed + batch);
                        }
                        // Replace the fixture outside the timed region, so the on run never runs out of stone.
                        for (int x = 0; x < 7; x++) {
                            for (int z = 0; z < 7; z++) {
                                helper.setBlock(x, 1, z, Blocks.STONE_BRICKS);
                            }
                        }
                        long start = cpu.getCurrentThreadCpuTime();
                        for (int i = 0; i < 64; i++) {
                            TimeAccelerationService.tick(scene.server);
                            if (pass == 1) {
                                checks += state.aging.blocks.checks;
                                writes += state.aging.blocks.changes;
                            }
                        }
                        nanos[pass] += cpu.getCurrentThreadCpuTime() - start;
                    }
                    helper.assertTrue(state.dayTicksPerTick() == TimeAccelerationRates.dayTicksPerTick(31),
                            "Measurement left the peak phase");
                }
                com.mojang.logging.LogUtils.getLogger().info(
                        "MIH-PEAK seed={} rate={} ticks={} off_ns_per_tick={} on_ns_per_tick={} checks={} changes={}",
                        seed, state.dayTicksPerTick(), samples, nanos[0] / samples, nanos[1] / samples, checks, writes);
                helper.assertTrue(nanos[0] > 0 && nanos[1] > 0, "No measured thread time " + nanos[0] + "/" + nanos[1]);
                helper.assertTrue(writes > 0 && checks <= 1024 * samples && writes <= 64 * samples,
                        "Unrepresentative work counts " + checks + "/" + writes);
            }
            finally {
                AgingConfig.ENABLED.set(previous);
            }
        }
        helper.succeed();
    }
}
