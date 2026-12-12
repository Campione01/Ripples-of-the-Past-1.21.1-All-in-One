package rotp.core.subsystems.creature;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.api.creature.BirthOrder;
import rotp.core.api.creature.CommanderProfile;
import rotp.core.api.creature.CoreOrders;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.CreatureOrderType;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.OrderEndReason;
import rotp.core.api.creature.OrderGroup;
import rotp.core.api.creature.OrderLimits;
import rotp.core.api.creature.OrderParam;
import rotp.core.api.creature.OrderParamKind;
import rotp.core.api.creature.OrderResult;
import rotp.core.api.creature.OrderView;
import rotp.core.api.creature.Stance;
import rotp.core.network.s2c.TrBirthPresetPacket;
import rotp.core.subsystems.mobcontrol.MobControlState;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/** The server side of {@link CreatureOrders}: the checks of an order, its start, its end. */
@ApiStatus.Internal
public final class OrderEngine {
	private OrderEngine() {}

	public static OrderResult issue(ServerPlayer issuer, Collection<? extends Mob> creatures, CreatureOrderType type,
			OrderParam param) {
		if (creatures.isEmpty()) {
			return OrderResult.refused(CreatureOrders.REFUSED_NO_CREATURE);
		}
		if (creatures.size() > CreatureOrders.MAX_CREATURES_PER_ORDER) {
			return OrderResult.refused(CreatureOrders.REFUSED_TOO_MANY);
		}
		long now = issuer.level().getGameTime();
		String firstRefusal = null;
		Map<Mob, CommanderProfile> accepted = new LinkedHashMap<>();
		for (Mob creature : creatures) {
			CommanderProfile[] profile = new CommanderProfile[1];
			String refusal = refusal(issuer, creature, type, param, profile, now);
			if (refusal == null) {
				accepted.put(creature, profile[0]);
			}
			else if (firstRefusal == null) {
				firstRefusal = refusal;
			}
		}
		if (accepted.isEmpty()) {
			return OrderResult.refused(firstRefusal);
		}
		Map<CommanderProfile, Integer> perProfile = new LinkedHashMap<>();
		for (CommanderProfile profile : accepted.values()) {
			perProfile.merge(profile, 1, Integer::sum);
		}
		int cooldown = 0;
		for (Map.Entry<CommanderProfile, Integer> entry : perProfile.entrySet()) {
			CommanderProfile profile = entry.getKey();
			if (entry.getValue() > profile.maxCreaturesPerOrder(issuer)) {
				return OrderResult.refused(CreatureOrders.REFUSED_TOO_MANY);
			}
			OrderLimits limits = profile.limits(type.id(), issuer);
			if (!profile.stamina().canPay(issuer, limits.stamina() * entry.getValue())) {
				return OrderResult.refused(CreatureOrders.REFUSED_STAMINA);
			}
			cooldown = Math.max(cooldown, limits.cooldownTicks());
		}
		for (Map.Entry<CommanderProfile, Integer> entry : perProfile.entrySet()) {
			CommanderProfile profile = entry.getKey();
			profile.stamina().pay(issuer, profile.limits(type.id(), issuer).stamina() * entry.getValue());
		}
		int ordered = 0;
		for (Map.Entry<Mob, CommanderProfile> entry : accepted.entrySet()) {
			OrderLimits limits = entry.getValue().limits(type.id(), issuer);
			int ticks = param.shape() == OrderParam.Shape.TICKS ? param.ticks() : limits.maxTicks();
			if (begin(entry.getKey(), type, param, issuer.getUUID(), entry.getValue().id(), ticks, false, false) != null
					|| type.group() == OrderGroup.INSTANT) {
				ordered++;
			}
		}
		CommanderState.get(issuer).startCooldown(type.id(), now, cooldown);
		return OrderResult.ordered(ordered);
	}

	/** Why the issuer may not give this order to this creature now, or null; the profile that allows it into out[0]. */
	@Nullable
	public static String refusal(ServerPlayer issuer, Mob creature, CreatureOrderType type, OrderParam param,
			@Nullable CommanderProfile[] out, long now) {
		return refusal(issuer, creature, type, param, out, now, true);
	}

	/** Choices use the same eligibility as issuance, independently of the order's cooldown. */
	static boolean offersChoice(ServerPlayer issuer, Mob creature, CreatureOrderType type, OrderParam param) {
		return refusal(issuer, creature, type, param, null, 0L, false) == null;
	}

