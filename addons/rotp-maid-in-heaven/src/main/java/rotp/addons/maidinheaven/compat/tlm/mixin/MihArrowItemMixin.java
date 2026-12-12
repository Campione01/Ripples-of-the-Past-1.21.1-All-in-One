package rotp.addons.maidinheaven.compat.tlm.mixin;

import java.util.Optional;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.maidinheaven.compat.tlm.MihAwakening;
import rotp.core.mechanics.standarrow.StandArrowItem;

@Mixin(value = StandArrowItem.class, remap = false)
abstract class MihArrowItemMixin {
    @Inject(method = "onPiercedByArrow(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/item/ItemStack;"
            + "Lnet/minecraft/world/level/Level;Ljava/util/Optional;)Z", at = @At("HEAD"), cancellable = true)
    private static void mih$directPierce(Entity target, ItemStack arrow, Level level, Optional<Entity> user,
            CallbackInfoReturnable<Boolean> result) {
        if (arrow.getItem() instanceof StandArrowItem && MihAwakening.tryArrow(user.orElse(null), target)) {
            result.setReturnValue(true);
        }
    }
}
