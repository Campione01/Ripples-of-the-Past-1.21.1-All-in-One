package rotp.core.api.creature;

import java.util.UUID;

import net.minecraft.resources.ResourceLocation;

/** A copy of one live order of a creature, for panels, add-ons and tests. */
public record OrderView(ResourceLocation id, OrderGroup group, UUID issuer, ResourceLocation profile, int ticksLeft,
		int ticksTotal, OrderParam param, boolean birth, boolean implicit, long sequence) {
	/** No time limit ({@link OrderLimits#UNLIMITED}): a panel shows no countdown. */
	public boolean isUnlimited() {
		return ticksTotal == OrderLimits.UNLIMITED;
	}
}
