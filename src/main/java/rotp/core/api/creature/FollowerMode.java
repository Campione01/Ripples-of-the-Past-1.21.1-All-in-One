package rotp.core.api.creature;

import java.util.Locale;

import javax.annotation.Nullable;

/** What a follower does on its own, set on the follower panel (迎戰 / 拾取掉落物). */
public enum FollowerMode {
	/** Nothing beyond its orders and its kind's instincts. */
	IDLE,
	/** Takes on its owner's foes near him: whoever hurt him or it, or has him as a target. */
	FIGHT,
	/** Gathers the drops near it into its backpack (a creature with a backpack only). */
	PICKUP;

	public String id() {
		return name().toLowerCase(Locale.ROOT);
	}

	public String translationKey() {
		return "jojo_ripples.follower.mode." + id();
	}

	@Nullable
	public static FollowerMode byId(@Nullable String id) {
		for (FollowerMode mode : values()) {
			if (mode.id().equals(id)) {
				return mode;
			}
		}
		return null;
	}
}
