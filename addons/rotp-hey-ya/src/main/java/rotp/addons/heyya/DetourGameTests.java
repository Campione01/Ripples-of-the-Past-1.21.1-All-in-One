package rotp.addons.heyya;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(HeyYaMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class DetourGameTests {
    // GameTest positions start at the structure block. The template's stone floor is at Y=1.
    private static final int TRACK_Y = 2;
    private static final Vec3 STRIDE = new Vec3(0.4D, 0.0D, 0.0D);

    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID, timeoutTicks = 40)
    public static void detourCrossesBrushAndLedgesWhileSprinting(GameTestHelper helper) {
        helper.runAfterDelay(2, () -> {
            ServerPlayer user = HeyYaGameTests.summon(helper);
            try {
                Vec3 start = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, TRACK_Y, 2)));
                user.setPos(start);
                user.setSprinting(true);
                double sprint = speed(user);
                helper.assertTrue(user.maxUpStep() < 1.0F, "Expected the ordinary player step before Detour");
                Blocks.COBWEB.defaultBlockState().entityInside(user.level(), user.blockPosition(), user);
                HeyYaGameTests.press(user, HeyYaMod.DETOUR.get());
                helper.assertTrue(near(speed(user), sprint * 1.35D), "Detour did not multiply the sprint speed");
                helper.assertTrue(near(stride(user), 0.4D), "Detour failed to leave an existing cobweb");
                Blocks.SWEET_BERRY_BUSH.defaultBlockState().entityInside(user.level(), user.blockPosition(), user);
                helper.assertTrue(near(stride(user), 0.4D), "A berry bush slowed the sprint");
                helper.assertTrue(near(speedOnSoulSand(helper, user), 0.5D), "Soul sand slowed the sprint");

                helper.setBlock(3, TRACK_Y, 2, Blocks.STONE);
                user.setPos(start);
                user.setOnGround(true);
                user.move(MoverType.SELF, new Vec3(0.9D, -0.01D, 0.0D));
                helper.assertTrue(near(user.getY(), start.y + 1.0D) && user.getX() > start.x + 0.8D,
                        "Detour failed to step over a one-block ledge");
                float health = user.getHealth();
                user.causeFallDamage(9.0F, 1.0F, user.damageSources().fall());
                helper.assertTrue(user.getHealth() == health, "The sprinting user took fall damage");

                user.setSprinting(false);
                helper.assertTrue(user.maxUpStep() < 1.0F && speedOnSoulSand(helper, user) < 0.3D,
                        "Walking retained the Detour step or terrain immunity");
                Blocks.COBWEB.defaultBlockState().entityInside(user.level(), user.blockPosition(), user);
                helper.assertTrue(stride(user) < 0.2D, "Walking retained the cobweb immunity");
            } finally {
                HeyYaGameTests.remove(user);
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID, timeoutTicks = 40)
    public static void detourProtectsMountAndRiderUntilRecall(GameTestHelper helper) {
        helper.runAfterDelay(2, () -> {
            ServerPlayer user = HeyYaGameTests.summon(helper);
            Horse mount = horse(helper, 3);
            try {
                helper.assertTrue(user.startRiding(mount, true), "Could not ride the test horse");
                double normal = speed(mount);
                float riderHealth = user.getHealth();
                float horseHealth = mount.getHealth();
                HeyYaGameTests.press(user, HeyYaMod.DETOUR.get());
                helper.assertTrue(near(speed(mount), normal * 1.35D), "Detour failed to speed up the mount");
                Blocks.COBWEB.defaultBlockState().entityInside(mount.level(), mount.blockPosition(), mount);
                helper.assertTrue(near(stride(mount), 0.4D), "A cobweb caught the mount");
                mount.causeFallDamage(12.0F, 1.0F, mount.damageSources().fall());
                helper.assertTrue(user.getHealth() == riderHealth && mount.getHealth() == horseHealth,
                        "The horse landing injured the rider or mount");

                HeyYaMod.HEY_YA.get().forceUnsummon(user, StandPower.get(user));
                helper.assertTrue(near(speed(mount), normal), "Recall left the horse accelerated");
                mount.causeFallDamage(12.0F, 1.0F, mount.damageSources().fall());
                helper.assertTrue(user.getHealth() < riderHealth && mount.getHealth() < horseHealth,
                        "Recall left the rider or mount immune to a real landing");
            } finally {
                user.stopRiding();
                HeyYaGameTests.remove(user);
                mount.discard();
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID, timeoutTicks = 230)
    public static void detourTransfersAndExpiresAfterTwoHundredTicks(GameTestHelper helper) {
        ServerPlayer user = HeyYaGameTests.summon(helper);
        Horse first = horse(helper, 2);
        Horse second = horse(helper, 5);
        double normal = speed(second);
        long start = helper.getLevel().getGameTime();
        double[] lastSpeed = new double[1];
        Runnable cleanup = () -> {
            user.stopRiding();
            HeyYaGameTests.remove(user);
            first.discard();
            second.discard();
        };
        try {
            double original = speed(first);
            helper.assertTrue(user.startRiding(first, true), "Could not ride the first horse");
            HeyYaGameTests.press(user, HeyYaMod.DETOUR.get());
            helper.assertTrue(HeyYaState.view(user).detourUntil() == start + 200 && near(speed(first), original * 1.35D),
                    "Detour did not start a 200-tick ride");
            user.stopRiding();
            helper.assertTrue(near(speed(first), original), "Dismount left the first horse accelerated");
            helper.assertTrue(user.startRiding(second, true), "Could not ride the second horse");
        } catch (RuntimeException | Error failure) {
            cleanup.run();
            throw failure;
        }
        helper.runAfterDelay(199, () -> lastSpeed[0] = speed(second));
        helper.runAfterDelay(201, () -> {
            try {
                helper.assertTrue(near(lastSpeed[0], normal * 1.35D), "The new mount lost the bonus before expiry");
                helper.assertTrue(near(speed(second), normal) && HeyYaState.view(user).detourUntil() == 0,
                        "Detour left its timer or speed on the new mount after expiry");
            } finally {
                cleanup.run();
            }
            helper.succeed();
        });
    }

    private static Horse horse(GameTestHelper helper, int x) {
        Horse horse = helper.spawn(EntityType.HORSE, new BlockPos(x, TRACK_Y, 4));
        horse.setNoAi(true);
        horse.setTamed(true);
        horse.equipSaddle(new ItemStack(Items.SADDLE), SoundSource.NEUTRAL);
        return horse;
    }

    private static double stride(LivingEntity mover) {
        double before = mover.getX();
        mover.move(MoverType.SELF, STRIDE);
        return mover.getX() - before;
    }

    private static double speedOnSoulSand(GameTestHelper helper, ServerPlayer user) {
        BlockPos sand = new BlockPos(2, TRACK_Y, 5);
        helper.setBlock(sand, Blocks.SOUL_SAND);
        user.setPos(Vec3.atBottomCenterOf(helper.absolutePos(sand)).add(0, 0.875D, 0));
        user.setDeltaMovement(0.5D, 0.0D, 0.0D);
        user.move(MoverType.SELF, new Vec3(0.0D, -0.01D, 0.0D));
        return user.getDeltaMovement().x;
    }

    private static double speed(LivingEntity entity) {
        return entity.getAttributeValue(Attributes.MOVEMENT_SPEED);
    }

    private static boolean near(double a, double b) {
        return Math.abs(a - b) < 1.0E-5D;
    }
}
