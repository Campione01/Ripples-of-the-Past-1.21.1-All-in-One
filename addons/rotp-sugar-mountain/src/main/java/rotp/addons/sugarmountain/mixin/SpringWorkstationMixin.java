package rotp.addons.sugarmountain.mixin;

import java.util.Map;
import java.util.UUID;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.sugarmountain.SunsetLedger;

@Mixin(AbstractContainerMenu.class)
abstract class SpringWorkstationMixin {
    @Unique private Map<UUID, Integer> sugarMountain$held;

    @Inject(method = "clicked(IILnet/minecraft/world/inventory/ClickType;Lnet/minecraft/world/entity/player/Player;)V",
            at = @At("HEAD"))
    private void sugarMountain$beforeClick(int slotId, int button, ClickType type, Player player, CallbackInfo ci) {
        sugarMountain$held = SunsetLedger.beforeWork((AbstractContainerMenu) (Object) this, slotId, type, player);
    }

    @Inject(method = "clicked(IILnet/minecraft/world/inventory/ClickType;Lnet/minecraft/world/entity/player/Player;)V",
            at = @At("RETURN"))
    private void sugarMountain$afterClick(int slotId, int button, ClickType type, Player player, CallbackInfo ci) {
        Map<UUID, Integer> held = sugarMountain$held;
        sugarMountain$held = null;
        if (held != null) SunsetLedger.afterWork((AbstractContainerMenu) (Object) this, player, held);
    }
}
