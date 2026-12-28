package rotp.core.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntityLookup;
import rotp.core.api.entity.OversizedTargets;

/** Both level managers use this lookup for visible entities, including a section becoming visible again. */
@Mixin(EntityLookup.class)
public abstract class OversizedTargetLookupMixin {
	@Inject(method = "add", at = @At("RETURN"), require = 1)
	private void jojo_ripples$trackTarget(EntityAccess entry, CallbackInfo ci) {
		if (entry instanceof OversizedTargets.Tracking target
				&& ((EntityLookup<?>) (Object) this).getEntity(entry.getId()) == entry) {
			target.jojo_ripples$setTargetTracked(true);
		}
	}

	@Inject(method = "remove", at = @At("RETURN"), require = 1)
	private void jojo_ripples$untrackTarget(EntityAccess entry, CallbackInfo ci) {
		if (entry instanceof OversizedTargets.Tracking target) {
			target.jojo_ripples$setTargetTracked(false);
		}
	}
}
