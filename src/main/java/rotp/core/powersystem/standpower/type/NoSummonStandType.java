package rotp.core.powersystem.standpower.type;

import javax.annotation.Nullable;

import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.datapack.StandTypeClass;
import rotp.core.powersystem.standpower.entity.StandControlType;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;

public class NoSummonStandType extends StandType {
	static {
		StandTypeClass.registerStandClass(NoSummonStandType.class, "nosummon", NoSummonStandType::new);
	}

	public NoSummonStandType(StandStats stats, MovesetBuilder moveset, ResourceLocation id) {
		super(stats, moveset, id);
		nonEntityStandControlPolicy(
				StandControlType.PHENOMENON,
				false,
				false);
	}

	@Override
	public boolean summon(LivingEntity user, StandPower standPower) {
		return false;
	}

	@Override
	public void unsummon(LivingEntity user, StandPower standPower) {}

	@Override
	public void forceUnsummon(LivingEntity user, StandPower standPower) {}

	/**
	 * The client's Stand HUD toggle after its user pressed the summon key. A Stand that never comes out shows its skill bar
	 * only in the toggled Stand HUD, so for it the key opens and closes that, as the Stand HUD key does.
	 */
	@Nullable
	public static PowerClass<?> hudToggleAfterSummonKey(@Nullable StandPower standPower, @Nullable PowerClass<?> toggle) {
		if (standPower != null && standPower.hasPower() && standPower.getPowerType() instanceof NoSummonStandType) {
			return toggle != PowerClass.STAND ? PowerClass.STAND : null;
		}
		if (standPower != null && standPower.hasPower() && !standPower.isSummoned()) {
			return null;
		}
		return toggle;
	}

	/**
	 * The client's Stand bar state: the HUD toggle, whether the player closed the bar his summoned Stand opened, and whether
	 * the toggle was set while the Stand was out (1.16's mode opened with the Stand out ended with its recall).
	 */
	public record StandHud(@Nullable PowerClass<?> toggle, boolean closedWhileOut, boolean toggledWithStandOut) {
		public static final StandHud NONE = new StandHud(null, false, false);
	}

	/** Whether the Stand bar is up, so the mouse buttons and the skill bar press the Stand's actions. */
	public static boolean standBarUp(StandHud hud, boolean standOut) {
		return hud.toggle() == PowerClass.STAND || hud.toggle() == null && standOut && !hud.closedWhileOut();
	}

	/** The Stand HUD key, as 1.16's switchMode: a Stand bar that is up closes, otherwise it opens. */
	public static StandHud standHudAfterModeKey(StandHud hud, boolean standOut) {
		if (standBarUp(hud, standOut)) {
			return new StandHud(null, standOut, false);
		}
		return new StandHud(PowerClass.STAND, false, standOut);
	}

	/** The summon key: {@link #hudToggleAfterSummonKey}, and a new summon shows its bar again. */
	public static StandHud standHudAfterSummonKey(@Nullable StandPower standPower, StandHud hud) {
		PowerClass<?> toggle = hudToggleAfterSummonKey(standPower, hud.toggle());
		if (standPower != null && standPower.hasPower() && !standPower.isSummoned()) {
			return new StandHud(toggle, false, false);
		}
		return new StandHud(toggle, hud.closedWhileOut(), hud.toggledWithStandOut());
	}

	/**
	 * The player's own Stand starts its full recall: as 1.16's StandEntityUnsummon.onTaskSet, the Stand mode it was shown in
	 * ends; one the player chose while the Stand was away stays.
	 */
	public static StandHud standHudAfterOwnRecall(StandHud hud) {
		if (hud.toggle() == PowerClass.STAND && hud.toggledWithStandOut()) {
			return StandHud.NONE;
		}
		return new StandHud(hud.toggle(), false, false);
	}

	/**
	 * The owner's ruling (R773 pass 4f, 「替身收回後不應該再因為右鍵防禦自動召喚」): the right mouse button drives the Stand
	 * only while it is out, its arms alone too. With it recalled, taken away by a skill that leaves its bar up, or with the
	 * bar opened while it is away, every right click is the player's own (an item, a shield, a block, a mob) and none of
	 * guard, heavy punch or grab brings it out, whatever modifier is held. The left button keeps the bar's moves.
	 */
	public static boolean rightButtonStaysVanilla(boolean rightButton, boolean standControls, boolean standOut) {
		return rightButton && standControls && !standOut;
	}

	/**
	 * The own Stand is out for the right button: summoned, the arms alone too, and not on its way back. A Stand that never
	 * comes out (this type: Mr. President, Cheap Trick...) has its bar as its only controls, so the ruling leaves it alone.
	 */
	public static boolean standOutForRightButton(boolean hasStand, boolean neverSummons, boolean summoned,
			boolean fullBodyUnsummoning) {
		return hasStand && (neverSummons || summoned && !fullBodyUnsummoning);
	}

	/** Taken away otherwise (a rule, a skill): 1.16 left the Stand mode as it was, so a bar that was up stays up. */
	public static StandHud standHudAfterForcedUnsummon(StandHud hud, boolean standOut) {
		if (hud.toggle() == null && standOut && !hud.closedWhileOut()) {
			return new StandHud(PowerClass.STAND, false, false);
		}
		return new StandHud(hud.toggle(), false, false);
	}
}
