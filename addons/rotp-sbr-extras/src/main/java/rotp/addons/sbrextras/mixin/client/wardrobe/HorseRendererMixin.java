package rotp.addons.sbrextras.mixin.client.wardrobe;

import net.minecraft.client.renderer.entity.HorseRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.animal.horse.Horse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.sbrextras.client.wardrobe.MountTackRenderer;

@Mixin(HorseRenderer.class)
public abstract class HorseRendererMixin {
    @Inject(method = "getTextureLocation(Lnet/minecraft/world/entity/animal/horse/Horse;)"
            + "Lnet/minecraft/resources/ResourceLocation;", at = @At("HEAD"), cancellable = true)
    private void rotp_sbr_extras$coat(Horse horse, CallbackInfoReturnable<ResourceLocation> cir) {
        ResourceLocation texture = MountTackRenderer.coat(horse);
        if (texture != null) {
            cir.setReturnValue(texture);
        }
    }
}
