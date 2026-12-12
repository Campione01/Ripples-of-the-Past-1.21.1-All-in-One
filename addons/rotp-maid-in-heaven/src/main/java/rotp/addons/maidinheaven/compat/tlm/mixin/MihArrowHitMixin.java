package rotp.addons.maidinheaven.compat.tlm.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileDeflection;
import net.minecraft.world.phys.EntityHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.maidinheaven.compat.tlm.MihAwakening;
import rotp.addons.maidinheaven.compat.tlm.TlmCompat;
import rotp.core.mechanics.standarrow.ArrowLoyalty;
import rotp.core.mechanics.standarrow.StandArrowEntity;

@Mixin(value = StandArrowEntity.class, remap = false)
abstract class MihArrowHitMixin {
    @Shadow private ArrowLoyalty loyaltyLogic;
    @Shadow private void wearArrow(ServerLevel level, LivingEntity shooter) { throw new AssertionError(); }

    @Inject(method = "onHitEntity", at = @At("HEAD"), cancellable = true)
    private void mih$awakenBeforeDamage(EntityHitResult hit, CallbackInfo callback) {
        StandArrowEntity arrow = (StandArrowEntity) (Object) this;
        if (arrow.level() instanceof ServerLevel level && arrow.getOwner() instanceof LivingEntity user) {
            if (!MihAwakening.tryArrow(user, hit.getEntity())) {
                TlmCompat.explainArrowRefusal(user, hit.getEntity());
                return;
            }
            // Preserve the two wear points and return motion of a surviving hit, without fire or damage.
            loyaltyLogic.onEntityHit();
            wearArrow(level, user);
            if (!arrow.isRemoved()) {
                wearArrow(level, user);
            }
            arrow.deflect(ProjectileDeflection.REVERSE, hit.getEntity(), user, false);
            arrow.setDeltaMovement(arrow.getDeltaMovement().scale(0.2));
            callback.cancel();
        }
    }
}
