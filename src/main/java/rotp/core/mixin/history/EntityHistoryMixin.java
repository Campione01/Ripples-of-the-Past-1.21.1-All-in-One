package rotp.core.mixin.history;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import rotp.core.subsystems.history.copy.OwnData;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;

/** Lets the world history write and read a being whose own part fails, see {@link OwnData}. */
@Mixin(Entity.class)
public abstract class EntityHistoryMixin {
	@WrapOperation(method = "saveWithoutId", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/Entity;addAdditionalSaveData(Lnet/minecraft/nbt/CompoundTag;)V"), require = 1)
	private void jojo_ripples$historyWritesOwnPart(Entity entity, CompoundTag tag, Operation<Void> original) {
		if (OwnData.watches(entity)) {
			OwnData.run(entity, () -> original.call(entity, tag));
		}
		else {
			original.call(entity, tag);
		}
	}

	@WrapOperation(method = "load", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/Entity;readAdditionalSaveData(Lnet/minecraft/nbt/CompoundTag;)V"), require = 1)
	private void jojo_ripples$historyReadsOwnPart(Entity entity, CompoundTag tag, Operation<Void> original) {
		if (OwnData.watches(entity)) {
			OwnData.run(entity, () -> original.call(entity, tag));
		}
		else {
			original.call(entity, tag);
		}
	}
}
