package rotp.addons.sbrextras.mixin.client.wardrobe;

import java.util.List;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.sbrextras.client.wardrobe.TackShowcase;
import rotp.core.mechanics.clothes.sewing.client.SewingMachineScreen;

// The tack sets show their mount instead of the player; every other set keeps the core's showcase call.
@Mixin(value = SewingMachineScreen.class, remap = false)
abstract class SewingTackShowcaseMixin {
    @WrapOperation(method = "renderContents", require = 1, allow = 1, at = @At(value = "INVOKE",
            target = "Lrotp/core/mechanics/clothes/sewing/client/SewingMachineScreen;renderSetShowcase(FFLnet/minecraft/client/player/LocalPlayer;Ljava/util/List;FFF)V"))
    private void sbrExtras$tackShowcase(float x, float y, LocalPlayer player, List<Slot> slots, float partialTick,
            float yRotation, float scale, Operation<Void> original) {
        if (!TackShowcase.render(((SewingMachineScreen) (Object) this).getSettings().getSelectedSet(), x, y, slots,
                partialTick, scale)) {
            original.call(x, y, player, slots, partialTick, yRotation, scale);
        }
    }
}
