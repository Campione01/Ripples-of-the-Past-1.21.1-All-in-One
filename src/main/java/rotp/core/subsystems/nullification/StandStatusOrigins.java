package rotp.core.subsystems.nullification;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

import javax.annotation.Nullable;

import com.google.common.collect.MapMaker;

import rotp.core.api.stand.StandEffectResistanceEvent;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.init.ModStatusEffects;
import rotp.core.mixin.statuseffect.LivingEntityMobEffectStuffAccessor;
import rotp.core.powersystem.standpower.StandDamageContext;
import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/** Separates overlapping Stand grants from other applications of the same effect. */
public final class StandStatusOrigins {

	private static final String TAG = "jojo_ripples:stand_effect_origins";
	private static final Origin UNTRACKED = new Origin(null, null, null);
	// MobEffectInstance equality compares effect values. The active object, including its normal expiry or replacement,
	// bounds the life of this evidence. Values contain detached effect copies and UUIDs only.
	private static final Map<MobEffectInstance, Layers> TRACKED = new MapMaker().weakKeys().makeMap();
	private static final ThreadLocal<Pending> PENDING = new ThreadLocal<>();

	private StandStatusOrigins() {}

	private record Origin(@Nullable UUID owner, @Nullable UUID grant, @Nullable UUID mirroredUser) {
		private Origin mirror(UUID user) {
			return new Origin(owner, grant, user);
		}

		private boolean isTracked() {
			return owner != null || grant != null || mirroredUser != null;
		}
	}
	private record Pending(LivingEntity target, MobEffectInstance effect, Origin origin) {}

	/** Gives a Stand effect using the usual applicability, update and event path. */
	public static boolean apply(LivingEntity target, MobEffectInstance effect, @Nullable LivingEntity source) {
		return apply(target, effect, source, null);
	}

	/** A grant held by a particular entity, independently of other grants by the same user. */
	public static boolean apply(LivingEntity target, MobEffectInstance effect, @Nullable LivingEntity source, @Nullable UUID grant) {
		LivingEntity user = source instanceof StandEntity stand ? stand.getUser() : source;
		return applyFromOwner(target, effect, user != null ? user.getUUID() : null, grant);
	}

	/** Gives an effect from a Stand creation whose user may have gone away. */
	public static boolean applyFromOwner(LivingEntity target, MobEffectInstance effect, @Nullable UUID owner, @Nullable UUID grant) {
		return apply(target, effect, new Origin(owner, grant, null));
	}

	private static boolean apply(LivingEntity target, MobEffectInstance effect, Origin origin) {
		if (!origin.isTracked() || target.level().isClientSide()) {
			return target.addEffect(effect);
		}
		Pending previous = PENDING.get();
		PENDING.set(new Pending(target, effect, origin));
		try {
			return target.addEffect(effect);
		}
		finally {
			if (previous == null) {
				PENDING.remove();
			}
			else {
				PENDING.set(previous);
			}
		}
	}

	public static boolean hasTrackedEffect(LivingEntity target, Holder<MobEffect> effect) {
		MobEffectInstance active = target.getEffect(effect);
		return active != null && TRACKED.containsKey(active);
	}

	/** Retains only protected grants and returns the owner of the strongest surviving layer, or null if none. */
	@org.jetbrains.annotations.ApiStatus.Internal
	public static @Nullable UUID keepProtected(LivingEntity target, Holder<MobEffect> effect, Predicate<UUID> protectedOwner) {
		MobEffectInstance active = target.getEffect(effect);
		Layers layers = active == null ? null : TRACKED.get(active);
		if (layers == null) return null;
		Predicate<Origin> keep = origin -> origin.owner() != null && protectedOwner.test(origin.owner());
		UUID owner = layers.sources.entrySet().stream().filter(row -> keep.test(row.getKey()))
				.min(Map.Entry.comparingByValue(Layers.PRIORITY)).map(row -> row.getKey().owner()).orElse(null);
		if (owner == null) return null;
		Layers remaining = without(active, keep.negate());
		if (remaining != null) {
			MobEffectInstance kept = replace(target, active, remaining);
			if (kept != null) ModStatusEffects.refreshSharedEffect(target, kept);
		}
		return owner;
	}

	public static void clear(LivingEntity target, Predicate<UUID> protectedOwner) {
		clear(target, protectedOwner, false);
	}

