package rotp.addons.twoh.client.overwrite.looks.curios;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import rotp.addons.twoh.client.overwrite.looks.ItemPictures;
import rotp.addons.twoh.compat.CuriosHooks;

@Pseudo
@Mixin(targets = CuriosHooks.LAYER, remap = false)
abstract class WornPictureMixin {
    @ModifyExpressionValue(method = CuriosHooks.DRAW_SLOTS, remap = false,
            at = @At(value = "INVOKE", target = CuriosHooks.ASK_SLOT, remap = false))
    private ItemStack twoh$wearPicture(ItemStack worn) {
        return ItemPictures.of(worn);
    }
}
