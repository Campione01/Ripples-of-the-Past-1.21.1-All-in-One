package rotp.addons.wired.mixin;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.wired.WiredHook;
import rotp.addons.wired.WiredMixinPlugin;

@Pseudo
@Mixin(targets = "rotp.addons.spin.entity.SteelBallEntity", remap = false)
abstract class WiredGoldenThrowMixin {
    @Shadow private boolean chargedOrGolden;

    // At constructor return this is the Golden Spin multiplier test. SteelBallItem adds ordinary charge later.
    @Inject(method = WiredMixinPlugin.THROW, at = @At("RETURN"))
    private void rotp_wired$rememberGoldenThrow(Level level, LivingEntity owner, ItemStack stack,
            boolean spinning, CallbackInfo callback) {
        if (!level.isClientSide() && chargedOrGolden) {
            ((Projectile) (Object) this).getPersistentData().putBoolean(WiredHook.GOLDEN_THROW, true);
        }
    }
}
