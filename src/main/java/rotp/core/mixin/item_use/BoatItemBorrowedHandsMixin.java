package rotp.core.mixin.item_use;

import rotp.core.subsystems.entity_playerwrapper.ServerPlayerLivingWrapper;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.BoatItem;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** A boat is not put down through a body round the user's eyes: the body that holds it, whose hands the wrapper is, does not count. */
@Mixin(BoatItem.class)
public abstract class BoatItemBorrowedHandsMixin {
	@ModifyArg(
			method = "use",
			at = @At(
					value = "INVOKE",
					target = "Lnet/minecraft/world/level/Level;getEntities("
							+ "Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;"
							+ ")Ljava/util/List;"),
			index = 0)
	private Entity jojo_ripples$lookPastTheBodyThatHoldsIt(Entity hands) {
		return hands instanceof ServerPlayerLivingWrapper wrapper ? wrapper.getEntity() : hands;
	}
}
