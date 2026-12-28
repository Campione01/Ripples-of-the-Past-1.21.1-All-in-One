package rotp.addons.tusk.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.ability.Act2Nails;
import rotp.addons.tusk.compat.TuskGoldenSpin;
import rotp.addons.tusk.entity.NailHoleEntity;
import rotp.core.init.ModGamerules;
import rotp.core.powersystem.entityaction.ActionPhase;

@GameTestHolder(TuskAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TuskBlockBarrageGameTests {
    private TuskBlockBarrageGameTests() {}

    @GameTest(template = "empty", batch = "tusk_block_barrage_1", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void perfectNailBarragesBlocksUntilBedrock(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskBlockRush");
            var stand = fixture.stand();
            var state = TuskAddon.state(fixture.owner);
            BlockPos first = prepareLine(helper, fixture);
            helper.runAfterDelay(2, () -> TuskAct4NailGameTests.fire(helper, fixture, Act2Nails.FULL_CHARGE, true, nail -> {
                helper.assertTrue(state.isNailMode() && nail.carrierGolden() && stand.carriesNail(nail)
                                && TuskGoldenSpin.amount(fixture.owner) == 400 && state.getNailCount() == 9,
                        "The Nail Mode shot must carry Perfect Golden Spin and spend half the gauge and one nail");
                // The trigger belongs to the shot, even if the user leaves Nail Mode before impact.
                state.toggleNailMode();
                helper.startSequence().thenWaitUntil(() ->
                        helper.assertTrue(nail.isRemoved(), "Waiting for the nail to reach the stone")
                ).thenExecute(() -> watchBarrage(helper, fixture, first));
            }));
        });
    }

    private static void watchBarrage(GameTestHelper helper, TuskFixture fixture, BlockPos first) {
        var stand = fixture.stand();
        var state = TuskAddon.state(fixture.owner);
        var action = stand.getCurStandAction();
        helper.assertTrue(stand.isBlockBarrage() && action != null
                        && action.isOfAbility(fixture.power().getAbility("tusk_block_barrage"))
                        && action.getPhase() == ActionPhase.WINDUP && action.getCurPhaseLength() == 4
                        && action.phasesLength.getFloat(ActionPhase.PERFORM) == 60
                        && action.phasesLength.getFloat(ActionPhase.RECOVERY) == 8,
                "The paid nail did not start the 4/60/8 block barrage on impact");
        helper.assertTrue(!stand.beginAdvance(), "Advance stacked with the block barrage");
        helper.assertTrue(fixture.level.getBlockState(first).is(Blocks.STONE),
                "The shot broke the stone before the windup");
        helper.assertTrue(fixture.level.getEntities(TuskAddon.NAIL_HOLE_ENTITY.get(),
                hole -> hole.ownedBy(fixture.owner)).isEmpty(), "The block barrage also left a nail hole");
        // Add the bystander after impact so the projectile cannot home in on it.
        var bystander = fixture.spawnStillZombie(Vec3.atBottomCenterOf(first.below().north()));
        float health = bystander.getHealth();
        helper.startSequence().thenWaitUntil(() ->
                helper.assertTrue(fixture.level.isEmptyBlock(first), "The barrage did not break the first stone")
        ).thenExecute(() -> {
            helper.assertTrue(action.getPhase() == ActionPhase.PERFORM
                            && fixture.level.getBlockState(first.south()).is(Blocks.STONE),
                    "The first strike must break one stone during the barrage");
        }).thenIdle(1).thenExecute(() -> {
            helper.assertTrue(fixture.level.getBlockState(first.south()).is(Blocks.STONE),
                    "The barrage struck on consecutive ticks");
        }).thenIdle(1).thenExecute(() -> {
            helper.assertTrue(fixture.level.isEmptyBlock(first.south()),
                    "The next strike did not break the second stone");
        }).thenIdle(68).thenExecute(() -> {
            helper.assertTrue(!stand.isNailAssaultBusy() && stand.getCurStandAction() == null,
                    "The block barrage did not release ACT4");
            helper.assertTrue(fixture.level.getBlockState(first.south(2)).is(Blocks.BEDROCK)
                            && fixture.level.getBlockState(first.south(3)).is(Blocks.STONE),
                    "The barrage broke or passed through bedrock");
            helper.assertTrue(bystander.getHealth() == health && state.getNailCount() == 9,
                    "The block barrage hurt a bystander or spent another nail");
        }).thenSucceed();
    }

    @GameTest(template = "empty", batch = "tusk_block_barrage_2", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void halfGaugeInNailModeLeavesAnOrdinaryHole(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskBlockHole");
            BlockPos first = prepareLine(helper, fixture);
            helper.runAfterDelay(2, () -> TuskAct4NailGameTests.fire(helper, fixture, Act2Nails.FULL_CHARGE, 0.5F, nail -> {
                helper.assertTrue(TuskAddon.state(fixture.owner).isNailMode() && nail.isGolden() && !nail.carrierGolden()
                                && TuskGoldenSpin.amount(fixture.owner) == 400,
                        "Expected a fully charged ordinary nail at half gauge in Nail Mode");
                helper.runAfterDelay(12, () -> {
                    var holes = fixture.level.getEntities(TuskAddon.NAIL_HOLE_ENTITY.get(),
                            hole -> hole.ownedBy(fixture.owner));
                    helper.assertTrue(nail.isRemoved() && holes.size() == 1 && holes.getFirst().getAct() == TuskAddon.ACT_4
                                    && !holes.getFirst().isInfiniteHole() && !holes.getFirst().carrierGolden(),
                            "The half-gauge nail did not leave one ordinary ACT4 hole");
                    helper.assertTrue(!fixture.stand().isNailAssaultBusy()
                                    && fixture.level.getBlockState(first).is(Blocks.STONE),
                            "A half gauge triggered the block barrage");
                    helper.succeed();
                });
            }));
        });
    }

    private static BlockPos prepareLine(GameTestHelper helper, TuskFixture fixture) {
        var rule = fixture.level.getGameRules().getRule(ModGamerules.BREAK_BLOCKS);
        boolean before = rule.get();
        TuskAct4NailGameTests.onFinish(helper, () -> rule.set(before, fixture.level.getServer()));
        rule.set(true, fixture.level.getServer());
        BlockPos first = fixture.owner.blockPosition().above().south(6);
        for (int i = 0; i < 4; i++) {
            BlockPos pos = first.south(i);
            var previous = fixture.level.getBlockState(pos);
            TuskAct4NailGameTests.onFinish(helper, () -> fixture.level.setBlockAndUpdate(pos, previous));
            fixture.level.setBlockAndUpdate(pos, (i == 2 ? Blocks.BEDROCK : Blocks.STONE).defaultBlockState());
        }
        TuskAct4NailGameTests.onFinish(helper, () -> fixture.level.getEntities(TuskAddon.NAIL_HOLE_ENTITY.get(),
                hole -> hole.ownedBy(fixture.owner)).forEach(NailHoleEntity::discard));
        TuskNailGameTests.click(fixture, "tusk_nail_mode");
        return first;
    }
}
