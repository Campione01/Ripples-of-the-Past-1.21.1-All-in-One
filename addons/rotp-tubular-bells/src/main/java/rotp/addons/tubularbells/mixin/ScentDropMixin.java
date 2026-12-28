package rotp.addons.tubularbells.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.tubularbells.ScentTrails;

@Mixin(Entity.class)
abstract class ScentDropMixin {
    @Inject(method = "spawnAtLocation(Lnet/minecraft/world/item/ItemStack;F)Lnet/minecraft/world/entity/item/ItemEntity;",
            at = @At("RETURN"))
    private void tubularBells$drop(ItemStack stack, float offset, CallbackInfoReturnable<ItemEntity> result) {
        if ((Object) this instanceof Mob mob) ScentTrails.mobDrop(mob, result.getReturnValue());
    }

    @Inject(method = "onAddedToLevel", at = @At("RETURN"))
    private void tubularBells$admitted(CallbackInfo ci) {
        if ((Object) this instanceof ItemEntity item) ScentTrails.added(item);
    }
}
