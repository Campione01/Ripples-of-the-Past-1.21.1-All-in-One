package rotp.addons.tusk.client;

import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.client.breach.BreachScene;
import rotp.addons.tusk.client.execution.ExecutionClips;
import rotp.addons.tusk.client.execution.ExecutionVoiceClient;
import rotp.addons.tusk.client.hole.Act3HoleClient;
import rotp.addons.tusk.client.hole.HoleMarkMarker;
import rotp.addons.tusk.client.hole.HoleRecallVisuals;
import rotp.addons.tusk.client.spin.InfiniteSpinVisuals;
import rotp.core.api.client.render.HumanoidModelPostSetup;
import rotp.core.client.ui.marker.MarkerRenderer;

/** The frontend's client setup: the handlers it installs into TuskClientHooks and the core render hooks. */
@EventBusSubscriber(modid = TuskAddon.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class TuskClientSetup {
    private TuskClientSetup() {}

    @SubscribeEvent
    public static void clientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            TuskClientHooks.openActScreen = ChangeActScreen::openFromAbility;
            TuskClientHooks.onActSummoned = ActChangeHud::summoned;
            TuskClientHooks.onRecallVisual = HoleRecallVisuals::receive;
            TuskClientHooks.onSpinVisual = InfiniteSpinVisuals::receive;
            HumanoidModelPostSetup.register(TuskAddon.id("arm_poses"), TuskArmPoses::apply);
            HumanoidModelPostSetup.register(TuskAddon.id("hole_reach"), Act3HoleClient::applyPose);
            MarkerRenderer.registerMarkerRenderer(new HoleMarkMarker(Minecraft.getInstance()));
            TuskActSkins.register();
            BreachScene.register();
            ExecutionClips.register();
            TuskClientHooks.onExecutionVoice = ExecutionVoiceClient::receive;
            TuskClientHooks.onStopExecutionVoice = ExecutionVoiceClient::stop;
        });
    }
}
