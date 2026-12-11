package rotp.addons.kingcrimson.gametest;

import java.util.function.Consumer;

import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.KingCrimsonConfig;
import rotp.addons.kingcrimson.KingCrimsonPhase5Spec;
import rotp.addons.kingcrimson.ability.KingCrimsonTimeEraseAbility;
import rotp.addons.kingcrimson.epitaph.EpitaphEnd;
import rotp.addons.kingcrimson.epitaph.EpitaphSession;
import rotp.addons.kingcrimson.epitaph.api.EpitaphPredictions;
import rotp.addons.kingcrimson.network.EpitaphSessionPayload;
import rotp.addons.kingcrimson.state.KingCrimsonTemporalStateService;
import rotp.core.api.time.event.TimeEraseStartEvent;
import rotp.core.api.temporal.TemporalSuspension.Action;
import rotp.core.api.temporal.TemporalSuspension.Phase;
import rotp.core.api.temporal.TemporalSuspensionInput;
import rotp.core.impl.stands.theworld.TimeStopAbility;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.timestop.TimeStopLearning;

@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonEraseInputGameTests {
    private static final String ERASE = "kingcrimson_timeerase";
    private static final String END = "kingcrimson_timeerase_end";
    private static final int CHARGE = KingCrimsonTimeEraseAbility.CHARGE_TICKS;

    private KingCrimsonEraseInputGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_erase_refused_start")
    public static void aRefusedTimeEraseDoesNotSpendStartupStamina(GameTestHelper helper) {
        KingCrimsonEraseFixture fixture = new KingCrimsonEraseFixture(helper);
        fixture.floor(8, 8);
        ServerPlayer user = fixture.player("kc-erase-refused", 2.5D, 2.0D, 2.5D);
        var power = fixture.kingCrimson(user, 4);
        int[] refused = {0};
        Consumer<TimeEraseStartEvent> veto = event -> {
            if (event.getEraser() == user) {
                refused[0]++;
                event.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, TimeEraseStartEvent.class, veto);
        fixture.onClose(() -> NeoForge.EVENT_BUS.unregister(veto));
        helper.runAfterDelay(3, () -> fixture.guarded(() ->
                helper.assertTrue(fixture.holdErase(user).isActionSuccess, "The charge press was refused")));
        helper.runAfterDelay(5 + CHARGE, () -> fixture.guarded(() -> {
            helper.assertTrue(refused[0] == 1 && KingCrimsonEraseFixture.state(user).isIdle(),
                    "The answering ability did not refuse the start exactly once");
            helper.assertTrue(power.getStamina() == power.getMaxStamina(), "A refused Time Erase spent startup stamina");
            helper.assertTrue(power.getAbilityCooldown(ERASE) > 0, "The answering ability suppressed the established cooldown");
            fixture.release(user, KingCrimsonEraseFixture.ERASE_KEY);
            fixture.succeed();
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "kc_pf45_erase_release")
    public static void minimumChargeFiresOnReleaseAndAnotherReleaseDoesNothing(GameTestHelper helper) {
        KingCrimsonEraseFixture fixture = new KingCrimsonEraseFixture(helper);
        fixture.floor(8, 8);
        ServerPlayer user = fixture.player("kc-erase-release", 2.5D, 2.0D, 2.5D);
        fixture.kingCrimson(user, 4);
        int min = KingCrimsonTimeEraseAbility.MIN_RELEASE_TICKS;
        helper.runAfterDelay(2, () -> fixture.guarded(() -> {
            helper.assertTrue(fixture.holdErase(user).isActionSuccess, "First charge press was refused");
            fixture.release(user, KingCrimsonEraseFixture.ERASE_KEY);
            helper.assertTrue(!KingCrimsonEraseFixture.erasing(user), "An immediate single release started Time Erase");
        }));
        helper.runAfterDelay(12, () -> fixture.guarded(() ->
                helper.assertTrue(fixture.holdErase(user).isActionSuccess, "Minimum charge press was refused")));
        helper.runAfterDelay(12 + min, () -> fixture.guarded(() -> {
            helper.assertTrue(!KingCrimsonEraseFixture.erasing(user), "Time Erase started before the qualifying release");
            fixture.release(user, KingCrimsonEraseFixture.ERASE_KEY);
            int max = KingCrimsonConfig.timeEraseMaxTicks(4);
            helper.assertTrue(KingCrimsonEraseFixture.erasing(user)
                            && KingCrimsonEraseFixture.state(user).eraseLengthTicks()
                                    == TimeStopLearning.getReleasedTimeStopTicks(max, min, CHARGE),
                    "A qualifying release did not immediately start the proportional erase");
        }));
        helper.runAfterDelay(25, () -> fixture.guarded(() -> {
            fixture.release(user, KingCrimsonEraseFixture.ERASE_KEY);
            helper.assertTrue(KingCrimsonEraseFixture.erasing(user), "A release ended the running erase");
            fixture.succeed();
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 50, batch = "kc_pf45_erase_emergency")
    public static void secondPressAtWindowEdgeStartsTheShortestErase(GameTestHelper helper) {
        KingCrimsonEraseFixture fixture = new KingCrimsonEraseFixture(helper);
        fixture.floor(8, 8);
        ServerPlayer user = fixture.player("kc-erase-emergency", 2.5D, 2.0D, 2.5D);
        var power = fixture.kingCrimson(user, 4);
        helper.runAfterDelay(2, () -> fixture.guarded(() -> {
            helper.assertTrue(fixture.holdErase(user).isActionSuccess, "First emergency press was refused");
            fixture.release(user, KingCrimsonEraseFixture.ERASE_KEY);
        }));
        helper.runAfterDelay(2 + TimeStopAbility.DOUBLE_PRESS_WINDOW_TICKS, () -> fixture.guarded(() -> {
            float before = power.getStamina();
            helper.assertTrue(fixture.holdErase(user).isActionSuccess && KingCrimsonEraseFixture.erasing(user),
                    "Second press at the edge of the emergency window did not start Time Erase immediately");
            int max = KingCrimsonConfig.timeEraseMaxTicks(4);
            int shortest = TimeStopLearning.getReleasedTimeStopTicks(max, 1, CHARGE);
            helper.assertTrue(KingCrimsonEraseFixture.state(user).eraseLengthTicks() == shortest,
                    "Emergency erase did not use the duration of a one-tick charge");
            float price = power.getStaminaCostShare(StandAbilityStamina.effectiveCost(power,
                    KingCrimsonPhase5Spec.TIME_ERASE_ACTIVATION_STAMINA * shortest / max));
            helper.assertTrue(Math.abs(before - power.getStamina() - price) < 0.01F,
                    "Emergency erase did not consume the one-tick charge price");
            fixture.release(user, KingCrimsonEraseFixture.ERASE_KEY);
            helper.assertTrue(KingCrimsonEraseFixture.erasing(user), "Emergency erase ended at key-up");
            float afterStart = power.getStamina();
            helper.assertTrue(fixture.endErase(user) && power.getStamina() == afterStart,
                    "The shortest erase refunded part of its start");
            fixture.succeed();
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 70, batch = "kc_pf45_erase_end")
    public static void fullChargeFiresByItselfAndLocksTemporaryCancelDuringOpening(GameTestHelper helper) {
        KingCrimsonEraseFixture fixture = new KingCrimsonEraseFixture(helper);
        fixture.floor(8, 8);
        ServerPlayer user = fixture.player("kc-erase-end", 2.5D, 2.0D, 2.5D);
        var power = fixture.kingCrimson(user, 4);
        helper.runAfterDelay(2, () -> fixture.guarded(() ->
                helper.assertTrue(fixture.holdErase(user).isActionSuccess, "Full charge press was refused")));
        helper.runAfterDelay(2 + CHARGE - 1, () -> fixture.guarded(() ->
                helper.assertTrue(!KingCrimsonEraseFixture.erasing(user), "Full charge fired before its last tick")));
        helper.runAfterDelay(2 + CHARGE, () -> fixture.guarded(() -> {
            helper.assertTrue(KingCrimsonEraseFixture.erasing(user), "Full charge did not fire on its last tick");
            fixture.release(user, KingCrimsonEraseFixture.ERASE_KEY);
            var input = (TemporalSuspensionInput) power.getAbility(ERASE);
            var opening = input.temporalSuspensionSnapshot(user);
            helper.assertTrue(opening != null && opening.phase() == Phase.OPENING
                            && opening.normalAction() == Action.FINAL_CANCEL
                            && opening.variationAction() == Action.TEMP_CANCEL && opening.openerTicksRemaining() > 0,
                    "A full charge did not expose normal Cancel and locked Variation Temporary Cancel");
            helper.assertTrue(!input.performTemporalSuspensionInput(user, Action.TEMP_CANCEL)
                            && !power.getAbility(END).isAbilityAvailable(power)
                            && KingCrimsonEraseFixture.erasing(user),
                    "An input bypassed the full-charge opener gate");
            float before = power.getStamina();
            KingCrimsonTemporalStateService.terminateOnInteraction(user);
            helper.assertTrue(!KingCrimsonEraseFixture.erasing(user) && power.getStamina() > before,
                    "An interaction during the opener did not end the erase and refund the unused start cost");
            fixture.succeed();
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "kc_pf45_epitaph_tint")
    public static void aSuccessfulFullChargeEndsEpitaphWhileTheEraseContinues(GameTestHelper helper) {
        KingCrimsonEpitaphFixture fixture = new KingCrimsonEpitaphFixture(helper, "kc-ep-tint", 4, 14, 8);
        fixture.budget(0);
        ServerPlayer user = fixture.user;
        EpitaphSession[] session = new EpitaphSession[1];
        int[] sent = new int[1];
        helper.runAfterDelay(4, () -> fixture.guarded(() -> {
            session[0] = fixture.press(null);
            KingCrimsonEpitaphFixture.acceptTeleport(user);
            helper.assertTrue(!EpitaphPredictions.isForcedWalking(user), "The prediction did not start forced walking");
            sent[0] = KingCrimsonEraseFixture.listener(user).sentCount();
        }));
        helper.runAfterDelay(8, () -> fixture.guarded(() ->
                helper.assertTrue(fixture.base.holdErase(user).isActionSuccess, "Epitaph refused the way-out press")));
        helper.runAfterDelay(12 + CHARGE, () -> fixture.guarded(() -> {
            helper.assertTrue(KingCrimsonEraseFixture.erasing(user) && !EpitaphPredictions.isForcedWalking(user)
                            && session[0].endedAs() == EpitaphEnd.TIME_ERASE,
                    "Full charge should end Epitaph and release the user while the erase continues");
            boolean told = KingCrimsonEpitaphFixture.flat(KingCrimsonEraseFixture.listener(user).sentSince(sent[0]))
                    .stream().anyMatch(packet -> packet instanceof ClientboundCustomPayloadPacket custom
                            && custom.payload() instanceof EpitaphSessionPayload update
                            && update.session() == session[0].id() && update.kind() == EpitaphSessionPayload.Kind.END);
            helper.assertTrue(told, "Full charge did not send the END that clears the prediction tint");
            fixture.base.release(user, KingCrimsonEraseFixture.ERASE_KEY);
            KingCrimsonTemporalStateService.terminate(user);
            fixture.finish("The Epitaph tint ends with a successful Time Erase");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "kc_pf45_erase_chop")
    public static void selectingChopWithTheEraseKeyUpEndsTheEraseAtTheStrike(GameTestHelper helper) {
        KingCrimsonEraseFixture fixture = new KingCrimsonEraseFixture(helper);
        fixture.floor(8, 8);
        ServerPlayer user = fixture.player("kc-erase-chop", 2.5D, 2.0D, 2.5D);
        var power = fixture.kingCrimson(user, 4);
        var pig = helper.spawn(EntityType.PIG, 4.5F, 2.0F, 2.5F);
        fixture.track(pig);
        pig.setNoAi(true);
        helper.runAfterDelay(2, () -> fixture.guarded(() ->
                helper.assertTrue(fixture.holdErase(user).isActionSuccess, "Time Erase charge was refused")));
        helper.runAfterDelay(15, () -> fixture.guarded(() -> {
            fixture.release(user, KingCrimsonEraseFixture.ERASE_KEY);
            var stand = power.getSummonedStandEntity();
            user.lookAt(EntityAnchorArgument.Anchor.EYES, pig.getBoundingBox().getCenter());
            LivingComponentAction.getComponent(user).entityAim.setTarget(new ActionTarget(pig));
            LivingComponentAction.getComponent(stand).entityAim.setTarget(new ActionTarget(pig));
            helper.assertTrue(fixture.press(user, "kingcrimson_chop", KingCrimsonEraseFixture.ERASE_KEY,
                    InputMethod.CLICK, false).isActionSuccess, "The Chop slot did not accept the same X during the erase");
            var chop = LivingComponentAction.getCurEntityAction(stand);
            helper.assertTrue(chop != null && chop.getPhase() == ActionPhase.WINDUP && KingCrimsonEraseFixture.erasing(user),
                    "Chop ended the erase before the strike");
        }));
        helper.runAfterDelay(48, () -> fixture.guarded(() -> {
            helper.assertTrue(!KingCrimsonEraseFixture.erasing(user) && pig.getHealth() < pig.getMaxHealth(),
                    "The Chop strike did not damage its target and end the active erase");
            fixture.succeed();
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 150, batch = "kc_pf45_epitaph_repeat")
    public static void twoEraseChargesAfterEpitaphStillWorkWhenCooldownIsClear(GameTestHelper helper) {
        KingCrimsonEpitaphFixture fixture = new KingCrimsonEpitaphFixture(helper, "kc-ep-repeat", 4, 14, 8);
        fixture.budget(0);
        ServerPlayer user = fixture.user;
        helper.runAfterDelay(4, () -> fixture.guarded(() -> {
            fixture.press(null);
            KingCrimsonEpitaphFixture.acceptTeleport(user);
            helper.assertTrue(!EpitaphPredictions.isForcedWalking(user), "The prediction did not start forced walking");
        }));
        for (int attempt = 0; attempt < 3; attempt++) {
            int pressTick = 8 + attempt * 24;
            helper.runAfterDelay(pressTick, () -> fixture.guarded(() ->
                    helper.assertTrue(fixture.base.holdErase(user).isActionSuccess, "Time Erase charge was refused")));
            helper.runAfterDelay(pressTick + CHARGE + 2, () -> fixture.guarded(() -> {
                helper.assertTrue(KingCrimsonEraseFixture.erasing(user) && !EpitaphPredictions.isForcedWalking(user),
                        "The charge after Epitaph did not start an erase and leave movement free");
                helper.assertTrue(fixture.base.endErase(user), "End Time Erase was refused");
                helper.assertTrue(fixture.power.getAbilityCooldown(ERASE) > 0, "Manual end failed to set the normal cooldown");
                fixture.power.setAbilityCooldown(ERASE, 0, 0);
                fixture.power.setStamina(fixture.power.getMaxStamina());
            }));
        }
        helper.runAfterDelay(80, () -> fixture.guarded(() -> fixture.finish("Both post-Epitaph erases answered")));
    }
}
