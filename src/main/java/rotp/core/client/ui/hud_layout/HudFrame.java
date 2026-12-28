package rotp.core.client.ui.hud_layout;

import javax.annotation.Nullable;

import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.network.chat.Component;

/**
 * What a box formula may read of this frame: the GUI's size and scale, the font's widths, and the vanilla state the
 * reference boxes follow. Pure, so the layout runs in a plain test ({@link HudFrameState}).
 */
public interface HudFrame {
	int width();

	int height();

	int guiScale();

	int textWidth(Component text);

	default int lineHeight() {
		return 9;
	}

	boolean mainArmRight();

	/** The player's option, or null for none: a class of the client's, which a dedicated server does not have. */
	@Nullable
	AttackIndicatorStatus attackIndicator();

	/**
	 * Where vanilla's attack indicator shows, {@link HudRef#CROSSHAIR} or {@link HudRef#HOTBAR}, or null for nowhere. The
	 * layout asks this and never the option: add-ons' GameTests pack on a dedicated server.
	 */
	@Nullable
	default HudRef attackIndicatorAt() {
		AttackIndicatorStatus option = attackIndicator();
		if (option == null) {
			return null;
		}
		return option == AttackIndicatorStatus.CROSSHAIR ? HudRef.CROSSHAIR : option == AttackIndicatorStatus.HOTBAR ? HudRef.HOTBAR : null;
	}

	/** Vanilla's {@code gui.leftHeight} of the last frame: 39 with one row of hearts. */
	int leftHeight();

	/** Vanilla's {@code gui.rightHeight} of the last frame: 39 with nothing over the food row. */
	int rightHeight();

	/** Whether the offhand holds something, so vanilla draws its frame beside the hotbar. */
	boolean offhandHeld();

	/** Whether the player rides a mount that jumps, so the jump meter takes the experience bar's place. */
	boolean jumpableVehicle();

	HudBox ref(HudRef ref);
}
