package rotp.core.powersystem.standpower.type;

import java.util.Objects;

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
	 * only in the toggled Stand HUD, so for it the key opens and closes that, as the Stand HUD key does. A Stand that is called
	 * shows its bar where none is open; it does not take the place of another power's (owner 12-31, unlike 1.16's onStandSummon).
	 */
	@Nullable
	public static PowerClass<?> hudToggleAfterSummonKey(@Nullable StandPower standPower, @Nullable PowerClass<?> toggle) {
		if (standPower != null && standPower.hasPower() && standPower.getPowerType() instanceof NoSummonStandType) {
			return toggle != PowerClass.STAND ? PowerClass.STAND : null;
		}
		if (standPower != null && standPower.hasPower() && !standPower.isSummoned()) {
			return toggle == PowerClass.STAND ? null : toggle;
		}
		return toggle;
	}

	/**
	 * The client's Stand bar state: the HUD toggle, whether the player closed the bar his summoned Stand opened, and whether
	 * the toggle was set while the Stand was out (1.16's mode opened with the Stand out ended with its recall).
	 *
	 * @param armsMode whether this is the arms' mode ({@link #standHudAfterArmsKey}): the Stand's arms take the mouse buttons
	 *        then ({@link StandAwayMouseButtons})
	 */
	public record StandHud(@Nullable PowerClass<?> toggle, boolean closedWhileOut, boolean toggledWithStandOut, boolean armsMode) {
		public static final StandHud NONE = new StandHud(null, false, false);

		public StandHud(@Nullable PowerClass<?> toggle, boolean closedWhileOut, boolean toggledWithStandOut) {
			this(toggle, closedWhileOut, toggledWithStandOut, false);
		}
	}

	/** Whether the Stand bar is up, so the mouse buttons and the skill bar press the Stand's actions. */
	public static boolean standBarUp(StandHud hud, boolean standOut) {
		return hud.toggle() == PowerClass.STAND || hud.toggle() == null && standOut && !hud.closedWhileOut();
	}

	/** The Stand bar switched as 1.16's switchMode did: one that is up closes, otherwise it opens. It is no arms' mode. */
	public static StandHud standHudAfterModeKey(StandHud hud, boolean standOut) {
		if (standBarUp(hud, standOut)) {
			return new StandHud(null, standOut, false);
		}
		return new StandHud(PowerClass.STAND, false, standOut);
	}

	/**
	 * The summon key with the variation key held: into the arms' mode, whether the Stand's bar is up or not, the whole Stand
	 * being taken back by the same press; in the mode out of it, the bar closed.
	 *
	 * @param standOut the Stand is out, its arms alone too
	 * @param wholeStandOut the Stand is out with its body
	 */
	public static StandHud standHudAfterArmsKey(StandHud hud, boolean standOut, boolean wholeStandOut) {
		if (hud.armsMode() && !wholeStandOut) {
			return new StandHud(null, standOut, false);
		}
		return new StandHud(PowerClass.STAND, false, false, true);
	}

	/** The whole Stand has come out in the arms' mode, whatever called it: the mode is over, and the bar is that Stand's. */
	public static StandHud standHudAfterBodyCame(StandHud hud) {
		return hud.armsMode() ? StandHud.NONE : hud;
	}

	/**
	 * The summon key: {@link #hudToggleAfterSummonKey}, and a new summon shows its bar again. In the arms' mode it calls the
	 * whole Stand, arms that are out becoming it, and the bar is that Stand's from then on.
	 */
	public static StandHud standHudAfterSummonKey(@Nullable StandPower standPower, StandHud hud) {
		if (hud.armsMode()) {
			return standHudAfterBodyCame(hud);
		}
		PowerClass<?> toggle = hudToggleAfterSummonKey(standPower, hud.toggle());
		if (standPower != null && standPower.hasPower() && !standPower.isSummoned()) {
			return new StandHud(toggle, false, false);
		}
		return new StandHud(toggle, hud.closedWhileOut(), hud.toggledWithStandOut());
	}

	/**
	 * The player's own Stand starts its full recall: as 1.16's StandEntityUnsummon.onTaskSet, the Stand mode it was shown in
	 * ends, and so does the arms' mode; a bar the player chose while the Stand was away stays.
	 */
	public static StandHud standHudAfterOwnRecall(StandHud hud) {
		if (hud.toggle() == PowerClass.STAND && hud.toggledWithStandOut()) {
			return StandHud.NONE;
		}
		return new StandHud(hud.toggle(), false, false);
	}

	/**
	 * A respawn or another dimension: the Stand is left behind without its recall, which ends the bar opened with it out all
	 * the same. One chosen while it was away stays as it was chosen, the arms' mode included.
	 */
	public static StandHud standHudAfterClone(StandHud hud) {
		StandHud after = standHudAfterOwnRecall(hud);
		return new StandHud(after.toggle(), after.closedWhileOut(), after.toggledWithStandOut(), hud.armsMode());
	}

	/** Taken away otherwise (a rule, a skill): 1.16 left the Stand mode as it was, so a bar that was up stays up. */
	public static StandHud standHudAfterForcedUnsummon(StandHud hud, boolean standOut) {
		if (hud.toggle() == null && standOut && !hud.closedWhileOut()) {
			return new StandHud(PowerClass.STAND, false, false);
		}
		return new StandHud(hud.toggle(), false, false);
	}

	/**
	 * The player has lost this power itself: the packet that said so ended its HUD mode in 1.16 (TrTypeStandInstancePacket,
	 * TrTypeNonStandPowerPacket). Kept, a lost Stand's bar waited unseen for the next Stand, and the first summon key press
	 * closed it for one that never comes out; the bar of lost Hamon kept that of a Stand that was out from showing.
	 */
	public static StandHud standHudAfterPowerLost(PowerClass<?> lost, StandHud hud) {
		PowerClass<?> toggle = hud.toggle() == lost ? null : hud.toggle();
		if (lost == PowerClass.STAND) {
			return new StandHud(toggle, false, false);
		}
		return new StandHud(toggle, hud.closedWhileOut(), hud.toggledWithStandOut(), hud.armsMode());
	}

	/**
	 * The player's Stand is another one now, or gone. An open bar goes over to the next Stand, as in 1.16, but not to one that
	 * never comes out: its summon key closes an open bar, and would seem to do nothing right after a Stand disc was swapped.
	 */
	public static StandHud standHudAfterStandChange(@Nullable StandType before, @Nullable StandType after, StandHud hud) {
		// by the id: a data pack loaded again makes its Stands anew
		boolean swappedForBodiless = before != null && after instanceof NoSummonStandType
				&& !Objects.equals(before.getId(), after.getId());
		return after == null || swappedForBodiless ? standHudAfterPowerLost(PowerClass.STAND, hud) : hud;
	}
}
