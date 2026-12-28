package rotp.core.client.standskin;

import java.util.Optional;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;

/**
 * When a Stand the player just gained puts on the skin picked ahead for it (StandSkinPresets), and how the client tells a
 * Stand gained from the Stand it is sent on joining a world: the same packet brings both.
 */
public final class StandSkinPresetRules {
	/**
	 * How long a new player object (joining, respawning, changing dimension) is watched before a Stand it shows counts as
	 * gained: the server sends what the player already has in this time.
	 */
	public static final int SETTLE_TICKS = 100;

	private StandSkinPresetRules() {}

	/**
	 * The skin to ask the server for: the picked one, while the Stand has no skin chosen and the pick is one of this Stand's
	 * loaded skins. Empty when there is no pick, the pick is not loaded (the mod's default stays), or a skin was chosen.
	 */
	public static Optional<ResourceLocation> skinToPutOn(Optional<ResourceLocation> preset, ResourceLocation standId,
			Optional<ResourceLocation> selectedSkin, Predicate<ResourceLocation> loadedForStand) {
		if (selectedSkin.isPresent()) {
			return Optional.empty();
		}
		return preset.filter(skin -> !skin.equals(standId) && loadedForStand.test(skin));
	}

	/** Follows the player's Stand from tick to tick and names a Stand once it is gained. */
	public static final class GainWatch {
		@Nullable private Object power;
		private int ticksSeen;
		@Nullable private ResourceLocation stand;
		@Nullable private ResourceLocation lastShown;

		/**
		 * Once a client tick: the player's Stand power (null with no player) and its Stand (null for none). Returns the
		 * Stand gained since the last tick, or null; a Stand shown on the tick a new power is first seen or in the
		 * {@link #SETTLE_TICKS} after it is the one the player had, unless another Stand was shown before it in that time.
		 */
		@Nullable
		public ResourceLocation tick(@Nullable Object power, @Nullable ResourceLocation stand) {
			if (power == null) {
				reset();
				return null;
			}
			if (power != this.power) {
				this.power = power;
				this.ticksSeen = 0;
				this.stand = stand;
				this.lastShown = stand;
				return null;
			}
			ResourceLocation before = this.stand;
			ResourceLocation shownBefore = lastShown;
			this.stand = stand;
			if (stand != null) {
				lastShown = stand;
			}
			if (ticksSeen < SETTLE_TICKS) {
				ticksSeen++;
				// the Stand sent on joining comes from none; one Stand turning into another is the player's doing
				return stand != null && shownBefore != null && !stand.equals(shownBefore) ? stand : null;
			}
			return stand != null && !stand.equals(before) ? stand : null;
		}

		public void reset() {
			power = null;
			ticksSeen = 0;
			stand = null;
			lastShown = null;
		}
	}
}
