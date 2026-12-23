package rotp.core.mixin.history;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.world.entity.LivingEntity;

/** A creature that comes back alive can die again. */
@Mixin(LivingEntity.class)
public interface LivingEntityHistoryAccessor {
	@Accessor("dead")
	void jojo_ripples$historySetDead(boolean dead);
}
