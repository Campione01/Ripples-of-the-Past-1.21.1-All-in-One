package rotp.addons.d4c;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Zombie;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.timestop.StoppedTime;
import rotp.core.gametest.GameTestTimeStops;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.PowerClass;

/**
 * Owner, 2026-12-31: while a stop of time holds its user, Love Train's wall still stands, but passes no misfortune on.
 */
@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CStoppedTimeGameTests {
    private D4CStoppedTimeGameTests() {}

    @GameTest(template = "empty", batch = "d4cStillMisfortune", timeoutTicks = 40)
    public static void aFrozenUsersLoveTrainPassesNoMisfortuneOn(GameTestHelper helper) {
        Zombie user = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 1, 2, 1);
        Zombie striker = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 2, 2, 1);
        Cow bystander = helper.spawnWithNoFreeWill(EntityType.COW, 3, 2, 1);
        PowerClass.STAND.attachGet(user).setStand(D4CAddon.D4C.get());
        user.addEffect(new MobEffectInstance(D4CAddon.LOVE_TRAIN, 200));
        striker.addEffect(new MobEffectInstance(ModStatusEffects.TIME_STOP, 200));
        GameTestTimeStops.Held stop = GameTestTimeStops.hold(helper, user.chunkPosition(), 3, 200);
        try {
            helper.assertTrue(StoppedTime.holds(user) && StoppedTime.movesIn(striker), "Fixture: the stop holds the wrong ones");
            striker.doHurtTarget(user);
            helper.assertTrue(isUnhurt(user), "The wall did not stand in the stop: " + user.getHealth());
            helper.assertTrue(isUnhurt(striker) && isUnhurt(bystander), "The frozen user's misfortune was passed on: striker "
                    + striker.getHealth() + ", bystander " + bystander.getHealth());

            stop.release();
            striker.doHurtTarget(user);
            helper.assertTrue(isUnhurt(user) && !(isUnhurt(striker) && isUnhurt(bystander)),
                    "The misfortune was not passed on as time resumed: user " + user.getHealth());
        }
        finally {
            stop.release();
            bystander.discard();
            striker.discard();
            user.discard();
        }
        helper.succeed();
    }

    private static boolean isUnhurt(LivingEntity body) {
        return body.getHealth() == body.getMaxHealth();
    }
}
