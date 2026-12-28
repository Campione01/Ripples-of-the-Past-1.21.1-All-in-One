package rotp.addons.tubularbells;

import net.minecraft.world.entity.HumanoidArm;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import rotp.core.api.client.animation.AddonPlayerAnimations;

@EventBusSubscriber(modid = TubularBellsAddon.MOD_ID, value = Dist.CLIENT)
public final class BreathPose {
    private BreathPose() {}

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> AddonPlayerAnimations.register(TubularBellsAddon.STAND_ID, (player, partial) -> {
            float frame = BellState.breathFrame(player, partial);
            if (frame < 0) return null;
            String clip = player.getMainArm() == HumanoidArm.LEFT ? "inflate_left" : "inflate_right";
            return new AddonPlayerAnimations.PlayerAnimationState(TubularBellsAddon.STAND_ID,
                    clip, frame);
        }));
    }
}
