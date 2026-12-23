package rotp.core.api.skillbar;

import javax.annotation.Nullable;

import rotp.core.powersystem.Power;

import net.minecraft.world.entity.player.Player;

/**
 * An add-on's ring of the selection wheel: answers for the wheels it belongs to, null for the others. Asked on the client for
 * the client's player every frame a wheel is open and at every key and scroll step the wheel reads, so it only reads state
 * the add-on already keeps.
 */
@FunctionalInterface
public interface SelectionWheelRingProvider {
	/** @param power the player's power whose abilities the open wheel shows (his Stand, say); null when the client has none cached */
	@Nullable
	SelectionWheelRing ring(Player player, @Nullable Power<?> power);
}
