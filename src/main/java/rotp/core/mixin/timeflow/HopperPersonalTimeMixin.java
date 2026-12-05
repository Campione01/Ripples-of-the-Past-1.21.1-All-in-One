package rotp.core.mixin.timeflow;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;

import rotp.core.api.time.EntityTimeRates;

@Mixin(HopperBlockEntity.class)
public abstract class HopperPersonalTimeMixin {
	@Inject(method = "addItem(Lnet/minecraft/world/Container;Lnet/minecraft/world/entity/item/ItemEntity;)Z",
			at = @At("HEAD"), cancellable = true)
	private static void jojo_ripples$keepPersonallyStoppedItem(Container container, ItemEntity item,
			CallbackInfoReturnable<Boolean> cir) {
		if (EntityTimeRates.isPersonallyFrozen(item)) cir.setReturnValue(false);
	}
}
