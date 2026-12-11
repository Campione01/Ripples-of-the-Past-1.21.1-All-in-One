package rotp.addons.scarymonsters.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.scarymonsters.client.tool.DinosaurGlint;

@Mixin(BlockEntityWithoutLevelRenderer.class)
abstract class BlockEntityItemGlintMixin {
    // The shield's handle and plate and the held trident: each of the three feeds exactly one glint buffer. Their UVs
    // are in the shield atlas or the trident's texture, so their glint keeps vanilla's sampling.
    @WrapOperation(method = "renderByItem(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;"
            + "Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;hasFoil()Z"), require = 3)
    private boolean scaryMonsters$dinosaurFoil(ItemStack stack, Operation<Boolean> original) {
        return DinosaurGlint.foilModel(stack, original.call(stack));
    }
}
