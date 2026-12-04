package rotp.core.mixin.motiontime;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import net.minecraft.core.Holder;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;

import rotp.core.subsystems.time.TimeFlowPlayerActions;

@Mixin(AttributeInstance.class)
public abstract class TimeFlowGravityAttributeMixin {
	@Shadow public abstract Holder<Attribute> getAttribute();

	@WrapOperation(method = "calculateValue", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/ai/attributes/Attribute;sanitizeValue(D)D"))
	private double jojo_ripples$keepAcceleratedGravity(Attribute attribute, double value, Operation<Double> original) {
		// Both sides calculate the value from the same synced modifiers. Keep their full result only for field gravity.
		if (getAttribute().equals(Attributes.GRAVITY) && Double.isFinite(value)
				&& TimeFlowPlayerActions.hasAcceleratedGravity((AttributeInstance) (Object) this)) {
			return value;
		}
		return original.call(attribute, value);
	}
}
