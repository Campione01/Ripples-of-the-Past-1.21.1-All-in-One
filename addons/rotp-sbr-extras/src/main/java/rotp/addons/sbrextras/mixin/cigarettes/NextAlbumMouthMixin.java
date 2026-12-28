package rotp.addons.sbrextras.mixin.cigarettes;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.sbrextras.ExtrasMixinPlugin;
import rotp.addons.sbrextras.client.cigarettes.CigarettePose;

@Pseudo
@Mixin(targets = "rotp.addons.nextalbum.client.render.CigaretteMouthLayer", remap = false)
public abstract class NextAlbumMouthMixin {
    @Inject(method = ExtrasMixinPlugin.MOUTH_LAYER, at = @At("HEAD"), cancellable = true)
    private void extras$mouth(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player,
            float swing, float amount, float partial, float age, float yaw, float pitch, CallbackInfo ci) {
        if (CigarettePose.smoking(player)) {
            if (!player.isInvisible()) {
                var model = (HumanoidModel<?>) ((RenderLayer<?, ?>) (Object) this).getParentModel();
                CigarettePose.render(model, player, player.getUseItem(), CigarettePose.arm(player),
                        pose, buffers, light, partial);
            }
            ci.cancel();
        }
    }
}
