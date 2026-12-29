package rotp.addons.milagroman.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.item.ItemStack;
import rotp.addons.milagroman.Spending;

/** A villager who refuses cursed money shakes their head with the sound the game makes then. */
@Mixin(AbstractVillager.class)
abstract class AbstractVillagerMixin {
    @Inject(method = "notifyTradeUpdated", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/npc/AbstractVillager;makeSound(Lnet/minecraft/sounds/SoundEvent;)V"))
    private void milagroman$shakesHead(ItemStack goods, CallbackInfo ci) {
        if (goods.isEmpty()) Spending.refused((AbstractVillager) (Object) this);
    }
}
