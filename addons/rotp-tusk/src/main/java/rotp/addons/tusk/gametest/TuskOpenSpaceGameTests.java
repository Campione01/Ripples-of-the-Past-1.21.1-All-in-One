package rotp.addons.tusk.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.ability.TuskOpenSpaceAbility;
import rotp.addons.tusk.state.TuskOpenSpaceLeaseData;
import rotp.core.api.history.AreaHistory;
import rotp.core.api.history.AreaLabel;
import rotp.core.api.history.AreaMemory;
import rotp.core.api.history.AreaRules;
import rotp.core.api.history.AreaShape;
import rotp.core.api.history.AreaWritten;
import rotp.core.api.history.WorldHistory;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.subsystems.target.ActionTarget;

/** 1.16 TuskOpenSpace: ACT4 only, 225 stamina, up to 12 blocks into the aimed block, back after 200 ticks. */
@GameTestHolder(TuskAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TuskOpenSpaceGameTests {
    private static final int WALL_DEPTH = 14;
    private static final int OPENED = 12;

    /** Around whom the recent past of the place is kept; null for nobody. */
    @Nullable private static UUID remembered;

    static {
        AreaHistory.remember(TuskAddon.id("gametest_open_space"),
                player -> player.getUUID().equals(remembered) ? new AreaMemory(8, 400) : null);
    }

    private TuskOpenSpaceGameTests() {}

    @GameTest(template = "empty", batch = "tusk_open_space", timeoutTicks = TuskFixture.TIMEOUT_TICKS + 100)
    public static void openSpaceOpensTwelveBlocksForTwoHundredTicks(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskOpenSpace");
            BlockPos front = BlockPos.containing(fixture.feet).offset(0, 1, 3);
            List<BlockPos> wall = wall(helper, fixture, front, WALL_DEPTH);
            fixture.power().setStamina(100.0F);
            LivingComponentAction.getComponent(fixture.owner).entityAim.setTarget(new ActionTarget(front, Direction.NORTH));
            long[] openedAt = {-1L};
            // The power answers one preflight per tick from its cache, so the press waits for the next tick.
            helper.runAfterDelay(1, () -> {
                fixture.click(TuskAddon.OPEN_SPACE_NAME);
                helper.startSequence().thenWaitUntil(() -> {
                    helper.assertTrue(fixture.level.getBlockState(front).isAir(), "Waiting for Open Space to open the wall");
                }).thenExecute(() -> {
                    openedAt[0] = fixture.level.getGameTime();
                    for (int depth = 0; depth < WALL_DEPTH; depth++) {
                        helper.assertTrue(fixture.level.getBlockState(wall.get(depth)).isAir() == depth < OPENED,
                                "Open Space must open the first " + OPENED + " of " + WALL_DEPTH + " blocks, block "
                                        + depth + " is " + fixture.level.getBlockState(wall.get(depth)));
                    }
                    float stamina = fixture.power().getStamina();
                    helper.assertTrue(stamina <= 1.0F, "The 225 cost must drain a 100 bar to 0, the bar held " + stamina);
                }).thenIdle(190).thenExecute(() -> {
                    for (int depth = 0; depth < OPENED; depth++) {
                        helper.assertTrue(fixture.level.getBlockState(wall.get(depth)).isAir(),
                                "Block " + depth + " came back before 200 ticks: "
                                        + (fixture.level.getGameTime() - openedAt[0]));
                    }
                }).thenWaitUntil(() -> {
                    for (int depth = 0; depth < OPENED; depth++) {
                        helper.assertTrue(fixture.level.getBlockState(wall.get(depth)).is(Blocks.STONE),
                                "Waiting for block " + depth + " to come back");
                    }
                }).thenExecute(() -> {
                    long elapsed = fixture.level.getGameTime() - openedAt[0];
                    helper.assertTrue(elapsed <= 205, "The blocks came back " + elapsed + " ticks after opening, not 200");
                    helper.assertTrue(TuskOpenSpaceLeaseData.get(fixture.level).activeCount() == 0,
                            "Restored blocks left a lease behind");
                }).thenSucceed();
            });
        });
    }

    @GameTest(template = "empty", batch = "tusk_open_space_whole", timeoutTicks = TuskFixture.TIMEOUT_TICKS + 100)
    public static void whatOpenSpaceTakesOutComesBackWhole(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskOpenWhole");
            ServerLevel level = fixture.level;
            BlockPos front = BlockPos.containing(fixture.feet).offset(0, 1, 3);
            BlockPos behind = front.south();
            TuskAct4NailGameTests.onFinish(helper, () -> level.removeBlockEntity(behind));
            List<BlockPos> passage = new ArrayList<>(wall(helper, fixture, front, 3));
            passage.addAll(wall(helper, fixture, front.above(), 1));
            wall(helper, fixture, front.below(), 1);
            int quietly = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
            BlockState door = Blocks.OAK_DOOR.defaultBlockState();
            level.setBlock(front, door, quietly);
            level.setBlock(front.above(), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), quietly);
            level.setBlock(behind, Blocks.BARREL.defaultBlockState(), quietly);
            var barrel = new FaultyBarrel(behind);
            barrel.setItem(0, new ItemStack(Items.DIAMOND));
            level.setBlockEntity(barrel);
            List<BlockState> before = passage.stream().map(level::getBlockState).toList();
            LivingComponentAction.getComponent(fixture.owner).entityAim.setTarget(new ActionTarget(front, Direction.NORTH));
            helper.runAfterDelay(1, () -> {
                barrel.faulty = true;
                // the game would save the chunk within the next ticks, and note the barrel as an error
                level.getChunkAt(behind).setUnsaved(false);
                fixture.click(TuskAddon.OPEN_SPACE_NAME);
                helper.startSequence().thenWaitUntil(() -> {
                    helper.assertTrue(level.getBlockState(front).isAir(), "Waiting for Open Space to open the door");
                }).thenExecute(() -> {
                    barrel.faulty = false;
                    List<BlockState> now = passage.stream().map(level::getBlockState).toList();
                    helper.assertTrue(now.stream().allMatch(BlockState::isAir) && lyingAround(fixture, front).isEmpty(),
                            "Of a door, a barrel that cannot be saved and a stone are left " + now + ", and there lie "
                                    + lyingAround(fixture, front));
                }).thenWaitUntil(() -> {
                    helper.assertTrue(!level.getBlockState(front).isAir(), "Waiting for the door to come back");
                }).thenExecute(() -> {
                    List<BlockState> now = passage.stream().map(level::getBlockState).toList();
                    helper.assertTrue(now.equals(before) && level.getBlockEntity(behind) == barrel
                                    && barrel.countItem(Items.DIAMOND) == 1 && lyingAround(fixture, front).isEmpty(),
                            "Instead of " + before + " came back " + now + ", with " + level.getBlockEntity(behind)
                                    + " that holds " + barrel.countItem(Items.DIAMOND) + " diamonds, and there lie "
                                    + lyingAround(fixture, front));
                }).thenSucceed();
            });
        });
    }

    // Without its lease the gap that the rewind brings back would stay for good.
    @GameTest(template = "empty", batch = "tusk_open_space_rewound", timeoutTicks = TuskFixture.TIMEOUT_TICKS + 400)
    public static void aPassageThatClosedSinceIsOpenAgainAfterARewind(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskOpenRewound");
            ServerLevel level = fixture.level;
            BlockPos front = BlockPos.containing(fixture.feet).offset(0, 1, 3);
            wall(helper, fixture, front, 2);
            AreaShape place = new AreaShape(front, 1, 1, 1);
            remembered = fixture.owner.getUUID();
            TuskAct4NailGameTests.onFinish(helper, () -> remembered = null);
            AreaWritten[] written = new AreaWritten[1];
            long[] rewoundAt = {-1L};
            helper.startSequence().thenWaitUntil(() -> {
                helper.assertTrue(AreaHistory.rememberedTicks(level, place) > 0, "Waiting for the place to be remembered");
            }).thenExecute(() -> {
                LivingComponentAction.getComponent(fixture.owner).entityAim
                        .setTarget(new ActionTarget(front, Direction.NORTH));
            }).thenIdle(1).thenExecute(() -> {
                fixture.click(TuskAddon.OPEN_SPACE_NAME);
            }).thenWaitUntil(() -> {
                helper.assertTrue(level.getBlockState(front).isAir(), "Waiting for Open Space to open the wall");
            }).thenWaitUntil(() -> {
                helper.assertTrue(level.getBlockState(front).is(Blocks.STONE), "Waiting for the passage to close");
            }).thenIdle(10).thenExecute(() -> {
                rewoundAt[0] = level.getGameTime();
                MinecraftServer server = level.getServer();
                var label = new AreaLabel(UUID.randomUUID(), TuskAddon.id("gametest_open_space"), null, new CompoundTag());
                TuskAct4NailGameTests.onFinish(helper, () -> AreaHistory.forgetWrite(server, label.id()));
                helper.assertTrue(WorldHistory.runAtSafePoint(server, () ->
                                written[0] = AreaHistory.planMoment(level, place, 30, AreaRules.NONE).write(label)),
                        "The safe point must take the rewind");
            }).thenWaitUntil(() -> {
                helper.assertTrue(level.getBlockState(front).isAir(),
                        "Waiting for the rewind to bring the gap back: " + written[0]);
            }).thenExecute(() -> {
                helper.assertTrue(TuskOpenSpaceLeaseData.get(level).activeCount() == 2,
                        "The passage that is open again has " + TuskOpenSpaceLeaseData.get(level).activeCount() + " leases");
            }).thenWaitUntil(() -> {
                helper.assertTrue(level.getBlockState(front).is(Blocks.STONE)
                        && level.getBlockState(front.south()).is(Blocks.STONE), "Waiting for the passage to close again");
            }).thenExecute(() -> {
                long elapsed = level.getGameTime() - rewoundAt[0];
                helper.assertTrue(elapsed <= 60, "The passage closed " + elapsed + " ticks after the rewind");
            }).thenSucceed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_open_space_refused", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void openSpaceNeedsAct4AndAnAimedBlock(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskOpenSpaceNo");
            var power = fixture.power();
            var ability = power.getAbility(TuskAddon.OPEN_SPACE_NAME);
            helper.assertTrue(ability instanceof TuskOpenSpaceAbility, "The moveset has no Open Space");
            var aim = LivingComponentAction.getComponent(fixture.owner).entityAim;
            aim.setTarget(ActionTarget.EMPTY);
            ConditionCheck check = ability.checkSpecificConditions(power);
            helper.assertTrue(!check.isPositive() && check.getWarning() == null,
                    "1.16 refused Open Space without a message when no block was aimed, got "
                            + (check.isPositive() ? "admitted" : check.getWarning()));
            BlockPos front = BlockPos.containing(fixture.feet).offset(0, 1, 3);
            wall(helper, fixture, front, 1);
            aim.setTarget(new ActionTarget(front, Direction.NORTH));
            helper.assertTrue(ability.checkSpecificConditions(power).isPositive(), "ACT4 refused Open Space at a wall");
            var state = TuskAddon.state(fixture.owner);
            for (int act = TuskAddon.ACT_1; act < TuskAddon.ACT_4; act++) {
                helper.assertTrue(state.selectAct(act), "Could not select ACT index " + act);
                helper.assertTrue(!ability.isAbilityAvailable(power), "ACT index " + act + " offers Open Space");
            }
            helper.assertTrue(state.selectAct(TuskAddon.ACT_4) && ability.isAbilityAvailable(power),
                    "ACT4 does not offer Open Space");
            helper.succeed();
        });
    }

    private static List<ItemEntity> lyingAround(TuskFixture fixture, BlockPos position) {
        return fixture.level.getEntitiesOfClass(ItemEntity.class, new AABB(position).inflate(6));
    }

    private static final class FaultyBarrel extends BarrelBlockEntity {
        private boolean faulty;

        private FaultyBarrel(BlockPos position) {
            super(position, Blocks.BARREL.defaultBlockState());
        }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            if (faulty) {
                throw new IllegalStateException("A barrel that cannot be saved");
            }
            super.saveAdditional(tag, registries);
        }
    }

    private static List<BlockPos> wall(GameTestHelper helper, TuskFixture fixture, BlockPos front, int depth) {
        List<BlockPos> wall = new ArrayList<>(depth);
        for (int index = 0; index < depth; index++) {
            BlockPos position = front.south(index);
            fixture.level.setBlockAndUpdate(position, Blocks.STONE.defaultBlockState());
            wall.add(position);
        }
        TuskAct4NailGameTests.onFinish(helper,
                () -> wall.forEach(position -> fixture.level.setBlockAndUpdate(position, Blocks.AIR.defaultBlockState())));
        return wall;
    }
}
