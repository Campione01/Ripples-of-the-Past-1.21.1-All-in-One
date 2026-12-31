package rotp.core.client.input.controlscheme;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.NoSummonStandType;
import rotp.core.powersystem.standpower.type.NoSummonStandType.StandHud;

import net.minecraft.resources.ResourceLocation;

/**
 * The wheel that chooses which bar of skills is shown ({@link rotp.core.client.ui.BarSelectionWheel}): which bars there are,
 * what the choice does to them, and which entry the pointer is on. A choice only shows a bar: the Stand is neither called nor taken back by it.
 * Kept free of client classes so that a GameTest can check it.
 */
public final class BarWheelRules {
	/** The bar of a power the player holds, by its class and type; both null for {@link #NONE}. */
	public record Choice(@Nullable PowerClass<?> powerClass, @Nullable ResourceLocation powerType) {}

	/** No bar at all. */
	public static final Choice NONE = new Choice(null, null);

	private BarWheelRules() {}

	/**
	 * The Stand's bar, those of the powers beside it in the order they were got, and {@link #NONE}.
	 *
	 * @param stand  the player's Stand, null as good as none; so with {@code others}
	 * @param others the player's own power, not the view of one held type
	 */
	public static List<Choice> choices(@Nullable StandPower stand, @Nullable PlayerPower others) {
		List<Choice> choices = new ArrayList<>();
		if (stand != null && stand.hasPower()) {
			choices.add(new Choice(PowerClass.STAND, stand.getPowerType().getId()));
		}
		if (others != null) {
			others.heldTypes().forEach(type -> choices.add(new Choice(PowerClass.PLAYER_POWER, type.getId())));
		}
		choices.add(NONE);
		return choices;
	}

	/** The one of {@link #choices} that is shown: of the powers beside the Stand the chosen one's ({@link PlayerPower#choosePower}). */
	public static Choice shown(StandHud hud, boolean standOut, @Nullable StandPower stand, @Nullable PlayerPower others) {
		PowerClass<?> bar = shownBar(hud, standOut);
		Power<?> power = bar == PowerClass.STAND ? stand : bar == PowerClass.PLAYER_POWER ? others : null;
		return power != null && power.hasPower() ? new Choice(bar, power.getPowerType().getId()) : NONE;
	}

	/** The power whose bar this is, of several beside the Stand its own view; null for {@link #NONE} and for one no longer held. */
	@Nullable
	public static Power<?> power(Choice choice, @Nullable StandPower stand, @Nullable PlayerPower others) {
		if (choice.powerClass() == PowerClass.STAND) {
			return stand != null && stand.hasPower() && stand.getPowerType().getId().equals(choice.powerType()) ? stand : null;
		}
		return others == null ? null : others.heldTypes().stream()
				.filter(type -> choice.powerClass() == PowerClass.PLAYER_POWER && type.getId().equals(choice.powerType()))
				.findFirst().map(others::heldPower).orElse(null);
	}

	/**
	 * Whose bar is up, null for none.
	 *
	 * @param standOut the player's Stand is out, its arms alone too
	 */
	@Nullable
	public static PowerClass<?> shownBar(StandHud hud, boolean standOut) {
		return NoSummonStandType.standBarUp(hud, standOut) ? PowerClass.STAND : hud.toggle();
	}

	/**
	 * The bars after a choice: the same for the bar that is up already. A Stand's bar opened with the Stand out goes away with
	 * its recall, as one opened by the Stand HUD key does; none is none while the Stand is out too, until the next summon.
	 *
	 * @param chosen   whose bar, null for none
	 * @param standOut the player's Stand is out, its arms alone too
	 */
	public static StandHud hudAfterChoice(StandHud hud, @Nullable PowerClass<?> chosen, boolean standOut) {
		if (chosen == shownBar(hud, standOut)) {
			return hud;
		}
		if (chosen == null) {
			return new StandHud(null, standOut, false);
		}
		return chosen == PowerClass.STAND ? new StandHud(chosen, false, standOut) : new StandHud(chosen, hud.closedWhileOut(), false);
	}

	/**
	 * The entry at an offset from the wheel's centre, counted as {@link WheelRingRules#abilitySector} places them; -1 right on
	 * the centre and nearer to it than {@code hub}.
	 *
	 * @param xOffset at scale 1, as {@code yOffset}, which grows downwards
	 */
	public static int entryAt(double xOffset, double yOffset, int entries, double hub) {
		double distance = Math.hypot(xOffset, yOffset);
		if (distance == 0 || distance < hub) {
			return -1;
		}
		double clockwise = Math.atan2(xOffset, -yOffset);
		double counterClockwise = clockwise > 0 ? 2 * Math.PI - clockwise : -clockwise;
		return Math.min(entries - 1, (int) (entries * counterClockwise / (2 * Math.PI)));
	}

	/** The entry a scroll step goes to, round. */
	public static int step(int from, int entries, boolean backwards) {
		return Math.floorMod(from + (backwards ? -1 : 1), entries);
	}
}
