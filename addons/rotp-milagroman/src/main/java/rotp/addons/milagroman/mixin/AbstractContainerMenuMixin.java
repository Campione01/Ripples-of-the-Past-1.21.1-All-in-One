package rotp.addons.milagroman.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import rotp.addons.milagroman.Tearing;

/** The clicks that go past {@link SlotMixin}. */
@Mixin(AbstractContainerMenu.class)
abstract class AbstractContainerMenuMixin {
    @Inject(method = "doClick", at = @At("HEAD"), cancellable = true)
    private void milagroman$tear(int slotId, int button, ClickType clickType, Player player, CallbackInfo ci) {
        if (Tearing.onClick((AbstractContainerMenu) (Object) this, slotId, button, clickType, player)) ci.cancel();
    }
}
