package rotp.core.api.creature;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

import javax.annotation.Nullable;

import rotp.core.core.JojoRegistries;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * A kind of order a creature can be given (指令), registered in the {@code jojo_ripples:creature_order} registry (add-ons
 * use a DeferredRegister on {@link JojoRegistries#CREATURE_ORDERS_REG_KEY}). Its name is the key
 * {@code <namespace>.order.<path>}; {@code <namespace>.order.<path>.desc} may add what the name does not say, and an order
 * without it has no hover box.
 */
public final class CreatureOrderType {
	public static final int MAX_MODES = 8;
	private static final Pattern MODE_NAME = Pattern.compile("[a-z0-9_]+");

	private final OrderGroup group;
	private final OrderTiming timing;
	private final long requiredTraits;
	private final long anyTraits;
	private final OrderParamKind param;
	private final List<String> modes;
	private final OrderBehaviour behaviour;
	private final boolean pushesMovement;
	private final boolean anyDistance;
	@Nullable private final ResourceLocation icon;
	@Nullable private final ResourceLocation variantOf;

	private CreatureOrderType(Builder builder) {
		this.group = builder.group;
		this.timing = builder.timing;
		this.requiredTraits = builder.requiredTraits;
		this.anyTraits = builder.anyTraits;
		this.modes = builder.modes;
		this.param = modes.isEmpty() ? builder.param : OrderParamKind.MODE;
		this.behaviour = builder.behaviour;
		this.pushesMovement = builder.pushesMovement;
		this.anyDistance = builder.anyDistance;
		this.icon = builder.icon;
		this.variantOf = builder.variantOf;
	}

	public static Builder builder(OrderGroup group, OrderBehaviour behaviour) {
		return new Builder(group, behaviour);
	}

	/** The registry id; throws for a type that was never registered. */
	public ResourceLocation id() {
		ResourceLocation id = JojoRegistries.CREATURE_ORDERS_REG.getKey(this);
		if (id == null) {
			throw new IllegalStateException("Unregistered creature order type");
		}
		return id;
	}

	public OrderGroup group() {
		return group;
	}

	public OrderTiming timing() {
		return timing;
	}

	/** Traits the creature must all have. */
	public long requiredTraits() {
		return requiredTraits;
	}

	/** Traits the creature must have one of at least (0: none needed). */
	public long anyTraits() {
		return anyTraits;
	}

	public boolean fits(long creatureTraits) {
		return CreatureTraits.hasAll(creatureTraits, requiredTraits) && CreatureTraits.hasAny(creatureTraits, anyTraits);
	}

	public OrderParamKind param() {
		return param;
	}

	/** Named modes in declaration order, with the default first. Empty for orders without named modes. */
	public List<String> modes() {
		return modes;
	}

	public OrderBehaviour behaviour() {
		return behaviour;
	}

	/** A MOVEMENT order that puts the one it replaces aside and gives it back when it ends (Go to). */
	public boolean pushesMovement() {
		return pushesMovement;
	}

	/** Its entity may be anywhere in the creature's dimension (Hunt), not only within CreatureOrders#MAX_PARAM_DISTANCE. */
	public boolean anyDistance() {
		return anyDistance;
	}

	@Nullable
	public ResourceLocation icon() {
		return icon;
	}

	/** The order under which the picker presents this variant. */
	@Nullable
	public ResourceLocation variantOf() {
		return variantOf;
	}

	public String translationKey() {
		ResourceLocation id = id();
		return id.getNamespace() + ".order." + id.getPath();
	}

	public Component name() {
		return Component.translatable(translationKey());
	}

	public Component description() {
		return Component.translatable(translationKey() + ".desc");
	}

	@Override
	public String toString() {
		ResourceLocation id = JojoRegistries.CREATURE_ORDERS_REG.getKey(this);
		return "CreatureOrderType[" + (id != null ? id : group) + "]";
	}

	public static final class Builder {
		private final OrderGroup group;
		private final OrderBehaviour behaviour;
		private OrderTiming timing = OrderTiming.ANY_TIME;
		private long requiredTraits;
		private long anyTraits;
		private OrderParamKind param = OrderParamKind.NONE;
		private List<String> modes = List.of();
		private boolean pushesMovement;
		private boolean anyDistance;
		@Nullable private ResourceLocation icon;
		@Nullable private ResourceLocation variantOf;

		private Builder(OrderGroup group, OrderBehaviour behaviour) {
			this.group = Objects.requireNonNull(group, "group");
			this.behaviour = Objects.requireNonNull(behaviour, "behaviour");
		}

		public Builder timing(OrderTiming timing) {
			this.timing = Objects.requireNonNull(timing, "timing");
			return this;
		}

		public Builder requires(long traits) {
			this.requiredTraits |= traits;
			return this;
		}

		public Builder requiresAny(long traits) {
			this.anyTraits |= traits;
			return this;
		}

		public Builder param(OrderParamKind param) {
			this.param = Objects.requireNonNull(param, "param");
			return this;
		}

		/** Declares a MODE parameter with the default first. Use the order's translation key plus .mode.<name>. */
		public Builder modes(String... modes) {
			if (modes.length == 0 || modes.length > MAX_MODES) {
				throw new IllegalArgumentException("Expected 1 to " + MAX_MODES + " creature order modes");
			}
			Set<String> seen = new HashSet<>();
			for (String mode : modes) {
				if (mode == null || mode.length() > OrderParam.MAX_MODE_LENGTH
						|| !MODE_NAME.matcher(mode).matches() || !seen.add(mode)) {
					throw new IllegalArgumentException("Invalid or duplicate creature order mode: " + mode);
				}
			}
			this.modes = List.of(modes);
			return this;
		}

		public Builder pushesMovement() {
			if (group != OrderGroup.MOVEMENT) {
				throw new IllegalStateException("Only a MOVEMENT order pushes the movement order down");
			}
			this.pushesMovement = true;
			return this;
		}

		/** Its entity may be anywhere in the creature's dimension: the order itself keeps to what is loaded. */
		public Builder anyDistance() {
			this.anyDistance = true;
			return this;
		}

		public Builder icon(ResourceLocation icon) {
			this.icon = icon;
			return this;
		}

		public Builder variantOf(ResourceLocation orderId) {
			this.variantOf = Objects.requireNonNull(orderId, "orderId");
			return this;
		}

		public CreatureOrderType build() {
			return new CreatureOrderType(this);
		}
	}
}
