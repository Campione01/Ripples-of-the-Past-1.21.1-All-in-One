package rotp.core.mixin.fate;

import org.spongepowered.asm.mixin.Mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import net.minecraft.world.level.Explosion;
import rotp.core.subsystems.fate.AttackInstances;

/** While a blast hurts and pushes, it is one attack: its damage and its push on a subject are known as the same one. */
@Mixin(Explosion.class)
public abstract class ExplosionFateMixin {
	@WrapMethod(method = "explode")
	private void jojo_ripples$fateBlast(Operation<Void> original) {
		AttackInstances.enter(this);
		try {
			original.call();
		}
		finally {
			AttackInstances.exit(this);
		}
	}
}
