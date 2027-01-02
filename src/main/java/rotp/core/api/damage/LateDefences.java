package rotp.core.api.damage;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

import rotp.core.JojoModConfig;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.timestop.TimeStopState;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;

/**
 * What takes from a blow after the game's own armour, Resistance and enchantments, at LivingDamageEvent.Pre, told ahead
 * for whoever has to judge a blow while it can still be refused without a trace. The core's two shares are here and its
 * listeners use them; an add-on whose listener lessens a blow there registers its own. What other mods take off there is
 * not known here. Asked on the server; every amount is in health points.
 */
public final class LateDefences {

	/** One add-on's share, asked on the server for blows that may never land: it must change nothing. */
	@FunctionalInterface
	public interface Share {
		/** @return what it leaves of the amount */
		float past(LivingEntity body, DamageSource source, float amount);
	}

	private static final Map<ResourceLocation, Share> SHARES = new ConcurrentHashMap<>();

	private LateDefences() {}

	/** To be called once, while the add-on is built. */
	public static void register(ResourceLocation id, Share share) {
		if (SHARES.putIfAbsent(Objects.requireNonNull(id, "id"), Objects.requireNonNull(share, "share")) != null) {
			throw new IllegalStateException("Duplicate late defence: " + id);
		}
	}

	/** @return what all of them leave of an amount that has been through armour, Resistance and enchantments */
	public static float past(LivingEntity body, DamageSource source, float amount) {
		float left = pastResolve(body, source, pastStoppedTime(body, source, amount));
		for (Share share : SHARES.values()) {
			left = share.past(body, source, left);
		}
		return left;
	}

	/** @return what the Resolve of a Stand user leaves of the amount: all of it for true damage, the void and /kill */
	public static float pastResolve(LivingEntity body, DamageSource source, float amount) {
		if (DefencePiercing.piercesMitigation(source)) {
			return amount;
		}
		StandPower stand = StandPower.get(body);
		return stand == null ? amount : amount * (1 - stand.resolveCounter.getResolveDmgReduction(stand, body));
	}

	/** @return what the setting timeStopDamageMultiplier leaves of the amount on a body held in stopped time */
	public static float pastStoppedTime(LivingEntity body, DamageSource source, float amount) {
		if (!TimeStopState.shouldFreezeOnServer(body)) {
			return amount;
		}
		float multiplier = JojoModConfig.getCommonConfigInstance(false).timeStopDamageMultiplier.get().floatValue();
		return multiplier < 1 && DefencePiercing.piercesMitigation(source) ? amount : amount * multiplier;
	}
}
