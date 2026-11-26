package rotp.core.api.creature;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;

/**
 * Who may order which creatures, which orders, and with which numbers: registered by the code that owns a kind of
 * creature (Gold Experience, Gold Experience Requiem, an add-on's dinosaurs). For an order, the profile is the one whose
 * issuer test accepts the player and the creature; when several do, the one that applies to the player (by his Stand)
 * wins.
 */
public final class CommanderProfile {
	private final ResourceLocation id;
	private final BiPredicate<ServerPlayer, Mob> issuer;
	private final Predicate<ServerPlayer> appliesTo;
	private final Map<ResourceLocation, Function<ServerPlayer, OrderLimits>> orders;
	private final Function<ServerPlayer, Integer> maxCreaturesPerOrder;
	private final int birthOrderSlots;
	private final StaminaPayer stamina;
	private final FollowerRules followerRules;
	private final boolean creaturePage;
	private final double recallTeleport;
	@Nullable private final BiFunction<ServerPlayer, Mob, Collection<ResourceLocation>> orderList;

	private CommanderProfile(Builder builder) {
		this.id = builder.id;
		this.issuer = builder.issuer;
		this.appliesTo = builder.appliesTo;
		this.orders = Collections.unmodifiableMap(new LinkedHashMap<>(builder.orders));
		this.maxCreaturesPerOrder = builder.maxCreaturesPerOrder;
		this.birthOrderSlots = builder.birthOrderSlots;
		this.stamina = builder.stamina;
		this.followerRules = builder.followerRules;
		this.creaturePage = builder.creaturePage;
		this.recallTeleport = builder.recallTeleport;
		this.orderList = builder.orderList;
	}

	public static Builder builder(ResourceLocation id) {
		return new Builder(id);
	}

	public ResourceLocation id() {
		return id;
	}

	/** Whether the player may order this creature under this profile now. */
	public boolean acceptsIssuer(ServerPlayer player, Mob creature) {
		return issuer.test(player, creature);
	}

	public boolean appliesTo(ServerPlayer player) {
		return appliesTo.test(player);
	}

	public boolean offers(ResourceLocation orderId) {
		return orders.containsKey(orderId);
	}

	/** The orders of this profile, in the order they were added (the panel's order). */
	public Set<ResourceLocation> orderIds() {
		return orders.keySet();
	}

	/** This profile's numbers for the order and the player, null for an order it does not offer. */
	@Nullable
	public OrderLimits limits(ResourceLocation orderId, ServerPlayer player) {
		Function<ServerPlayer, OrderLimits> limits = orders.get(orderId);
		return limits != null ? limits.apply(player) : null;
	}

	public int maxCreaturesPerOrder(ServerPlayer player) {
		return Math.max(1, maxCreaturesPerOrder.apply(player));
	}

	public int birthOrderSlots() {
		return birthOrderSlots;
	}

	public StaminaPayer stamina() {
		return stamina;
	}

	/** Which standing settings its followers may have, and their numbers. */
	public FollowerRules followerRules() {
		return followerRules;
	}

	/**
	 * Whether its creatures have their own page (a follower's panel with their backpack, opened by an opener's click or
	 * from the overall panel); without it they are managed on the overall panel alone.
	 */
	public boolean creaturePage() {
		return creaturePage;
	}

	/** Past how many blocks from its issuer, in his dimension, Recall brings a creature to his side at once; infinite for never. */
	public double recallTeleport() {
		return recallTeleport;
	}

	/**
	 * The orders the player may give this creature under this profile, for its own panel and for the issue check: the
	 * profile's order list for the creature ({@link Builder#orderList}), else every order of the profile; kept to those
	 * it offers, in its order.
	 */
	public List<ResourceLocation> ordersFor(ServerPlayer player, Mob creature) {
		if (orderList == null) {
			return List.copyOf(orders.keySet());
		}
		Collection<ResourceLocation> listed = orderList.apply(player, creature);
		List<ResourceLocation> kept = new ArrayList<>();
		for (ResourceLocation id : orders.keySet()) {
			if (listed != null && listed.contains(id)) {
				kept.add(id);
			}
		}
		return kept;
	}

	/** Pays an order's stamina. */
	public interface StaminaPayer {
		boolean canPay(ServerPlayer player, float amount);

		void pay(ServerPlayer player, float amount);

