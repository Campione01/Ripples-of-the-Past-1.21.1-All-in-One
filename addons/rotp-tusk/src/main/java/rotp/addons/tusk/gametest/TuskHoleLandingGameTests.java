package rotp.addons.tusk.gametest;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.entity.HoleRecallTransit;
import rotp.addons.tusk.network.TuskRecallVisualPayload;

@GameTestHolder(TuskAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TuskHoleLandingGameTests {
    private TuskHoleLandingGameTests() {}

    @GameTest(template = "empty", batch = "tusk_hole_landing", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void recallFitsTheEnlargedPlayerAtBothEndsOfTransit(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var user = TuskNailGameTests.summon(helper, "TuskRecallUser", TuskAddon.ACT_3, 2);
            var victim = new TuskFixture(helper, "TuskRecallBody");
            var target = victim.owner;
            var level = user.level;
            BlockPos entry = BlockPos.containing(user.feet);
            Map<BlockPos, BlockState> original = new HashMap<>();
            TuskAct4NailGameTests.onFinish(helper, () -> original.forEach(level::setBlockAndUpdate));
            Consumer<BlockPos> stone = pos -> {
                original.putIfAbsent(pos.immutable(), level.getBlockState(pos));
                level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
            };
            BlockPos.betweenClosed(entry.offset(-3, -1, -3), entry.offset(3, -1, 8)).forEach(stone);
            target.setPos(user.feet.add(0, 0, 8));
            target.getAttribute(Attributes.SCALE).setBaseValue(2.0);
            target.refreshDimensions();
            victim.clearSpawnProtection();
            var standing = target.getDimensions(Pose.STANDING);
            helper.assertTrue(standing.height() > 3.5 && target.getBbWidth() > 1.1,
                    "The target must have twice the normal player dimensions");

            // The first direction in the ring leads along a two-block-high passage.
            BlockPos.betweenClosed(entry.above(2), entry.offset(0, 2, 2)).forEach(stone);
            user.owner.setOnGround(true);
            var hole = TuskHoleGameTests.floorHole(helper, user, 0, 6, true);
            TuskAct4NailGameTests.onFinish(helper, hole::discard);
            var control = TuskHoleGameTests.startControl(helper, user, hole);
            TuskAct4NailGameTests.onFinish(helper, () -> control.stop(false));
            TuskNailGameTests.resolved(user, "tusk_hole_recall");
            TuskNailGameTests.click(user, "tusk_hole_recall");
            var plan = user.drainPayload(TuskRecallVisualPayload.class);
            helper.assertTrue(plan != null && plan.entityId() == target.getId() && HoleRecallTransit.busy(target),
                    "The controlled hole did not begin recalling the player");
            helper.assertTrue(level.noCollision(target, standing.makeBoundingBox(plan.landing())),
                    "The first landing put the enlarged player through the passage ceiling");

            // Close that exit before the actual move. A different direction must still fit at commit.
            stone.accept(BlockPos.containing(plan.landing()).above(2));
            float[] arrivalHealth = new float[1];
            helper.startSequence().thenIdle(HoleRecallTransit.IN_TICKS + 1).thenExecute(() -> {
                var committed = user.drainPayload(TuskRecallVisualPayload.class);
                Vec3 feet = target.position();
                helper.assertTrue(committed != null && committed.entityId() == target.getId() && committed.started() >= 0
                                && feet.distanceTo(committed.landing()) < 0.01 && feet.distanceTo(user.feet) < 3.5
                                && feet.distanceTo(plan.landing()) > 0.5,
                        "Recall did not move the player to the replacement exit: " + feet);
                helper.assertTrue(level.getBlockState(target.blockPosition().below()).is(Blocks.STONE)
                                && level.noCollision(target, target.getBoundingBox()) && !target.isInWall(),
                        "The enlarged body was not clear above the stone floor at " + feet);
                // Recall itself deals contact damage. Only the landing must leave health unchanged.
                arrivalHealth[0] = target.getHealth();
            }).thenIdle(HoleRecallTransit.OUT_TICKS).thenExecute(() -> {
                victim.tickPlayer();
                helper.assertTrue(!HoleRecallTransit.busy(target) && target.isAlive()
                                && target.getHealth() == arrivalHealth[0] && !target.isInWall(),
                        "The landing hurt the player after recall");
            }).thenSucceed();
        });
    }
}
