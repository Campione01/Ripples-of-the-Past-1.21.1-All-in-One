package rotp.addons.milagroman.mixin;

import java.util.List;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.world.inventory.AnvilMenu;
import rotp.addons.milagroman.Spending;

/** The anvil copies the first piece and forgets the second. */
@Mixin(AnvilMenu.class)
abstract class AnvilMenuMixin {
    @Inject(method = "createResult", at = @At("RETURN"))
    private void milagroman$stillBought(CallbackInfo ci) {
        AnvilMenu menu = (AnvilMenu) (Object) this;
        Spending.madeOf(menu.getSlot(menu.getResultSlot()).getItem(),
                List.of(menu.getSlot(AnvilMenu.INPUT_SLOT).getItem(), menu.getSlot(AnvilMenu.ADDITIONAL_SLOT).getItem()));
    }
}
