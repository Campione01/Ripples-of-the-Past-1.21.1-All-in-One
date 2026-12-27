package rotp.core.api.client.render;

import java.util.Set;

import rotp.core.mechanics.clothes.itemdata.ClothesSlotType;

import net.minecraft.world.entity.LivingEntity;

/** Says which of a wearer's clothes lie wholly under something a mod draws on his body, as a suit does. */
@FunctionalInterface
public interface ClothesCoverPolicy {
	/**
	 * @param firstPerson whether his own view of his arm is drawn
	 * @return the slots whose clothes are left out now; empty, never null, where nothing covers him. A slot the thing covers
	 * in part only is not among them.
	 */
	Set<ClothesSlotType> covered(LivingEntity wearer, boolean firstPerson);
}