	@Nullable
	private static String refusal(ServerPlayer issuer, Mob creature, CreatureOrderType type, OrderParam param,
			@Nullable CommanderProfile[] out, long now, boolean checkCooldown) {
		if (!(creature.level() instanceof ServerLevel level) || !creature.isAlive()) {
			return CreatureOrders.REFUSED_NO_CREATURE;
		}
		if (creature.level() != issuer.level()) {
			return CreatureOrders.REFUSED_TOO_FAR;
		}
		CommanderProfile profile = CreatureOrders.profileFor(issuer, creature);
		if (profile == null) {
			return CreatureOrders.REFUSED_NOT_OWNER;
		}
		OrderLimits limits = profile.limits(type.id(), issuer);
		if (limits == null) {
			return CreatureOrders.REFUSED_NOT_IN_PROFILE;
		}
		// the profile's list for this creature, by its kind and source
		if (!profile.ordersFor(issuer, creature).contains(type.id())) {
			return CreatureOrders.REFUSED_NOT_FOR_KIND;
		}
		if (!type.timing().anyTime()) {
			return CreatureOrders.REFUSED_BIRTH_ONLY;
		}
		if (!type.fits(MobControlState.get(creature).traits())) {
			return CreatureOrders.REFUSED_NOT_FOR_KIND;
		}
		if (!type.param().accepts(param)) {
			return CreatureOrders.REFUSED_BAD_PARAM;
		}
		if (!type.modes().isEmpty() && !type.modes().contains(param.mode())) {
			return CreatureOrders.REFUSED_BAD_PARAM;
		}
		String paramRefusal = paramRefusal(issuer, creature, level, type, param, limits);
		if (paramRefusal != null) {
			return paramRefusal;
		}
		String behaviourRefusal = type.behaviour().refusal(issuer, creature, param);
		if (behaviourRefusal != null) {
			return behaviourRefusal;
		}
		if (checkCooldown && CommanderState.get(issuer).cooldownLeft(type.id(), now) > 0L) {
			return CreatureOrders.REFUSED_COOLDOWN;
		}
		if (out != null && out.length > 0) {
			out[0] = profile;
		}
		return null;
	}

	@Nullable
	private static String paramRefusal(ServerPlayer issuer, Mob creature, ServerLevel level, CreatureOrderType type,
			OrderParam param, OrderLimits limits) {
		double reach = CreatureOrders.MAX_PARAM_DISTANCE;
		switch (param.shape()) {
			case ENTITY -> {
				Entity entity = param.resolveEntity(level);
				if (entity == null || !entity.isAlive()) {
					return CreatureOrders.REFUSED_NO_TARGET;
				}
				if (!type.anyDistance() && entity.distanceToSqr(creature) > reach * reach) {
					return CreatureOrders.REFUSED_TOO_FAR;
				}
				if (type.group() == OrderGroup.TARGET) {
					if (!(entity instanceof LivingEntity living) || entity == creature) {
						return CreatureOrders.REFUSED_BAD_PARAM;
					}
					if (living instanceof Player player && !issuer.canHarmPlayer(player)) {
						return CreatureOrders.REFUSED_CANNOT_HARM_PLAYER;
					}
					if (CreatureBonds.relation(creature, living).isFriendly()) {
						return CreatureOrders.REFUSED_FRIENDLY_TARGET;
					}
				}
			}
			case POSITION -> {
				Vec3 position = param.position();
				if (!level.dimension().equals(param.dimension()) || position.distanceToSqr(creature.position()) > reach * reach) {
					return CreatureOrders.REFUSED_TOO_FAR;
				}
			}
			case TICKS -> {
				if (param.ticks() <= 0 || !limits.isUnlimited() && param.ticks() > limits.maxTicks()) {
					return CreatureOrders.REFUSED_BAD_PARAM;
				}
			}
			default -> {}
		}
		return null;
	}

	/**
	 * Starts an order without the issue checks (a birth order, an automatic order, an add-on's own); for an INSTANT
	 * order runs it once. Ticks of 0 ({@link OrderLimits#UNLIMITED}) give it no time limit.
	 */
	@Nullable
	public static OrderView begin(Mob creature, CreatureOrderType type, OrderParam param, UUID issuer,
			ResourceLocation profile, int ticks, boolean birth, boolean implicit) {
		if (creature.level().isClientSide() || !creature.isAlive()) {
			return null;
		}
		if (type.group() == OrderGroup.INSTANT) {
			ActiveOrder once = new ActiveOrder(type, issuer, profile, Math.max(ticks, 1), param, birth, implicit, 0L,
					new CompoundTag());
			once.mob = creature;
			try {
				type.behaviour().start(once, false);
			}
			finally {
				once.releaseAll();
			}
			return null;
		}
		if (ticks < 0) {
			return null;
		}
		// an add-on may begin an order from inside the creature's own goals: they are added after its tick
		MobControlState.get(creature).installLater();
		CreatureOrderState state = CreatureOrderState.get(creature);
		ActiveOrder order = new ActiveOrder(type, issuer, profile, ticks, param, birth, implicit, state.takeSequence(),
				new CompoundTag());
		state.start(order);
		return state.orders().contains(order) ? order.view() : null;
	}

