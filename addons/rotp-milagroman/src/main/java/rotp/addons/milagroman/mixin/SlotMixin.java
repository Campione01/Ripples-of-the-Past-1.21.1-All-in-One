package rotp.addons.milagroman.mixin;

import java.util.Optional;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import rotp.addons.milagroman.Tearing;

/** Taking what was made with cursed money tears the money instead, whatever takes it. */
@Mixin(Slot.class)
abstract class SlotMixin {
    // Not at the head: what finds no room is not taken, and tears nothing.
    @Inject(method = "tryRemove", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/inventory/Slot;remove(I)Lnet/minecraft/world/item/ItemStack;"),
            cancellable = true)
    private void milagroman$tear(int count, int decrement, Player player, CallbackInfoReturnable<Optional<ItemStack>> cir) {
        if (Tearing.onTake((Slot) (Object) this, player)) cir.setReturnValue(Optional.empty());
    }
}
