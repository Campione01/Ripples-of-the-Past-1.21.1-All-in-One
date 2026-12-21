package rotp.core.compat.v1_21_4.renderstate;

import rotp.core.api.client.render.ClothesLook;
import rotp.core.api.client.render.ClothesLookPolicies;
import rotp.core.mechanics.clothes.client.layer.HumanoidClothesRSExtension;

import net.minecraft.world.entity.LivingEntity;

public class ExtractRSExtensionManually {

	public static void extractClothes(LivingEntity entity) {
		extractClothes(entity, false);
	}

	/** @param firstPerson whether the entity's own view of its arm is drawn */
	public static void extractClothes(LivingEntity entity, boolean firstPerson) {
		extractClothes(HumanoidClothesRSExtension.reusedInstance, entity, firstPerson);
	}

	/** Fills in the clothes the entity is drawn in: its own, or those of the entity a disguise makes it look like. */
	public static void extractClothes(HumanoidClothesRSExtension clothes, LivingEntity entity, boolean firstPerson) {
		ClothesLook look = ClothesLookPolicies.resolve(entity, firstPerson);
		if (look == null) {
			clothes.extract(entity);
		}
		else if (look.owner() == null) {
			clothes.hasClothesComponent = false;
		}
		else if (clothes.extract(look.owner())) {
			clothes.slimModel = look.slimArms();
		}
	}

	public static void resetClothes() {
		HumanoidClothesRSExtension.reusedInstance.hasClothesComponent = false;
	}
}
