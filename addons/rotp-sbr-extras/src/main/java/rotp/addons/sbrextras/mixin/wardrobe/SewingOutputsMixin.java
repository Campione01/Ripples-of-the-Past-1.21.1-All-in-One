package rotp.addons.sbrextras.mixin.wardrobe;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.sbrextras.FeatureState;
import rotp.addons.sbrextras.wardrobe.StorySets;
import rotp.core.mechanics.clothes.sewing.SewingMachineContainer;

@Mixin(value = SewingMachineContainer.CraftSlots.class, remap = false)
abstract class SewingOutputsMixin {
    @Unique private Level sbrExtras$level;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void sbrExtras$rememberLevel(SewingMachineContainer menu, Player player, int x, int y, CallbackInfo ci) {
        sbrExtras$level = player.level();
    }

    // Preview, normal pickup and shift-click all read this same virtual output.
    // Keep the underlying selection intact so reopening supply also restores it.
    @Inject(method = "getItem(I)Lnet/minecraft/world/item/ItemStack;", at = @At("RETURN"), cancellable = true)
    private void sbrExtras$availableOutput(int slot, CallbackInfoReturnable<ItemStack> cir) {
        if (!StorySets.available(cir.getReturnValue(), FeatureState.get(sbrExtras$level))) {
            cir.setReturnValue(ItemStack.EMPTY);
        }
    }
}
