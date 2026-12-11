package rotp.addons.twoh.mixin;

import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import rotp.addons.twoh.NeverConsumedUse;

@Mixin(ThrowableItemProjectile.class)
abstract class NeverConsumedThrownPayloadMixin {
    @ModifyVariable(method = "setItem", at = @At("HEAD"), argsOnly = true)
    private ItemStack rotpTwoh$stripThrownGrant(ItemStack stack) {
        return NeverConsumedUse.projectileStack(stack);
    }
}
