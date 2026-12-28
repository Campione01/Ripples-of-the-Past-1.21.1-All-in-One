package rotp.addons.tusk.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.ability.TuskShockwave;
import rotp.core.api.stand.MeleeReachProfile;
import rotp.core.api.stand.StandMeleeReachQuery;
import rotp.core.impl.stands._entitybase.StandEntityManualControlToggle;
import rotp.core.powersystem.ability.condition.ConditionCheck;

/** Owner 2026-12-17: ACT4 strikes as an attack distance Stand (full strength to 11 blocks); ACT1-3 are not melee. */
@GameTestHolder(TuskAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TuskMeleeReachGameTests {
    private static final String MANUAL_CONTROL = "manual_control";
    private static final String ACT4_ONLY = "rotp_t.manual_control.act4_only";

    private TuskMeleeReachGameTests() {}

    @GameTest(template = "empty", batch = "tusk_melee_reach_acts", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void onlyAct4StrikesAsAnAttackDistanceStand(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskMeleeReach");
            var stand = fixture.stand();
            var state = TuskAddon.state(fixture.owner);
            for (int act = TuskAddon.ACT_1; act <= TuskAddon.ACT_4; act++) {
                helper.assertTrue(state.selectAct(act), "Could not select ACT index " + act);
                MeleeReachProfile profile = StandMeleeReachQuery.profile(stand);
                if (act == TuskAddon.ACT_4) {
                    double full = StandMeleeReachQuery.fullStrengthRange(stand, fixture.owner);
                    helper.assertTrue(profile.group() == MeleeReachProfile.Group.ATTACK_DISTANCE
                                    && profile.fullStrengthRange() == 11.0D && !profile.hasFarthestReach()
                                    && Math.abs(full - 11.0D) < 1.0E-6D,
                            "ACT4 must strike as an attack distance Stand at full strength to 11 blocks, got " + profile
                                    + " reaching " + full);
                } else {
                    helper.assertTrue(profile.group() == MeleeReachProfile.Group.NONE,
                            "ACT index " + act + " must not follow the melee reach rule, got " + profile);
                }
            }
            helper.succeed();
        });
    }

    // ACT1's scratch shockwave goes 5 blocks at size 1; the user's body size scales it.
    @GameTest(template = "empty", batch = "tusk_scratch_size", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void theScratchShockwaveReachesByTheUsersBodySize(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskNailGameTests.summon(helper, "TuskScratchSize", TuskAddon.ACT_1, 3);
            fixture.owner.setXRot(-90.0F);
            for (double size : new double[] {0.5, 1.0, 2.0}) {
                fixture.owner.getAttribute(Attributes.SCALE).setBaseValue(size);
                boolean near = scratches(fixture, 4.0);
                boolean far = scratches(fixture, 6.5);
                helper.assertTrue(near == size >= 1.0 && far == size > 1.0, "At size " + size
                        + " the shockwave hurt a zombie 4 blocks away: " + near + ", 6.5 blocks away: " + far);
            }
            helper.succeed();
        });
    }

    private static boolean scratches(TuskFixture fixture, double up) {
        var zombie = fixture.spawnStillZombie(fixture.owner.getEyePosition().add(0.0, up, 0.0));
        TuskShockwave.release(fixture.owner);
        boolean hurt = zombie.getHealth() < zombie.getMaxHealth();
        zombie.discard();
        return hurt;
    }

    @GameTest(template = "empty", batch = "tusk_melee_reach_manual", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void onlyAct4IsTakenOverWithTheManualControlKey(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskManualAct");
            var power = fixture.power();
            var stand = fixture.stand();
            var state = TuskAddon.state(fixture.owner);
            var toggle = power.getAbility(MANUAL_CONTROL);
            helper.assertTrue(toggle != null, "Tusk has no manual control key");
            for (int act = TuskAddon.ACT_1; act < TuskAddon.ACT_4; act++) {
                helper.assertTrue(state.selectAct(act), "Could not select ACT index " + act);
                ConditionCheck check = toggle.checkSpecificConditions(power);
                Component warning = check.getWarning();
                helper.assertTrue(!check.isPositive() && warning != null
                                && warning.getContents() instanceof TranslatableContents text && text.getKey().equals(ACT4_ONLY),
                        "ACT index " + act + " must refuse the manual control key with " + ACT4_ONLY + ", got "
                                + (check.isPositive() ? "admitted" : warning));
                StandEntityManualControlToggle.on(fixture.level, stand);
                helper.assertTrue(!stand.isManuallyControlled(), "ACT index " + act + " was taken over");
            }
            helper.assertTrue(state.selectAct(TuskAddon.ACT_4), "Could not select ACT4");
            helper.assertTrue(toggle.checkSpecificConditions(power).isPositive(), "ACT4 refused the manual control key");
            StandEntityManualControlToggle.on(fixture.level, stand);
            helper.assertTrue(stand.isManuallyControlled(), "ACT4 could not be taken over");
            helper.assertTrue(state.selectAct(TuskAddon.ACT_3), "Could not select ACT3");
            helper.assertTrue(!stand.isManuallyControlled(), "A change to ACT3 left the Stand under manual control");
            helper.succeed();
        });
    }
}
