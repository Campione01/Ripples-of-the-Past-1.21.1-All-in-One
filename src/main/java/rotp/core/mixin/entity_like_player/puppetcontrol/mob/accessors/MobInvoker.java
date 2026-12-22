package rotp.core.mixin.entity_like_player.puppetcontrol.mob.accessors;

import javax.annotation.Nullable;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

@Mixin(Mob.class)
public interface MobInvoker {
	@Invoker("customServerAiStep") void callCustomServerAiStep();

	@Invoker("getEquipmentDropChance") float callGetEquipmentDropChance(EquipmentSlot slot);

	/** Without the event and without what a species does when it finds an enemy by itself. */
	@Accessor("target") void setTargetQuietly(@Nullable LivingEntity target);
}
