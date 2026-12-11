package rotp.addons.kingcrimson.gametest;

import javax.annotation.Nullable;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.KingCrimsonConfig;
import rotp.addons.kingcrimson.ability.KingCrimsonTimeEraseAbility.TimeEraseAction;
import rotp.addons.kingcrimson.state.KingCrimsonTemporalState.EraseKind;
import rotp.addons.kingcrimson.state.KingCrimsonTemporalStateService;
import rotp.core.JojoModConfig;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.timestop.TimeStopLearning;

/**
 * UF4-CK-D04, the owner's rule of 2026-11-26 (PLAN 1603, 1666): Time Erase charges for 15 ticks and its wind-up is the
 * first 8; as Star Platinum's time stop, a push of at least timeStopWindupPush or a stun breaks the charge, never damage.
 * Broken inside the wind-up it leaves nothing; broken later it erases at once for the charge so far; broken between a
 * double press's two presses it leaves the second press no emergency erase, the two presses a held barrage holds back
 * included. A stunned user cannot begin it. A Hamon shock is a stun to it.
 */
@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonEraseWindupGameTests {
    // the owner's numbers, not read from the product
    private static final int CHARGE = 15;
    private static final int WINDUP = 8;

    private KingCrimsonEraseWindupGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_windup_timing")
    public static void theEraseChargesFifteenTicksAndALetGoFromTheEighthStartsIt(GameTestHelper helper) {
        Scene s = new Scene(helper, "kc-wu-timing");
        helper.runAfterDelay(2, () -> s.fixture.guarded(() -> {
            s.press();
            TimeEraseAction charge = s.charge();
            helper.assertTrue(charge != null && charge.getCurPhaseLength() == CHARGE,
                    "Time Erase charges " + (charge != null ? charge.getCurPhaseLength() : -1) + " ticks, not " + CHARGE);
        }));
        helper.runAfterDelay(2 + WINDUP - 1, () -> s.fixture.guarded(() -> {
            s.release();
            helper.assertTrue(!KingCrimsonEraseFixture.erasing(s.user), "A let-go before the 8th charge tick erased time");
        }));
        // past the double press window of the first press
        helper.runAfterDelay(20, () -> s.fixture.guarded(s::press));
        helper.runAfterDelay(20 + WINDUP, () -> s.fixture.guarded(() -> {
            helper.assertTrue(!KingCrimsonEraseFixture.erasing(s.user), "The erase began before the let-go");
            s.release();
            int max = KingCrimsonConfig.timeEraseMaxTicks(4);
            helper.assertTrue(KingCrimsonEraseFixture.erasing(s.user) && KingCrimsonEraseFixture.state(s.user).eraseLengthTicks()
                            == TimeStopLearning.getReleasedTimeStopTicks(max, WINDUP, CHARGE),
                    "A let-go at the 8th charge tick did not erase 8/15 of the longest erase");
            s.fixture.succeed();
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_windup_push")
    public static void aPushOfTheSettingInTheWindupLeavesNoErase(GameTestHelper helper) {
        Scene s = new Scene(helper, "kc-wu-push");
        helper.runAfterDelay(2, () -> s.fixture.guarded(s::press));
        helper.runAfterDelay(4, () -> s.fixture.guarded(() -> {
            s.push(threshold());
            helper.assertTrue(s.charge() == null, "A push of timeStopWindupPush did not break the erase's charge");
        }));
        helper.runAfterDelay(2 + WINDUP + 1, () -> s.fixture.guarded(() -> {
            s.release();
            helper.assertTrue(!KingCrimsonEraseFixture.erasing(s.user), "A charge broken in its wind-up still erased time");
            s.fixture.succeed();
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_windup_small_push")
    public static void aPushJustUnderTheSettingLeavesTheCharge(GameTestHelper helper) {
        Scene s = new Scene(helper, "kc-wu-small");
        helper.runAfterDelay(2, () -> s.fixture.guarded(s::press));
        helper.runAfterDelay(4, () -> s.fixture.guarded(() -> {
            s.push(threshold() - 0.01D);
            helper.assertTrue(s.charge() != null, "A push under timeStopWindupPush broke the erase's charge");
        }));
        helper.runAfterDelay(2 + WINDUP + 1, () -> s.fixture.guarded(() -> {
            s.release();
            helper.assertTrue(KingCrimsonEraseFixture.erasing(s.user), "The charge did not erase time after a small push");
            s.fixture.succeed();
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_windup_stun")
    public static void aStunInTheWindupLeavesNoErase(GameTestHelper helper) {
        Scene s = new Scene(helper, "kc-wu-stun");
        helper.runAfterDelay(2, () -> s.fixture.guarded(s::press));
        helper.runAfterDelay(4, () -> s.fixture.guarded(() -> {
            s.stun();
            helper.assertTrue(s.charge() == null, "A stun in the wind-up did not break the erase's charge");
        }));
        helper.runAfterDelay(2 + WINDUP + 1, () -> s.fixture.guarded(() -> {
            s.release();
            helper.assertTrue(!KingCrimsonEraseFixture.erasing(s.user), "A charge stunned in its wind-up still erased time");
            s.fixture.succeed();
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_windup_damage")
    public static void heavyDamageDoesNotBreakTheCharge(GameTestHelper helper) {
        Scene s = new Scene(helper, "kc-wu-damage");
        boolean reflex = KingCrimsonConfig.REFLEX_ERASE.get();
        s.fixture.onClose(() -> KingCrimsonConfig.REFLEX_ERASE.set(reflex));
        KingCrimsonConfig.REFLEX_ERASE.set(false);
        helper.runAfterDelay(2, () -> s.fixture.guarded(s::press));
        helper.runAfterDelay(4, () -> s.fixture.guarded(() -> {
            float before = s.user.getHealth();
            s.user.invulnerableTime = 0;
            s.user.hurt(s.user.damageSources().generic(), s.user.getMaxHealth() * 0.3F);
            helper.assertTrue(s.user.getHealth() < before && s.charge() != null,
                    "A hit of 30% of max health broke the erase's charge (health " + before + " -> " + s.user.getHealth() + ")");
        }));
        helper.runAfterDelay(2 + WINDUP + 1, () -> s.fixture.guarded(() -> {
            s.release();
            helper.assertTrue(KingCrimsonEraseFixture.erasing(s.user), "The charge did not erase time after heavy damage");
            s.fixture.succeed();
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_windup_late_push")
    public static void aPushAfterTheWindupErasesAtOnce(GameTestHelper helper) {
        Scene s = new Scene(helper, "kc-wu-late");
        helper.runAfterDelay(2, () -> s.fixture.guarded(s::press));
        helper.runAfterDelay(2 + WINDUP + 2, () -> s.fixture.guarded(() -> {
            TimeEraseAction charge = s.charge();
            helper.assertTrue(charge != null && charge.getPhaseTick() >= WINDUP, "Setup: the charge is not past its wind-up");
            int charged = (int) charge.getPhaseTick();
            s.push(threshold());
            int max = KingCrimsonConfig.timeEraseMaxTicks(4);
            helper.assertTrue(KingCrimsonEraseFixture.erasing(s.user) && KingCrimsonEraseFixture.state(s.user).eraseLengthTicks()
                            == TimeStopLearning.getReleasedTimeStopTicks(max, charged, CHARGE),
                    "A push past the wind-up did not erase time at once for the charge so far");
            s.release();
            s.fixture.succeed();
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_windup_late_stun")
    public static void aStunAfterTheWindupErasesAtOnce(GameTestHelper helper) {
        Scene s = new Scene(helper, "kc-wu-late-stun");
        helper.runAfterDelay(2, () -> s.fixture.guarded(s::press));
        helper.runAfterDelay(2 + WINDUP + 2, () -> s.fixture.guarded(() -> {
            TimeEraseAction charge = s.charge();
            helper.assertTrue(charge != null && charge.getPhaseTick() >= WINDUP, "Setup: the charge is not past its wind-up");
            int charged = (int) charge.getPhaseTick();
            s.user.addEffect(new MobEffectInstance(ModStatusEffects.STUN, 40));
            int max = KingCrimsonConfig.timeEraseMaxTicks(4);
            helper.assertTrue(KingCrimsonEraseFixture.erasing(s.user) && KingCrimsonEraseFixture.state(s.user).eraseLengthTicks()
                            == TimeStopLearning.getReleasedTimeStopTicks(max, charged, CHARGE),
                    "A stun past the wind-up did not erase time at once for the charge so far");
            s.release();
        }));
        // the owner, 2026-11-07: no harmful effect acts on him in the erase, the stun that began it included
        helper.runAfterDelay(2 + WINDUP + 3, () -> s.fixture.guarded(() -> {
            helper.assertTrue(KingCrimsonEraseFixture.erasing(s.user), "The erase a stun began did not go on");
            boolean standStunned = s.stand() != null && ModStatusEffects.isStunned(s.stand());
            helper.assertTrue(!ModStatusEffects.isStunned(s.user) && !standStunned,
                    "The stun that began the erase acts in it: user " + ModStatusEffects.isStunned(s.user) + ", Stand "
                            + standStunned);
            s.fixture.succeed();
        }));
    }

    // The review of 2026-12-09: a Hamon shock is a stun to the charge (EntityActionAbility.onStunnedInWindup) and to the erase.
    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_windup_late_shock")
    public static void aHamonShockAfterTheWindupErasesAtOnceAndDoesNotAct(GameTestHelper helper) {
        Scene s = new Scene(helper, "kc-wu-late-shock");
        helper.runAfterDelay(2, () -> s.fixture.guarded(s::press));
        helper.runAfterDelay(2 + WINDUP + 2, () -> s.fixture.guarded(() -> {
            TimeEraseAction charge = s.charge();
            helper.assertTrue(charge != null && charge.getPhaseTick() >= WINDUP, "Setup: the charge is not past its wind-up");
            s.user.addEffect(new MobEffectInstance(ModStatusEffects.HAMON_SHOCK, 40));
            helper.assertTrue(KingCrimsonEraseFixture.erasing(s.user), "A Hamon shock past the wind-up did not erase time at once");
            s.release();
        }));
        helper.runAfterDelay(2 + WINDUP + 3, () -> s.fixture.guarded(() -> {
            helper.assertTrue(KingCrimsonEraseFixture.erasing(s.user) && !s.user.hasEffect(ModStatusEffects.HAMON_SHOCK),
                    "The Hamon shock that began the erase acts in it: erasing " + KingCrimsonEraseFixture.erasing(s.user));
            s.fixture.succeed();
        }));
    }

    // what lands is settled at the end of the tick only if the erase it landed in is still going
    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_windup_late_stun_ended")
    public static void aStunThatBeganAnEraseEndedInItsTickActsOnHim(GameTestHelper helper) {
        Scene s = new Scene(helper, "kc-wu-stun-ended");
        helper.runAfterDelay(2, () -> s.fixture.guarded(s::press));
        helper.runAfterDelay(2 + WINDUP + 2, () -> s.fixture.guarded(() -> {
            TimeEraseAction charge = s.charge();
            helper.assertTrue(charge != null && charge.getPhaseTick() >= WINDUP, "Setup: the charge is not past its wind-up");
            s.user.addEffect(new MobEffectInstance(ModStatusEffects.STUN, 40));
            helper.assertTrue(KingCrimsonEraseFixture.erasing(s.user), "Setup: the stun past the wind-up did not erase time");
            KingCrimsonTemporalStateService.endWithKey(s.user);
            helper.assertTrue(!KingCrimsonEraseFixture.erasing(s.user), "Setup: the key did not end the erase");
            s.release();
        }));
        helper.runAfterDelay(2 + WINDUP + 3, () -> s.fixture.guarded(() -> {
            helper.assertTrue(ModStatusEffects.isStunned(s.user),
                    "The stun that began an erase ended in the same tick was taken off as if it had landed in the erase");
            s.fixture.succeed();
        }));
    }

    /*
     * What lands in an erase (an effect let through before it began, as the stun that begins it) goes as what he carried
     * at its start does: for good in the passive's two erases, held back for the end in the key's. Such an effect is put on
     * here as addEffect puts on one that passed MobEffectEvent.Applicable: no stun begins a passive erase.
     */
    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_windup_landed_passive")
    public static void anEffectThatLandsInAPassiveEraseIsGoneForGood(GameTestHelper helper) {
        landed(helper, "kc-wu-landed-passive", EraseKind.REFLEX, false);
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_windup_landed_active")
    public static void anEffectThatLandsInTheKeysEraseComesBackAtItsEnd(GameTestHelper helper) {
        landed(helper, "kc-wu-landed-active", EraseKind.ACTIVE, true);
    }

    private static void landed(GameTestHelper helper, String name, EraseKind kind, boolean back) {
        Scene s = new Scene(helper, name);
        helper.runAfterDelay(2, () -> s.fixture.guarded(() -> {
            helper.assertTrue(KingCrimsonTemporalStateService.beginTimeErase(s.user, kind), "Setup: no " + kind + " erase began");
            MobEffectInstance poison = new MobEffectInstance(MobEffects.POISON, 200);
            NeoForge.EVENT_BUS.post(new MobEffectEvent.Added(s.user, null, poison, null));
            s.user.getActiveEffectsMap().put(poison.getEffect(), poison);
        }));
        helper.runAfterDelay(3, () -> s.fixture.guarded(() -> {
            helper.assertTrue(KingCrimsonEraseFixture.erasing(s.user) && !s.user.hasEffect(MobEffects.POISON),
                    "The poison that landed in the " + kind + " erase acts in it");
            KingCrimsonTemporalStateService.terminate(s.user);
        }));
        helper.runAfterDelay(4, () -> s.fixture.guarded(() -> {
            helper.assertTrue(!KingCrimsonEraseFixture.erasing(s.user) && s.user.hasEffect(MobEffects.POISON) == back, back
                    ? "The poison that landed in the key's erase did not come back at its end"
                    : "The poison that landed in a " + kind + " erase came back at its end");
            s.fixture.succeed();
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_windup_stunned_press")
    public static void aStunnedUserCannotBeginTheErase(GameTestHelper helper) {
        Scene s = new Scene(helper, "kc-wu-stunned");
        helper.runAfterDelay(2, () -> s.fixture.guarded(s::stun));
        helper.runAfterDelay(3, () -> s.fixture.guarded(() -> {
            s.power.setStamina(s.power.getMaxStamina());
            boolean began = s.fixture.holdErase(s.user).isActionSuccess;
            helper.assertTrue(!began && s.charge() == null, "A stunned user began Time Erase's charge");
            s.release();
            s.fixture.succeed();
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_windup_double_broken")
    public static void aPushBetweenTheTwoPressesLeavesNoEmergencyErase(GameTestHelper helper) {
        Scene s = new Scene(helper, "kc-wu-double");
        helper.runAfterDelay(2, () -> s.fixture.guarded(() -> {
            s.press();
            s.release();
        }));
        helper.runAfterDelay(4, () -> s.fixture.guarded(() -> s.push(threshold())));
        helper.runAfterDelay(5, () -> s.fixture.guarded(() -> {
            s.press();
            helper.assertTrue(!KingCrimsonEraseFixture.erasing(s.user),
                    "The second press erased time after a push between the two presses");
            s.release();
            s.fixture.succeed();
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_windup_double_held")
    public static void aPushWhileTheFirstPressIsHeldLeavesNoEmergencyErase(GameTestHelper helper) {
        Scene s = new Scene(helper, "kc-wu-double-held");
        helper.runAfterDelay(2, () -> s.fixture.guarded(s::press));
        helper.runAfterDelay(4, () -> s.fixture.guarded(() -> {
            s.push(threshold());
            s.release();
        }));
        helper.runAfterDelay(6, () -> s.fixture.guarded(() -> {
            s.press();
            helper.assertTrue(!KingCrimsonEraseFixture.erasing(s.user),
                    "The second press erased time after the first press's charge was broken");
            s.release();
            s.fixture.succeed();
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_windup_double_clean")
    public static void aSmallPushBetweenTheTwoPressesStillErasesAtOnce(GameTestHelper helper) {
        Scene s = new Scene(helper, "kc-wu-double-clean");
        helper.runAfterDelay(2, () -> s.fixture.guarded(() -> {
            s.press();
            s.release();
        }));
        helper.runAfterDelay(4, () -> s.fixture.guarded(() -> s.push(threshold() - 0.01D)));
        helper.runAfterDelay(5, () -> s.fixture.guarded(() -> {
            s.press();
            helper.assertTrue(KingCrimsonEraseFixture.erasing(s.user),
                    "A double press with only a small push between did not erase time at once");
            s.release();
            s.fixture.succeed();
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_windup_double_stun")
    public static void aStunBetweenTheTwoPressesLeavesNoEmergencyErase(GameTestHelper helper) {
        Scene s = new Scene(helper, "kc-wu-double-stun");
        helper.runAfterDelay(2, () -> s.fixture.guarded(() -> {
            s.press();
            s.release();
        }));
        // worn off before the second press, which is let through and finds no first press left
        helper.runAfterDelay(4, () -> s.fixture.guarded(() -> {
            s.stun();
            s.cureStun();
        }));
        helper.runAfterDelay(5, () -> s.fixture.guarded(() -> {
            s.press();
            helper.assertTrue(!KingCrimsonEraseFixture.erasing(s.user),
                    "The second press erased time after a stun between the two presses");
            s.release();
            s.fixture.succeed();
        }));
    }

    // The review of 2026-12-09: the two presses held back by a held barrage (KingCrimsonTimeEraseAbility.onKeyPress)
    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_windup_double_barrage")
    public static void aDoublePressHeldBackByABarrageErasesAtOnce(GameTestHelper helper) {
        heldBack(helper, "kc-wu-barrage", false);
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_windup_double_barrage_push")
    public static void aPushBetweenTwoPressesHeldBackByABarrageLeavesNoEmergencyErase(GameTestHelper helper) {
        heldBack(helper, "kc-wu-barrage-push", true);
    }

    private static void heldBack(GameTestHelper helper, String name, boolean push) {
        Scene s = new Scene(helper, name);
        helper.runAfterDelay(2, () -> s.fixture.guarded(s::holdBarrage));
        helper.runAfterDelay(4, () -> s.fixture.guarded(() -> {
            s.press();
            s.release();
            helper.assertTrue(!KingCrimsonEraseFixture.erasing(s.user) && s.charge() == null && s.barrage() != null,
                    "Setup: the first press was not held back by the barrage");
        }));
        if (push) {
            helper.runAfterDelay(5, () -> s.fixture.guarded(() -> {
                s.push(threshold());
                helper.assertTrue(s.barrage() != null, "Setup: the push ended the barrage");
            }));
        }
        helper.runAfterDelay(6, () -> s.fixture.guarded(() -> {
            s.press();
            boolean erasing = KingCrimsonEraseFixture.erasing(s.user);
            boolean barrage = s.barrage() != null;
            s.release();
            s.fixture.release(s.user, KingCrimsonEraseFixture.OTHER_KEY);
            helper.assertTrue(push ? !erasing && barrage : erasing && !barrage, push
                    ? "The second press erased time after a push between two presses held back by a barrage"
                    : "A double press held back by a barrage did not stop it and erase at once: erasing " + erasing
                            + ", barrage held " + barrage);
            s.fixture.succeed();
        }));
    }

    private static double threshold() {
        return JojoModConfig.getCommonConfigInstance(false).timeStopWindupPush.get();
    }

    private static final class Scene {
        private final GameTestHelper helper;
        private final KingCrimsonEraseFixture fixture;
        private final ServerPlayer user;
        private final StandPower power;

        private Scene(GameTestHelper helper, String name) {
            this.helper = helper;
            fixture = new KingCrimsonEraseFixture(helper);
            fixture.floor(8, 8);
            user = fixture.player(name, 2.5D, 2.0D, 2.5D);
            power = fixture.kingCrimson(user, 4);
        }

        void press() {
            power.setStamina(power.getMaxStamina());
            fixture.holdErase(user);
        }

        void release() {
            fixture.release(user, KingCrimsonEraseFixture.ERASE_KEY);
        }

        StandEntity stand() {
            return power.getSummonedStandEntity();
        }

        @Nullable
        TimeEraseAction charge() {
            StandEntity stand = stand();
            return stand != null && LivingComponentAction.getCurEntityAction(stand) instanceof TimeEraseAction action
                    && !action.isOver() && action.getPhase() == ActionPhase.BUTTON_CHARGE ? action : null;
        }

        // from Resolve 3 King Crimson's barrage asks for half health or less
        void holdBarrage() {
            user.setHealth(user.getMaxHealth() * 0.4F);
            power.setStamina(power.getMaxStamina());
            fixture.press(user, "barrage", KingCrimsonEraseFixture.OTHER_KEY, InputMethod.HOLD, false);
            helper.assertTrue(barrage() != null, "Setup: the barrage did not begin");
        }

        @Nullable
        EntityActionInstance barrage() {
            EntityActionInstance held = AbilityInput.getHeldAction(user, PowerClass.STAND);
            return held != null && !held.isOver() && !(held instanceof TimeEraseAction) ? held : null;
        }

        void push(double strength) {
            user.knockback(strength, 1.0D, 0.0D);
            user.setDeltaMovement(Vec3.ZERO);
        }

        // the user's stun passes on to his summoned Stand at once (ModStatusEffects.SHARED_EFFECTS_FROM_USER)
        void stun() {
            user.addEffect(new MobEffectInstance(ModStatusEffects.STUN, 40));
            helper.assertTrue(ModStatusEffects.isStunned(user) && ModStatusEffects.isStunned(stand()),
                    "Setup: the stun did not take");
        }

        void cureStun() {
            user.removeEffect(ModStatusEffects.STUN);
            stand().removeEffect(ModStatusEffects.STUN);
        }
    }
}
