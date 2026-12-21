package rotp.core.mixin.modcompat;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.entity.PartEntity;
import rotp.core.api.damage.LimitBreakingHits;

/** Alex's Caves limbs normally only send the client's melee message. Stand attacks originate on the server. */
@Pseudo
@Mixin(targets = "com.github.alexmodguy.alexscaves.server.entity.util.ACMultipartEntity", remap = false)
abstract class AlexCavesPartMixin {
	@Inject(method = "hurt", at = @At("HEAD"), cancellable = true, require = 0)
	private void jojo_ripples$serverHit(DamageSource source, float amount, CallbackInfoReturnable<Boolean> ci) {
		PartEntity<?> part = (PartEntity<?>) (Object) this;
		if (part.level().isClientSide() || !LimitBreakingHits.isStandModHit(source)) return;
		Entity parent = part.getParent();
		if (parent != null) ci.setReturnValue(parent.hurt(source, amount));
	}
}
