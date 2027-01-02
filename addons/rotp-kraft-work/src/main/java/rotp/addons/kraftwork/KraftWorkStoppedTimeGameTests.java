package rotp.addons.kraftwork;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.kraftwork.state.KraftWorkLockService;
import rotp.core.api.timestop.StoppedTime;
import rotp.core.gametest.GameTestTimeStops;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;

/** Owner, 2026-12-31: a user whom a stop of time holds locks no hand that strikes them. */
@GameTestHolder(KraftWorkAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KraftWorkStoppedTimeGameTests {
    private KraftWorkStoppedTimeGameTests() {}

    @GameTest(template = "empty", batch = "kraft_work_still", timeoutTicks = 40)
    public static void aFrozenUserLocksNoHandThatStrikesThem(GameTestHelper helper) {
        Zombie user = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 1, 2, 1);
        Zombie striker = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 2, 2, 1);
        striker.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        striker.addEffect(new MobEffectInstance(ModStatusEffects.TIME_STOP, 200));
        StandPower power = PowerClass.STAND.attachGet(user);
        GameTestTimeStops.Held stop = null;
        try {
            power.setStand(KraftWorkAddon.KRAFT_WORK.get());
            power.skipProgression();
            power.setStamina(power.getMaxStamina());
            helper.assertTrue(KraftWorkAddon.KRAFT_WORK.get().summon(user, power), "Fixture: Kraft Work was not summoned");
            KraftWorkAddon.userState(user).setBlockingItems(true);
            stop = GameTestTimeStops.hold(helper, user.chunkPosition(), 3, 200);
            helper.assertTrue(StoppedTime.holds(user) && StoppedTime.movesIn(striker), "Fixture: the stop holds the wrong ones");

            float before = user.getHealth();
            striker.doHurtTarget(user);
            helper.assertTrue(user.getHealth() < before && !KraftWorkLockService.hasAnyLockEffect(striker),
                    "The frozen user locked the hand that struck them; health " + before + " to " + user.getHealth());

            stop.release();
            user.invulnerableTime = 0;
            striker.doHurtTarget(user);
            helper.assertTrue(KraftWorkLockService.hasAnyLockEffect(striker), "The user locked no hand as time resumed");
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
