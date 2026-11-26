package rotp.core.mechanics;

import rotp.core.JojoModLivingVariables;
import rotp.core.impl.powers.pillarman.PillarmanData;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.modcompat.OptionalDependencyHelper;
import rotp.core.powersystem.playerpower.PlayerPower;

import net.minecraft.world.entity.player.Player;

/**
 * The vanilla status bars 1.16 left out of a player's HUD (ClientEventHandler.disableFoodBar): the food and air bars of a
 * vampire, a zombie and a Pillar Man past his first stage, who need neither (the food bar stays for a vampire of the
 * Vampirism mod), and the health, food and air bars of a dying body. Asked by DyingBodyClientEvents for each layer.
 */
public final class HiddenStatusBars {
	public enum Bar { HEALTH, FOOD, AIR }

	private HiddenStatusBars() {}

	public static boolean isHidden(Player player, Bar bar) {
		boolean dyingBody = JojoModLivingVariables.get(player).isDyingBody();
		return switch (bar) {
			case HEALTH -> dyingBody;
			case FOOD -> dyingBody || needsNoFoodOrAir(player) && !OptionalDependencyHelper.vampirism().isEntityVampire(player);
			case AIR -> dyingBody || needsNoFoodOrAir(player);
		};
	}

	private static boolean needsNoFoodOrAir(Player player) {
		return PlayerPower.getPowerData(player, ModPlayerPowers.VAMPIRISM).isPresent()
				|| PlayerPower.getPowerData(player, ModPlayerPowers.ZOMBIE).isPresent()
				|| PlayerPower.getPowerData(player, ModPlayerPowers.PILLAR_MAN)
						.map(PillarmanData::getEvolutionStage).filter(stage -> stage > 1).isPresent();
	}
}
