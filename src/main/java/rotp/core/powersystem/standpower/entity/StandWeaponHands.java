package rotp.core.powersystem.standpower.entity;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.api.stand.StandBlow;
import rotp.core.api.stand.StandWeaponHand;
import rotp.core.api.stand.StandWeaponProfile;
import rotp.core.api.stand.StandWeaponProfiles;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;

import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;

/** Which hand of a Stand strikes while it holds a weapon with a {@link StandWeaponProfile}, and how that hand sounds. */
@ApiStatus.Internal
public final class StandWeaponHands {
	private StandWeaponHands() {}

	/** @return the one hand that strikes this kind of blow; null while the hands take turns or no such weapon is held */
	@Nullable
	public static InteractionHand onlyHand(StandEntity stand, StandBlow blow) {
		StandWeaponProfiles.Held weapon = StandWeaponProfiles.held(stand);
		return weapon == null ? null : onlyHand(weapon.profile().blow(blow).hand(), weapon.hand(),
				stand.isSilverChariotStand(), stand.isSilverChariotRapierVisible());
	}

	@Nullable
	static InteractionHand onlyHand(StandWeaponHand rule, InteractionHand weaponHand, boolean silverChariot, boolean rapierOut) {
		if (silverChariot) {
			return rapierOut ? null : weaponHand;
		}
		return switch (rule) {
			case EMPTY -> otherHand(weaponHand);
			case WEAPON -> weaponHand;
			case USUAL, IN_TURN -> null;
		};
	}

	/** Whether the Stand's weapon has both hands strike this kind of blow in turn, whatever the Stand does without it. */
	public static boolean inTurn(StandEntity stand, StandBlow blow) {
		StandWeaponProfiles.Held weapon = StandWeaponProfiles.held(stand);
		return weapon != null && inTurn(weapon.profile().blow(blow).hand(), stand.isSilverChariotStand(),
				stand.isSilverChariotRapierVisible());
	}

	static boolean inTurn(StandWeaponHand rule, boolean silverChariot, boolean rapierOut) {
		return silverChariot ? rapierOut : rule == StandWeaponHand.IN_TURN;
	}

	public static boolean isSilverChariot(StandEntity stand) {
		return stand.isSilverChariotStand();
	}

	/** The hand Silver Chariot thrusts with: the rapier's, once it is shot away the weapon's; null with neither. */
	@Nullable
	public static InteractionHand silverChariotThrust(StandEntity stand) {
		if (stand.isSilverChariotRapierVisible()) {
			return stand.getSilverChariotRapierHand();
		}
		StandWeaponProfiles.Held weapon = StandWeaponProfiles.held(stand);
		return weapon != null ? weapon.hand() : null;
	}

	/** The hand Silver Chariot cuts with: the weapon's, without one the rapier's; null with neither. */
	@Nullable
	public static InteractionHand silverChariotCut(StandEntity stand) {
		StandWeaponProfiles.Held weapon = StandWeaponProfiles.held(stand);
		return weapon != null ? weapon.hand() : silverChariotThrust(stand);
	}

	public static InteractionHand otherHand(InteractionHand hand) {
		return hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
	}

	/** @return the sound of the weapon's hand as it swings, or the usual one of the blow */
	@Nullable
	public static SoundEvent swingSound(StandEntity stand, StandBlow blow, @Nullable InteractionHand strikingHand,
			@Nullable SoundEvent usual) {
		StandWeaponProfile.BlowRule rule = weaponRule(stand, blow, strikingHand);
		return rule != null && rule.swingSound().isPresent() ? rule.swingSound().get().value() : usual;
	}

	/** @return the sound of the weapon's hand as it hits, or the usual one of the blow */
	@Nullable
	public static Holder<SoundEvent> hitSound(StandEntity stand, StandBlow blow, @Nullable InteractionHand strikingHand,
			@Nullable Holder<SoundEvent> usual) {
		StandWeaponProfile.BlowRule rule = weaponRule(stand, blow, strikingHand);
		return rule != null && rule.hitSound().isPresent() ? rule.hitSound().get() : usual;
	}

	/** Server: plays the weapon's hit sound for a blow that hits without one of its own. */
	public static void playHitSound(StandEntity stand, StandBlow blow, @Nullable InteractionHand strikingHand, Vec3 pos) {
		Holder<SoundEvent> sound = hitSound(stand, blow, strikingHand, null);
		if (sound != null && stand.level() instanceof ServerLevel level) {
			StandUtil.broadcastSound(level, pos, sound, true, StandPower.get(stand.getUser()), stand.getSoundSource(), 1, 1);
		}
	}

	@Nullable
	private static StandWeaponProfile.BlowRule weaponRule(StandEntity stand, StandBlow blow, @Nullable InteractionHand strikingHand) {
		StandWeaponProfiles.Held weapon = strikingHand != null ? StandWeaponProfiles.held(stand) : null;
		return weapon != null && weapon.hand() == strikingHand ? weapon.profile().blow(blow) : null;
	}
}
