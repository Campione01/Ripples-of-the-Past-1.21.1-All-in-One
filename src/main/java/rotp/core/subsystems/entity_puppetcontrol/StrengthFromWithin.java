package rotp.core.subsystems.entity_puppetcontrol;

import java.util.function.Supplier;

import rotp.core.core.JojoMod;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

/** The one inside strikes with a body half again as hard as it strikes by itself, and only for as long as the blow takes. */
public final class StrengthFromWithin {
	private static final AttributeModifier STRONGER = new AttributeModifier(
			JojoMod.resLoc("steered_blow"), 0.5D, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);

	private StrengthFromWithin() {}

	/** A body without an attack strikes as it can. Server thread. */
	public static <T> T lend(LivingEntity body, Supplier<T> blow) {
		AttributeInstance strength = body.getAttribute(Attributes.ATTACK_DAMAGE);
		if (strength == null) {
			return blow.get();
		}
		strength.addOrUpdateTransientModifier(STRONGER);
		try {
			return blow.get();
		}
		finally {
			strength.removeModifier(STRONGER.id());
		}
	}
}
