package rotp.core.api.client.render;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

import javax.annotation.Nullable;

import rotp.core.core.JojoMod;
import rotp.core.powersystem.ability.AbilityId;

/**
 * Client-only, display-only: whether an ability shows on the HUD's skill bar and in the ability wheel, for an add-on's
 * own client setting (such as a per-player "show this skill" option). An ability kept off them is not drawn there and
 * the bar and the wheel do not select it; its own key, the player's saved control layout and the server stay as they
 * are, and it applies in both UI styles. An ability no one registered is shown.
 */
public final class AbilityHotbarVisibility {
	private static final Map<AbilityId, Registration> VISIBLE = new ConcurrentHashMap<>();

	private AbilityHotbarVisibility() {}

	/**
	 * Once, on client setup. {@code ability} is the ability's id in its power's moveset ({@code Ability#abilityId});
	 * {@code visible} is asked each time the bar or the wheel is drawn, so it should only read a setting.
	 */
	public static void register(AbilityId ability, BooleanSupplier visible) {
		Objects.requireNonNull(ability, "ability");
		Objects.requireNonNull(visible, "visible");
		if (VISIBLE.putIfAbsent(ability, new Registration(visible, new AtomicBoolean())) != null) {
			throw new IllegalStateException("Duplicate ability hotbar visibility: " + ability);
		}
	}

	/** Whether the ability shows on the skill bar and in the wheel: an unregistered one, or one whose supplier fails, does. */
	public static boolean isVisible(@Nullable AbilityId ability) {
		Registration registration = ability != null ? VISIBLE.get(ability) : null;
		if (registration == null) {
			return true;
		}
		try {
			return registration.visible().getAsBoolean();
		}
		catch (RuntimeException e) {
			if (registration.failed().compareAndSet(false, true)) {
				JojoMod.getLogger().error("Ability hotbar visibility of {} failed; the ability stays shown.", ability, e);
			}
			return true;
		}
	}

	private record Registration(BooleanSupplier visible, AtomicBoolean failed) {}
}
