package rotp.addons.twoh;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.RealmFxPayload;
import rotp.addons.twoh.net.RealmFxPayload.Phase;
import rotp.addons.twoh.realm.RealmService;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohLateRealmCastGameTests {
    private TwohLateRealmCastGameTests() {}

    @GameTest(template = "empty", batch = "twohLateRealmCast")
    public static void lateRealmTrackerReceivesTheOriginalLeadIn(GameTestHelper helper) throws IOException {
        TwohRealmGameTests.heavenLevel(helper.getLevel());
        var original = new ArrayList<RealmFxPayload>();
        var late = new ArrayList<RealmFxPayload>();
        var caster = new TwohMockPlayer(helper, packet -> recordCast(original, packet));
        var viewer = new TwohMockPlayer(helper, packet -> recordCast(late, packet));
        caster.setNoGravity(true);
        helper.getLevel().addNewPlayer(caster);
        for (var player : List.of(caster, viewer)) {
            NetworkRegistry.onMinecraftRegister(player.connection.getConnection(), Set.of(RealmFxPayload.TYPE.id()));
        }
        var type = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(caster);
        power.setStand(type);
        helper.assertTrue(type.summon(caster, power), "Realm lead-in fixture stand summon");
        TwohSoulEnergy.set(caster, 10_000);
        NeoForge.EVENT_BUS.post(new PlayerEvent.StartTracking(viewer, caster));
        helper.assertTrue(late.isEmpty(), "A player with no cast advertised a lead-in");
        helper.assertTrue(RealmService.toggle(caster), "Realm lead-in fixture cast");
        helper.assertValueEqual(original.size(), 1, "Original caster lead-in packet");
        var cue = original.getFirst();
        helper.assertTrue(late.isEmpty(), "Late viewer already received the original lead-in");

        helper.startSequence()
                .thenIdle(5)
                .thenExecute(() -> {
                    long elapsed = helper.getLevel().getGameTime() - cue.startGameTime();
                    helper.assertTrue(elapsed >= 5 && elapsed < cue.leadInTicks(), "Not inside the lead-in");
                    NeoForge.EVENT_BUS.post(new PlayerEvent.StartTracking(viewer, caster));
                    helper.assertValueEqual(late, List.of(cue), "Late tracker needs the original cast and phase");
                    type.forceUnsummon(caster, power);
                })
                .thenIdle(2)
                .thenExecute(() -> {
                    NeoForge.EVENT_BUS.post(new PlayerEvent.StartTracking(viewer, caster));
                    helper.assertValueEqual(late.size(), 1, "Cancelled cast was replayed");
                })
                .thenSucceed();
    }

    private static void recordCast(List<RealmFxPayload> recorded, Packet<?> packet) {
        if (packet instanceof ClientboundCustomPayloadPacket custom
                && custom.payload() instanceof RealmFxPayload cue && cue.stage() == Phase.CAST) {
            recorded.add(cue);
        }
    }
}
