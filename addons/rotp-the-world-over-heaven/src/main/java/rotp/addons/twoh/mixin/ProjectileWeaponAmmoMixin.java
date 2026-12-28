package rotp.addons.twoh.mixin;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.twoh.overwrite.ProtectedAmmo;

@Mixin(ProjectileWeaponItem.class)
abstract class ProjectileWeaponAmmoMixin {
    @Inject(method = "useAmmo", at = @At("HEAD"), cancellable = true)
    private static void rotpTwoh$preserveProtectedAmmo(ItemStack weapon, ItemStack ammo, LivingEntity shooter,
            boolean virtual, CallbackInfoReturnable<ItemStack> callback) {
        if (ProtectedAmmo.protects(weapon, ammo, shooter) && ProtectedAmmo.preserves(shooter, ammo, virtual)) {
            callback.setReturnValue(ProtectedAmmo.take(ammo));
        }
    }
}
