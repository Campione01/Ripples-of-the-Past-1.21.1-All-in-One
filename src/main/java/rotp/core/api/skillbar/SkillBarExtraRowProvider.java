package rotp.core.api.skillbar;

import javax.annotation.Nullable;

import net.minecraft.world.entity.player.Player;

/**
 * An add-on's row of the skill bar: answers while its condition holds (a form the player has now, say), null otherwise.
 * Asked on the client for the client's player every frame the bar is drawn and at every key the bar reads, so it only
 * reads state the add-on already keeps.
 */
@FunctionalInterface
public interface SkillBarExtraRowProvider {
	@Nullable
	SkillBarExtraRow row(Player player);
}
