package rotp.core.mixin.timeflow;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;

import rotp.core.subsystems.time.ForeignMotion;

/**
 * Another mod's reads, writes, pushes and moves of a field player, put on the film: {@link ForeignMotion}. A push is
 * taken from the sum vanilla made, so that an entity that is no player costs no more than a type check.
 */
@Mixin(Entity.class)
public abstract class EntityForeignMotionMixin {
	@Shadow private Vec3 deltaMovement;

	@ModifyReturnValue(method = "getDeltaMovement", at = @At("RETURN"))
	private Vec3 jojo_ripples$foreignRead(Vec3 value) {
		return ForeignMotion.read((Entity) (Object) this, value);
	}

	@ModifyVariable(method = "setDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V", at = @At("HEAD"), argsOnly = true)
	private Vec3 jojo_ripples$foreignWrite(Vec3 value) {
		return ForeignMotion.set((Entity) (Object) this, deltaMovement, value);
	}

	@ModifyExpressionValue(method = "push(DDD)V", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/phys/Vec3;add(DDD)Lnet/minecraft/world/phys/Vec3;"), require = 1)
	private Vec3 jojo_ripples$foreignPush(Vec3 added, @Local(argsOnly = true, ordinal = 0) double x,
			@Local(argsOnly = true, ordinal = 1) double y, @Local(argsOnly = true, ordinal = 2) double z) {
		return ForeignMotion.add((Entity) (Object) this, added, deltaMovement, x, y, z, "push");
	}

	@ModifyExpressionValue(method = "addDeltaMovement", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/phys/Vec3;add(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;"),
			require = 1)
	private Vec3 jojo_ripples$foreignAdd(Vec3 added, @Local(argsOnly = true) Vec3 delta) {
		return ForeignMotion.add((Entity) (Object) this, added, deltaMovement, delta.x, delta.y, delta.z,
				"addDeltaMovement");
	}

	// The input vector moveRelative turned into the world: its second Vec3, after the argument.
	@ModifyExpressionValue(method = "moveRelative", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/phys/Vec3;add(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;"),
			require = 1)
	private Vec3 jojo_ripples$foreignInput(Vec3 added, @Local(ordinal = 1) Vec3 delta) {
		return ForeignMotion.add((Entity) (Object) this, added, deltaMovement, delta.x, delta.y, delta.z, "moveRelative");
	}

	@ModifyVariable(method = "move", at = @At("HEAD"), argsOnly = true)
	private Vec3 jojo_ripples$foreignMove(Vec3 movement, @Local(argsOnly = true) MoverType type) {
		return ForeignMotion.move((Entity) (Object) this, type, movement);
	}
}
