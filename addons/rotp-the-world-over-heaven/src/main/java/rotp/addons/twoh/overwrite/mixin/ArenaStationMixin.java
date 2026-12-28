package rotp.addons.twoh.overwrite.mixin;

import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.CartographyTableMenu;
import net.minecraft.world.inventory.GrindstoneMenu;
import net.minecraft.world.inventory.LoomMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.SmithingMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.twoh.overwrite.ArenaHold;

/** At these the product is one of the parts with something new on it. */
@Mixin({AnvilMenu.class, SmithingMenu.class, GrindstoneMenu.class, LoomMenu.class, CartographyTableMenu.class})
abstract class ArenaStationMixin {
    @Inject(method = {"createResult", "setupResultSlot"}, at = @At("RETURN"))
    private void rotpTwoh$make(CallbackInfo info) {
        var menu = (AbstractContainerMenu) (Object) this;
        // The pattern in a loom is not used up.
        int parts = menu instanceof SmithingMenu ? 3 : 2;
        int product = menu instanceof LoomMenu ? 3 : parts;
        ArenaHold.madeOf(menu.getSlot(product).getItem(), menu.slots.subList(0, parts).stream().map(Slot::getItem).toList());
    }
}
