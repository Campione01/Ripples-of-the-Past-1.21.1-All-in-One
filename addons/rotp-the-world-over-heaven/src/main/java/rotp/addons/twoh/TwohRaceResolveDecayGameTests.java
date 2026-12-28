package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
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
import rotp.addons.twoh.selfoverwrite.SelfOverwriteAct;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.util.functions.DamageUtil;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohRaceResolveDecayGameTests {
    private static final String BATCH = "twohResolveDecay";
    private static final long FUNDS = 10_000;
    /** From the press until what he makes of himself is written. */
    private static final int SPOKEN_TICKS = SelfOverwriteAct.LONG.chargeTicks() + 1;

    private TwohRaceResolveDecayGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void aGaugeThatDecaysBeforeWriteUsesTheCurrentPrice(GameTestHelper helper) {
        new Scene(helper, 1).assertFreshPriceAfterDecay(30);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aGaugeThatDecaysOnADoubledClockUsesTheCurrentPrice(GameTestHelper helper) {
        if (!IndividualTimeOverwrite.available()) {
            helper.assertTrue(!Boolean.getBoolean("rotp.twoh.gametest.requirePersonalClock"),
                    "The core personal clock is required for this test");
            helper.succeed();
        } else {
            new Scene(helper, 2).assertFreshPriceAfterDecay(60);
        }
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aHitBetweenPreviewAndWriteLeavesTheRequestUsable(GameTestHelper helper) {
        var scene = new Scene(helper, 1);
        scene.request(Action.PREVIEW);
        helper.assertTrue(DamageUtil.hurtThroughInvulTicks(scene.player, helper.getLevel().damageSources().genericKill(), 6),
                "D01_PREMISE: the holder did not take damage");
        helper.assertTrue(scene.statuses.size() == 1 && scene.statuses.getFirst().phase() == Phase.QUOTE,
                "D01 a hit created a race charge status");
        scene.assertWrittenAsHeHasSpoken();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aGaugeChangedByTheCommitCallbackIsRefusedWithoutPayment(GameTestHelper helper) {
        var scene = new Scene(helper, 1);
        Consumer<RealityOverwriteEvent.Pre> changeGauge = event -> {
            if (event.user() == scene.player && event.target() == scene.player
                    && event.operation().equals(Operation.STAND_RESOLVE.id())) {
                scene.power.resolveCounter.setResolveValue(scene.power, scene.bar * 0.45F);
            }
        };
        NeoForge.EVENT_BUS.addListener(changeGauge);
        scene.cleanup = () -> NeoForge.EVENT_BUS.unregister(changeGauge);
        scene.request(Action.ARM);
        helper.runAfterDelay(SPOKEN_TICKS, () -> {
            var result = scene.statuses.getLast();
            helper.assertTrue(result.phase() == Phase.END && result.code() == Code.QUOTE_CHANGED
                            && TwohSoulEnergy.get(scene.player) == FUNDS
                            && scene.power.resolveCounter.getResolveValue() <= scene.bar * 0.45F,
                    "D01 the write did not reject a deliberately changed quote: " + result);
            helper.succeed();
        });
    }

    private static final class Scene implements GameTestListener {
        final GameTestHelper helper;
        final List<Status> statuses = new ArrayList<>();
        Runnable cleanup = () -> {};
        final TwohMockPlayer player;
        final StandPower power;
        final SessionNonce nonce;
        final RaceJobs.Edit edit;
        final float bar;

        Scene(GameTestHelper helper, double rate) {
            this.helper = helper;
            // before the player's own listener, which discards him
            helper.testInfo.addListener(this);
            player = new TwohMockPlayer(helper, this::record);
            NetworkRegistry.configureMockConnection(player.connection.getConnection());
            helper.getLevel().addNewPlayer(player);
            power = PowerClass.STAND.attachGet(player);
            var stand = TheWorldOverHeavenAddon.TWOH.get();
            helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(stand)).applied()
                    && stand.summon(player, power), "TWOH fixture failed");
            TwohSoulEnergy.set(player, FUNDS);
            if (rate != 1) {
                helper.assertTrue(IndividualTimeOverwrite.write(player, player, rate, 0, null),
                        "D01_PREMISE: the holder's clock was not written at x" + rate);
            }
            helper.assertTrue(new TwohOverwriteRuntime().openPage(player), "Test could not open overwrite page");
            nonce = TwohOverwriteRuntime.state(player).session.nonce();
            bar = power.resolveCounter.getMaxResolveValue(power);
            power.resolveCounter.setResolveValue(power, bar * 0.40F);
            power.resolveCounter.noResolveDecayTicks = 0;
            edit = new RaceJobs.Train(new RaceOrder(Operation.STAND_RESOLVE, TheWorldOverHeavenAddon.TWOH.getId(), 0, "",
                    Map.of(Field.RESOLVE, 50D)));
        }

        private void record(Packet<?> packet) {
            if (packet instanceof ClientboundCustomPayloadPacket custom && custom.payload() instanceof Status status) {
                statuses.add(status);
            }
        }

        void request(Action action) {
            NetworkRegistry.handleModdedPayload(player.connection, new ServerboundCustomPayloadPacket(
                    new Request(nonce, new TargetRef(TargetKind.SELF, -1), action, edit, null)));
        }

        void assertFreshPriceAfterDecay(int steps) {
            request(Action.PREVIEW);
            var before = statuses.getLast();
            decay(steps);
            helper.assertTrue(before.phase() == Phase.QUOTE && before.code() == Code.OK
                            && power.resolveCounter.getResolveValue() < bar * 0.40F
                            && RaceJobs.preview(player, player, edit).souls() > before.souls(),
                    "D01_PREMISE: the preview did not reflect the gauge before decay");
            assertWrittenAsHeHasSpoken();
        }

        /** At the price of the press, although the gauge goes on falling while he speaks. */
        void assertWrittenAsHeHasSpoken() {
            // a hit holds the gauge up for a while
            power.resolveCounter.noResolveDecayTicks = 0;
            var written = new ArrayList<Float>();
            Consumer<RealityOverwriteEvent.Post> read = event -> {
                if (event.user() == player) written.add(power.resolveCounter.getResolveValue());
            };
            NeoForge.EVENT_BUS.addListener(read);
            cleanup = () -> NeoForge.EVENT_BUS.unregister(read);
            var current = RaceJobs.preview(player, player, edit);
            long balance = TwohSoulEnergy.get(player);
            request(Action.ARM);
            helper.runAfterDelay(20, () -> helper.assertTrue(TwohSoulEnergy.get(player) == balance
                    && RaceJobs.preview(player, player, edit).souls() > current.souls(), "D01_PREMISE: the price did not rise"));
            helper.runAfterDelay(SPOKEN_TICKS, () -> {
                var result = statuses.getLast();
                helper.assertTrue(current.code() == Code.OK && result.phase() == Phase.END && result.code() == Code.OK
                                && result.souls() == current.souls()
                                && TwohSoulEnergy.get(player) == balance - current.souls()
                                && written.equals(List.of(bar / 2))
                                && TwohOverwriteRuntime.state(player).charge == null,
                        "D01 the click did not write at its price: " + result + " " + written);
                helper.succeed();
            });
        }

        private void decay(int steps) {
            for (int step = 0; step < steps; step++) {
                power.resolveCounter.tick(power);
            }
        }

        private void close() {
            cleanup.run();
            var record = player == null ? null : IndividualTimeOverwrite.state(player);
            if (record != null) OverwriteStates.restore(player, record.id());
        }

        @Override public void testStructureLoaded(GameTestInfo test) {}
        @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
    }
}
