package rotp.addons.spin.mixin;

import net.minecraft.world.entity.projectile.Projectile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import rotp.addons.spin.compat.SpinLoveTrain;
import rotp.addons.spin.compat.SpinMixinPlugin;

@Pseudo
@Mixin(targets = "rotp.addons.d4c.D4CCorpseService", remap = false)
abstract class SpinLoveTrainProjectileMixin {
    // Both loops skip a projectile that reads as removed, before they count it as intercepted and discard it.
    @Redirect(method = {SpinMixinPlugin.REPEL, SpinMixinPlugin.LIGHT_WALL},
            at = @At(value = "INVOKE", target = SpinMixinPlugin.PROJECTILE_REMOVED), require = 0, expect = 2)
    private static boolean rotp_spin$letQualifiedBallThrough(Projectile projectile) {
        return projectile.isRemoved() || SpinLoveTrain.passesInterception(projectile);
    }
}
