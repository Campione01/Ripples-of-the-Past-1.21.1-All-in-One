package rotp.core.powersystem.standpower.slots;

import org.jetbrains.annotations.ApiStatus;

import net.minecraft.world.phys.Vec3;

/**
 * Where the Stands of one host stand: slot k in lane 0, +1, -1, +2, -2, ... (slot 0 in lane 0), each lane a width apart
 * across the host's facing and a little further back the further out, so idle Stands form a shallow V behind and beside
 * slot 0's, and attacking ones stand side by side. The width is the widest summoned Stand plus the gap, so two Stands
 * with the same base offset never overlap.
 */
@ApiStatus.Internal
public final class StandFormation {
	/** How much further back each lane out stands, in blocks. */
	public static final double DEPTH_PER_LANE = 0.35D;

	private StandFormation() {}

	public static int lane(int slot) {
		if (slot <= 0) {
			return 0;
		}
		int out = (slot + 1) / 2;
		return slot % 2 == 1 ? out : -out;
	}

	/** The shift of a slot's offset in the frame the offset is turned in (x across, z forward). */
	public static Vec3 shift(int slot, double width) {
		int lane = lane(slot);
		if (lane == 0 || !(width > 0)) {
			return Vec3.ZERO;
		}
		return new Vec3(lane * width, 0, -DEPTH_PER_LANE * Math.abs(lane));
	}
}
