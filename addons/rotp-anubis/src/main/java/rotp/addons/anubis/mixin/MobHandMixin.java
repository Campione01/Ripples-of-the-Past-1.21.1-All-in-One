package rotp.addons.anubis.mixin;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.anubis.dwelling.HostRules;

/**
 * A creature that takes a thing into its hand lets go of the one before, and that one falls only now and then. A piglin does it with the
 * gold it has admired, without the event that keeps the others from picking anything up.
 */
@Mixin(Mob.class)
abstract class MobHandMixin {
    @Inject(method = "equipItemIfPossible", at = @At("HEAD"), cancellable = true)
    private void anubis$takesNothingInItsPlace(ItemStack thing, CallbackInfoReturnable<ItemStack> cir) {
        Mob mob = (Mob) (Object) this;
        if (HostRules.staysInHand(mob, mob.getEquipmentSlotForItem(thing))) {
            cir.setReturnValue(ItemStack.EMPTY);
        }
    }
}
