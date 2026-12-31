package rotp.core.api.power;

import java.util.List;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.playerpower.PassiveEffects;
import rotp.core.powersystem.playerpower.PlayerPower;

import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * Saves up to R777 hold what a power gives its holder as endless hidden effects. The first time such a being comes into the
 * world its native gifts go on, then those effects off, then it gets the health it was saved with. Once for each being:
 * whatever lies on it later is somebody else's. Server.
 */
@ApiStatus.Internal
public final class OldSaveEffects {
	private static final List<Holder<MobEffect>> ONCE_GIVEN_BY_POWERS = List.of(
			MobEffects.HEALTH_BOOST, MobEffects.REGENERATION, MobEffects.DAMAGE_BOOST, MobEffects.MOVEMENT_SPEED,
			MobEffects.DIG_SPEED, MobEffects.JUMP, MobEffects.NIGHT_VISION);

	private OldSaveEffects() {}

	/** The game has just set the health; it cuts what was above the most, and until R777 a Pillar Man's most was not saved. */
	public static void onHealthLoaded(LivingEntity being, float savedHealth) {
		if (savedHealth > being.getHealth() && !isTakenOver(being)) {
			being.getData(ModDataAttachmentTypes.NATIVE_GIFTS.get()).healthBeforeLoadingCutIt = savedHealth;
		}
	}

	/** After the being's native gifts have been put on. */
	static void takeOver(LivingEntity being) {
		if (isTakenOver(being)) {
			return;
		}
		PlayerPower power = PlayerPower.get(being);
		boolean holdsPower = power != null && power.hasPower();
		if (holdsPower) {
			NativeGiftState state = being.getExistingData(ModDataAttachmentTypes.NATIVE_GIFTS.get()).orElse(null);
			float savedHealth = state != null ? state.healthBeforeLoadingCutIt : 0.0F;
			if (savedHealth > 0.0F) {
				power.onNewBody();
			}
			ONCE_GIVEN_BY_POWERS.forEach(effect -> PassiveEffects.settle(being, effect));
			if (savedHealth > being.getHealth()) {
				being.setHealth(savedHealth);
			}
		}
		if (holdsPower || being instanceof Player) {
			being.setData(ModDataAttachmentTypes.OLD_EFFECTS_TAKEN_OVER.get(), true);
		}
	}

	private static boolean isTakenOver(LivingEntity being) {
		return being.getExistingData(ModDataAttachmentTypes.OLD_EFFECTS_TAKEN_OVER.get()).orElse(false);
	}
}