		/** The issuer's Stand stamina (any amount for a player whose stamina is infinite). */
		StaminaPayer STAND = new StaminaPayer() {
			@Override
			public boolean canPay(ServerPlayer player, float amount) {
				if (amount <= 0.0F) {
					return true;
				}
				StandPower power = StandPower.get(player);
				return power != null && (power.isStaminaInfinite()
						|| power.getStamina() >= power.getStaminaCostShare(amount));
			}

			@Override
			public void pay(ServerPlayer player, float amount) {
				StandPower power = StandPower.get(player);
				if (amount > 0.0F && power != null) {
					power.consumeStamina(amount);
				}
			}
		};

		StaminaPayer FREE = new StaminaPayer() {
			@Override
			public boolean canPay(ServerPlayer player, float amount) {
				return true;
			}

			@Override
			public void pay(ServerPlayer player, float amount) {}
		};
	}

	public static final class Builder {
		private final ResourceLocation id;
		private BiPredicate<ServerPlayer, Mob> issuer = (player, creature) -> false;
		private Predicate<ServerPlayer> appliesTo = player -> true;
		private final Map<ResourceLocation, Function<ServerPlayer, OrderLimits>> orders = new LinkedHashMap<>();
		private Function<ServerPlayer, Integer> maxCreaturesPerOrder = player -> 4;
		private int birthOrderSlots;
		private StaminaPayer stamina = StaminaPayer.STAND;
		private FollowerRules followerRules = FollowerRules.DEFAULT;
		private boolean creaturePage;
		private double recallTeleport = Double.POSITIVE_INFINITY;
		@Nullable private BiFunction<ServerPlayer, Mob, Collection<ResourceLocation>> orderList;

		private Builder(ResourceLocation id) {
			this.id = Objects.requireNonNull(id, "id");
		}

		public Builder issuer(BiPredicate<ServerPlayer, Mob> issuer) {
			this.issuer = Objects.requireNonNull(issuer, "issuer");
			return this;
		}

		public Builder appliesTo(Predicate<ServerPlayer> appliesTo) {
			this.appliesTo = Objects.requireNonNull(appliesTo, "appliesTo");
			return this;
		}

		public Builder order(ResourceLocation orderId, OrderLimits limits) {
			Objects.requireNonNull(limits, "limits");
			return order(orderId, player -> limits);
		}

		/** Numbers read when the order is given (server-tunable values, the issuer's tier). */
		public Builder order(ResourceLocation orderId, Function<ServerPlayer, OrderLimits> limits) {
			orders.put(Objects.requireNonNull(orderId, "orderId"), Objects.requireNonNull(limits, "limits"));
			return this;
		}

		public Builder maxCreaturesPerOrder(int max) {
			return maxCreaturesPerOrder(player -> max);
		}

		public Builder maxCreaturesPerOrder(Function<ServerPlayer, Integer> max) {
			this.maxCreaturesPerOrder = Objects.requireNonNull(max, "max");
			return this;
		}

		public Builder birthOrderSlots(int slots) {
			this.birthOrderSlots = Math.max(0, slots);
			return this;
		}

		public Builder stamina(StaminaPayer stamina) {
			this.stamina = Objects.requireNonNull(stamina, "stamina");
			return this;
		}

		/** Which standing settings (follow, fight, pick up) its followers may have, and their numbers. */
		public Builder followerRules(FollowerRules rules) {
			this.followerRules = Objects.requireNonNull(rules, "rules");
			return this;
		}

		/**
		 * Gives its creatures their own page (the owner: 只有恐龍化有單獨可打開的揹包, a dinosaur's): a follower's panel with
		 * its backpack (CreatureBackpacks), opened by the click of an opener (CreaturePanels#registerOpener) or from the
		 * overall panel. Off by default: its creatures are managed on the overall panel alone (Gold Experience's).
		 */
		public Builder creaturePage(boolean creaturePage) {
			this.creaturePage = creaturePage;
			return this;
		}

		/**
		 * Recall (CoreOrders#RECALL) brings a creature farther than this from its issuer, in his dimension, to his side at
		 * once (Requiem's: 16); a nearer one walks. Without it, every one walks.
		 */
		public Builder recallTeleport(double blocks) {
			if (!(blocks >= 0.0D)) {
				throw new IllegalArgumentException("Bad recall teleport distance: " + blocks);
			}
			this.recallTeleport = blocks;
			return this;
		}

		/**
		 * The orders of this profile one creature takes, by its kind and source (a dinosaur only its own): its panel shows
		 * these only, and the others are refused (not_for_kind). Without it, every order of the profile (each still to fit
		 * the creature's traits).
		 */
		public Builder orderList(BiFunction<ServerPlayer, Mob, Collection<ResourceLocation>> orderList) {
			this.orderList = Objects.requireNonNull(orderList, "orderList");
			return this;
		}

		public CommanderProfile build() {
			return new CommanderProfile(this);
		}
	}
}
