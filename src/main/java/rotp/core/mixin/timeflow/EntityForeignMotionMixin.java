package rotp.core.mixin.timeflow;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;

import rotp.core.subsystems.time.ForeignMotion;

/** Another mod's reads, writes, pushes and moves of a field player, put on the film: {@link ForeignMotion}. */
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

	@WrapOperation(method = "push(DDD)V", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/phys/Vec3;add(DDD)Lnet/minecraft/world/phys/Vec3;"), require = 1)
	private Vec3 jojo_ripples$foreignPush(Vec3 base, double x, double y, double z, Operation<Vec3> original) {
		Vec3 added = ForeignMotion.add((Entity) (Object) this, base, new Vec3(x, y, z), "push");
		return added != null ? added : original.call(base, x, y, z);
	}

	@WrapOperation(method = "addDeltaMovement", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/phys/Vec3;add(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;"),
			require = 1)
	private Vec3 jojo_ripples$foreignAdd(Vec3 base, Vec3 delta, Operation<Vec3> original) {
		Vec3 added = ForeignMotion.add((Entity) (Object) this, base, delta, "addDeltaMovement");
		return added != null ? added : original.call(base, delta);
	}

	@WrapOperation(method = "moveRelative", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/phys/Vec3;add(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;"),
			require = 1)
	private Vec3 jojo_ripples$foreignInput(Vec3 base, Vec3 delta, Operation<Vec3> original) {
		Vec3 added = ForeignMotion.add((Entity) (Object) this, base, delta, "moveRelative");
		return added != null ? added : original.call(base, delta);
	}

	@ModifyVariable(method = "move", at = @At("HEAD"), argsOnly = true)
	private Vec3 jojo_ripples$foreignMove(Vec3 movement, @Local(argsOnly = true) MoverType type) {
		return ForeignMotion.move((Entity) (Object) this, type, movement);
	}
}
