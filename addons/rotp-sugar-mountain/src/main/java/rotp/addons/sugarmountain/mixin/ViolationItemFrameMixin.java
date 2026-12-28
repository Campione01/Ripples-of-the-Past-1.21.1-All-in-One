package rotp.addons.sugarmountain.mixin;

import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.sugarmountain.SpringViolations;

@Mixin(ItemFrame.class)
abstract class ViolationItemFrameMixin {
    @Inject(method = "setItem(Lnet/minecraft/world/item/ItemStack;Z)V", at = @At("TAIL"))
    private void sugarMountain$framed(ItemStack stack, boolean updateNeighbours, CallbackInfo ci) {
        ItemFrame frame = (ItemFrame) (Object) this;
        SpringViolations.placed(frame.level(), frame.getItem());
    }
}
