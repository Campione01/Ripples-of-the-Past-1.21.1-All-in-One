package rotp.addons.beachboy.gametest;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.beachboy.BeachBoyAddon;
import rotp.addons.beachboy.network.BeachBoySettingsPayload;
import rotp.addons.beachboy.util.BeachBoySettings;
import rotp.core.api.entity.EntityStateRestore;
import rotp.core.api.history.ProofItems;
import rotp.core.gametest.GameTestPlayers;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(BeachBoyAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BeachBoyRewindGameTests {
    @GameTest(template = "empty", templateNamespace = BeachBoyAddon.MOD_ID, batch = "beachboy_choices_rewind", timeoutTicks = 40)
    public static void onlyTheOwnerLearnsTheRestoredChoice(GameTestHelper helper) {
        var at = helper.absoluteVec(new Vec3(1.5, 2, 1.5));
        List<BeachBoySettingsPayload> sent = new ArrayList<>();
        var owner = GameTestPlayers.addServerPlayer(helper, "BeachBoyOwn", at, packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom && custom.payload() instanceof BeachBoySettingsPayload choice) {
                sent.add(choice);
            }
        });
        List<BeachBoySettingsPayload> seen = new ArrayList<>();
        var watcher = GameTestPlayers.addServerPlayer(helper, "BeachBoySee", at.add(1, 0, 0), packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom && custom.payload() instanceof BeachBoySettingsPayload choice) {
                seen.add(choice);
            }
        });
        try {
            PowerClass.STAND.attachGet(owner).setStand(BeachBoyAddon.BEACH_BOY.get());
            BeachBoySettings.setMaxLength(owner, 15);
            var before = EntityStateRestore.capture(owner);
            BeachBoySettings.setMaxLength(owner, 12);
            BeachBoySettings.setMaxLength(owner, 10);
            helper.assertTrue(sent.getLast().maxLength() == 10, "The reel never changed");
            sent.clear();
            seen.clear();
            EntityStateRestore.restore(owner, before, ProofItems.STAY);
            EventHooks.onStartEntityTracking(owner, owner);
            EventHooks.onStartEntityTracking(owner, watcher);
            helper.assertTrue(seen.isEmpty() && sent.size() == 1 && sent.getFirst().maxLength() == 15,
                    "Restored choices for owner " + sent + " and watcher " + seen);
        } finally {
            GameTestPlayers.discardAfterFailedSetup(watcher);
            GameTestPlayers.discardAfterFailedSetup(owner);
        }
        helper.succeed();
    }
}
