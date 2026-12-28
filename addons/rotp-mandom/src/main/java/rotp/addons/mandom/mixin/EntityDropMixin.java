package rotp.addons.mandom.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.mandom.MandomTransfers;

@Mixin(Entity.class)
abstract class EntityDropMixin {
    @Inject(method = "spawnAtLocation(Lnet/minecraft/world/item/ItemStack;F)"
            + "Lnet/minecraft/world/entity/item/ItemEntity;", at = @At("RETURN"))
    private void rotpMandom$dropped(CallbackInfoReturnable<ItemEntity> result) {
        MandomTransfers.dropped(this, result.getReturnValue());
    }
}
