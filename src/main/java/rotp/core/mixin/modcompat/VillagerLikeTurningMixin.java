package rotp.core.mixin.modcompat;

import java.util.function.ToDoubleFunction;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import rotp.core.subsystems.creature.CreatureTurning;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;

@Pseudo
@Mixin(targets = "net.conczin.mca.entity.VillagerLike", remap = false)
interface VillagerLikeTurningMixin {
	// Only the final return follows admission. Infection sends no Post, the apple cure sends one afterwards.
	@Inject(method = "convertPreservingUuid(Lnet/minecraft/world/entity/Mob;Lnet/minecraft/world/entity/EntityType;ZLjava/util/function/ToDoubleFunction;)Lnet/minecraft/world/entity/Mob;",
			at = @At("TAIL"), require = 0)
	private static void jojo_ripples$keepStand(Mob from, EntityType<?> type, boolean keepEquipment,
			ToDoubleFunction<EquipmentSlot> dropChance, CallbackInfoReturnable<Mob> result) {
		CreatureTurning.convertedTo(from, result.getReturnValue());
	}
}
