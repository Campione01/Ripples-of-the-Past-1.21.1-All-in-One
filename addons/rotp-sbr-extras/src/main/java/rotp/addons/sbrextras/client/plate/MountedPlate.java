package rotp.addons.sbrextras.client.plate;

import net.minecraft.client.model.CamelModel;
import net.minecraft.client.model.HorseModel;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.addons.sbrextras.client.mount.MountRenderEvent;
import rotp.addons.sbrextras.mixin.plate.PlateBodyAccessor;
import rotp.addons.sbrextras.mount.MountSlot;
import rotp.addons.sbrextras.mount.MountSync;

@EventBusSubscriber(modid = ExtrasAddon.MOD_ID, value = Dist.CLIENT)
public final class MountedPlate {
    private MountedPlate() {}

    @SubscribeEvent
    public static void render(MountRenderEvent event) {
        var stack = MountSync.visible(event.mount, MountSlot.PLATE);
        if (stack.isEmpty()) {
            return;
        }
        var pose = event.pose;
        pose.pushPose();
        try {
            if (event.model instanceof CamelModel<?> camel) {
                if (camel.young) {
                    pose.scale(0.45F, 0.45F, 0.45F);
                    pose.translate(0, 1.834375F, 0);
                }
                camel.root().translateAndRotate(pose);
                camel.root().getChild("body").translateAndRotate(pose);
            } else if (event.model instanceof PlateBodyAccessor body) {
                if (event.model.young) {
                    pose.scale(0.5F, 0.5F, 0.5F);
                    pose.translate(0, event.model instanceof HorseModel<?> ? 1.25F : 1.5F, 0);
                }
                body.extras$plateBody().translateAndRotate(pose);
            } else {
                return;
            }
            PlateRenderer.renderMount(event.mount, stack, pose, event.buffers, event.light, OverlayTexture.NO_OVERLAY);
        } finally {
            pose.popPose();
        }
    }
}
