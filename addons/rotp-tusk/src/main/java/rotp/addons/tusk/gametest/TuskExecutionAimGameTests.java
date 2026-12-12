package rotp.addons.tusk.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.tusk.GameTestChunkTickets;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.ability.TuskExecutionAbility;
import rotp.addons.tusk.compat.TuskSpinApi;
import rotp.addons.tusk.util.ExecutionShot;

@GameTestHolder(TuskAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TuskExecutionAimGameTests {
    private TuskExecutionAimGameTests() {}

    @GameTest(template = "empty", batch = "tusk_b6_aim", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void executionKeepsTheDistantRiderTargetThroughTheLift(GameTestHelper helper) {
        BlockPos start = helper.absolutePos(BlockPos.ZERO);
        var tickets = GameTestChunkTickets.aroundOrigin(helper);
        tickets.coverBox(start.getX(), start.getZ(), start.getX(), start.getZ() + 64);
        tickets.whenTicking(() -> {}, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskExecAim");
            var user = fixture.owner;
            var stand = fixture.stand();
            var horse = EntityType.HORSE.create(fixture.level);
            helper.assertTrue(horse != null, "Could not create the Execution mount");
            horse.setNoAi(true);
            horse.setNoGravity(true);
            horse.setTamed(true);
            horse.setPos(fixture.feet);
            TuskAct4NailGameTests.onFinish(helper, horse::discard);
            helper.assertTrue(fixture.level.addFreshEntity(horse) && user.startRiding(horse, true), "Could not mount");
            horse.positionRider(user);
            var target = fixture.spawnStillZombie(fixture.feet.add(0, 0, 48));
            var decoy = fixture.spawnStillZombie(fixture.feet.add(3, 0, 9));
            Vec3 eye = user.getEyePosition();
            Vec3 center = target.getBoundingBox().getCenter();
            Vec3 aim = center.subtract(eye);
            user.setYRot(0.0F);
            user.setXRot((float) Math.toDegrees(-Math.atan2(aim.y, aim.horizontalDistance())));
            TuskSpinApi.reportGoldenSpin(user, true, 1.0F);
            helper.assertTrue(stand.beginExecution(), "Could not start the mounted Execution");

            int age = TuskExecutionAbility.SHOT_TICK;
            Vec3 raised = ExecutionShot.camera(user, age);
            Vec3 ray = user.getLookAngle().scale(64);
            var box = target.getBoundingBox();
            helper.assertTrue(box.clip(eye, eye.add(ray)).isPresent() && box.clip(raised, raised.add(ray)).isEmpty(),
                    "Setup must put the zombie under the original reticle and below the lifted one");
            Vec3 muzzle = ExecutionShot.muzzle(user, age);
            BlockPos wall = BlockPos.containing(eye.lerp(center, 0.15));
            var previous = fixture.level.getBlockState(wall);
            try {
                fixture.level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
                Vec3 blocked = ExecutionShot.direction(user, muzzle, age);
                helper.assertTrue(box.clip(muzzle, muzzle.add(blocked.scale(64))).isEmpty(),
                        "Execution acquired a rider target hidden behind stone");
            } finally {
                fixture.level.setBlockAndUpdate(wall, previous);
            }

            TuskExecutionAbility.fire(stand, user, fixture.level);
            var nails = fixture.level.getEntities(TuskAddon.NAIL_ENTITY.get(), nail -> nail.getOwner() == user);
            TuskAct4NailGameTests.onFinish(helper, () -> nails.forEach(nail -> nail.discard()));
            helper.assertTrue(nails.size() == 1, "Expected exactly one Execution nail");
            var nail = nails.getFirst();
            Vec3 end = nail.position().add(nail.getDeltaMovement().normalize().scale(64));
            helper.assertTrue(box.clip(nail.position(), end).isPresent(),
                    "The Execution nail flew over the rider's target at 48 blocks");
            helper.assertTrue(nail.tracks(target) && !nail.tracks(decoy),
                    "The nearby off-axis zombie took the distant reticle lock");
            helper.succeed();
        });
    }
}
