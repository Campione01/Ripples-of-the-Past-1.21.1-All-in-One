package rotp.addons.echoes.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.echoes.client.EchoesDiscIcon;
import rotp.core.client.itemrender.standdisc.StandDiscRenderer;
import rotp.core.powersystem.standpower.StandInstance;

/** The single Echoes disc draws the EchoesTeam's Echoes icon where the core draws a Stand's flat icon. */
@Mixin(value = StandDiscRenderer.class, remap = false)
abstract class StandDiscRendererMixin {
    @Inject(method = "renderStandIcon", at = @At("HEAD"), cancellable = true)
    private void echoes$tabIcon(PoseStack poseStack, StandInstance stand, ItemStack discItem, MultiBufferSource buffer,
            int light, int overlay, int color, CallbackInfo ci) {
        if (EchoesDiscIcon.render(poseStack, stand, discItem, buffer, light, overlay, color)) {
            ci.cancel();
        }
    }
}