	static void clear(LivingEntity target, Predicate<UUID> protectedOwner, boolean sparesHelp) {
		clearMatching(target, origin -> origin.owner() != null && !protectedOwner.test(origin.owner()), sparesHelp);
	}

	public static void clearGrant(LivingEntity target, UUID grant) {
		clearMatching(target, origin -> grant.equals(origin.grant()), false);
	}

	/** The user and its manifestation each have their own effect instance and may have independent effects. */
	public static void applyMirror(LivingEntity user, StandEntity stand, MobEffectInstance incoming) {
		Origin origin = originOf(user, incoming).mirror(user.getUUID());
		apply(stand, new MobEffectInstance(incoming), origin);
	}

	public static void copyMirror(LivingEntity user, StandEntity stand, MobEffectInstance effect) {
		applyMirror(user, stand, effect);
		MobEffectInstance active = stand.getEffect(effect.getEffect());
		Layers updated = updatedMirrorLayers(user, active, effect);
		if (updated != null) {
			TRACKED.put(active, updated);
		}
	}

	public static void clearMirror(LivingEntity user, StandEntity stand, Holder<MobEffect> effect) {
		MobEffectInstance active = stand.getEffect(effect);
		Layers remaining = without(active, origin -> user.getUUID().equals(origin.mirroredUser()));
		if (remaining != null) {
			replace(stand, active, remaining);
		}
	}

	public static void refreshMirror(LivingEntity user, StandEntity stand, MobEffectInstance effect) {
		MobEffectInstance active = stand.getEffect(effect.getEffect());
		Layers updated = updatedMirrorLayers(user, active, effect);
		if (updated != null) {
			replace(stand, active, updated);
		}
	}

	@Nullable
	private static Layers updatedMirrorLayers(LivingEntity user, @Nullable MobEffectInstance active, MobEffectInstance effect) {
		UUID userId = user.getUUID();
		Layers updated = without(active, origin -> userId.equals(origin.mirroredUser()));
		if (updated != null) {
			Layers userLayers = TRACKED.get(effect);
			if (userLayers != null) {
				userLayers.sources.forEach((origin, source) -> updated.accept(origin.mirror(userId), source));
			}
			else {
				updated.accept(UNTRACKED.mirror(userId), effect);
			}
		}
		return updated;
	}

	private static void clearMatching(LivingEntity target, Predicate<Origin> which, boolean sparesHelp) {
		if (target.level().isClientSide() || TRACKED.isEmpty()) {
			return;
		}
		for (MobEffectInstance active : List.copyOf(target.getActiveEffects())) {
			if (sparesHelp && active.getEffect().value().getCategory() != MobEffectCategory.HARMFUL
					&& !active.getEffect().is(StandNullificationEvent.CONTACT_STAND_CONTROL)) {
				continue;
			}
			if (target.getEffect(active.getEffect()) == active) {
				Layers remaining = without(active, which);
				if (remaining != null) {
					MobEffectInstance replacement = replace(target, active, remaining);
					if (replacement != null && target.getEffect(replacement.getEffect()) == replacement) {
						ModStatusEffects.refreshSharedEffect(target, replacement);
					}
				}
			}
		}
	}

	@Nullable
	private static Layers without(@Nullable MobEffectInstance active, Predicate<Origin> which) {
		Layers layers = active != null ? TRACKED.get(active) : null;
		if (layers == null) {
			return null;
		}
		Layers remaining = new Layers();
		layers.sources.forEach((origin, effect) -> {
			if (!which.test(origin)) {
				remaining.sources.put(origin, effect);
			}
		});
		return remaining.sources.size() != layers.sources.size() ? remaining : null;
	}

	@Nullable
	private static MobEffectInstance replace(LivingEntity target, MobEffectInstance active, Layers remaining) {
		MobEffectInstance replacement = remaining.combine();
		if (replacement == null) {
			if (target.removeEffect(active.getEffect())) {
				TRACKED.remove(active);
			}
			return null;
		}
		// This is the promotion of a surviving application. Reapplying it would run fresh use or immunity hooks.
		replacement.copyBlendState(active);
		target.getActiveEffectsMap().put(active.getEffect(), replacement);
		TRACKED.remove(active);
		if (remaining.hasEvidence()) {
			TRACKED.put(replacement, remaining);
		}
		((LivingEntityMobEffectStuffAccessor) target).invokeOnEffectUpdated(replacement, true, null);
		return replacement;
	}

