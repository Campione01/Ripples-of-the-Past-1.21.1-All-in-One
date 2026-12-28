package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.UUID;

import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.OverwritePageUpdatePayload;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.net.RaceOverwritePayloads.Action;
import rotp.addons.twoh.net.RaceOverwritePayloads.Details;
import rotp.addons.twoh.net.RaceOverwritePayloads.Phase;
import rotp.addons.twoh.net.RaceOverwritePayloads.Request;
import rotp.addons.twoh.net.RaceOverwritePayloads.Status;
import rotp.addons.twoh.overwrite.race.RaceChange;
import rotp.addons.twoh.overwrite.race.RaceJobs;
import rotp.addons.twoh.overwrite.race.RaceOverwrites.Code;
import rotp.addons.twoh.selfoverwrite.SelfOverwriteAct;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohRaceRuntimeGameTests {
    private TwohRaceRuntimeGameTests() {}

    @GameTest(template = "empty", batch = "twoh_race_input", timeoutTicks = 200)
    public static void a57RacePacketWritesOnceAndRestoresWithNoSouls(GameTestHelper helper) {
        var statuses = new ArrayList<Status>();
        var details = new ArrayList<Details>();
        var updates = new ArrayList<OverwritePageUpdatePayload>();
        var player = new TwohMockPlayer(helper, packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom) {
                if (custom.payload() instanceof Status status) statuses.add(status);
                if (custom.payload() instanceof Details detail) details.add(detail);
                if (custom.payload() instanceof OverwritePageUpdatePayload update) updates.add(update);
            }
        });
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        helper.getLevel().addNewPlayer(player);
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
        var body = PowerClass.PLAYER_POWER.attachGet(player);
        NetworkRegistry.handleModdedPayload(player.connection,
                new ServerboundCustomPayloadPacket(new Request(SessionNonce.from(UUID.randomUUID()), row, Action.ARM, order, null)));
        helper.assertTrue(statuses.isEmpty() && body.getPowerType() == null && TwohSoulEnergy.get(player) == 10_000,
                "A57_RACE_WIRE_NONCE: stale page wrote, debited or returned a race status");

        NetworkRegistry.handleModdedPayload(player.connection,
                new ServerboundCustomPayloadPacket(new Request(nonce, row, Action.PREVIEW, order, null)));
        var preview = statuses.getLast();
        helper.assertTrue(preview.phase() == Phase.QUOTE && preview.code() == Code.OK && preview.souls() > 0
                        && body.getPowerType() == null && TwohSoulEnergy.get(player) == 10_000,
                "A57_RACE_WIRE_QUOTE: preview wrote or debited");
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
        int spokenTicks = SelfOverwriteAct.LONG.chargeTicks();
        helper.runAfterDelay(spokenTicks, () -> helper.assertTrue(statuses.size() == 1 && body.getPowerType() == null
                && TwohSoulEnergy.get(player) == 10_000, "A57_RACE_RUNTIME_WRITE: he became another before he had spoken"));
        helper.runAfterDelay(spokenTicks + 1, () -> {
            var end = statuses.getLast();
            helper.assertTrue(statuses.size() == 2 && end.phase() == Phase.END && end.code() == Code.OK
                            && body.getPowerType() == ModPlayerPowers.VAMPIRISM.get()
                            && TwohSoulEnergy.get(player) == 10_000 - preview.souls()
                            && TwohOverwriteRuntime.state(player).charge == null,
                    "A57_RACE_RUNTIME_WRITE: valid request did not write and debit once");
            var restore = new RaceJobs.RestoreRace();
            helper.assertTrue(details.getLast().data().current().equals(type)
                            && details.getLast().data().restores().contains(restore)
                            && updates.stream().anyMatch(update -> update.nonce().equals(nonce)),
                    "A57_RACE_RUNTIME_SYNC: successful write did not refresh the race and the page");
            TwohSoulEnergy.set(player, 0);
            NetworkRegistry.handleModdedPayload(player.connection,
                    new ServerboundCustomPayloadPacket(new Request(nonce, row, Action.ARM, restore, null)));
            helper.runAfterDelay(spokenTicks, () -> helper.assertTrue(statuses.size() == 2
                    && body.getPowerType() == ModPlayerPowers.VAMPIRISM.get(), "A57_RACE_RUNTIME_RESTORE: he was himself again before he had spoken"));
            helper.runAfterDelay(spokenTicks + 1, () -> {
                var restored = statuses.getLast();
                helper.assertTrue(statuses.size() == 3 && restored.phase() == Phase.END && restored.code() == Code.OK
                                && restored.souls() == 0 && restored.affordable() && body.getPowerType() == null
                                && TwohSoulEnergy.get(player) == 0 && !details.getLast().data().restores().contains(restore),
                        "A57_RACE_RUNTIME_RESTORE: owner could not restore for free once he had spoken");
                helper.succeed();
            });
        });
    }
}
