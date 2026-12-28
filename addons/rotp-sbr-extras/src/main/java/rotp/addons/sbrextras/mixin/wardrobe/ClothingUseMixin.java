package rotp.addons.sbrextras.mixin.wardrobe;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.sbrextras.wardrobe.StorySets;
import rotp.core.mechanics.clothes.ClothesItem;

@Mixin(value = ClothesItem.class, remap = false)
abstract class ClothingUseMixin {
    @Inject(method = "use", at = @At("HEAD"), cancellable = true)
    private void sbrExtras$useClothing(Level level, Player player, InteractionHand hand,
            CallbackInfoReturnable<InteractionResultHolder<ItemStack>> cir) {
        ItemStack held = player.getItemInHand(hand);
        if (StorySets.isTack(held)) cir.setReturnValue(InteractionResultHolder.pass(held));
    }
}
