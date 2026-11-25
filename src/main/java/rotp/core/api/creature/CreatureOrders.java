package rotp.core.api.creature;

import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import javax.annotation.Nullable;

import rotp.core.core.JojoRegistries;
import rotp.core.impl.stands.goldexperience.GoldExperienceOrders;
import rotp.core.subsystems.creature.CommanderState;
import rotp.core.subsystems.creature.OrderEngine;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

/**
 * Orders for creatures (指令), on the server. A player orders a creature under the {@link CommanderProfile} that accepts
 * him and it; the order must be one the profile offers, fit the creature ({@link CreatureTraits}), take a fitting
 * parameter, and its cooldown and stamina must allow it. An order lasts its time limit, counted in the creature's ticks,
 * or with a limit of 0 ({@link OrderLimits#UNLIMITED}) until it is replaced, cancelled or otherwise ended.
 */
public final class CreatureOrders {
	public static final int MAX_CREATURES_PER_ORDER = 64;
	/** How far from the creature an order's entity or point may be. */
	public static final double MAX_PARAM_DISTANCE = 64.0D;

	public static final String REFUSED_NO_CREATURE = "no_creature";
	public static final String REFUSED_NOT_OWNER = "not_owner";
	public static final String REFUSED_NOT_IN_PROFILE = "not_in_profile";
	public static final String REFUSED_BIRTH_ONLY = "birth_only";
	public static final String REFUSED_NOT_FOR_KIND = "not_for_kind";
	public static final String REFUSED_BAD_PARAM = "bad_param";
	public static final String REFUSED_NO_TARGET = "no_target";
	public static final String REFUSED_FRIENDLY_TARGET = "friendly_target";
	public static final String REFUSED_CANNOT_HARM_PLAYER = "cannot_harm_player";
	public static final String REFUSED_COOLDOWN = "cooldown";
	public static final String REFUSED_STAMINA = "stamina";
	public static final String REFUSED_TOO_FAR = "too_far";
	public static final String REFUSED_TOO_MANY = "too_many";
	public static final String REFUSED_HIDING_PLACE = "hiding_place";
	public static final String REFUSED_NOT_AT_BIRTH = "not_at_birth";

	private static final List<CommanderProfile> PROFILES = new CopyOnWriteArrayList<>();

	static {
		// the core's own: Gold Experience's lifeforms
		registerProfile(GoldExperienceOrders.profile());
	}

	private CreatureOrders() {}

	/** @throws IllegalStateException for an id already registered */
	public static synchronized void registerProfile(CommanderProfile profile) {
		Objects.requireNonNull(profile, "profile");
		if (profile(profile.id()) != null) {
			throw new IllegalStateException("Duplicate creature commander profile: " + profile.id());
		}
		PROFILES.add(profile);
	}

	@Nullable
	public static CommanderProfile profile(ResourceLocation id) {
		for (CommanderProfile profile : PROFILES) {
			if (profile.id().equals(id)) {
				return profile;
			}
		}
		return null;
	}

	public static List<CommanderProfile> profiles() {
		return List.copyOf(PROFILES);
	}

	/** The profile under which the player orders this creature now, or null when he may not. */
	@Nullable
	public static CommanderProfile profileFor(ServerPlayer issuer, Mob creature) {
		CommanderProfile accepting = null;
		for (CommanderProfile profile : PROFILES) {
			if (profile.acceptsIssuer(issuer, creature)) {
				if (profile.appliesTo(issuer)) {
					return profile;
				}
				if (accepting == null) {
					accepting = profile;
				}
			}
		}
		return accepting;
	}

	@Nullable
	public static CreatureOrderType type(ResourceLocation id) {
		return JojoRegistries.CREATURE_ORDERS_REG.get(id);
	}

	/** A player gives an order to one creature. */
	public static OrderResult issue(ServerPlayer issuer, Mob creature, CreatureOrderType type, OrderParam param) {
		return OrderEngine.issue(issuer, List.of(creature), type, param);
	}

	/** A player gives an order to several creatures at once (at most {@link #MAX_CREATURES_PER_ORDER}). */
	public static OrderResult issue(ServerPlayer issuer, Collection<? extends Mob> creatures, CreatureOrderType type,
			OrderParam param) {
		return OrderEngine.issue(issuer, creatures, type, param);
	}

	/** Why the player could not give this order to this creature now (a translation key), or null when he could. */
	@Nullable
	public static String refusal(ServerPlayer issuer, Mob creature, CreatureOrderType type, OrderParam param) {
		String reason = OrderEngine.refusal(issuer, creature, type, param, null, issuer.level().getGameTime());
		return reason != null ? OrderResult.refused(reason).refusalKey() : null;
	}

	/**
	 * Starts an order without a player's checks: a birth order, an automatic order (implicit), an add-on's own. An
	 * INSTANT order runs once. Ticks of 0 ({@link OrderLimits#UNLIMITED}) give it no time limit.
	 *
	 * @return the order as it began, or null (INSTANT, or it did not begin)
	 */
	@Nullable
	public static OrderView impose(Mob creature, CreatureOrderType type, OrderParam param, UUID issuer,
			ResourceLocation profile, int ticks, boolean birth, boolean implicit) {
		return OrderEngine.begin(creature, type, param, issuer, profile, ticks, birth, implicit);
	}

	/**
	 * Why these birth orders (創生後指令) cannot be the player's under the profile (a reason: CreatureOrders.REFUSED_*), or
	 * null when they can: at most the profile's birth slots, each an order it offers at birth, its time within the
	 * order's limit, a stance named, no target or place (those are found at birth).
	 */
	@Nullable
	public static String birthPresetRefusal(ServerPlayer player, ResourceLocation profile, List<BirthOrder> orders) {
		return OrderEngine.birthRefusal(player, profile, orders);
	}

	/** Keeps the player's birth orders under the profile (none clears them) and tells his client; the refusal, or null. */
	@Nullable
	public static String setBirthPreset(ServerPlayer player, ResourceLocation profile, List<BirthOrder> orders) {
		return OrderEngine.setBirthPreset(player, profile, orders);
	}

	/** The birth orders the player keeps under the profile; begin them when his creature is born ({@link #impose}). */
	public static List<BirthOrder> birthPreset(Player player, ResourceLocation profile) {
		return CommanderState.get(player).presets(profile);
	}

	/** The issuer takes back his order of this id from the creature (all of his orders for null). */
	public static boolean cancel(ServerPlayer issuer, Mob creature, @Nullable ResourceLocation orderId) {
		return OrderEngine.end(creature, orderId, issuer.getUUID(), OrderEndReason.CANCELLED) > 0;
	}

	/** Ends the creature's orders of this id, whoever gave them (all of its orders for null). */
	public static int end(Mob creature, @Nullable ResourceLocation orderId, OrderEndReason reason) {
		return OrderEngine.end(creature, orderId, null, reason);
	}

	/** Clear: ends every order of the creature but its birth modifiers. */
	public static void clear(Mob creature) {
		OrderEngine.clear(creature, OrderEndReason.CANCELLED);
	}

	/** The creature's live orders, oldest first. */
	public static List<OrderView> active(Mob creature) {
		return OrderEngine.views(creature);
	}

	public static boolean has(Mob creature, ResourceLocation orderId) {
		for (OrderView view : active(creature)) {
			if (view.id().equals(orderId)) {
				return true;
			}
		}
		return false;
	}
}
