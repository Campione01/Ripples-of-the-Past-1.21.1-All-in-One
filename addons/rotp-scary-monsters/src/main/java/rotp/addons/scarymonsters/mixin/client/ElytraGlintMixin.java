package rotp.addons.scarymonsters.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.renderer.entity.layers.ElytraLayer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.scarymonsters.client.tool.DinosaurGlint;

@Mixin(ElytraLayer.class)
abstract class ElytraGlintMixin {
    // The LivingEntity render, not its bridge (which only casts and calls it).
    @WrapOperation(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I"
            + "Lnet/minecraft/world/entity/LivingEntity;FFFFFF)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;hasFoil()Z"))
    private boolean scaryMonsters$dinosaurFoil(ItemStack stack, Operation<Boolean> original) {
        return DinosaurGlint.foil(stack, original.call(stack));
    }
}
