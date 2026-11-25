package rotp.core.api.creature;

import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/**
 * One follower on its owner's overall panel (總的指令面板), as the server builds it when his panel asks (never pushed).
 *
 * @param entityId its network id while it is loaded in the owner's level, -1 otherwise
 * @param source   the bond it follows him by (e.g. jojo_ripples:gold_experience), which picks its theme
 * @param loaded   whether it is loaded: only then does it take orders and settings, and its panel opens
 * @param rules    the settings its owner may give it and their numbers (its profile's), null when he may give none
 * @param orders   its live orders, oldest first (at most {@link #MAX_ORDERS})
 * @param offered  the orders its owner may give it now: its profile's list for it, fitting its kind (at most
 *                 {@link #MAX_OFFERED})
 * @param backpack its backpack's slots, 0 for none
 */
public record FollowerRow(UUID id, int entityId, ResourceLocation type, @Nullable Component name,
		@Nullable ResourceLocation source, float health, float maxHealth, ResourceLocation dimension, Vec3 pos,
		boolean loaded, boolean follow, FollowerMode mode, @Nullable FollowerRules rules, List<OrderView> orders,
		List<ResourceLocation> offered, int backpack) {
	public static final int MAX_ORDERS = 8;
	public static final int MAX_OFFERED = 32;

	public FollowerRow {
		orders = List.copyOf(orders.size() > MAX_ORDERS ? orders.subList(0, MAX_ORDERS) : orders);
		offered = List.copyOf(offered.size() > MAX_OFFERED ? offered.subList(0, MAX_OFFERED) : offered);
	}
}
