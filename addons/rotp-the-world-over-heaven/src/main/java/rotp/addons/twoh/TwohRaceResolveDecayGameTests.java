package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.net.RaceOverwritePayloads.Action;
import rotp.addons.twoh.net.RaceOverwritePayloads.Phase;
import rotp.addons.twoh.net.RaceOverwritePayloads.Request;
import rotp.addons.twoh.net.RaceOverwritePayloads.Status;
import rotp.addons.twoh.overwrite.IndividualTimeOverwrite;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.race.RaceJobs;
import rotp.addons.twoh.overwrite.race.RaceOrder;
import rotp.addons.twoh.overwrite.race.RaceOrder.Field;
import rotp.addons.twoh.overwrite.race.RaceOrder.Operation;
import rotp.addons.twoh.overwrite.race.RaceOverwrites.Code;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.util.functions.DamageUtil;

/**
 * UF4-DS-D01 (R773f4, the real client): the player confirmed the write of the Stand's resolve gauge on the page, closed
 * it, held the charge and let go; the gauge had decayed meanwhile, and nothing was written and nothing said. The decay is
 * the core's (ResolveCounter.tick, run in the test once a tick, twice a tick for a holder whose individual time is x2),
 * the page is the page's wire request. A charge that a hit breaks is told to the page as interrupted, which the client
 * puts on the action bar when the page is closed (RaceFeedbackGameTests).
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohRaceResolveDecayGameTests {
    private static final long FUNDS = 10_000;
    private static final int START = 3;

    private TwohRaceResolveDecayGameTests() {}

    private static boolean usesCoreClock(GameTestHelper helper) {
        if (IndividualTimeOverwrite.available()) return true;
        helper.assertTrue(!Boolean.getBoolean("rotp.twoh.gametest.requirePersonalClock"),
                "The core personal clock is required for this test");
        helper.succeed();
        return false;
    }

    private static final class Scene {
        final GameTestHelper helper;
        final List<Status> statuses = new ArrayList<>();
        final TwohMockPlayer player;
        final StandPower power;
        final TwohOverwriteRuntime runtime = new TwohOverwriteRuntime();
        final RaceJobs.Edit edit;
        final float bar;
        final RaceJobs.Quote quote;

        /** {@code rate}: the holder's own clock, written before the price is confirmed when it is not the server's. */
        Scene(GameTestHelper helper, double rate) {
            this.helper = helper;
            player = new TwohMockPlayer(helper, this::record);
            power = PowerClass.STAND.attachGet(player);
            var stand = TheWorldOverHeavenAddon.TWOH.get();
            helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(stand)).applied()
                    && stand.summon(player, power), "TWOH fixture failed");
            TwohSoulEnergy.set(player, FUNDS);
            var state = TwohOverwriteRuntime.state(player);
            helper.assertTrue(runtime.openPage(player), "Test could not open overwrite page");
            var nonce = state.session.open(player, state).nonce();
            NetworkRegistry.configureMockConnection(player.connection.getConnection());
            if (rate != 1) {
                helper.assertTrue(IndividualTimeOverwrite.write(player, player, rate, 0, null),
                        "D01_PREMISE: the holder's clock was not written at x" + rate);
            }
            bar = power.resolveCounter.getMaxResolveValue(power);
            power.resolveCounter.setResolveValue(power, bar * 0.40F);
            power.resolveCounter.noResolveDecayTicks = 0;
            edit = new RaceJobs.Train(new RaceOrder(Operation.STAND_RESOLVE, TheWorldOverHeavenAddon.TWOH.getId(), 0, "",
                    Map.of(Field.RESOLVE, 50D)));
            quote = RaceJobs.preview(player, player, edit);
            helper.assertTrue(quote.code() == Code.OK, "D01_PREMISE: the own gauge at 40 percent was not quoted: " + quote);
            NetworkRegistry.handleModdedPayload(player.connection, new ServerboundCustomPayloadPacket(
                    new Request(nonce, new TargetRef(TargetKind.SELF, -1), Action.ARM, edit, null)));
            helper.assertTrue(armed(), "D01_PREMISE: the page's request did not arm the write");
        }

        boolean armed() {
            return TwohOverwriteRuntime.state(player).race.armed();
        }

        private void record(Packet<?> packet) {
            if (packet instanceof ClientboundCustomPayloadPacket custom && custom.payload() instanceof Status status) {
                statuses.add(status);
            }
        }

        /** {@code perTick} ticks of the core's decay on every tick strictly between the two: what a clock of that rate runs. */
        void decayBetween(int from, int to, int perTick) {
            for (int tick = from + 1; tick < to; tick++) {
                helper.runAtTickTime(tick, () -> {
                    for (int step = 0; step < perTick; step++) {
                        power.resolveCounter.tick(power);
                    }
                });
            }
        }

        void clearClock() {
            var record = IndividualTimeOverwrite.state(player);
            if (record != null) {
                OverwriteStates.restore(player, record.id());
            }
        }

        int required() {
            return TwohOverwriteRuntime.scaledChargeTicks(player, quote.ticks());
        }
    }

    @GameTest(template = "empty", batch = "twohResolveDecay", timeoutTicks = 400)
    public static void aGaugeThatDecaysWhileTheChargeRunsIsWrittenAtThePriceConfirmed(GameTestHelper helper) {
        var scene = new Scene(helper, 1);
        int release = START + scene.required() + 1;
        scene.decayBetween(0, release, 1);
        helper.runAtTickTime(START, () -> helper.assertTrue(scene.runtime.startCharge(scene.player) && TwohOverwriteRuntime.charging(scene.player),
                "D01 the charge of a gauge that decayed three ticks since it was confirmed did not begin: " + scene.statuses));
        helper.runAtTickTime(release, () -> {
            helper.assertTrue(scene.power.resolveCounter.getResolveValue() < scene.bar * 0.40F,
                    "D01_PREMISE: the gauge did not decay while the charge ran: " + scene.power.resolveCounter.getResolveValue());
            helper.assertTrue(scene.runtime.releaseCharge(scene.player, true), "D01 the released charge did not write: " + scene.statuses);
            helper.assertTrue(TwohSoulEnergy.get(scene.player) == FUNDS - scene.quote.souls() && !scene.armed()
                            && scene.power.resolveCounter.getResolveValue() == scene.bar / 2,
                    "D01 the write did not take the confirmed price and the gauge it asked for: souls " + TwohSoulEnergy.get(scene.player)
                            + " of " + FUNDS + ", price " + scene.quote.souls() + ", gauge " + scene.power.resolveCounter.getResolveValue());
            var last = scene.statuses.get(scene.statuses.size() - 1);
            helper.assertTrue(last.phase() == Phase.END && last.code() == Code.OK, "D01 the end of the write was not told as done: " + last);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohResolveDecay", timeoutTicks = 100)
    public static void aGaugeThatGrewWhileArmedIsToldAsAChangedQuoteAndNotWritten(GameTestHelper helper) {
        var scene = new Scene(helper, 1);
        helper.runAtTickTime(2, () -> scene.power.resolveCounter.setResolveValue(scene.power, scene.bar * 0.45F));
        helper.runAtTickTime(START, () -> {
            helper.assertFalse(scene.runtime.startCharge(scene.player), "D01 a gauge that grew let the charge begin");
            helper.assertTrue(!scene.armed() && !TwohOverwriteRuntime.charging(scene.player)
                            && TwohSoulEnergy.get(scene.player) == FUNDS && scene.power.resolveCounter.getResolveValue() == scene.bar * 0.45F,
                    "D01 a refused start left the write armed, charged or written");
            var last = scene.statuses.get(scene.statuses.size() - 1);
            helper.assertTrue(last.phase() == Phase.END && last.code() == Code.QUOTE_CHANGED,
                    "D01 the player was not told that the price changed: " + last);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohResolveDecay", timeoutTicks = 400)
    public static void aGaugeOnADoubledClockThatDecaysTwiceAsFastIsWrittenAtThePriceConfirmed(GameTestHelper helper) {
        if (!usesCoreClock(helper)) return;
        var scene = new Scene(helper, 2);
        int release = START + scene.required() + 1;
        scene.decayBetween(0, release, 2);
        helper.runAtTickTime(START, () -> helper.assertTrue(scene.runtime.startCharge(scene.player) && TwohOverwriteRuntime.charging(scene.player),
                "D01 the charge of a gauge that decayed on a clock of x2 since it was confirmed did not begin: " + scene.statuses));
        helper.runAtTickTime(release, () -> {
            helper.assertTrue(scene.power.resolveCounter.getResolveValue() < scene.bar * 0.40F,
                    "D01_PREMISE: the gauge did not decay while the charge ran: " + scene.power.resolveCounter.getResolveValue());
            helper.assertTrue(scene.runtime.releaseCharge(scene.player, true),
                    "D01 the released charge of a gauge that decayed on a clock of x2 did not write: " + scene.statuses);
            helper.assertTrue(TwohSoulEnergy.get(scene.player) == FUNDS - scene.quote.souls() && !scene.armed()
                            && scene.power.resolveCounter.getResolveValue() == scene.bar / 2,
                    "D01 the write on a clock of x2 did not take the confirmed price and the gauge it asked for: souls "
                            + TwohSoulEnergy.get(scene.player) + " of " + FUNDS + ", price " + scene.quote.souls() + ", gauge "
                            + scene.power.resolveCounter.getResolveValue());
            var last = scene.statuses.get(scene.statuses.size() - 1);
            helper.assertTrue(last.phase() == Phase.END && last.code() == Code.OK, "D01 the end of the write was not told as done: " + last);
            scene.clearClock();
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohResolveDecay", timeoutTicks = 100)
    public static void aGaugeDrainedByTheResolveEffectOnADoubledClockIsStillAChangedQuote(GameTestHelper helper) {
        if (!usesCoreClock(helper)) return;
        var scene = new Scene(helper, 2);
        float drain = scene.bar / 300F;
        for (int tick = 1; tick < START; tick++) {
            helper.runAtTickTime(tick, () -> {
                scene.power.resolveCounter.tick(scene.power);
                scene.power.resolveCounter.tick(scene.power);
                scene.power.resolveCounter.setResolveValue(scene.power, scene.power.resolveCounter.getResolveValue() - drain);
            });
        }
        helper.runAtTickTime(START, () -> {
            helper.assertFalse(scene.runtime.startCharge(scene.player), "D01 a gauge the resolve effect drained was taken for the decay of a clock of x2");
            helper.assertTrue(!scene.armed() && !TwohOverwriteRuntime.charging(scene.player) && TwohSoulEnergy.get(scene.player) == FUNDS,
                    "D01 a refused start left the write armed, charged or written");
            var last = scene.statuses.get(scene.statuses.size() - 1);
            helper.assertTrue(last.phase() == Phase.END && last.code() == Code.QUOTE_CHANGED,
                    "D01 the player was not told that the price changed: " + last);
            scene.clearClock();
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohResolveDecay", timeoutTicks = 100)
    public static void aChargeThatAHitBreaksIsToldToThePageAsInterrupted(GameTestHelper helper) {
        var scene = new Scene(helper, 1);
        helper.runAtTickTime(START, () -> helper.assertTrue(scene.runtime.startCharge(scene.player) && TwohOverwriteRuntime.charging(scene.player),
                "D01_PREMISE: the charge of the armed write did not begin: " + scene.statuses));
        helper.runAtTickTime(START + 2, () -> {
            helper.assertTrue(DamageUtil.hurtThroughInvulTicks(scene.player, helper.getLevel().damageSources().genericKill(), 6),
                    "D01_PREMISE: the holder did not take the hit that breaks a charge");
            var last = scene.statuses.get(scene.statuses.size() - 1);
            helper.assertTrue(last.phase() == Phase.INTERRUPTED && last.code() == Code.OK,
                    "D01 a charge that a hit broke was not told to the page as interrupted: " + last);
            helper.assertTrue(!TwohOverwriteRuntime.charging(scene.player) && TwohSoulEnergy.get(scene.player) == FUNDS
                            && scene.power.resolveCounter.getResolveValue() == scene.bar * 0.40F,
                    "D01 a charge that a hit broke went on, charged or wrote");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohResolveDecay", timeoutTicks = 700)
    public static void aChargeHeldForHalfAMinuteOverADecayingGaugeIsToldAsAChangedQuoteAndNotWritten(GameTestHelper helper) {
        var scene = new Scene(helper, 1);
        int release = 480;
        scene.decayBetween(0, release, 1);
        helper.runAtTickTime(START, () -> helper.assertTrue(scene.runtime.startCharge(scene.player) && TwohOverwriteRuntime.charging(scene.player),
                "D01_PREMISE: the charge of the armed write did not begin: " + scene.statuses));
        helper.runAtTickTime(release, () -> {
            float gauge = scene.power.resolveCounter.getResolveValue();
            helper.assertTrue(scene.bar == 2500F && scene.bar * 0.40F - gauge > 2.0 * (scene.required() + 100) + 20,
                    "D01_PREMISE: the gauge did not decay past what the charge and its grace allow: " + gauge + " of " + scene.bar);
            helper.assertFalse(scene.runtime.releaseCharge(scene.player, true),
                    "D01 a write released twenty-four seconds after its price was confirmed was written at that price");
            helper.assertTrue(TwohSoulEnergy.get(scene.player) == FUNDS && !scene.armed() && !TwohOverwriteRuntime.charging(scene.player)
                            && scene.power.resolveCounter.getResolveValue() == gauge,
                    "D01 a refused release charged, wrote or left the write armed");
            var last = scene.statuses.get(scene.statuses.size() - 1);
            helper.assertTrue(last.phase() == Phase.END && last.code() == Code.QUOTE_CHANGED,
                    "D01 the player was not told that the price changed: " + last);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohResolveDecay", timeoutTicks = 400)
    public static void aChargeHeldPastItsTimeButWithinTheGraceIsWrittenAtThePriceConfirmed(GameTestHelper helper) {
        var scene = new Scene(helper, 1);
        int release = START + scene.required() + 90;
        scene.decayBetween(0, release, 1);
        helper.runAtTickTime(START, () -> helper.assertTrue(scene.runtime.startCharge(scene.player) && TwohOverwriteRuntime.charging(scene.player),
                "D01_PREMISE: the charge of the armed write did not begin: " + scene.statuses));
        helper.runAtTickTime(release, () -> {
            float gauge = scene.power.resolveCounter.getResolveValue();
            helper.assertTrue(scene.bar * 0.40F - gauge > 2.0 * (scene.required() + 80),
                    "D01_PREMISE: the gauge did not decay past what the charge alone takes: " + gauge + " of " + scene.bar);
            helper.assertTrue(scene.runtime.releaseCharge(scene.player, true),
                    "D01 a write released ninety ticks after its charge was due was refused: " + scene.statuses);
            helper.assertTrue(TwohSoulEnergy.get(scene.player) == FUNDS - scene.quote.souls() && !scene.armed()
                            && scene.power.resolveCounter.getResolveValue() == scene.bar / 2,
                    "D01 the write within the grace did not take the confirmed price and the gauge it asked for: souls "
                            + TwohSoulEnergy.get(scene.player) + " of " + FUNDS + ", price " + scene.quote.souls() + ", gauge "
                            + scene.power.resolveCounter.getResolveValue());
            var last = scene.statuses.get(scene.statuses.size() - 1);
            helper.assertTrue(last.phase() == Phase.END && last.code() == Code.OK, "D01 the end of the write was not told as done: " + last);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohResolveDecay", timeoutTicks = 500)
    public static void aPriceLeftConfirmedOverADecayingGaugeIsToldAsAChangedQuoteWhenTheChargeWouldBegin(GameTestHelper helper) {
        var scene = new Scene(helper, 1);
        int begin = 340;
        scene.decayBetween(0, begin, 1);
        helper.runAtTickTime(begin, () -> {
            float gauge = scene.power.resolveCounter.getResolveValue();
            helper.assertTrue(scene.bar == 2500F && scene.bar * 0.40F - gauge > 2.0 * (scene.required() + 100) + 20,
                    "D01_PREMISE: the gauge did not decay past what the charge and its grace allow: " + gauge + " of " + scene.bar);
            helper.assertFalse(scene.runtime.startCharge(scene.player),
                    "D01 a price confirmed seventeen seconds ago began a charge over a gauge that decayed past the charge and its grace");
            helper.assertTrue(!scene.armed() && !TwohOverwriteRuntime.charging(scene.player) && TwohSoulEnergy.get(scene.player) == FUNDS
                            && scene.power.resolveCounter.getResolveValue() == gauge,
                    "D01 a refused start left the write armed, charged or written");
            var last = scene.statuses.get(scene.statuses.size() - 1);
            helper.assertTrue(last.phase() == Phase.END && last.code() == Code.QUOTE_CHANGED,
                    "D01 the player was not told that the price changed: " + last);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohResolveDecay", timeoutTicks = 300)
    public static void aPriceConfirmedPastTheTimeOfTheChargeButWithinItsGraceBeginsTheChargeAndIsWrittenWhenItIsHeld(GameTestHelper helper) {
        var scene = new Scene(helper, 1);
        int begin = 89;
        int release = begin + scene.required();
        scene.decayBetween(0, begin, 1);
        scene.decayBetween(begin, release, 1);
        helper.runAtTickTime(begin, () -> {
            float gauge = scene.power.resolveCounter.getResolveValue();
            helper.assertTrue(scene.bar == 2500F && scene.bar * 0.40F - gauge > 2.0 * 80,
                    "D01_PREMISE: the gauge did not decay for most of the grace before the charge: " + gauge + " of " + scene.bar);
            helper.assertTrue(scene.runtime.startCharge(scene.player) && TwohOverwriteRuntime.charging(scene.player),
                    "D01 a price confirmed " + begin + " ticks ago (eighty-nine ticks of the grace) began no charge over a gauge "
                            + "that only decayed: " + scene.statuses);
        });
        helper.runAtTickTime(release, () -> {
            float gauge = scene.power.resolveCounter.getResolveValue();
            helper.assertTrue(scene.bar * 0.40F - gauge > 2.0 * 100 + 20,
                    "D01_PREMISE: the gauge did not decay past what the grace alone allows: " + gauge + " of " + scene.bar);
            helper.assertTrue(scene.runtime.releaseCharge(scene.player, true),
                    "D01 a charge that began after eighty-nine ticks of the grace was refused when it was held to its time: " + scene.statuses);
            helper.assertTrue(TwohSoulEnergy.get(scene.player) == FUNDS - scene.quote.souls() && !scene.armed()
                            && scene.power.resolveCounter.getResolveValue() == scene.bar / 2,
                    "D01 the write after a wait of eighty-nine ticks did not take the confirmed price and the gauge it asked for: souls "
                            + TwohSoulEnergy.get(scene.player) + " of " + FUNDS + ", price " + scene.quote.souls() + ", gauge "
                            + scene.power.resolveCounter.getResolveValue());
            var last = scene.statuses.get(scene.statuses.size() - 1);
            helper.assertTrue(last.phase() == Phase.END && last.code() == Code.OK, "D01 the end of the write was not told as done: " + last);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohResolveDecay", timeoutTicks = 200)
    public static void aPriceLeftConfirmedOneTickPastTheGraceIsToldAsAChangedQuoteWhenTheChargeWouldBegin(GameTestHelper helper) {
        var scene = new Scene(helper, 1);
        int begin = 102;
        scene.decayBetween(0, begin, 1);
        helper.runAtTickTime(begin, () -> {
            float gauge = scene.power.resolveCounter.getResolveValue();
            helper.assertTrue(scene.bar == 2500F && scene.bar * 0.40F - gauge > 2.0 * 100,
                    "D01_PREMISE: the gauge did not decay past what the grace alone allows: " + gauge + " of " + scene.bar);
            helper.assertFalse(scene.runtime.startCharge(scene.player),
                    "D01 a price confirmed " + begin + " ticks ago began a charge over a gauge that decayed past the grace, "
                            + "which its release would refuse: " + scene.statuses);
            helper.assertTrue(!scene.armed() && !TwohOverwriteRuntime.charging(scene.player) && TwohSoulEnergy.get(scene.player) == FUNDS
                            && scene.power.resolveCounter.getResolveValue() == gauge,
                    "D01 a refused start left the write armed, charged or written");
            var last = scene.statuses.get(scene.statuses.size() - 1);
            helper.assertTrue(last.phase() == Phase.END && last.code() == Code.QUOTE_CHANGED,
                    "D01 the player was not told that the price changed: " + last);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohResolveDecay", timeoutTicks = 400)
    public static void aChargeThatBeginsOverAGaugeThatOnlyDecayedIsNeverRefusedAtItsRelease(GameTestHelper helper) {
        var scene = new Scene(helper, 1);
        int begin = 120;
        int release = begin + scene.required();
        boolean[] began = new boolean[1];
        scene.decayBetween(0, begin, 1);
        scene.decayBetween(begin, release, 1);
        helper.runAtTickTime(begin, () -> {
            float gauge = scene.power.resolveCounter.getResolveValue();
            began[0] = scene.runtime.startCharge(scene.player);
            if (!began[0]) {
                helper.assertTrue(!scene.armed() && !TwohOverwriteRuntime.charging(scene.player) && TwohSoulEnergy.get(scene.player) == FUNDS
                                && scene.power.resolveCounter.getResolveValue() == gauge,
                        "D01 a refused start left the write armed, charged or written");
                var last = scene.statuses.get(scene.statuses.size() - 1);
                helper.assertTrue(last.phase() == Phase.END && last.code() == Code.QUOTE_CHANGED,
                        "D01 the player was not told that the price changed: " + last);
            }
        });
        helper.runAtTickTime(release, () -> {
            if (began[0]) {
                helper.assertTrue(scene.runtime.releaseCharge(scene.player, true),
                        "D01 a charge that began over a price confirmed " + begin + " ticks ago was refused when it was held to its time: "
                                + scene.statuses);
                helper.assertTrue(TwohSoulEnergy.get(scene.player) == FUNDS - scene.quote.souls() && !scene.armed()
                                && scene.power.resolveCounter.getResolveValue() == scene.bar / 2,
                        "D01 the write did not take the confirmed price and the gauge it asked for: souls " + TwohSoulEnergy.get(scene.player)
                                + " of " + FUNDS + ", price " + scene.quote.souls());
            }
            helper.succeed();
        });
    }
}
