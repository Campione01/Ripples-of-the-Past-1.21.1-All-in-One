package rotp.addons.twoh.client.overwrite.looks.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;

import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import rotp.addons.twoh.client.overwrite.looks.ItemPictures;

/** A map in the hand is held up and read, everything else is held: by what it is seen as. */
@Mixin(ItemInHandRenderer.class)
abstract class HandPictureMixin {
    @ModifyExpressionValue(method = "renderArmWithItem", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/world/item/ItemStack;getItem()Lnet/minecraft/world/item/Item;"))
    private Item twoh$holdPicture(Item held, @Local(argsOnly = true) ItemStack stack) {
        return ItemPictures.of(stack).getItem();
    }
}
