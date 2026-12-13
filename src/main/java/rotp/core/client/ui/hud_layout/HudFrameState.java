package rotp.core.client.ui.hud_layout;

import java.util.function.ToIntFunction;

import javax.annotation.Nullable;

import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.network.chat.Component;

/**
 * One frame's values, read from the client once per frame (or made up by a test), and the reference boxes that follow
 * from them ({@link HudRefs}).
 */
public record HudFrameState(int width, int height, int guiScale, boolean mainArmRight, AttackIndicatorStatus attackIndicator,
		int leftHeight, int rightHeight, boolean offhandHeld, boolean jumpableVehicle,
		int beneficialEffects, int harmfulEffects, boolean demo, @Nullable HudBox bossBars,
		ToIntFunction<Component> textWidths) implements HudFrame {

	/** A plain screen: right arm, no indicator, one row of hearts, nothing held, no effects and no boss bars. */
	public static HudFrameState plain(int width, int height, int guiScale, ToIntFunction<Component> textWidths) {
		return new HudFrameState(width, height, guiScale, true, AttackIndicatorStatus.OFF, 39, 39, false, false, 0, 0, false, null,
				textWidths);
	}

	@Override
	public int textWidth(Component text) {
		return textWidths.applyAsInt(text);
	}

	@Override
	public HudBox ref(HudRef ref) {
		return HudRefs.box(this, ref);
	}

	public HudFrameState withSize(int newWidth, int newHeight, int newScale) {
		return new HudFrameState(newWidth, newHeight, newScale, mainArmRight, attackIndicator, leftHeight, rightHeight, offhandHeld,
				jumpableVehicle, beneficialEffects, harmfulEffects, demo, bossBars, textWidths);
	}

	public HudFrameState withArm(boolean right) {
		return new HudFrameState(width, height, guiScale, right, attackIndicator, leftHeight, rightHeight, offhandHeld,
				jumpableVehicle, beneficialEffects, harmfulEffects, demo, bossBars, textWidths);
	}

	public HudFrameState withIndicator(AttackIndicatorStatus status) {
		return new HudFrameState(width, height, guiScale, mainArmRight, status, leftHeight, rightHeight, offhandHeld,
				jumpableVehicle, beneficialEffects, harmfulEffects, demo, bossBars, textWidths);
	}

	public HudFrameState withStatus(int left, int right) {
		return new HudFrameState(width, height, guiScale, mainArmRight, attackIndicator, left, right, offhandHeld,
				jumpableVehicle, beneficialEffects, harmfulEffects, demo, bossBars, textWidths);
	}

	public HudFrameState withOffhand(boolean held) {
		return new HudFrameState(width, height, guiScale, mainArmRight, attackIndicator, leftHeight, rightHeight, held,
				jumpableVehicle, beneficialEffects, harmfulEffects, demo, bossBars, textWidths);
	}

	public HudFrameState withVehicle(boolean jumpable) {
		return new HudFrameState(width, height, guiScale, mainArmRight, attackIndicator, leftHeight, rightHeight, offhandHeld,
				jumpable, beneficialEffects, harmfulEffects, demo, bossBars, textWidths);
	}

	public HudFrameState withEffects(int beneficial, int harmful) {
		return new HudFrameState(width, height, guiScale, mainArmRight, attackIndicator, leftHeight, rightHeight, offhandHeld,
				jumpableVehicle, beneficial, harmful, demo, bossBars, textWidths);
	}

	public HudFrameState withBossBars(@Nullable HudBox bars) {
		return new HudFrameState(width, height, guiScale, mainArmRight, attackIndicator, leftHeight, rightHeight, offhandHeld,
				jumpableVehicle, beneficialEffects, harmfulEffects, demo, bars, textWidths);
	}
}
