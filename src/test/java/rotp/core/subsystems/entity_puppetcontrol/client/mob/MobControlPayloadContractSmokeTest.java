package rotp.core.subsystems.entity_puppetcontrol.client.mob;

import rotp.core.subsystems.entity_puppetcontrol.SteeringKeys;
import rotp.core.subsystems.entity_puppetcontrol.mob.MobCommand;
import rotp.core.subsystems.entity_puppetcontrol.mob.MobMoveJudge;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class MobControlPayloadContractSmokeTest {
	private MobControlPayloadContractSmokeTest() {}

	public static void run() {
		SteeringKeys keys = new SteeringKeys(1.0F, -1.0F, true, false, true);
		ClMobControlMovementPacket legal =
				new ClMobControlMovementPacket(7, new Vec3(10.0D, 64.0D, -10.0D),
						30.0F, -45.0F, true, keys);
		check(!ClMobControlMovementPacket.Handler.isInvalid(legal),
				"legal controlled-mob position and rotation must be accepted");
		check(legal.onGround() && legal.keys().equals(keys),
				"the held keys and the ground must arrive as they were sent");
		check(!MobMoveJudge.isTooFast(4.0D, 4.0D, false),
				"normal controlled-mob movement must be accepted");
		check(!MobMoveJudge.isTooFast(16.0D, 100.0D, false) && !MobMoveJudge.isTooFast(100.0D, 100.0D, true),
				"movement exactly at the accepted threshold must remain valid");

		ClMobControlMovementPacket nonFinite =
				new ClMobControlMovementPacket(7, new Vec3(Double.NaN, 64.0D, 0.0D),
						0.0F, 0.0F, false, SteeringKeys.NONE);
		check(ClMobControlMovementPacket.Handler.isInvalid(nonFinite),
				"non-finite controlled-mob position must be rejected");
		ClMobControlMovementPacket outsideWorld =
				new ClMobControlMovementPacket(7, new Vec3(30_000_001.0D, 64.0D, 0.0D),
						0.0F, 0.0F, false, SteeringKeys.NONE);
		check(ClMobControlMovementPacket.Handler.isInvalid(outsideWorld),
				"controlled-mob position outside the world boundary must be rejected");
		check(MobMoveJudge.isTooFast(16.01D, 16.01D, false) && MobMoveJudge.isTooFast(100.01D, 100.01D, true),
				"controlled-mob teleport above the movement threshold must be rejected");
		check(MobMoveJudge.isTooFast(4.0D, 100.01D, false) && MobMoveJudge.isTooFast(4.0D, 100.01D, true),
				"small controlled-mob steps must not add up to a teleport within one tick");

		BlockHitResult target = BlockHitResult.miss(
				Vec3.ZERO, Direction.UP, BlockPos.ZERO);
		check(ClControlledMobCommandPacket.Handler.hasRequiredTarget(
				MobCommand.PRESS_LEFT, target),
				"legitimate controlled-mob primary action target must be accepted");
		check(!ClControlledMobCommandPacket.Handler.hasRequiredTarget(
				MobCommand.PRESS_LEFT, null),
				"controlled-mob primary action without a target must be rejected");
		check(ClControlledMobCommandPacket.Handler.hasRequiredTarget(
				MobCommand.RELEASE_LEFT, null),
				"targetless controlled-mob release command must remain valid");
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
