package rotp.addons.oasis.mixin;

import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.oasis.ground.SunkItem;

/** A hopper asks for no delay. */
@Mixin(HopperBlockEntity.class)
public abstract class HopperMixin {
    @Inject(method = "addItem(Lnet/minecraft/world/Container;Lnet/minecraft/world/entity/item/ItemEntity;)Z",
            at = @At("HEAD"), cancellable = true)
    private static void oasis$notFromTheGround(Container container, ItemEntity item, CallbackInfoReturnable<Boolean> callback) {
        if (SunkItem.find(item) != null) {
            callback.setReturnValue(false);
        }
    }
}