	/**
	 * Changes the layers of an active effect that are no Stand's grant, and lets what is then the strongest take its place;
	 * the Stands' own stay as they are, and can still be taken back one by one. Server.
	 *
	 * @param change gets those layers or null, returns new ones or null
	 * @return false, with nothing changed, when no Stand has given anything of this effect
	 */
	@org.jetbrains.annotations.ApiStatus.Internal
	public static boolean changeUntracked(LivingEntity target, MobEffectInstance active, UnaryOperator<MobEffectInstance> change) {
		Layers layers = TRACKED.get(active);
		if (layers == null) {
			return false;
		}
		Layers changed = new Layers();
		changed.sources.putAll(layers.sources);
		changed.sources.compute(UNTRACKED, (origin, others) -> change.apply(others));
		replace(target, active, changed);
		return true;
	}

	private static Origin originOf(LivingEntity target, MobEffectInstance effect) {
		Pending pending = PENDING.get();
		return pending != null && pending.target() == target && pending.effect() == effect ? pending.origin() : UNTRACKED;
	}

	/** Scales only the incoming application, leaving existing layers and mirrored grants intact. */
	public static MobEffectInstance resistApplication(LivingEntity target, MobEffectInstance effect,
			@Nullable Entity source) {
		if (target.level().isClientSide() || effect.getDuration() <= 0
				|| effect.getEffect().value().getCategory() != MobEffectCategory.HARMFUL) {
			return effect;
		}
		Origin origin = originOf(target, effect);
		if (origin.mirroredUser() != null
				|| !origin.isTracked() && !StandDamageContext.attributesEffectToStand(source)) {
			return effect;
		}
		double multiplier = StandEffectResistanceEvent.multiplier(target);
		if (multiplier == 1.0D) {
			return effect;
		}
		MobEffectInstance resisted = Layers.copyChain(effect);
		for (MobEffectInstance layer = resisted; layer != null; layer = layer.hiddenEffect) {
			if (layer.duration > 0) {
				layer.duration = Math.max(1, (int) Math.ceil(layer.duration * multiplier));
			}
		}
		if (origin.isTracked()) {
			PENDING.set(new Pending(target, resisted, origin));
		}
		return resisted;
	}

	/** Called after applicability and Added listeners, immediately before vanilla installs or merges the application. */
	public static void recordAddition(LivingEntity target, @Nullable MobEffectInstance current, MobEffectInstance incoming) {
		if (target.level().isClientSide()) {
			return;
		}
		Origin origin = originOf(target, incoming);
		MobEffectInstance active = current != null ? current : incoming;
		Layers layers = current != null ? TRACKED.get(current) : null;
		if (layers == null) {
			if (!origin.isTracked()) {
				return;
			}
			layers = new Layers();
			if (current != null) {
				layers.accept(UNTRACKED, current);
			}
		}
		layers.accept(origin, incoming);
		if (layers.hasEvidence()) {
			TRACKED.put(active, layers);
		}
	}

	/** A hidden application runs down on the same clock as its active effect. */
	public static void tickDown(MobEffectInstance active) {
		Layers layers = TRACKED.get(active);
		if (layers != null) {
			layers.sources.replaceAll((origin, effect) -> {
				for (MobEffectInstance layer = effect; layer != null; layer = layer.hiddenEffect) {
					if (layer.duration > 0) {
						--layer.duration;
					}
				}
				while (effect != null && !isLive(effect)) {
					effect = effect.hiddenEffect;
				}
				return effect;
			});
			prune(active, layers);
		}
	}

	/** Applies the same duration and amplifier reduction that normal healing made to the active effect. */
	public static void reduce(MobEffectInstance active, int reduceDuration, int reduceAmplifier) {
		Layers layers = TRACKED.get(active);
		if (layers != null) {
			layers.sources.replaceAll((origin, effect) -> {
				MobEffectInstance previous = null;
				for (MobEffectInstance layer = effect; layer != null; layer = layer.hiddenEffect) {
					if (layer.amplifier < reduceAmplifier || layer.duration <= reduceDuration) {
						if (previous == null) {
							return null;
						}
						previous.hiddenEffect = null;
						break;
					}
					layer.duration -= reduceDuration;
					if (reduceAmplifier > 0) {
						layer.amplifier -= reduceAmplifier;
					}
					previous = layer;
				}
				return effect;
			});
			prune(active, layers);
		}
	}

	private static void prune(MobEffectInstance active, Layers layers) {
		layers.sources.values().removeIf(Objects::isNull);
		if (!layers.hasEvidence()) {
			TRACKED.remove(active);
		}
	}

