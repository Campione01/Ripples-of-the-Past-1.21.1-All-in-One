package rotp.core.subsystems.time;

import org.jetbrains.annotations.ApiStatus;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.phys.Vec3;
import rotp.core.api.world.FinishedChunks;
import rotp.core.network.s2c.TrTimeFlowVehiclePosePacket;

/** Keeps fast minecart playback on the server's track when an interpolation chord would cut a bend. */
@ApiStatus.Internal
public final class MinecartRailPlayback {
	private MinecartRailPlayback() {}

	public static boolean wouldCutTrack(Level level, Vec3 from, TrTimeFlowVehiclePosePacket pose, float rate) {
		if (!(rate > 1.0F) || Mth.equal(from.x, pose.x()) || Mth.equal(from.z, pose.z())) {
			return false;
		}

		Vec3 to = new Vec3(pose.x(), pose.y(), pose.z());
		if (!hasRail(level, BlockPos.containing(from)) || !hasRail(level, BlockPos.containing(to))) {
			return false;
		}
		// A burst of poses can replace the targets on a curve before the client runs another tick.
		if (TimeFlowPlayback.isRelocation(to.x - from.x, to.y - from.y, to.z - from.z)) {
			return true;
		}
		return BlockGetter.traverseBlocks(from, to, level,
				(world, pos) -> hasRail(world, pos) ? null : Boolean.TRUE, world -> Boolean.FALSE);
	}

	public static void placeAtRailPose(AbstractMinecart cart, TrTimeFlowVehiclePosePacket pose) {
		cart.absMoveTo(pose.x(), pose.y(), pose.z(), pose.yRot(), pose.xRot());
		cart.setOldPosAndRot();
		// The passenger camera also interpolates from its own old position.
		for (Entity passenger : cart.getPassengers()) {
			cart.positionRider(passenger);
			passenger.setOldPosAndRot();
		}
	}

	private static boolean hasRail(Level level, BlockPos pos) {
		return FinishedChunks.isReady(level, pos) &&(BaseRailBlock.isRail(level, pos) || BaseRailBlock.isRail(level, pos.below()));
	}
}
