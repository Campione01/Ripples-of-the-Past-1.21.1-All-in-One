package rotp.core.mixin.history;

import javax.annotation.Nullable;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;

@Mixin(BlockEntity.class)
public interface BlockEntityHistoryAccessor {
	/** Writes into the given tag, so what was written before a failure stays readable. */
	@Invoker("saveAdditional")
	void jojo_ripples$historySaveAdditional(CompoundTag tag, HolderLookup.Provider registries);

	/** Null if there is none; {@link BlockEntity#getPersistentData()} would make one, and it would be saved from then on. */
	@Accessor("customPersistentData")
	@Nullable CompoundTag jojo_ripples$historyPersistentData();
}
