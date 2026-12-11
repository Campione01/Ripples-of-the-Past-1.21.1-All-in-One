package rotp.addons.twoh;

import java.util.ArrayList;

import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.ArmamentPayload;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohArmamentPhaseGameTests {
    private TwohArmamentPhaseGameTests() {}

    @GameTest(template = "empty")
    public static void armamentTrackersReceiveOriginalCastPhase(GameTestHelper helper) {
        var snapshots = new ArrayList<ArmamentPayload>();
        var owner = new TwohMockPlayer(helper);
        var watcher = new TwohMockPlayer(helper, packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom
                    && custom.payload() instanceof ArmamentPayload snapshot) {
                snapshots.add(snapshot);
            }
        });
        NetworkRegistry.configureMockConnection(owner.connection.getConnection());
        NetworkRegistry.configureMockConnection(watcher.connection.getConnection());
        PowerClass.STAND.attachGet(owner).setStand(TheWorldOverHeavenAddon.TWOH.get());

        NeoForge.EVENT_BUS.post(new PlayerEvent.StartTracking(watcher, owner));
        helper.assertTrue(snapshots.isEmpty(), "Inactive Armament supplied a tracking snapshot");
        long startGameTime = helper.getLevel().getGameTime();
        helper.assertTrue(TwohArmament.activate(owner), "Armament fixture did not activate");
        var activation = TwohArmament.snapshot(owner);
        TwohArmament.tick(owner, startGameTime + 7, false);
        NeoForge.EVENT_BUS.post(new PlayerEvent.StartTracking(watcher, owner));
        helper.assertValueEqual(snapshots.size(), 1, "Late watcher Armament snapshot count");
        var late = throughWire(snapshots.getFirst());
        long castStart = phaseStart(helper, late);
        helper.assertValueEqual(castStart, startGameTime, "Late snapshot kept the authoritative cast tick");
        helper.assertValueEqual(phaseStart(helper, throughWire(activation)), castStart, "Activation and tracking phase");
        helper.assertValueEqual(startGameTime + 7 - castStart, 7L, "Late watcher pose phase");
        helper.assertValueEqual(late.remainingTicks(), activation.remainingTicks() - 7, "Late watcher remaining duration");

        NeoForge.EVENT_BUS.post(new PlayerEvent.StartTracking(watcher, owner));
        helper.assertValueEqual(snapshots.getLast(), late, "Re-tracking restarted the cast");
        TwohArmament.tick(owner, startGameTime + activation.remainingTicks(), false);
        NeoForge.EVENT_BUS.post(new PlayerEvent.StartTracking(watcher, owner));
        helper.assertValueEqual(snapshots.size(), 2, "Ended Armament replayed through tracking");
        helper.assertValueEqual(phaseStart(helper, TwohArmament.snapshot(owner)), -1L, "Ended Armament retained a cast");
        helper.succeed();
    }

    private static ArmamentPayload throughWire(ArmamentPayload payload) {
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            ArmamentPayload.STREAM_CODEC.encode(buf, payload);
            return ArmamentPayload.STREAM_CODEC.decode(buf);
        } finally {
            buf.release();
        }
    }

    private static long phaseStart(GameTestHelper helper, ArmamentPayload payload) {
        try {
            return (long) ArmamentPayload.class.getMethod("castStartGameTime").invoke(payload);
        } catch (ReflectiveOperationException missingPhase) {
            helper.fail("Armament tracking snapshot has no authoritative cast tick");
            return 0;
        }
    }
}
