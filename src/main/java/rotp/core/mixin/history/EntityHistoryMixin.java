package rotp.core.mixin.history;

import java.util.UUID;

import javax.annotation.Nullable;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import rotp.core.subsystems.history.copy.OwnData;
import rotp.core.subsystems.history.image.ReadFromData;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;

/**
 * Lets the world history write and read a being whose own part fails, see {@link OwnData}, and tell one that existed before
 * from a new one.
 */
@Mixin(Entity.class)
public abstract class EntityHistoryMixin implements ReadFromData {
	@Shadow protected UUID uuid;
	@Unique @Nullable private UUID jojo_ripples$readId;

	@WrapOperation(method = "load", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/nbt/CompoundTag;getUUID(Ljava/lang/String;)Ljava/util/UUID;"), require = 1)
	private UUID jojo_ripples$historyReadsId(CompoundTag tag, String key, Operation<UUID> original) {
		UUID read = original.call(tag, key);
		// what is made out of an item with data reads back the id it was made with
		if (!read.equals(uuid)) {
			jojo_ripples$readId = read;
		}
		return read;
	}

	@Override
	public boolean jojo_ripples$hasReadItsId() {
		return jojo_ripples$readId != null && jojo_ripples$readId.equals(uuid);
	}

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
