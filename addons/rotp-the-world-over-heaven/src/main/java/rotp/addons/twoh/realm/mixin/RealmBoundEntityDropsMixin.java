package rotp.addons.twoh.realm.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.twoh.StandProof;
import rotp.addons.twoh.TwohSoulEnergy;

@Mixin(Entity.class)
abstract class RealmBoundEntityDropsMixin {
    @Inject(method = "spawnAtLocation(Lnet/minecraft/world/item/ItemStack;F)Lnet/minecraft/world/entity/item/ItemEntity;",
            at = @At("HEAD"), cancellable = true)
    private void twoh$suppressRealmBoundDrop(ItemStack stack, float offset, CallbackInfoReturnable<ItemEntity> cir) {
        if (TwohSoulEnergy.realmBinding((Entity) (Object) this).isPresent() && !StandProof.protects(stack)) {
            cir.setReturnValue(null);
        }
    }
}
