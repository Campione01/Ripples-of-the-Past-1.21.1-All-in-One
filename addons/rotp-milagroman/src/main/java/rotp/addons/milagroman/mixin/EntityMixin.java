package rotp.addons.milagroman.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import rotp.addons.milagroman.Curse;

/** Money that falls out of the world is destroyed. */
@Mixin(Entity.class)
abstract class EntityMixin {
    @Inject(method = "onBelowWorld", at = @At("HEAD"))
    private void milagroman$fallenOut(CallbackInfo ci) {
        if ((Object) this instanceof ItemEntity money && !money.isRemoved() && money.getServer() != null) {
            Curse.destroyed(money.getServer(), money.getItem(), null);
        }
    }
}
