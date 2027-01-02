package rotp.addons.wonderofu.gametest;

import com.mojang.logging.LogUtils;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.monster.Vindicator;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;
import rotp.addons.wonderofu.WonderOfUAddon;
import rotp.addons.wonderofu.entity.WonderOfUStandEntity;
import rotp.core.api.timestop.StoppedTime;
import rotp.core.gametest.GameTestTimeStops;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;

/** Owner, 2026-12-31: while a stop of time holds its user, the calamity still softens a blow, but turns none back. */
@GameTestHolder("rotp_wou_car")
@PrefixGameTestTemplate(false)
public final class WonderOfUStoppedTimeGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    // in health; the calamity lets a fifth of it through
    private static final float VINDICATORS_BLOW = 5.0F;

    private WonderOfUStoppedTimeGameTests() {}

    @GameTest(template = "empty", batch = "wou_still", timeoutTicks = 40)
    public static void aFrozenUsersCalamityTurnsNoBlowBack(GameTestHelper helper) {
        Pig user = helper.spawnWithNoFreeWill(EntityType.PIG, 1, 2, 1);
        // no undead: they take no poison
        Vindicator striker = helper.spawnWithNoFreeWill(EntityType.VINDICATOR, 2, 2, 1);
        striker.addEffect(new MobEffectInstance(ModStatusEffects.TIME_STOP, 200));
        StandPower power = PowerClass.STAND.attachGet(user);
        GameTestTimeStops.Held stop = null;
        try {
            power.setStand(WonderOfUAddon.WONDER_OF_YOU.get());
            helper.assertTrue(power.getPowerType().summon(user, power), "Fixture: Wonder of U was not summoned");
            ((WonderOfUStandEntity) power.getSummonedStandEntity()).setPassiveEnabled(true);
            stop = GameTestTimeStops.hold(helper, user.chunkPosition(), 3, 200);
            helper.assertTrue(StoppedTime.holds(user) && StoppedTime.movesIn(striker), "Fixture: the stop holds the wrong ones");

            float before = user.getHealth();
            striker.doHurtTarget(user);
            float inTheStop = before - user.getHealth();
            helper.assertTrue(inTheStop > 0.0F && inTheStop < VINDICATORS_BLOW / 2.0F
                            && striker.getHealth() == striker.getMaxHealth() && !striker.hasEffect(MobEffects.POISON),
                    "The frozen user turned the blow back: striker " + striker.getHealth() + ", the blow took " + inTheStop);

            stop.release();
            user.setHealth(before);
            user.invulnerableTime = 0;
            striker.doHurtTarget(user);
            float afterwards = before - user.getHealth();
            helper.assertTrue(afterwards > 0.0F && afterwards < VINDICATORS_BLOW / 2.0F
                            && striker.getHealth() < striker.getMaxHealth() && striker.hasEffect(MobEffects.POISON),
                    "The blow was not turned back as time resumed: striker " + striker.getHealth() + ", the blow took "
                            + afterwards);
            LOGGER.info("R778_WOU_STILL_PASS reflection ");
        }
        finally {
            if (stop != null) {
                stop.release();
            }
            if (power.isSummoned()) {
                power.getPowerType().forceUnsummon(user, power);
            }
            striker.discard();
            user.discard();
        }
        helper.succeed();
    }
}
