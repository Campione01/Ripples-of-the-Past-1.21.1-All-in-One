package rotp.core.mixin.fate;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.core.subsystems.fate.FateRecorder;
import rotp.core.subsystems.fate.FateRuntime;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;

/**
 * The break of a worn or held item is a node of a fate ledger of its own kind: no event tells it apart from an item
 * taken off or used up.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityFateMixin {

	@Inject(method = "onEquippedItemBroken", at = @At("HEAD"))
	private void jojo_ripples$fateItemBroke(Item item, EquipmentSlot slot, CallbackInfo ci) {
		if (FateRuntime.recording) {
			FateRecorder.itemBroke((LivingEntity) (Object) this, item, slot);
		}
	}
}
