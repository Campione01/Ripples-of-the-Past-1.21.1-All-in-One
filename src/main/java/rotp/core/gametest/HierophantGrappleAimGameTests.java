package rotp.core.gametest;

import rotp.core.core.JojoMod;
import rotp.core.gametest.HierophantGrappleMotionRateGameTests.Scene;
import rotp.core.impl.stands.hierophant.HGGrappleEntity;

import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The string starts at the Stand's hand, more than a block beside its user, and flies to what the user's crosshair meets. 1.16
 * flew beside the crosshair's line, past a single block under it.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HierophantGrappleAimGameTests {
	private static final int MAX_FLIGHT_TICKS = 12;
	/** Above whatever the neighbouring plots build. */
	private static final double HEIGHT = 40.0;

	private HierophantGrappleAimGameTests() {}

	@GameTest(template = "empty", batch = "hierophant_grapple_aim")
	public static void oneBlockStraightAboveIsHit(GameTestHelper helper) {
		assertHit(helper, new BlockPos(0, 20, 0));
	}

	@GameTest(template = "empty", batch = "hierophant_grapple_aim")
	public static void oneBlockAtEyeLevelIsHit(GameTestHelper helper) {
		assertHit(helper, new BlockPos(0, 0, 20));
	}

	@GameTest(template = "empty", batch = "hierophant_grapple_aim")
	public static void oneBlockOnASlantIsHit(GameTestHelper helper) {
		assertHit(helper, new BlockPos(0, 14, 14));
	}

	/** The variation that catches a being: a pig is less than half a block to each side, the hand more than one beside. */
	@GameTest(template = "empty", batch = "hierophant_grapple_aim")
	public static void theBeingUnderTheCrosshairIsCaught(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			HGGrappleEntity grapple = scene.start("grapple_entity");
			Vec3 middle = Vec3.atCenterOf(lookAt(scene, new BlockPos(0, 0, 10)));
			Pig pig = EntityType.PIG.create(scene.level);
			helper.assertTrue(pig != null, "Fixture: no pig");
			pig.setNoAi(true);
			pig.setNoGravity(true);
			pig.setPos(middle.subtract(0.0, pig.getBbHeight() / 2, 0.0));
			helper.assertTrue(scene.level.addFreshEntity(pig), "Fixture: could not add the pig");
			try {
				for (int tick = 0; tick < MAX_FLIGHT_TICKS && grapple.isAlive() && !grapple.isAttachedToAnEntity(); tick++) {
					scene.level.tickNonPassenger(grapple);
				}
				helper.assertTrue(grapple.getEntityAttachedTo() == pig,
						"The string missed the pig under the crosshair at " + middle + ", " + describe(grapple));
			}
			finally {
				pig.discard();
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "hierophant_grapple_aim")
	public static void whatStandsInTheStringsWayStopsIt(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			HGGrappleEntity grapple = scene.start("grapple");
			BlockPos target = lookAt(scene, new BlockPos(0, 0, 20));
			BlockPos between = null;
			try {
				scene.level.setBlockAndUpdate(target, Blocks.STONE.defaultBlockState());
				scene.level.tickNonPassenger(grapple);
				// near the hand, where the string is still beside the crosshair's line
				Vec3 tip = grapple.position();
				between = BlockPos.containing(tip.add(tip.subtract(grapple.getOriginPoint(1.0F)).normalize().scale(2.0)));
				helper.assertTrue(!scene.level.getBlockState(target).isAir() && between.getX() != target.getX(),
						"Fixture: the block at " + between + " is not beside the crosshair's line to " + target);
				scene.level.setBlockAndUpdate(between, Blocks.STONE.defaultBlockState());
				fly(scene, grapple);
				helper.assertTrue(grapple.isAttachedToBlock() && grapple.getBlockPosAttachedTo().equals(between),
						"The string passed the block at " + between + " in its way, " + describe(grapple));
			}
			finally {
				scene.level.setBlockAndUpdate(target, Blocks.AIR.defaultBlockState());
				if (between != null) {
					scene.level.setBlockAndUpdate(between, Blocks.AIR.defaultBlockState());
				}
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "hierophant_grapple_aim")
	public static void withNothingUnderTheCrosshairItFliesAlongTheLook(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			HGGrappleEntity grapple = scene.start("grapple");
			lookAt(scene, new BlockPos(0, 0, 20));
			scene.level.tickNonPassenger(grapple);
			Vec3 first = grapple.position();
			scene.level.tickNonPassenger(grapple);
			Vec3 flown = grapple.position().subtract(first).normalize();
			helper.assertTrue(flown.distanceTo(scene.user.getLookAngle()) < 1.0E-4,
					"The string flies along " + flown + ", its user looks along " + scene.user.getLookAngle());
		}
		helper.succeed();
	}

	private static void assertHit(GameTestHelper helper, BlockPos away) {
		try (Scene scene = new Scene(helper)) {
			HGGrappleEntity grapple = scene.start("grapple");
			BlockPos target = lookAt(scene, away);
			try {
				scene.level.setBlockAndUpdate(target, Blocks.STONE.defaultBlockState());
				fly(scene, grapple);
				helper.assertTrue(grapple.isAttachedToBlock() && grapple.getBlockPosAttachedTo().equals(target),
						"The string missed the block at " + target + " under the crosshair, " + describe(grapple));
			}
			finally {
				scene.level.setBlockAndUpdate(target, Blocks.AIR.defaultBlockState());
			}
		}
		helper.succeed();
	}

	/** Puts the Stand at its place beside the user, who looks at the middle of the block that far from their eyes. */
	private static BlockPos lookAt(Scene scene, BlockPos away) {
		Vec3 at = scene.user.position().add(0.0, HEIGHT, 0.0);
		scene.user.setPos(at);
		BlockPos target = BlockPos.containing(scene.user.getEyePosition()).offset(away);
		scene.level.getChunkAt(target);
		scene.user.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(target));
		scene.user.yRotO = scene.user.getYRot();
		scene.user.xRotO = scene.user.getXRot();
		scene.stand.setYRot(scene.user.getYRot());
		scene.stand.setXRot(scene.user.getXRot());
		scene.stand.yRotO = scene.stand.getYRot();
		scene.stand.xRotO = scene.stand.getXRot();
		scene.stand.updatePosition(scene.user);
		return target;
	}

	private static void fly(Scene scene, HGGrappleEntity grapple) {
		for (int tick = 0; tick < MAX_FLIGHT_TICKS && grapple.isAlive() && !grapple.isAttachedToBlock(); tick++) {
			scene.level.tickNonPassenger(grapple);
		}
	}

	private static String describe(HGGrappleEntity grapple) {
		return grapple.isAttachedToBlock() ? "it holds " + grapple.getBlockPosAttachedTo()
				: "it is at " + grapple.position() + ", alive " + grapple.isAlive();
	}
}
