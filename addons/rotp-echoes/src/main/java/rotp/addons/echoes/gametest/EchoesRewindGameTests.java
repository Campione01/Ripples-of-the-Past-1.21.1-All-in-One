package rotp.addons.echoes.gametest;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.echoes.init.EchoesStands;
import rotp.addons.echoes.network.EchoesSoundPayloads;
import rotp.addons.echoes.state.EchoesSoundService;
import rotp.core.api.entity.EntityStateRestore;
import rotp.core.api.history.ProofItems;
import rotp.core.gametest.GameTestPlayers;
import rotp.core.powersystem.PowerClass;

@GameTestHolder("rotp_echoes_pilot")
@PrefixGameTestTemplate(false)
public final class EchoesRewindGameTests {
    @GameTest(template = "empty", templateNamespace = "rotp_echoes_pilot", batch = "echoes_choices_rewind", timeoutTicks = 40)
    public static void onlyTheOwnerLearnsTheRestoredChoice(GameTestHelper helper) {
        var at = helper.absoluteVec(new Vec3(1.5, 2, 1.5));
        List<EchoesSoundPayloads.Sync> sent = new ArrayList<>();
        var owner = GameTestPlayers.addServerPlayer(helper, "EchoesOwn", at, packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom && custom.payload() instanceof EchoesSoundPayloads.Sync choice) {
                sent.add(choice);
            }
        });
        List<EchoesSoundPayloads.Sync> seen = new ArrayList<>();
        var watcher = GameTestPlayers.addServerPlayer(helper, "EchoesSee", at.add(1, 0, 0), packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom && custom.payload() instanceof EchoesSoundPayloads.Sync choice) {
                seen.add(choice);
            }
        });
        try {
            PowerClass.STAND.attachGet(owner).setStand(EchoesStands.ECHOES_ACT1.get());
            var selected = net.minecraft.resources.ResourceLocation.withDefaultNamespace("entity.cow.ambient");
            EchoesSoundService.select(owner, selected);
            var before = EntityStateRestore.capture(owner);
            EchoesSoundService.select(owner, null);
            helper.assertTrue(sent.getLast().sound().isEmpty(), "The sound never cleared");
            sent.clear();
            seen.clear();
            EntityStateRestore.restore(owner, before, ProofItems.STAY);
            EventHooks.onStartEntityTracking(owner, owner);
            EventHooks.onStartEntityTracking(owner, watcher);
            helper.assertTrue(seen.isEmpty() && sent.size() == 1 && selected.toString().equals(sent.getFirst().sound()),
                    "Restored choices for owner " + sent + " and watcher " + seen);
        } finally {
            GameTestPlayers.discardAfterFailedSetup(watcher);
            GameTestPlayers.discardAfterFailedSetup(owner);
        }
        helper.succeed();
    }
}
