package rotp.core.mixin.history;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;

import rotp.core.subsystems.history.area.AreaRuntime;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BeehiveBlockEntity;

/** A bee ends as an entity when it goes into a hive, and comes out as another one: only here is it known to be the same. */
@Mixin(BeehiveBlockEntity.class)
public abstract class BeehiveHistoryMixin {
	@WrapOperation(method = "addOccupant", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/level/block/entity/BeehiveBlockEntity;storeBee(Lnet/minecraft/world/level/block/entity/BeehiveBlockEntity$Occupant;)V"),
			require = 1)
	private void jojo_ripples$historyBeeGoesIn(BeehiveBlockEntity hive, BeehiveBlockEntity.Occupant occupant,
			Operation<Void> original, @Local(argsOnly = true) Entity bee) {
		original.call(hive, occupant);
		AreaRuntime.wentIntoHive(hive.getLevel(), hive.getBlockPos(), bee, occupant.entityData());
	}

	@WrapOperation(method = "releaseOccupant", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/level/Level;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"), require = 1)
	private static boolean jojo_ripples$historyBeeComesOut(Level level, Entity bee, Operation<Boolean> original,
			@Local(argsOnly = true, ordinal = 0) BlockPos hive, @Local(argsOnly = true) BeehiveBlockEntity.Occupant occupant) {
		boolean joined = original.call(level, bee);
		if (joined) {
			AreaRuntime.cameOutOfHive(level, hive, bee, occupant.entityData());
		}
		return joined;
	}
}
