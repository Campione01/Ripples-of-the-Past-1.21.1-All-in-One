package rotp.core.mixin.creature;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import rotp.core.subsystems.creature.CreatureTurning;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;

@Mixin(Entity.class)
abstract class EntityTurningMixin {
	@ModifyVariable(method = "load", at = @At("HEAD"), argsOnly = true)
	private CompoundTag jojo_ripples$keepHandedOverStand(CompoundTag data) {
		return (Object) this instanceof Mob body && body.level() instanceof ServerLevel
				? CreatureTurning.dataForTurnedBody(body, data) : data;
	}
}
