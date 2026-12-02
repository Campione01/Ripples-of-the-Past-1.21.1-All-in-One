package rotp.core.api.stand;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;

/** Dimension effects published by their owners. Query and use entries on the server thread. */
public final class WorldEffects {
	private static volatile Map<String, Provider> providers = Map.of();
	private static volatile Map<String, Coverage> coverages = Map.of();

	private WorldEffects() {}

	/** Register one provider under the add-on's mod ID. Closing removes that exact registration. */
	public static synchronized Registration register(String modId, Provider provider) {
		Objects.requireNonNull(modId, "modId");
		Objects.requireNonNull(provider, "provider");
		Map<String, Provider> updated = new LinkedHashMap<>(providers);
		if (updated.putIfAbsent(modId, provider) != null) {
			throw new IllegalArgumentException("Duplicate world-effects provider: " + modId);
		}
		providers = Map.copyOf(updated);
		return new Registration() {
			private boolean closed;

			@Override
			public void close() {
				synchronized (WorldEffects.class) {
					if (closed) {
						return;
					}
					closed = true;
					Map<String, Provider> updated = new LinkedHashMap<>(providers);
					updated.remove(modId, provider);
					providers = Map.copyOf(updated);
				}
			}
		};
	}

	/** Registers optional coverage for occurrences published by the same mod ID. */
	public static synchronized Registration registerCoverage(String modId, Coverage coverage) {
		Objects.requireNonNull(modId, "modId");
		Objects.requireNonNull(coverage, "coverage");
		Map<String, Coverage> updated = new LinkedHashMap<>(coverages);
		if (updated.putIfAbsent(modId, coverage) != null) {
			throw new IllegalArgumentException("Duplicate world-effects coverage: " + modId);
		}
		coverages = Map.copyOf(updated);
		return new Registration() {
			private boolean closed;

			@Override
			public void close() {
				synchronized (WorldEffects.class) {
					if (closed) {
						return;
					}
					closed = true;
					Map<String, Coverage> updated = new LinkedHashMap<>(coverages);
					updated.remove(modId, coverage);
					coverages = Map.copyOf(updated);
				}
			}
		};
	}

	public static List<Entry> list(ServerLevel level) {
		List<Entry> entries = new ArrayList<>();
		providers.forEach((modId, provider) -> {
			for (Effect effect : provider.list(level)) {
				entries.add(new Entry(level, new Key(modId, effect.id()), effect));
			}
		});
		return List.copyOf(entries);
	}

	/** Looks up the same occurrence at release, even if row order or magnitude has changed. */
	public static Optional<Entry> find(ServerLevel level, Key key) {
		Provider provider = providers.get(key.modId());
		return provider == null ? Optional.empty() : provider.list(level).stream()
				.filter(effect -> effect.id().equals(key.effectId()))
				.findFirst().map(effect -> new Entry(level, key, effect));
	}

	@FunctionalInterface
	public interface Provider {
		/** Active occurrences in this level. An ID remains stable until that occurrence ends. */
		List<Effect> list(ServerLevel level);
	}

	@FunctionalInterface
	public interface Coverage {
		/**
		 * Whether the active occurrence would affect the subject before slow immunity is applied.
		 * Use the effect's actual targeting, including spatial and perception restrictions.
		 */
		boolean covers(ServerLevel level, String effectId, LivingEntity subject);
	}

	@FunctionalInterface
	public interface Registration extends AutoCloseable {
		@Override
		void close();
	}

	public enum Type {
		TIME_STOP, TIME_ERASE, TIME_ACCELERATION, SLOW_FIELD, REWIND_ANCHOR,
		GRAVITY, WEATHER, PARALLEL_WORLD, OTHER;

		public boolean isTimeEffect() {
			return switch (this) {
				case TIME_STOP, TIME_ERASE, TIME_ACCELERATION, SLOW_FIELD, REWIND_ANCHOR -> true;
				default -> false;
			};
		}
	}

	public record Key(String modId, String effectId) {}

	/** Unit is an identifier agreed by provider and consuming UI, such as "ticks" or "multiplier". */
	public record Magnitude(double value, String unit) {
		public Magnitude {
			if (!Double.isFinite(value)) {
				throw new IllegalArgumentException("World-effect magnitude must be finite");
			}
			Objects.requireNonNull(unit, "unit");
		}
	}

	/** Inclusive bounds for alteration. Providers may refuse unsupported values within the range. */
	public record Bounds(double min, double max) {
		public Bounds {
			if (!Double.isFinite(min) || !Double.isFinite(max) || min > max) {
				throw new IllegalArgumentException("Invalid world-effect bounds");
			}
		}

		public boolean contains(double value) {
			return value >= min && value <= max;
		}
	}

	/**
	 * Provider contribution. Use a distinct ID for each occurrence in a level, including successive
	 * casts by the same owner. Omit callbacks for unsupported operations. Callbacks returning false
	 * leave the effect unchanged. An owner may be absent for effects created without a living user.
	 */
	public record Effect(String id, @Nullable LivingEntity owner, Type type, Component name,
			@Nullable Magnitude magnitude, @Nullable Bounds bounds,
			@Nullable Predicate<LivingEntity> cancellation, @Nullable BiPredicate<LivingEntity, Double> alteration) {
		public Effect {
			Objects.requireNonNull(id, "id");
			Objects.requireNonNull(type, "type");
			Objects.requireNonNull(name, "name");
			if (alteration != null && (magnitude == null || bounds == null)) {
				throw new IllegalArgumentException("Alterable world effects require a magnitude and bounds");
			}
		}
	}

	/** Snapshot for display. Operations resolve the live occurrence and its current bounds again. */
	public static final class Entry {
		private final ServerLevel level;
		private final Key key;
		private final Effect effect;

		private Entry(ServerLevel level, Key key, Effect effect) {
			this.level = level;
			this.key = key;
			this.effect = effect;
		}

		public Key key() { return key; }
		public @Nullable LivingEntity owner() { return effect.owner(); }
		public Type type() { return effect.type(); }
		public Component name() { return effect.name(); }
		public @Nullable Magnitude magnitude() { return effect.magnitude(); }
		public @Nullable Bounds bounds() { return effect.bounds(); }
		public boolean canCancel() { return effect.cancellation() != null; }
		public boolean canAlter() { return effect.alteration() != null; }

		/** Queries live coverage on the server thread. Undeclared and expired effects cover no subjects. */
		public boolean covers(LivingEntity subject) {
			Coverage coverage = coverages.get(key.modId());
			return coverage != null && current(subject) != null
					&& coverage.covers(level, key.effectId(), subject);
		}

		public boolean cancel(LivingEntity by) {
			Entry current = current(by);
			return current != null && current.canCancel() && current.effect.cancellation().test(by);
		}

		public boolean alter(LivingEntity by, double value) {
			Entry current = current(by);
			return current != null && current.canAlter() && current.bounds().contains(value)
					&& current.effect.alteration().test(by, value);
		}

		private @Nullable Entry current(LivingEntity by) {
			return by.level() == level ? find(level, key).orElse(null) : null;
		}
	}
}
