package rotp.addons.sbrextras.mixin.client.wardrobe;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.sbrextras.wardrobe.AppearanceLayers;
import rotp.core.client.entityrender.ModelUtil;
import rotp.core.mechanics.clothes.client.layer.HumanoidClothesRSExtension;

@Mixin(value = HumanoidClothesRSExtension.class, remap = false)
abstract class AppearanceLayerMixin {
    // Both third-person layers and first-person sleeves use this shared render snapshot.
    @Inject(method = "extract", at = @At("RETURN"), cancellable = true)
    private void sbrExtras$project(LivingEntity wearer, CallbackInfoReturnable<Boolean> cir) {
        var overlay = AppearanceLayers.humanView(wearer);
        if (overlay.isEmpty()) return;
        var render = (HumanoidClothesRSExtension) (Object) this;
        if (!render.hasClothesComponent) {
            // The core reuses the snapshot and skips filling its slots for an undressed wearer.
            render.items.replaceAll((part, item) -> ItemStack.EMPTY);
            render.slimModel = ModelUtil.isSlimModel(wearer);
            render.hasClothesComponent = true;
        }
        render.items.putAll(overlay);
        cir.setReturnValue(true);
    }
}
