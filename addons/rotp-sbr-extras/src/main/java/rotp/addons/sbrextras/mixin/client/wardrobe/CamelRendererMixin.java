package rotp.addons.sbrextras.mixin.client.wardrobe;

import net.minecraft.client.renderer.entity.CamelRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.animal.camel.Camel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.sbrextras.client.wardrobe.MountTackRenderer;

@Mixin(CamelRenderer.class)
public abstract class CamelRendererMixin {
    @Inject(method = "getTextureLocation(Lnet/minecraft/world/entity/animal/camel/Camel;)"
            + "Lnet/minecraft/resources/ResourceLocation;", at = @At("HEAD"), cancellable = true)
    private void rotp_sbr_extras$coat(Camel camel, CallbackInfoReturnable<ResourceLocation> cir) {
        ResourceLocation texture = MountTackRenderer.coat(camel);
        if (texture != null) {
            cir.setReturnValue(texture);
        }
    }
}
