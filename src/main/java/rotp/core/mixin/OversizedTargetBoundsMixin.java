package rotp.core.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.world.entity.Entity;
import rotp.core.api.entity.OversizedTargets;

@Mixin(Entity.class)
public abstract class OversizedTargetBoundsMixin implements OversizedTargets.Tracking {
	@Unique private boolean jojo_ripples$targetTracked;
	@Unique private boolean jojo_ripples$targetIndexed;

	@Override
	public void jojo_ripples$setTargetTracked(boolean tracked) {
		jojo_ripples$targetTracked = tracked;
		jojo_ripples$refreshTargetBounds();
	}

	@Override
	public void jojo_ripples$refreshTargetBounds() {
		jojo_ripples$targetIndexed = OversizedTargets.update((Entity) (Object) this,
				jojo_ripples$targetTracked, jojo_ripples$targetIndexed);
	}

	@Inject(method = "setBoundingBox", at = @At("RETURN"), require = 1)
	private void jojo_ripples$onTargetBoxChanged(CallbackInfo ci) {
		if (jojo_ripples$targetTracked) jojo_ripples$refreshTargetBounds();
	}
}
