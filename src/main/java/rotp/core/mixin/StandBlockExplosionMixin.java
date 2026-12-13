package rotp.core.mixin;

import net.minecraft.world.level.Explosion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.core.api.stand.StandBlockBreaking;

@Mixin(Explosion.class)
public abstract class StandBlockExplosionMixin implements StandBlockBreaking.BlastAccess {
	@Unique private StandBlockBreaking.Blast jojo_ripples$blockDamage;

	@Override
	public void jojo_ripples$standBlast(StandBlockBreaking.Blast blast) {
		jojo_ripples$blockDamage = blast;
	}

	@Inject(method = "finalizeExplosion", at = @At("HEAD"))
	private void jojo_ripples$applyStandBlockDamage(boolean particles, CallbackInfo ci) {
		StandBlockBreaking.filterExplosion((Explosion) (Object) this, jojo_ripples$blockDamage);
	}
}
