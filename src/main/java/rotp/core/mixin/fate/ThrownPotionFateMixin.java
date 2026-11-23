package rotp.core.mixin.fate;

import org.spongepowered.asm.mixin.Mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import net.minecraft.world.entity.projectile.DragonFireball;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.phys.HitResult;
import rotp.core.subsystems.fate.AttackInstances;

/**
 * A thrown potion's splash names its thrower as the source of the effects it gives, and its lingering cloud (or a dragon
 * fireball's) is an entity of its own: while the shot breaks, what it gives and the cloud it leaves are known as this one
 * shot.
 */
@Mixin({ThrownPotion.class, DragonFireball.class})
public abstract class ThrownPotionFateMixin {
	@WrapMethod(method = "onHit")
	private void jojo_ripples$fateShotBreaks(HitResult hit, Operation<Void> original) {
		AttackInstances.enter(this);
		try {
			original.call(hit);
		}
		finally {
			AttackInstances.exit(this);
		}
	}
}
