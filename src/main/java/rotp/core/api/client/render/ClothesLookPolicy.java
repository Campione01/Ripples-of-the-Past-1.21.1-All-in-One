package rotp.core.api.client.render;

import javax.annotation.Nullable;

import net.minecraft.world.entity.LivingEntity;

/** Says whose clothes a wearer is drawn in while a mod draws him as somebody else. */
@FunctionalInterface
public interface ClothesLookPolicy {
	/**
	 * @param firstPerson whether his own view of his arm is drawn
	 * @return null to leave the wearer in his own clothes
	 */
	@Nullable
	ClothesLook look(LivingEntity wearer, boolean firstPerson);
}