	/** Ends the creature's orders of this id (all of its orders for null) given by this issuer (anyone's for null). */
	public static int end(Mob creature, @Nullable ResourceLocation orderId, @Nullable UUID issuer, OrderEndReason reason) {
		CreatureOrderState state = CreatureOrderState.existing(creature);
		if (state == null) {
			return 0;
		}
		return state.endMatching(reason, order -> (orderId == null || order.type.id().equals(orderId))
				&& (issuer == null || order.issuer.equals(issuer)));
	}

	/** Clear: every order of the creature and every one put aside, but its birth modifiers. */
	public static void clear(Mob creature, OrderEndReason reason) {
		CreatureOrderState state = CreatureOrderState.existing(creature);
		if (state != null) {
			state.stopAll(reason, order -> !(order.birth && order.group() == OrderGroup.MODIFIER));
		}
	}

	/** Why these birth orders cannot be the player's under the profile (a reason), or null when they can. */
	@Nullable
	public static String birthRefusal(ServerPlayer player, ResourceLocation profileId, List<BirthOrder> orders) {
		CommanderProfile profile = CreatureOrders.profile(profileId);
		if (profile == null) {
			return CreatureOrders.REFUSED_NOT_IN_PROFILE;
		}
		if (orders.size() > profile.birthOrderSlots()) {
			return CreatureOrders.REFUSED_TOO_MANY;
		}
		Set<ResourceLocation> seen = new HashSet<>();
		for (BirthOrder birth : orders) {
			CreatureOrderType type = CreatureOrders.type(birth.orderId());
			OrderLimits limits = profile.limits(birth.orderId(), player);
			if (type == null || limits == null || !seen.add(birth.orderId())) {
				return CreatureOrders.REFUSED_NOT_IN_PROFILE;
			}
			if (!type.timing().atBirth()) {
				return CreatureOrders.REFUSED_NOT_AT_BIRTH;
			}
			OrderParam param = birth.param();
			boolean fits = switch (param.shape()) {
				// an entity order takes the origin of its source at birth (Homing)
				case NONE -> type.param().accepts(param) || type.param() == OrderParamKind.ENTITY;
				case TICKS -> type.param().accepts(param) && param.ticks() > 0
						&& (limits.isUnlimited() || param.ticks() <= limits.maxTicks());
				case MODE -> type.param().accepts(param) && (type.modes().isEmpty() || type.modes().contains(param.mode()))
						&& (type != CoreOrders.STANCE.get() || isStance(param.mode()));
				// a target or a place is found at birth, never picked before
				case ENTITY, POSITION -> false;
			};
			if (!fits) {
				return CreatureOrders.REFUSED_BAD_PARAM;
			}
		}
		return null;
	}

	/** Keeps the player's birth orders under the profile and tells his client; the reason it would not, or null. */
	@Nullable
	public static String setBirthPreset(ServerPlayer player, ResourceLocation profileId, List<BirthOrder> orders) {
		String refusal = birthRefusal(player, profileId, orders);
		if (refusal != null) {
			return refusal;
		}
		CommanderState.get(player).setPresets(profileId, orders);
		sendBirthPreset(player, profileId);
		return null;
	}

	public static void sendBirthPreset(ServerPlayer player, ResourceLocation profileId) {
		if (player.connection != null) {
			PacketDistributor.sendToPlayer(player, new TrBirthPresetPacket(profileId, CommanderState.get(player).presets(profileId)));
		}
	}

	private static boolean isStance(@Nullable String mode) {
		Stance stance = Stance.byId(mode);
		return stance != null && stance != Stance.NATURAL;
	}

	public static List<OrderView> views(Mob creature) {
		CreatureOrderState state = CreatureOrderState.existing(creature);
		return state != null ? state.views() : new ArrayList<>();
	}

	/** Ticks the creature's orders: the core's entity tick hook. */
	public static void tick(Mob creature) {
		CreatureOrderState state = CreatureOrderState.existing(creature);
		if (state != null && !state.isEmpty()) {
			state.tick();
		}
	}
}
