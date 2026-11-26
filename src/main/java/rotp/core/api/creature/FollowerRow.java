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
 * @param entityId  its network id while it is loaded in the owner's level, -1 otherwise
 * @param source    the bond it follows him by (e.g. jojo_ripples:gold_experience), which picks its theme
 * @param loaded    whether it is loaded in his level: only then does it take orders and settings, and its page opens
 * @param rules     the settings its owner may give it and their numbers (its profile's), null when he may give none
 * @param orders    its live orders, oldest first (at most {@link #MAX_ORDERS})
 * @param offered   the orders its owner may give it now: its profile's list for it, fitting its kind (at most
 *                  {@link #MAX_OFFERED})
 * @param backpack  its backpack's slots, 0 for none (or when it has no page of its own to open it on)
 * @param page      whether it has a page of its own ({@link CommanderProfile.Builder#creaturePage})
 * @param age       how long it has been his follower, in ticks, when its bond tells (a Gold Experience lifeform's age);
 *                  -1 otherwise
 * @param bondLeft  the ticks until its bond ends by itself ({@link Bond#until}: a counting lifeform turns permanent);
 *                  -1 for a bond without an end
 * @param permanent made by him but free of him now (a Gold Experience lifeform past its counting time, the owner's
 *                  permanence): shown for view only, never ordered, set or reverted; he may only take it off the panel
 *                  ({@link CreaturePanels#forget}), which leaves the creature as it is
 */
public record FollowerRow(UUID id, int entityId, ResourceLocation type, @Nullable Component name,
		@Nullable ResourceLocation source, float health, float maxHealth, ResourceLocation dimension, Vec3 pos,
		boolean loaded, boolean follow, FollowerMode mode, @Nullable FollowerRules rules, List<OrderView> orders,
    List<ResourceLocation> offered, int backpack, boolean page, long age, long bondLeft, boolean permanent,
    @Nullable ResourceLocation standId, int standResolveLevel, int geneCopyTicksLeft, int lifeformPoints) {
	public static final int MAX_ORDERS = 8;
	public static final int MAX_OFFERED = 32;

	public FollowerRow {
		orders = List.copyOf(orders.size() > MAX_ORDERS ? orders.subList(0, MAX_ORDERS) : orders);
		offered = List.copyOf(offered.size() > MAX_OFFERED ? offered.subList(0, MAX_OFFERED) : offered);
		age = Math.max(-1L, age);
		bondLeft = Math.max(-1L, bondLeft);
		if (standResolveLevel < 0 || geneCopyTicksLeft < -1 || geneCopyTicksLeft > 6000
				|| lifeformPoints < 0 || lifeformPoints > LifeformTier.MAX_POINT_CAP) {
			throw new IllegalArgumentException("Invalid follower lifeform metadata");
		}
	}

	public FollowerRow(UUID id, int entityId, ResourceLocation type, @Nullable Component name,
			@Nullable ResourceLocation source, float health, float maxHealth, ResourceLocation dimension, Vec3 pos,
			boolean loaded, boolean follow, FollowerMode mode, @Nullable FollowerRules rules, List<OrderView> orders,
			List<ResourceLocation> offered, int backpack, boolean page, long age, long bondLeft, boolean permanent) {
		this(id, entityId, type, name, source, health, maxHealth, dimension, pos, loaded, follow, mode, rules, orders,
				offered, backpack, page, age, bondLeft, permanent, null, 0, -1, 0);
	}

	/** A row of a follower he still commands. */
	public FollowerRow(UUID id, int entityId, ResourceLocation type, @Nullable Component name,
			@Nullable ResourceLocation source, float health, float maxHealth, ResourceLocation dimension, Vec3 pos,
			boolean loaded, boolean follow, FollowerMode mode, @Nullable FollowerRules rules, List<OrderView> orders,
			List<ResourceLocation> offered, int backpack, boolean page, long age, long bondLeft) {
		this(id, entityId, type, name, source, health, maxHealth, dimension, pos, loaded, follow, mode, rules, orders,
				offered, backpack, page, age, bondLeft, false);
	}

	/** A row without a page of its own, an age or an end of its bond (an add-on's stored follower). */
	public FollowerRow(UUID id, int entityId, ResourceLocation type, @Nullable Component name,
			@Nullable ResourceLocation source, float health, float maxHealth, ResourceLocation dimension, Vec3 pos,
			boolean loaded, boolean follow, FollowerMode mode, @Nullable FollowerRules rules, List<OrderView> orders,
			List<ResourceLocation> offered, int backpack) {
		this(id, entityId, type, name, source, health, maxHealth, dimension, pos, loaded, follow, mode, rules, orders,
				offered, backpack, false, -1L, -1L, false);
	}

	/** Whether the panel may pick it for orders and settings: loaded in his level and not permanent. */
	public boolean orderable() {
		return loaded && !permanent;
	}
}
