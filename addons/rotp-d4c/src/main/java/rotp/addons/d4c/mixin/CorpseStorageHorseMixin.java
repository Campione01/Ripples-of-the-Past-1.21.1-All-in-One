package rotp.addons.d4c.mixin;

import net.minecraft.world.entity.animal.horse.AbstractChestedHorse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.d4c.D4CCorpseStorage;

@Mixin(AbstractChestedHorse.class)
abstract class CorpseStorageHorseMixin {
    @Inject(method = "equipChest", at = @At("RETURN"))
    private void d4c$recordChestInstallation(Player player, ItemStack chest, CallbackInfo ci) {
        D4CCorpseStorage.horseChestInstalled((AbstractChestedHorse) (Object) this, player);
    }

    @Inject(method = "setChest", at = @At("HEAD"))
    private void d4c$revokeRemovedChest(boolean chested, CallbackInfo ci) {
        AbstractChestedHorse horse = (AbstractChestedHorse) (Object) this;
        if (!chested && horse.hasChest()) {
            D4CCorpseStorage.horseChestRemoved(horse);
        }
    }
}
