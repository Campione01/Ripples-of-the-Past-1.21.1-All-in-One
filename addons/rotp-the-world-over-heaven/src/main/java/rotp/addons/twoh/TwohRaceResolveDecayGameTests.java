package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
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

    private TwohRaceResolveDecayGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void aGaugeThatDecaysBeforeWriteUsesTheCurrentPrice(GameTestHelper helper) {
        try (var scene = new Scene(helper, 1)) {
            scene.assertFreshPriceAfterDecay(30);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aGaugeThatDecaysOnADoubledClockUsesTheCurrentPrice(GameTestHelper helper) {
        if (!IndividualTimeOverwrite.available()) {
            helper.assertTrue(!Boolean.getBoolean("rotp.twoh.gametest.requirePersonalClock"),
                    "The core personal clock is required for this test");
        } else {
            try (var scene = new Scene(helper, 2)) {
                scene.assertFreshPriceAfterDecay(60);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aHitBetweenPreviewAndWriteLeavesTheRequestUsable(GameTestHelper helper) {
        try (var scene = new Scene(helper, 1)) {
            scene.request(Action.PREVIEW);
            helper.assertTrue(DamageUtil.hurtThroughInvulTicks(scene.player, helper.getLevel().damageSources().genericKill(), 6),
                    "D01_PREMISE: the holder did not take damage");
            helper.assertTrue(scene.statuses.size() == 1 && scene.statuses.getFirst().phase() == Phase.QUOTE,
                    "D01 a hit created a race charge status");
            scene.assertInstantWrite();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aGaugeChangedByTheCommitCallbackIsRefusedWithoutPayment(GameTestHelper helper) {
        try (var scene = new Scene(helper, 1)) {
            Consumer<RealityOverwriteEvent.Pre> changeGauge = event -> {
                if (event.user() == scene.player && event.target() == scene.player
                        && event.operation().equals(Operation.STAND_RESOLVE.id())) {
                    scene.power.resolveCounter.setResolveValue(scene.power, scene.bar * 0.45F);
                }
            };
            NeoForge.EVENT_BUS.addListener(changeGauge);
            try {
                var result = scene.request(Action.ARM);
                helper.assertTrue(result.phase() == Phase.END && result.code() == Code.QUOTE_CHANGED
                                && result.ticks() == 0 && result.held() == 0
                                && TwohSoulEnergy.get(scene.player) == FUNDS
                                && scene.power.resolveCounter.getResolveValue() == scene.bar * 0.45F,
                        "D01 the instant write did not reject a deliberately changed quote: " + result);
            } finally {
                NeoForge.EVENT_BUS.unregister(changeGauge);
            }
        }
        helper.succeed();
    }

    private static final class Scene implements AutoCloseable {
        final GameTestHelper helper;
        final List<Status> statuses = new ArrayList<>();
        final TwohMockPlayer player;
        final StandPower power;
        final SessionNonce nonce;
        final RaceJobs.Edit edit;
        final float bar;

        Scene(GameTestHelper helper, double rate) {
            this.helper = helper;
            player = new TwohMockPlayer(helper, this::record);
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
            NetworkRegistry.configureMockConnection(player.connection.getConnection());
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

        Status request(Action action) {
            NetworkRegistry.handleModdedPayload(player.connection, new ServerboundCustomPayloadPacket(
                    new Request(nonce, new TargetRef(TargetKind.SELF, -1), action, edit, null)));
            return statuses.getLast();
        }

        void assertFreshPriceAfterDecay(int steps) {
            var before = request(Action.PREVIEW);
            for (int step = 0; step < steps; step++) {
                power.resolveCounter.tick(power);
            }
            helper.assertTrue(before.phase() == Phase.QUOTE && before.code() == Code.OK && before.ticks() == 0
                            && power.resolveCounter.getResolveValue() < bar * 0.40F
                            && RaceJobs.preview(player, player, edit).souls() > before.souls(),
                    "D01_PREMISE: the preview did not reflect the gauge before decay");
            assertInstantWrite();
        }

        void assertInstantWrite() {
            var current = RaceJobs.preview(player, player, edit);
            long balance = TwohSoulEnergy.get(player);
            var result = request(Action.ARM);
            helper.assertTrue(current.code() == Code.OK && result.phase() == Phase.END && result.code() == Code.OK
                            && result.ticks() == 0 && result.held() == 0 && result.souls() == current.souls()
                            && TwohSoulEnergy.get(player) == balance - current.souls()
                            && power.resolveCounter.getResolveValue() == bar / 2
                            && TwohOverwriteRuntime.state(player).charge == null,
                    "D01 the click did not immediately write at the current price: " + result);
        }

        @Override
        public void close() {
            var record = IndividualTimeOverwrite.state(player);
            if (record != null) OverwriteStates.restore(player, record.id());
        }
    }
}
