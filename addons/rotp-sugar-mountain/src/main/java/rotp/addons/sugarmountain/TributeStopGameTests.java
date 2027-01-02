package rotp.addons.sugarmountain;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.timestop.StoppedTime;
import rotp.core.gametest.GameTestTimeStops;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(SugarMountainAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TributeStopGameTests {
    @GameTest(template = "empty", templateNamespace = SugarMountainAddon.MOD_ID, batch = "sugar_coin_stop", timeoutTicks = 40)
    public static void aFrozenDebtorKeepsTheRemainingTerm(GameTestHelper helper) {
        var user = helper.spawnWithNoFreeWill(EntityType.COW, 1, 2, 1);
        var debtor = helper.spawnWithNoFreeWill(EntityType.IRON_GOLEM, 1, 2, 3);
        user.setNoGravity(true);
        debtor.setNoGravity(true);
        var power = PowerClass.STAND.attachGet(user);
        power.setStand(SugarStand.TYPE.get());
        power.setStamina(power.getMaxStamina());
        helper.assertTrue(SugarStand.TYPE.get().summon(user, power) && SugarStand.tribute(user, debtor),
                "The first coin was refused");
        int term = SugarStand.remaining(debtor);
        var stop = GameTestTimeStops.hold(helper, debtor.chunkPosition(), 1, 40);
        helper.runAfterDelay(5, () -> {
            helper.assertTrue(StoppedTime.holds(debtor) && term == 160 && SugarStand.remaining(debtor) == term,
                    "The frozen debtor has " + SugarStand.remaining(debtor) + " ticks left of " + term);
            stop.release();
            helper.runAfterDelay(3, () -> {
                helper.assertTrue(SugarStand.remaining(debtor) == term - 3, "The debt did not resume at its old age");
                debtor.discard();
                user.discard();
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", templateNamespace = SugarMountainAddon.MOD_ID, batch = "sugar_lure_stop", timeoutTicks = 80)
    public static void theLureOutlastsAStopThatHoldsTheOneTried(GameTestHelper helper) {
        var user = helper.spawnWithNoFreeWill(EntityType.COW, 1, 2, 1);
        var tried = helper.spawnWithNoFreeWill(EntityType.IRON_GOLEM, 1, 2, 3);
        user.setNoGravity(true);
        tried.setNoGravity(true);
        helper.assertTrue(Tribute.test(user, tried), "The lure was refused");
        var stop = GameTestTimeStops.hold(helper, tried.chunkPosition(), 1, 70);
        helper.runAfterDelay(50, () -> {
            stop.release();
            helper.runAfterDelay(2, () -> {
                user.hurt(tried.damageSources().mobAttack(tried), 1.0F);
                helper.assertTrue(tried.getHealth() < tried.getMaxHealth(), "The lure ran out while nobody could take it");
                tried.discard();
                user.discard();
                helper.succeed();
            });
        });
    }
}
