package rotp.addons.twoh;

import java.util.UUID;

import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.net.RaceOverwritePayloads.Action;
import rotp.addons.twoh.net.RaceOverwritePayloads.Request;
import rotp.addons.twoh.overwrite.race.RaceChange;
import rotp.addons.twoh.overwrite.race.RaceJobs;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohRaceRuntimeGameTests {
    private TwohRaceRuntimeGameTests() {}

    @GameTest(template = "empty", batch = "twoh_race_input", timeoutTicks = 200)
    public static void a57RacePacketAndNormalHoldChargeOnce(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        var power = PowerClass.STAND.attachGet(player);
        var stand = TheWorldOverHeavenAddon.TWOH.get();
        helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(stand)).applied()
                && stand.summon(player, power), "TWOH fixture failed");
        TwohSoulEnergy.set(player, 10_000);
        var runtime = new TwohOverwriteRuntime();
        var state = TwohOverwriteRuntime.state(player);
        helper.assertTrue(runtime.openPage(player), "Test could not open overwrite page");
        var nonce = state.session.open(player, state).nonce();
        var row = new TargetRef(TargetKind.SELF, -1);
        var type = ModPlayerPowers.VAMPIRISM.get().getId();
        var order = new RaceJobs.Swap(new RaceChange.Order(RaceChange.HUMAN, type));
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        NetworkRegistry.handleModdedPayload(player.connection,
                new ServerboundCustomPayloadPacket(new Request(SessionNonce.from(UUID.randomUUID()), row, Action.ARM, order, null)));
        helper.assertFalse(state.race.armed(), "A57_RACE_WIRE_NONCE: stale page armed a race write");
        var request = new Request(nonce, row, Action.ARM, order, null);
        var bytes = new FriendlyByteBuf(Unpooled.buffer());
        try {
            Request.STREAM_CODEC.encode(bytes, request);
            var decoded = Request.STREAM_CODEC.decode(bytes);
            helper.assertTrue(request.equals(decoded) && !bytes.isReadable(), "A57_RACE_WIRE_REQUEST: race order changed on the wire");
            NetworkRegistry.handleModdedPayload(player.connection, new ServerboundCustomPayloadPacket(decoded));
        } finally {
            bytes.release();
        }
        helper.assertTrue(state.race.armed() && runtime.startCharge(player) && TwohOverwriteRuntime.charging(player),
                "A57_RACE_RUNTIME_ARM: valid page request did not enter the normal charge input");
        runtime.releaseCharge(player, true);
        var body = PowerClass.PLAYER_POWER.attachGet(player);
        helper.assertTrue(body.getPowerType() == null && TwohSoulEnergy.get(player) == 10_000,
                "A57_RACE_RUNTIME_EARLY: early release charged or changed the slot");
        helper.assertTrue(runtime.startCharge(player), "Cancelled charge could not restart");
        long quote = RaceJobs.preview(player, player, order).souls();
        helper.runAtTickTime(161, () -> {
            runtime.releaseCharge(player, true);
            helper.assertTrue(body.getPowerType() == ModPlayerPowers.VAMPIRISM.get()
                            && TwohSoulEnergy.get(player) == 10_000 - quote && !state.race.armed(),
                    "A57_RACE_RUNTIME_RELEASE: completed charge did not write and debit once");
            helper.succeed();
        });
    }
}