	/** Saves the evidence alongside the active effect. Potion items and effect packets keep their existing formats. */
	public static void save(MobEffectInstance active, CompoundTag tag) {
		Layers layers = TRACKED.get(active);
		if (layers != null) {
			ListTag saved = new ListTag();
			layers.sources.forEach((origin, effect) -> {
				CompoundTag source = new CompoundTag();
				source.put("effect", effect.save());
				if (origin.owner() != null) {
					source.putUUID("owner", origin.owner());
				}
				if (origin.grant() != null) {
					source.putUUID("grant", origin.grant());
				}
				if (origin.mirroredUser() != null) {
					source.putUUID("mirror", origin.mirroredUser());
				}
				saved.add(source);
			});
			tag.put(TAG, saved);
		}
	}

	public static void load(MobEffectInstance active, CompoundTag tag) {
		ListTag saved = tag.getList(TAG, Tag.TAG_COMPOUND);
		if (saved.isEmpty()) {
			return;
		}
		Layers layers = new Layers();
		for (Tag entry : saved) {
			CompoundTag source = (CompoundTag) entry;
			if (!source.contains("effect", Tag.TAG_COMPOUND)
					|| (source.contains("owner") && !source.hasUUID("owner"))
					|| (source.contains("grant") && !source.hasUUID("grant"))
					|| (source.contains("mirror") && !source.hasUUID("mirror"))) {
				return;
			}
			MobEffectInstance effect = MobEffectInstance.load(source.getCompound("effect"));
			if (effect == null || !effect.is(active.getEffect()) || !isLive(effect)) {
				return;
			}
			Origin origin = new Origin(source.hasUUID("owner") ? source.getUUID("owner") : null,
					source.hasUUID("grant") ? source.getUUID("grant") : null,
					source.hasUUID("mirror") ? source.getUUID("mirror") : null);
			if (layers.sources.putIfAbsent(origin, effect) != null) {
				return;
			}
		}
		if (layers.hasEvidence()) {
			TRACKED.put(active, layers);
		}
	}

	private static boolean isLive(MobEffectInstance effect) {
		return effect.isInfiniteDuration() || effect.getDuration() > 0;
	}

	private static long durationOrder(MobEffectInstance effect) {
		return effect.isInfiniteDuration() ? Long.MAX_VALUE : effect.getDuration();
	}

	private static final class Layers {
		private static final Comparator<MobEffectInstance> PRIORITY = Comparator
				.comparingInt(MobEffectInstance::getAmplifier).thenComparingLong(StandStatusOrigins::durationOrder).reversed();
		private final Map<Origin, MobEffectInstance> sources = new LinkedHashMap<>();

		private boolean hasEvidence() {
			return sources.keySet().stream().anyMatch(Origin::isTracked);
		}

		private void accept(Origin origin, MobEffectInstance incoming) {
			if (isLive(incoming)) {
				MobEffectInstance existing = sources.get(origin);
				if (existing == null) {
					sources.put(origin, copyChain(incoming));
				}
				else {
					existing.update(incoming);
				}
			}
		}

		private MobEffectInstance combine() {
			List<MobEffectInstance> candidates = new ArrayList<>();
			for (MobEffectInstance effect : sources.values()) {
				for (MobEffectInstance layer = effect; layer != null; layer = layer.hiddenEffect) {
					if (isLive(layer)) {
						candidates.add(layer);
					}
				}
			}
			candidates.sort(PRIORITY);
			MobEffectInstance first = null;
			MobEffectInstance last = null;
			for (MobEffectInstance candidate : candidates) {
				if (last == null) {
					first = last = new MobEffectInstance(candidate);
				}
				else if (candidate.getAmplifier() < last.getAmplifier() && durationOrder(candidate) > durationOrder(last)) {
					last.hiddenEffect = new MobEffectInstance(candidate);
					last = last.hiddenEffect;
				}
			}
			return first;
		}

		private static MobEffectInstance copyChain(MobEffectInstance effect) {
			MobEffectInstance copy = new MobEffectInstance(effect);
			MobEffectInstance last = copy;
			for (MobEffectInstance hidden = effect.hiddenEffect; hidden != null; hidden = hidden.hiddenEffect) {
				last.hiddenEffect = new MobEffectInstance(hidden);
				last = last.hiddenEffect;
			}
			return copy;
		}
	}
}
