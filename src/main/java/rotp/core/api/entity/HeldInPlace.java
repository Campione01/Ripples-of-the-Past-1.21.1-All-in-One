package rotp.core.api.entity;

import javax.annotation.Nullable;

import net.minecraft.world.phys.Vec3;

/**
 * For a living being of an add-on that a grab ({@code LivingComponentGrab}) takes hold of without carrying it off at once, as
 * it clings to something. While it stays there the core leaves its place, its motion and its turn alone; all else a grab does
 * holds for it as for anybody. When it comes off, the Stand that holds it brings it round its user to where it keeps whom it
 * holds.
 */
public interface HeldInPlace {
	/**
	 * Asked on both sides in every tick in which somebody holds it.
	 *
	 * @return where a Stand that holds it there stands, measured from its user's feet and turned by the user's look, x to
	 *         their left, y up, z ahead, in blocks of a user of a player's size; null when it goes with the hand like
	 *         anybody
	 */
	@Nullable
	Vec3 holderPlace();
}
