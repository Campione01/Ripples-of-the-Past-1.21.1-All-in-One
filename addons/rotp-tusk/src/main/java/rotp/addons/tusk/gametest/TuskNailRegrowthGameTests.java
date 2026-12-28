package rotp.addons.tusk.gametest;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;

import com.electronwill.nightconfig.core.CommentedConfig;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.fml.config.IConfigSpec.ILoadedConfig;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.config.ModConfigs;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.TuskConfig;
import rotp.addons.tusk.ability.Act1Nails;
import rotp.addons.tusk.ability.Act2Nails;
import rotp.addons.tusk.entity.NailEntity;
import rotp.addons.tusk.network.TuskStatePayload;
import rotp.addons.tusk.state.TuskState;
import rotp.addons.tusk.util.NailAirSlashMotion;
import rotp.core.config.editor.AddonConfigCatalog;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;

/** Owner, 2026-12-22: stamina and the nails growing back hold the shots back; ten at full rate leave a short gap. */
@GameTestHolder(TuskAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TuskNailRegrowthGameTests {
    private static final short INPUT_KEY = 94;
    private static final String TAP = "tusk_punch";
    private static final String HOLD = "tusk_barrage";
    private static final int FINGERS = 10;
    private static final int[] REGROWTH_TICKS = {60, 90, 65, 75};
    private static final int[] STAMINA = {25, 35, 30, 40};

    private TuskNailRegrowthGameTests() {}

    @GameTest(template = "empty", batch = "tusk_regrow_fire_1", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void act1FullFireLeavesHalfASecond(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> checkFullFire(helper, shooter(helper, "TuskFull1", TuskAddon.ACT_1), 10, 15));
    }

    @GameTest(template = "empty", batch = "tusk_regrow_fire_2", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void act2FullFireLeavesTwoSeconds(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> checkFullFire(helper, shooter(helper, "TuskFull2", TuskAddon.ACT_2), 10, 45));
    }

    @GameTest(template = "empty", batch = "tusk_regrow_fire_3", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void act3FullFireLeavesLessThanASecond(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> checkFullFire(helper, shooter(helper, "TuskFull3", TuskAddon.ACT_3), 10, 20));
    }

    @GameTest(template = "empty", batch = "tusk_regrow_fire_4", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void act4FullFireLeavesAboutASecond(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> checkFullFire(helper, shooter(helper, "TuskFull4", TuskAddon.ACT_4), 10, 30));
    }

    @GameTest(template = "empty", batch = "tusk_regrow_hole", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void oneHandInAHoleWaitsTwoSeconds(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskHoleGameTests.act3OnStone(helper, "TuskOneHand");
            fixture.owner.setMainArm(HumanoidArm.RIGHT);
            var hole = TuskHoleGameTests.floorHole(helper, fixture, 0, 5, true);
            TuskAct4NailGameTests.onFinish(helper, hole::discard);
            var control = TuskHoleGameTests.startControl(helper, fixture, hole);
            TuskAct4NailGameTests.onFinish(helper, () -> control.stop(false));
            helper.assertTrue(control.armOnly(), "Setup: only the right arm may be out of the hole");
            checkFullFire(helper, fixture, 5, 45);
        });
    }

    @GameTest(template = "empty", batch = "tusk_regrow_charge", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void aChargedNailStaysOnItsFingerWhenAnotherGrowsBack(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = shooter(helper, "TuskSameNail", TuskAddon.ACT_3);
            var state = TuskAddon.state(fixture.owner);
            fixture.owner.setMainArm(HumanoidArm.RIGHT);
            for (int slot = 0; slot < 5; slot++) {
                state.setNailCooldown(slot, slot == 0 ? 3 : 50);
            }
            TuskNailGameTests.charge(helper, fixture, Act2Nails.FULL_CHARGE);
            for (int tick = 0; tick < 3; tick++) {
                state.tick();
            }
            helper.assertTrue(state.isNailReady(0) && state.getVisualNailSlot() == 5 && state.getFiringArm() == HumanoidArm.LEFT,
                    "The charge jumped from the left hand's nail 5 to nail " + state.getVisualNailSlot() + " of the "
                            + state.getFiringArm() + " hand");
            TuskNailGameTests.release(fixture);
            discardNails(fixture);
            helper.assertTrue(state.isNailReady(0) && !state.isNailReady(5), "Another nail left than the one that was charged");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_regrow_cost", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void everyNailCostsItsStamina(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            for (int act = TuskAddon.ACT_1; act <= TuskAddon.ACT_4; act++) {
                var fixture = shooter(helper, "TuskCost" + act, act);
                assertPaid(helper, fixture, 1, STAMINA[act], () -> TuskNailGameTests.click(fixture, TAP));
                rest(fixture);
                // half of ACT1's burst, one full charge of the later acts
                int nails = act == TuskAddon.ACT_1 ? 10 : 1;
                assertPaid(helper, fixture, nails, nails * STAMINA[act],
                        () -> TuskNailGameTests.fire(helper, fixture, Act2Nails.FULL_CHARGE));
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_regrow_tired", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void withoutStaminaNoNailLeaves(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = shooter(helper, "TuskTired", TuskAddon.ACT_2);
            var power = fixture.power();
            var state = TuskAddon.state(fixture.owner);
            var reason = ConditionCheck.message("not_enough_stamina");
            int cost = STAMINA[TuskAddon.ACT_2];
            power.setStamina(cost - 1);
            for (String base : List.of(TAP, HOLD)) {
                var refused = check(fixture, base);
                helper.assertTrue(!refused.isPositive() && reason.equals(refused.getWarning()),
                        "A nail for " + cost + " stamina was offered at " + power.getStamina());
            }

            TuskAct4NailGameTests.onFinish(helper, () -> discardNails(fixture));
            power.setStamina(power.getMaxStamina());
            TuskNailGameTests.charge(helper, fixture, Act2Nails.FULL_CHARGE);
            power.setStamina(cost - 1);
            fixture.drainPayload(TuskStatePayload.class);
            TuskNailGameTests.release(fixture);
            helper.assertTrue(TuskNailGameTests.nails(fixture).isEmpty() && state.getNailCount() == FINGERS
                            && power.getStamina() == cost - 1,
                    "A charge that could no longer be paid fired or spent something");
            helper.assertTrue(packets(fixture, ClientboundSystemChatPacket.class).stream()
                            .anyMatch(message -> message.overlay() && reason.equals(message.content())),
                    "The unpaid charge ended without saying why");

            rest(fixture);
            power.setStamina(cost);
            assertPaid(helper, fixture, 1, cost, () -> TuskNailGameTests.click(fixture, TAP));
            helper.assertTrue(state.getNailCount() == FINGERS - 1, "The last paid nail is still on its finger");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_regrow_free", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void onlyTheNailsLimitResolveModeAndNothingLimitsCreative(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = shooter(helper, "TuskFree", TuskAddon.ACT_1);
            var power = fixture.power();
            var state = TuskAddon.state(fixture.owner);
            TuskAct4NailGameTests.onFinish(helper, () -> discardNails(fixture));
            fixture.owner.addEffect(new MobEffectInstance(ModStatusEffects.RESOLVE, 400));
            power.setStamina(0);
            TuskNailGameTests.fire(helper, fixture, Act1Nails.FULL_CHARGE_TICKS);
            helper.assertTrue(TuskNailGameTests.nails(fixture).size() == Act1Nails.MAX_NAILS && state.getNailCount() == 0
                            && !check(fixture, TAP).isPositive() && check(fixture, TAP).getWarning() == null,
                    "Resolve mode must fire on an empty bar until all twenty nails are gone, " + state.getNailCount()
                            + " are left");
            discardNails(fixture);
            rest(fixture);

            fixture.owner.removeEffect(ModStatusEffects.RESOLVE);
            fixture.owner.setGameMode(GameType.CREATIVE);
            TuskNailGameTests.fire(helper, fixture, Act1Nails.FULL_CHARGE_TICKS);
            helper.assertTrue(TuskNailGameTests.nails(fixture).size() == Act1Nails.MAX_NAILS
                            && state.getNailCount() == Act1Nails.MAX_NAILS,
                    "A creative burst must be free, " + TuskNailGameTests.nails(fixture).size() + " nails left");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_regrow_hands", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void act1TapsEmptyOneHandThenTheOther(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = shooter(helper, "TuskTenTaps", TuskAddon.ACT_1);
            var state = TuskAddon.state(fixture.owner);
            fixture.owner.setMainArm(HumanoidArm.RIGHT);
            Vec3 right = Vec3.directionFromRotation(0.0F, fixture.owner.getYRot() + 90.0F);
            for (int shot = 0; shot < FINGERS; shot++) {
                TuskNailGameTests.click(fixture, TAP);
                var nails = TuskNailGameTests.nails(fixture);
                helper.assertTrue(nails.size() == 1, "Tap " + (shot + 1) + " shot " + nails.size() + " nails");
                boolean mainHand = shot < 5;
                double side = nails.getFirst().position().subtract(fixture.owner.position()).dot(right);
                helper.assertTrue(mainHand == side > 0
                                && state.getFiringArm() == (mainHand ? HumanoidArm.RIGHT : HumanoidArm.LEFT),
                        "Tap " + (shot + 1) + " left the wrong hand, " + side + " blocks to the right");
                discardNails(fixture);
                // the air slash spins the grown nails of one hand and spends none
                var slashing = NailAirSlashMotion.arm(fixture.owner, state);
                int spinning = NailAirSlashMotion.readyCount(fixture.owner);
                helper.assertTrue(slashing == (shot < 4 ? HumanoidArm.RIGHT : shot < 9 ? HumanoidArm.LEFT : null)
                                && spinning == (shot < 4 ? 4 : 9) - shot,
                        "After " + (shot + 1) + " taps the air slash spins " + spinning + " nails of the hand " + slashing);
                rest(fixture);
                helper.assertTrue(check(fixture, "guard").isPositive() == shot < 9,
                        "After " + (shot + 1) + " taps the air slash was " + (shot < 9 ? "refused" : "offered without a nail"));
            }
            helper.assertTrue(!check(fixture, TAP).isPositive() && check(fixture, HOLD).isPositive()
                            && state.getNailCount() == FINGERS && !state.goesNext(0) && !state.goesNext(FINGERS),
                    "Ten taps must leave only the ten toenails, for the burst");
            assertCount(helper, fixture, "tusk_quick_nail", 0, 10);
            assertCount(helper, fixture, "tusk_nail_shot", 10, 20);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_regrow_burst", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void act1BurstTakesTheNailsThereAreAndCanBePaid(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var all = shooter(helper, "TuskTwenty", TuskAddon.ACT_1);
            assertBurst(helper, all, 20);
            int[] rests = IntStream.range(0, 20).map(TuskAddon.state(all.owner)::getNailCooldown).toArray();
            helper.assertTrue(Arrays.stream(rests).allMatch(ticks -> ticks == REGROWTH_TICKS[0]),
                    "Each of the twenty nails must grow back in " + REGROWTH_TICKS[0] + " ticks: " + Arrays.toString(rests));

            var growing = shooter(helper, "TuskSeventeen", TuskAddon.ACT_1);
            for (int slot = 0; slot < 3; slot++) {
                TuskAddon.state(growing.owner).setNailCooldown(slot, 50);
            }
            assertBurst(helper, growing, 17);
            helper.assertTrue(TuskAddon.state(growing.owner).getNailCooldown(2) == 50, "The burst took a growing nail");

            var oneHand = shooter(helper, "TuskFourFive", TuskAddon.ACT_1);
            oneHand.owner.setMainArm(HumanoidArm.RIGHT);
            TuskAddon.state(oneHand.owner).setNailCooldown(0, 50);
            TuskNailGameTests.charge(helper, oneHand, 14);
            boolean firstHand = TuskAddon.state(oneHand.owner).usesBothHands();
            for (int tick = 0; tick < 5; tick++) {
                TuskNailGameTests.tickUserAction(oneHand);
            }
            helper.assertTrue(!firstHand && TuskAddon.state(oneHand.owner).usesBothHands(),
                    "The fifth nail must come from the other hand when the first has only four");
            TuskNailGameTests.release(oneHand);
            Vec3 right = Vec3.directionFromRotation(0.0F, oneHand.owner.getYRot() + 90.0F);
            long rightNails = TuskNailGameTests.nails(oneHand).stream()
                    .filter(nail -> nail.position().subtract(oneHand.owner.position()).dot(right) > 0).count();
            helper.assertTrue(TuskNailGameTests.nails(oneHand).size() == 5 && rightNails == 4,
                    rightNails + " of " + TuskNailGameTests.nails(oneHand).size() + " nails left the right hand, expected 4 of 5");
            discardNails(oneHand);

            var tired = shooter(helper, "TuskFour", TuskAddon.ACT_1);
            tired.power().setStamina(4 * STAMINA[0] + 10);
            assertBurst(helper, tired, 4);
            helper.assertTrue(tired.power().getStamina() == 10 && TuskAddon.state(tired.owner).getNailCount() == 16,
                    "Four paid nails left " + tired.power().getStamina() + " stamina and "
                            + TuskAddon.state(tired.owner).getNailCount() + " nails");

            var falling = shooter(helper, "TuskFalling", TuskAddon.ACT_1);
            TuskNailGameTests.charge(helper, falling, Act2Nails.FULL_CHARGE);
            falling.power().setStamina(4 * STAMINA[0] + 10);
            TuskNailGameTests.release(falling);
            helper.assertTrue(TuskNailGameTests.nails(falling).size() == 4 && falling.power().getStamina() == 10,
                    "Of ten loaded nails the four that can still be paid must leave, not "
                            + TuskNailGameTests.nails(falling).size());
            discardNails(falling);

            var late = shooter(helper, "TuskLate", TuskAddon.ACT_1);
            var lateState = TuskAddon.state(late.owner);
            for (int slot = 0; slot < FINGERS; slot++) {
                lateState.setNailCooldown(slot, 50);
            }
            TuskNailGameTests.charge(helper, late, Act1Nails.FULL_CHARGE_TICKS + 1);
            int loadedToes = lateState.getChargeCount();
            for (int tick = 0; tick < 50; tick++) {
                lateState.tick();
            }
            TuskNailGameTests.tickUserAction(late);
            helper.assertTrue(loadedToes == 10 && lateState.getChargeCount() == Act1Nails.MAX_NAILS,
                    "The ten fingers that grew back during the hold must join the " + loadedToes + " loaded toes, "
                            + lateState.getChargeCount() + " are loaded");
            TuskNailGameTests.release(late);
            discardNails(late);

            var toes = shooter(helper, "TuskToes", TuskAddon.ACT_1);
            for (int slot = 0; slot < FINGERS; slot++) {
                TuskAddon.state(toes.owner).setNailCooldown(slot, 50);
            }
            TuskNailGameTests.fire(helper, toes, 1);
            var toenail = TuskNailGameTests.nails(toes);
            helper.assertTrue(toenail.size() == 1 && !toenail.getFirst().isPointShot()
                            && toenail.getFirst().getY() - toes.owner.getY() < 0.5,
                    "With every finger empty the shortest hold must shoot one toenail from the feet");
            discardNails(toes);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_regrow_acts", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void aFingerIsTheSameFingerInEveryAct(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskNailGameTests.summon(helper, "TuskTwoActs", TuskAddon.ACT_1, 1);
            var state = TuskAddon.state(fixture.owner);
            assertBurst(helper, fixture, 20);
            helper.assertTrue(state.selectAct(TuskAddon.ACT_2) && state.getNailCount() == 0 && !state.canFireAct2(),
                    "ACT2 began with " + state.getNailCount() + " nails after ACT1 had shot them all");
            for (int tick = 0; tick < REGROWTH_TICKS[0]; tick++) {
                state.tick();
            }
            helper.assertTrue(state.getNailCount() == FINGERS, "ACT2 must have its ten fingers back, not the toes");
            state.fireQuickNail();
            discardNails(fixture);
            helper.assertTrue(state.selectAct(TuskAddon.ACT_1) && state.getNailCooldown(0) == REGROWTH_TICKS[1]
                            && state.getNailCount() == Act1Nails.MAX_NAILS - 1,
                    "The change back to ACT1 refilled the finger");
            helper.succeed();
        });
    }

    // The shot and its missing nail reach every client in one packet, and only the server's next one brings the nail back.
    @GameTest(template = "empty", batch = "tusk_regrow_mirror", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void aClientShowsAct1NailsOnlyAsTheServerHasThem(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = shooter(helper, "TuskMirror", TuskAddon.ACT_1);
            var state = TuskAddon.state(fixture.owner);
            var mirror = new TuskState(fixture.owner);
            fixture.drainPayload(TuskStatePayload.class);
            state.fireQuickNail();
            discardNails(fixture);
            mirror.fromSyncNBT(fixture.drainPayload(TuskStatePayload.class).state());
            helper.assertTrue(mirror.getShotTicks() > 0 && !mirror.isNailReady(0) && mirror.getNailCount() == 19,
                    "The client saw the shot with " + mirror.getNailCount() + " nails still there");
            for (int slot = 0; slot < Act1Nails.MAX_NAILS; slot++) {
                state.setNailCooldown(slot, slot == 5 ? 1 : 50);
            }
            mirror.fromSyncNBT(fixture.drainPayload(TuskStatePayload.class).state());
            // a late server: the client's own ticks run past the end
            for (int tick = 0; tick < 5; tick++) {
                mirror.tick();
            }
            helper.assertTrue(!mirror.isNailReady(5) && mirror.getNailCount() == 0 && !mirror.canFireAct2(),
                    "The client grew a nail that the server does not have");
            state.tick();
            mirror.fromSyncNBT(fixture.drainPayload(TuskStatePayload.class).state());
            helper.assertTrue(mirror.isNailReady(5) && mirror.getNailCount() == 1 && mirror.canFireAct2()
                            && mirror.getVisualNailSlot() == 5,
                    "The returned nail did not reach the client");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_regrow_sound", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void theShooterHearsTheFirstNailReturnOnce(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = shooter(helper, "TuskHears", TuskAddon.ACT_2);
            var other = new TuskFixture(helper, "TuskOther");
            var state = TuskAddon.state(fixture.owner);
            for (int slot = 0; slot < FINGERS; slot++) {
                state.setNailCooldown(slot, slot == 3 ? 12 : slot == 4 ? 14 : 50);
            }
            returnTones(fixture);
            returnTones(other);
            for (int tick = 1; tick < 12; tick++) {
                state.tick();
            }
            helper.assertTrue(returnTones(fixture) == 0, "The tone came before the nail");
            state.tick();
            int heard = returnTones(fixture);
            helper.assertTrue(state.getNailCount() == 1 && heard == 1 && returnTones(other) == 0,
                    "The first nail back must sound once and only for the shooter, heard " + heard);
            state.tick();
            state.tick();
            helper.assertTrue(state.getNailCount() == 2 && returnTones(fixture) == 0, "The second nail back sounded too");

            for (int slot = 0; slot < FINGERS; slot++) {
                state.setNailCooldown(slot, 12);
            }
            TuskAddon.TUSK.get().forceUnsummon(fixture.owner, fixture.power());
            for (int tick = 0; tick < 12; tick++) {
                state.tick();
            }
            helper.assertTrue(state.getNailCount() == FINGERS && returnTones(fixture) == 0,
                    "The nails sounded although the Stand is away");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_regrow_login", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void aLoginCutsTheOldMinuteShort(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var before = shooter(helper, "TuskOldRest", TuskAddon.ACT_2);
            for (int slot = 0; slot < FINGERS; slot++) {
                TuskAddon.state(before.owner).setNailCooldown(slot, slot == 9 ? 40 : 1200 - slot);
            }
            CompoundTag save = before.owner.saveWithoutId(new CompoundTag());
            save.remove("UUID");
            var back = new TuskFixture(helper, "TuskOldBack");
            back.owner.load(save);
            back.positionOwner();
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedInEvent(back.owner));
            var state = TuskAddon.state(back.owner);
            int longest = IntStream.range(0, FINGERS).map(state::getNailCooldown).max().orElseThrow();
            helper.assertTrue(longest == REGROWTH_TICKS[TuskAddon.ACT_2] && state.getNailCooldown(9) == 40,
                    "After the login a nail still needs " + longest + " ticks, the short one " + state.getNailCooldown(9));
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_regrow_settings", timeoutTicks = 100)
    public static void aFreshServerFileHasEachActsRegrowthAndCost(GameTestHelper helper) {
        CommentedConfig fresh = CommentedConfig.inMemory();
        TuskConfig.SPEC.correct(fresh);
        for (int act = TuskAddon.ACT_1; act <= TuskAddon.ACT_4; act++) {
            Object ticks = fresh.get(List.of("act" + (act + 1), "nailCooldownTicks"));
            Object stamina = fresh.get(List.of("act" + (act + 1), "nailStaminaCost"));
            helper.assertTrue(Integer.valueOf(REGROWTH_TICKS[act]).equals(ticks) && Integer.valueOf(STAMINA[act]).equals(stamina),
                    "A fresh file gives ACT" + (act + 1) + " " + ticks + " ticks and " + stamina + " stamina a nail");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "tusk_regrow_settings", timeoutTicks = 100)
    public static void anOldServerFileChangesOnlyItsOldDefaultsAndOnlyOnce(GameTestHelper helper) {
        ModConfig config = ModConfigs.getModConfigs(TuskAddon.MOD_ID).stream()
                .filter(candidate -> candidate.getSpec() == TuskConfig.SPEC).findFirst().orElseThrow();
        ILoadedConfig original = config.getLoadedConfig();
        try {
            checkOldFile(helper, config, List.of(1200, 150, 200), List.of(90, 65, 75));
            checkOldFile(helper, config, List.of(600, 150, 201), List.of(600, 65, 201));
            checkOldFile(helper, config, List.of(150, 200, 1200), List.of(150, 200, 1200));
        } finally {
            TuskConfig.SPEC.acceptConfig(original);
        }
        helper.assertTrue(AddonConfigCatalog.server().keySet().stream()
                        .noneMatch(key -> key.startsWith(TuskAddon.MOD_ID + '/') && key.endsWith("Version")),
                "The file's version number is on the settings page");
        helper.succeed();
    }

    private static void checkOldFile(GameTestHelper helper, ModConfig config, List<Integer> old, List<Integer> expected) {
        var mod = ModList.get().getModContainerById(TuskAddon.MOD_ID).orElseThrow();
        ILoadedConfig file = memoryFile(config);
        setRegrowth(file, old);
        TuskConfig.SPEC.correct(file.config());
        TuskConfig.SPEC.acceptConfig(file);
        mod.acceptEvent(new ModConfigEvent.Loading(config));
        helper.assertTrue(regrowth().equals(expected) && regrowth(file).equals(expected),
                "An old file with " + old + " ticks loaded as " + regrowth() + " and holds " + regrowth(file)
                        + ", expected " + expected);

        List<Integer> chosen = List.of(1200, 150, 200);
        setRegrowth(file, chosen);
        TuskConfig.SPEC.acceptConfig(file);
        mod.acceptEvent(new ModConfigEvent.Reloading(config));
        mod.acceptEvent(new ModConfigEvent.Loading(config));
        helper.assertTrue(regrowth().equals(chosen),
                "The old numbers, chosen again later, did not survive a reload and a restart: " + regrowth());
    }

    private static void setRegrowth(ILoadedConfig file, List<Integer> ticks) {
        for (int act = TuskAddon.ACT_2; act <= TuskAddon.ACT_4; act++) {
            file.config().set(List.of("act" + (act + 1), "nailCooldownTicks"), ticks.get(act - 1));
        }
    }

    private static List<Integer> regrowth(ILoadedConfig file) {
        return IntStream.rangeClosed(TuskAddon.ACT_2, TuskAddon.ACT_4)
                .mapToObj(act -> file.config().<Integer>get(List.of("act" + (act + 1), "nailCooldownTicks"))).toList();
    }

    private static List<Integer> regrowth() {
        return IntStream.rangeClosed(TuskAddon.ACT_2, TuskAddon.ACT_4).mapToObj(TuskConfig::cooldown).toList();
    }

    // Goes through the registered listeners without writing a test's numbers into the server's file.
    private static ILoadedConfig memoryFile(ModConfig config) {
        try {
            var constructor = config.getLoadedConfig().getClass()
                    .getDeclaredConstructor(CommentedConfig.class, java.nio.file.Path.class, ModConfig.class);
            constructor.setAccessible(true);
            return (ILoadedConfig) constructor.newInstance(CommentedConfig.inMemory(), null, config);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not create a server file in memory", e);
        }
    }

    // The bar was filled before the Act was chosen, and ACT1 to ACT3 hold less: in play the next tick cuts it to size.
    private static TuskFixture shooter(GameTestHelper helper, String name, int act) {
        var fixture = TuskNailGameTests.summon(helper, name, act, act);
        fixture.power().setStamina(fixture.power().getMaxStamina());
        if (act == TuskAddon.ACT_4) {
            TuskNailGameTests.nailMode(helper, fixture);
            rest(fixture);
            // The moves are worked out once in a tick, and these were before the mode changed.
            fixture.power().recomputeAvailableMoves();
        }
        return fixture;
    }

    /**
     * Clicks on every tick, as fast as the server takes it: the nails leave five ticks apart, then comes the gap, then
     * all of them leave five ticks apart again, for each has grown back by itself. The return sounds once, in the gap.
     */
    private static void checkFullFire(GameTestHelper helper, TuskFixture fixture, int nails, int gap) {
        int[] expected = new int[2 * nails - 1];
        Arrays.fill(expected, 5);
        expected[nails - 1] = gap;
        List<Integer> shots = new ArrayList<>();
        List<Integer> tones = new ArrayList<>();
        returnTones(fixture);
        int end = Arrays.stream(expected).sum() + 20;
        for (int tick = 1; tick <= end; tick++) {
            int now = tick;
            helper.runAfterDelay(tick, () -> {
                TuskNailGameTests.nails(fixture).forEach(nail -> shots.add(now));
                discardNails(fixture);
                fixture.tickPlayer();
                for (int heard = returnTones(fixture); heard > 0; heard--) {
                    tones.add(now);
                }
                press(fixture);
            });
        }
        helper.runAfterDelay(end + 1, () -> {
            int[] gaps = IntStream.range(1, Math.min(shots.size(), 2 * nails))
                    .map(shot -> shots.get(shot) - shots.get(shot - 1)).toArray();
            helper.assertTrue(Arrays.equals(gaps, expected), "At full rate the nails left " + Arrays.toString(gaps)
                    + " ticks apart, expected " + Arrays.toString(expected));
            int emptied = shots.get(nails - 1);
            int again = shots.get(nails);
            int[] heard = tones.stream().mapToInt(Integer::intValue).filter(tick -> tick <= shots.get(2 * nails - 1)).toArray();
            helper.assertTrue(heard.length == 1 && heard[0] > emptied && heard[0] <= again,
                    "The nails came back between the ticks " + emptied + " and " + again + " and must sound once then, heard "
                            + Arrays.toString(heard));
            helper.succeed();
        });
    }

    // the server's own way for a click packet: its check, then the press, which may wait behind the running shot
    private static void press(TuskFixture fixture) {
        var checked = TuskNailGameTests.resolved(fixture, TAP);
        if (checked != null && AbilityInput.withConditionCheck(checked, fixture.owner, InputMethod.CLICK)) {
            AbilityInput.keyPress(INPUT_KEY, checked.ability, fixture.owner, null, InputMethod.CLICK, 0.0F,
                    BufferingState.clickCanBuffer(), fixture.power().getAbility(TAP).abilityId);
            AbilityInput.keyRelease(INPUT_KEY, fixture.owner);
        }
    }

    /** Lets the last shot's action and its short delay run out. */
    private static void rest(TuskFixture fixture) {
        for (int tick = 0; tick < 5; tick++) {
            TuskNailGameTests.tickUserAction(fixture);
            TuskAddon.state(fixture.owner).tick();
        }
    }

    private static ConditionCheck check(TuskFixture fixture, String base) {
        return TuskNailGameTests.resolved(fixture, base).conditionCheck;
    }

    private static void assertPaid(GameTestHelper helper, TuskFixture fixture, int nails, int stamina, Runnable shot) {
        float before = fixture.power().getStamina();
        shot.run();
        float paid = before - fixture.power().getStamina();
        int left = TuskNailGameTests.nails(fixture).size();
        discardNails(fixture);
        helper.assertTrue(left == nails && Math.abs(paid - stamina) < 0.01F, "ACT" + (TuskAddon.act(fixture.owner) + 1)
                + " shot " + left + " nails for " + paid + " stamina, expected " + nails + " for " + stamina);
    }

    private static void assertBurst(GameTestHelper helper, TuskFixture fixture, int nails) {
        TuskNailGameTests.charge(helper, fixture, Act1Nails.FULL_CHARGE_TICKS + 1);
        var state = TuskAddon.state(fixture.owner);
        int loaded = state.getChargeCount();
        long bright = IntStream.range(0, Act1Nails.MAX_NAILS).filter(state::goesNext).count();
        TuskNailGameTests.release(fixture);
        int left = TuskNailGameTests.nails(fixture).size();
        discardNails(fixture);
        helper.assertTrue(loaded == nails && bright == nails && left == nails && state.getShotCount() == nails,
                "A full hold loaded " + loaded + ", showed " + bright + " and shot " + left + " nails, expected " + nails);
    }

    private static void assertCount(GameTestHelper helper, TuskFixture fixture, String ability, int ready, int all) {
        var name = fixture.power().getAbility(ability).getName(fixture.power());
        helper.assertTrue(name.getContents() instanceof TranslatableContents text
                        && Arrays.equals(text.getArgs(), new Object[]{ready, all}),
                "Expected " + ready + "/" + all + " in the name of " + ability + ", got " + name);
    }

    private static int returnTones(TuskFixture fixture) {
        return (int) packets(fixture, ClientboundSoundPacket.class).stream()
                .filter(sound -> sound.getSound().value() == TuskAddon.NAIL_RETURN.get()).count();
    }

    private static <T> List<T> packets(TuskFixture fixture, Class<T> type) {
        fixture.channel.flushOutbound();
        List<T> found = new ArrayList<>();
        for (Object message = fixture.channel.readOutbound(); message != null; message = fixture.channel.readOutbound()) {
            if (type.isInstance(message)) {
                found.add(type.cast(message));
            }
        }
        return found;
    }

    private static void discardNails(TuskFixture fixture) {
        TuskNailGameTests.nails(fixture).forEach(NailEntity::discard);
    }
}
