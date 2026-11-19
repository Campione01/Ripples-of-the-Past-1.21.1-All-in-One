package rotp.core.mrpresident;

import javax.annotation.Nullable;

import rotp.core.core.JojoMod;
import rotp.core.customobjects.StatusEffectModified;

import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

/**
 * The rotp_mrpresident add-on's Turtle Form: its user turns into the turtle Coco Jumbo, a block wide and half a block
 * tall, slow (speed -70%), unmoved by knockback and taking a quarter of the damage (MrPresidentPlayerEvents); what falls
 * on its back goes into its room.
 */
public class MrPresidentTurtleFormEffect extends StatusEffectModified {
	public static final int DURATION = 900;
	public static final float DAMAGE_TAKEN = 0.25F;

	public MrPresidentTurtleFormEffect() {
		super(MobEffectCategory.NEUTRAL, 0x00AFAF);
		addAttributeModifier(Attributes.MOVEMENT_SPEED, JojoMod.resLoc("mr_president_turtle_form_speed"), -0.7,
				AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		addAttributeModifier(Attributes.KNOCKBACK_RESISTANCE, JojoMod.resLoc("mr_president_turtle_form_knockback"), 1.0,
				AttributeModifier.Operation.ADD_VALUE);
	}

	@Override
	public void onAdded(LivingEntity entity, MobEffectInstance instance, @Nullable Entity source) {
		super.onAdded(entity, instance, source);
		entity.refreshDimensions();
	}

	@Override
	public void onRemoved(LivingEntity entity, MobEffectInstance instance) {
		super.onRemoved(entity, instance);
		entity.refreshDimensions();
	}
}
