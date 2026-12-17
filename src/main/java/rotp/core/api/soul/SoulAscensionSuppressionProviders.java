package rotp.core.api.soul;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.api.sinner.SinnerVessels;
import rotp.core.core.JojoMod;
import rotp.core.powersystem.standpower.entity.StandLinkDamageSource;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;

/**
 * Deaths whose soul does not ascend: no soul entity spawns, so the soul neither rises nor gives anyone Resolve.
 *
 * <p>A death is suppressed when its damage type, or the damage behind a Stand's health link, is in
 * {@link #DAMAGE_TAG}, when a sinner vessel harvests the victim's soul ({@link SinnerVessels#harvestingVessel}: the soul
 * is taken into the vessel, whichever add-on's it is), or when any provider says so. Providers are asked in registration order on the logical
 * server, synchronously inside the highest-priority death listener, before lower-priority death listeners credit
 * anything, so a provider must decide from the world as it is at the killing blow. Provider failures are isolated and
 * count as no suppression.</p>
 */
public final class SoulAscensionSuppressionProviders {
	public static final TagKey<DamageType> DAMAGE_TAG =
			TagKey.create(Registries.DAMAGE_TYPE, JojoMod.resLoc("suppresses_soul_ascension"));

	private static final Map<ResourceLocation, SoulAscensionSuppressionProvider>
			PROVIDERS = new LinkedHashMap<>();

	private SoulAscensionSuppressionProviders() {}

	public static synchronized void register(
			ResourceLocation owner,
			SoulAscensionSuppressionProvider provider) {
		Objects.requireNonNull(owner, "owner");
		Objects.requireNonNull(provider, "provider");
		if (PROVIDERS.putIfAbsent(owner, provider) != null) {
			throw new IllegalStateException(
					"Duplicate soul ascension suppression provider: " + owner);
		}
	}

	/** Whether the damage, or the damage a Stand's health link passes on, is of a type in {@link #DAMAGE_TAG}. */
	public static boolean isSuppressingDamage(@Nullable DamageSource source) {
		for (DamageSource damage = source; damage != null;
				damage = damage instanceof StandLinkDamageSource link ? link.actualSource : null) {
			if (damage.is(DAMAGE_TAG)) {
				return true;
			}
		}
		return false;
	}

	@ApiStatus.Internal
	public static boolean isSuppressed(SoulAscensionQuery query) {
		Objects.requireNonNull(query, "query");
		if (isSuppressingDamage(query.source())) {
			return true;
		}
		if (query.source() != null && SinnerVessels.harvestingVessel(query.victim(), query.source()).isPresent()) {
			return true;
		}
		List<Map.Entry<ResourceLocation, SoulAscensionSuppressionProvider>>
				snapshot;
		synchronized (SoulAscensionSuppressionProviders.class) {
			snapshot = new ArrayList<>(PROVIDERS.entrySet());
		}
		for (Map.Entry<ResourceLocation, SoulAscensionSuppressionProvider>
				entry : snapshot) {
			try {
				if (entry.getValue().suppresses(query)) {
					return true;
				}
			}
			catch (RuntimeException e) {
				JojoMod.getLogger().error(
						"Soul ascension suppression provider {} failed.",
						entry.getKey(),
						e);
			}
		}
		return false;
	}

	static synchronized List<ResourceLocation> registeredOwners() {
		return List.copyOf(PROVIDERS.keySet());
	}

	static synchronized void resetForTests() {
		PROVIDERS.clear();
	}
}
