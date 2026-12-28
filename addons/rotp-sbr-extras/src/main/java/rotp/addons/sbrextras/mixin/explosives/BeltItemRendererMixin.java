package rotp.addons.sbrextras.mixin.explosives;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.renderer.entity.ItemEntityRenderer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.sbrextras.explosives.BeltHistory;

@Mixin(ItemEntityRenderer.class)
abstract class BeltItemRendererMixin {
    @ModifyExpressionValue(method = "render", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/entity/item/ItemEntity;getItem()Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack extras$displayBelt(ItemStack stack, ItemEntity entity) {
        return BeltHistory.display(entity, stack);
    }
}
