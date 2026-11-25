package rotp.core.api.creature;

import javax.annotation.Nullable;

import net.minecraft.world.entity.Mob;

/** Finds the bond of a creature: registered with {@link CreatureBonds#registerProvider}. */
@FunctionalInterface
public interface BondProvider {
	/**
	 * The creature's bond, or null. Asked on the server thread only. The core keeps the answer for the creature until
	 * {@link CreatureBonds#invalidate} is called for it, its {@link Bond#until} comes, or {@link CreatureBonds#CACHE_TICKS}
	 * ticks pass, so a provider whose answer changes calls invalidate.
	 */
	@Nullable
	Bond bondOf(Mob creature);
}
