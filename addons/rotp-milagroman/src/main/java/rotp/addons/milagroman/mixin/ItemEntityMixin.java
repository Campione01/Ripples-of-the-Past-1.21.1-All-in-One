package rotp.addons.milagroman.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.item.ItemEntity;
import rotp.addons.milagroman.Curse;

/** Money that burns, is blown up or pricked to pieces is destroyed. */
@Mixin(ItemEntity.class)
abstract class ItemEntityMixin {
    @Inject(method = "hurt", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/item/ItemEntity;discard()V"))
    private void milagroman$destroyed(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        ItemEntity money = (ItemEntity) (Object) this;
        if (!money.isRemoved() && money.getServer() != null) Curse.destroyed(money.getServer(), money.getItem(), null);
    }
}
