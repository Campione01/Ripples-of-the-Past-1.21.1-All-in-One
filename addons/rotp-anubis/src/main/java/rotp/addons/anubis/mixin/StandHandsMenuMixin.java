package rotp.addons.anubis.mixin;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.anubis.stand.HandSlots;
import rotp.core.subsystems.entity_externalcontainer._stand.StandHandsContainerMenu;

/** The core keeps a locked hand of a Stand shut, and the lent blade lies in one: a click on it takes it back. */
@Mixin(StandHandsContainerMenu.class)
abstract class StandHandsMenuMixin {
    @Inject(method = "clicked", at = @At("HEAD"), cancellable = true)
    private void anubis$takesBackTheBlade(int slotId, int button, ClickType click, Player player, CallbackInfo ci) {
        if (HandSlots.answersClick((StandHandsContainerMenu) (Object) this, slotId, click, player)) {
            ci.cancel();
        }
    }

    @Inject(method = "handleCtrlClickAKAStandQuickMove", at = @At("HEAD"), cancellable = true)
    private void anubis$takesBackByTheScabbard(AbstractContainerMenu screen, int slotId, int button, Player player, CallbackInfo ci) {
        if (screen.isValidSlotIndex(slotId) && slotId >= 0 && HandSlots.answersHandover(screen.getSlot(slotId).getItem(), player)) {
            ci.cancel();
        }
    }
}
