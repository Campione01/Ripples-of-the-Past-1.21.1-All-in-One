package rotp.core.mechanics;

import java.util.function.Supplier;

import javax.annotation.Nullable;

import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.playerpower.PlayerPowerType;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/** The bodies that the sun and Hamon burn, from the frailest to the hardiest. */
public enum UndeadBody {
	ZOMBIE(ModPlayerPowers.ZOMBIE),
	VAMPIRE(ModPlayerPowers.VAMPIRISM),
	PILLAR_MAN(ModPlayerPowers.PILLAR_MAN);

	private final Supplier<? extends PlayerPowerType<?>> power;

	UndeadBody(Supplier<? extends PlayerPowerType<?>> power) {
		this.power = power;
	}

	/**
	 * The hardiest of these the entity holds; null while it holds none, and while a held power makes its body proof against
	 * sun and Hamon ({@link PlayerPowerType#liftsUndeadBody}). Both sides.
	 */
	@Nullable
	public static UndeadBody of(LivingEntity entity) {
		PlayerPower held = PlayerPower.get(entity);
		if (held == null) {
			return null;
		}
		UndeadBody hardiest = null;
		for (UndeadBody body : values()) {
			if (held.holds(body.power)) {
				hardiest = body;
			}
		}
		return hardiest != null && held.heldTypes().stream().noneMatch(type -> type.liftsUndeadBody(held.heldPower(type)))
				? hardiest : null;
	}

	/** Whether one of these bodies comes with this power. */
	public static boolean comesWith(@Nullable PlayerPowerType<?> power) {
		for (UndeadBody body : values()) {
			if (body.power.get() == power) {
				return true;
			}
		}
		return false;
	}

	/** 1.16 held the hunger bar of these at 17. A power that makes the body proof looks after its hunger itself. Server. */
	public static void keepFed(LivingEntity user) {
		if (user instanceof Player player && of(player) != null) {
			player.getFoodData().setFoodLevel(17);
		}
	}
}
