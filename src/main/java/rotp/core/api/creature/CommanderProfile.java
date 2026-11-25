package rotp.core.api.creature;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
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

	private CommanderProfile(Builder builder) {
		this.id = builder.id;
		this.issuer = builder.issuer;
		this.appliesTo = builder.appliesTo;
		this.orders = Collections.unmodifiableMap(new LinkedHashMap<>(builder.orders));
		this.maxCreaturesPerOrder = builder.maxCreaturesPerOrder;
		this.birthOrderSlots = builder.birthOrderSlots;
		this.stamina = builder.stamina;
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

		public CommanderProfile build() {
			return new CommanderProfile(this);
		}
	}
}
