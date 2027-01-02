package rotp.addons.mandom.state;

import java.util.Comparator;
import java.util.UUID;
import java.util.stream.IntStream;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.FurnaceBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.RegisterEvent;
import rotp.addons.mandom.MandomAddon;
import rotp.addons.mandom.MandomRollbackGate;
import rotp.core.gametest.NoGameTestChunkMargin;
import rotp.core.powersystem.PowerClass;

/** End-of-tick counts can miss a transfer when the ends are far apart, or when fuel burns immediately. */
@EventBusSubscriber(modid = MandomAddon.MOD_ID)
@GameTestHolder(MandomAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MandomHopperLinkGameTests {
    private static final TicketType<UUID> TICKET = TicketType.create("mandom_hopper_line", Comparator.<UUID>naturalOrder());
    // The scene's own ticks, and as many as it may have to wait for the ground: the server does not pace them.
    private static final int TIMEOUT_TICKS = 220 + 12_000;
    private static CrateBlock crate;
    private static BlockEntityType<Crate> type;

    private MandomHopperLinkGameTests() {}

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        if (!Boolean.getBoolean("neoforge.gameTestServer")
                || !MandomAddon.MOD_ID.equals(System.getProperty("neoforge.enabledGameTestNamespaces"))) return;
        var id = MandomAddon.id("gametest_hopper_crate");
        event.register(Registries.BLOCK, blocks -> blocks.register(id, crate = new CrateBlock()));
        event.register(Registries.BLOCK_ENTITY_TYPE, types ->
                types.register(id, type = BlockEntityType.Builder.of(Crate::new, crate).build(null)));
    }

    private static final class CrateBlock extends ChestBlock {
        CrateBlock() {
            super(BlockBehaviour.Properties.of(), () -> type);
        }

        @Override
        public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new Crate(pos, state);
        }
    }

    private static final class Crate extends ChestBlockEntity {
        Crate(BlockPos pos, BlockState state) {
            super(MandomHopperLinkGameTests.type, pos, state);
        }
    }

    @NoGameTestChunkMargin
    @GameTest(template = "empty", templateNamespace = MandomAddon.MOD_ID, batch = "mandom_hopper_line_push", timeoutTicks = TIMEOUT_TICKS)
    public static void theDiamondPushedOutsideDoesNotReturnToTheFirstHopper(GameTestHelper helper) {
        new Line(helper, Route.PUSH).run();
    }

    @NoGameTestChunkMargin
    @GameTest(template = "empty", templateNamespace = MandomAddon.MOD_ID, batch = "mandom_hopper_line_pull", timeoutTicks = TIMEOUT_TICKS)
    public static void theDiamondTakenFromOutsideStaysInTheLastHopper(GameTestHelper helper) {
        new Line(helper, Route.PULL).run();
    }

    @NoGameTestChunkMargin
    @GameTest(template = "empty", templateNamespace = MandomAddon.MOD_ID, batch = "mandom_hopper_fuel", timeoutTicks = TIMEOUT_TICKS)
    public static void theCoalDrawnJustAsTheFurnaceLightsPaysForItsFire(GameTestHelper helper) {
        new Line(helper, Route.FUEL).run();
    }

    private enum Route { PUSH, PULL, FUEL }

    private static final class Line implements GameTestListener {
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final boolean pull;
        private final boolean fuel;
        private final BlockPos home;
        private final BlockPos edge;
        private final BlockPos box;
        private final ChunkPos middle;
        private final UUID ticket = UUID.randomUUID();
        private final FakePlayer user;

        Line(GameTestHelper helper, Route route) {
            this.helper = helper;
            pull = route != Route.PUSH;
            fuel = route == Route.FUEL;
            level = helper.getLevel();
            home = helper.absolutePos(new BlockPos(2, 48, 2));
            edge = home.east(MandomRollbackGate.RANGE_BLOCKS);
            box = pull ? edge.above() : edge.east();
            middle = new ChunkPos(edge.west(8));
            user = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "MandomLine"));
            helper.testInfo.addListener(this);
        }

        void run() {
            MandomRewindService.clear(level.getServer());
            user.setNoGravity(true);
            user.setInvulnerable(true);
            user.setPos(Vec3.atCenterOf(home));
            level.addNewPlayer(user);
            PowerClass.STAND.attachGet(user).setStand(MandomAddon.MANDOM.get());
            level.getChunkSource().addRegionTicket(TICKET, middle, 3, ticket);
            // A hopper takes a diamond before its own chunk ticks, but does not pass one on. The line lies across the
            // border of two chunks, which are ready one after the other and later than any count of ticks here can say.
            helper.startSequence()
                    .thenWaitUntil(() -> helper.assertTrue(ticks(box) && ticks(edge) && ticks(edge.west(fuel ? 1 : 16)),
                            "The ground under the hoppers does not tick"))
                    .thenExecute(this::build)
                    .thenExecuteAfter(150, () -> {
                        check("before anything moved", false);
                        level.setBlockAndUpdate(home.above(3), Blocks.STONE.defaultBlockState());
                        for (int i = 0; i <= (fuel ? 0 : 16); i++) hopper(i).setCooldown(0);
                    })
                    .thenExecuteAfter(2, () -> {
                        check("before the rewind", true);
                        var result = MandomRewindService.rewind(level, user, null);
                        helper.assertTrue(result == MandomRewindService.Result.SUCCESS, "Mandom failed: " + result);
                        helper.assertTrue(level.getBlockState(home.above(3)).isAir(), "The control block did not go back");
                        check("right after the rewind", true);
                    })
                    .thenExecuteAfter(2, () -> check("two ticks after the rewind", true))
                    .thenSucceed();
        }

        private boolean ticks(BlockPos pos) {
            return level.isPositionEntityTicking(pos) && level.areEntitiesLoaded(ChunkPos.asLong(pos));
        }

        private void build() {
            level.setBlockAndUpdate(box, crate.defaultBlockState());
            helper.assertTrue(level.getCapability(Capabilities.ItemHandler.BLOCK, box, pull ? Direction.DOWN : Direction.WEST) == null,
                    "The crate must offer no item handler");
            if (pull) ((Container) level.getBlockEntity(box)).setItem(3, fuel ? new ItemStack(Items.COAL) : new ItemStack(Items.DIAMOND, 2));
            for (int i = 0; i <= (fuel ? 0 : 16); i++) {
                level.setBlockAndUpdate(edge.west(i), Blocks.HOPPER.defaultBlockState()
                        .setValue(HopperBlock.FACING, pull ? Direction.WEST : Direction.EAST));
                hopper(i).setCooldown(400);
                hopper(i).setItem(0, fuel ? new ItemStack(Items.COAL) : new ItemStack(Items.DIAMOND, 2));
            }
            if (fuel) {
                // Tick after the hopper. It sends its coal in, then draws its replacement from above.
                level.setBlockAndUpdate(edge.west(), Blocks.FURNACE.defaultBlockState());
                ((Container) level.getBlockEntity(edge.west())).setItem(0, new ItemStack(Items.RAW_IRON));
            }
        }

        private HopperBlockEntity hopper(int i) {
            return (HopperBlockEntity) level.getBlockEntity(edge.west(i));
        }

        private void check(String when, boolean moved) {
            if (fuel) {
                Container furnace = (Container) level.getBlockEntity(edge.west());
                helper.assertValueEqual(((Container) level.getBlockEntity(box)).countItem(Items.COAL), moved ? 0 : 1, "Coal outside " + when);
                helper.assertValueEqual(hopper(0).countItem(Items.COAL), 1, "Coal in the hopper " + when);
                helper.assertValueEqual(furnace.countItem(Items.COAL), 0, "Unused fuel " + when);
                helper.assertValueEqual(furnace.countItem(Items.RAW_IRON), 1, "Iron in the furnace " + when);
                helper.assertValueEqual(level.getBlockState(edge.west()).getValue(FurnaceBlock.LIT), moved,
                        "Coal burning in the furnace " + when);
                return;
            }
            var line = IntStream.rangeClosed(0, 16).mapToObj(i -> hopper(i).countItem(Items.DIAMOND)).toList();
            for (int i = 0; i <= 16; i++) {
                int expected = moved && i == 16 ? (pull ? 3 : 1) : 2;
                helper.assertValueEqual(line.get(i), expected, "Hopper " + i + " from the edge " + when + ", of the line " + line + ",");
            }
            helper.assertValueEqual(((Container) level.getBlockEntity(box)).countItem(Items.DIAMOND),
                    moved ? 1 : pull ? 2 : 0, "Diamonds outside " + when);
            helper.assertTrue(user.getInventory().countItem(Items.DIAMOND) == 0
                    && level.getEntitiesOfClass(ItemEntity.class, new AABB(edge.west(16)).expandTowards(17, 1, 0).inflate(2),
                            item -> item.getItem().is(Items.DIAMOND)).isEmpty(), "A diamond left the line " + when);
        }

        private void close() {
            MandomRewindService.clear(level.getServer());
            user.discard();
            for (int i = -1; i <= (fuel ? 1 : 16); i++) {
                BlockPos pos = i < 0 ? box : edge.west(i);
                level.removeBlockEntity(pos);
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
            level.setBlockAndUpdate(home.above(3), Blocks.AIR.defaultBlockState());
            level.getChunkSource().removeRegionTicket(TICKET, middle, 3, ticket);
        }

        @Override public void testStructureLoaded(GameTestInfo test) {}
        @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
    }
}
