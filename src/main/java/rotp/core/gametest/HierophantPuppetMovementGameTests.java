package rotp.core.gametest;

import rotp.core.core.JojoMod;
import rotp.core.network.s2c.TrDirectEntityPosPacket;
import rotp.core.subsystems.entity_puppetcontrol.SteeringKeys;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** A puppet moves as its kind does and where its guide wants it to, and never through a wall. */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HierophantPuppetMovementGameTests {
	private static final SteeringKeys FORWARD = new SteeringKeys(1.0F, 0.0F, false, false, false);
	private static final float SOUTH = 0.0F;

	private HierophantPuppetMovementGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 200)
	public static void aWalkerGoesWhereItsGuideLooksAndStandsWithoutAKey(GameTestHelper helper) {
		PuppetScene scene = new PuppetScene(helper, 410);
		Mob cow = scene.ground.mob(EntityType.COW, scene.ground.at(0, 3), true);
		scene.steer(cow).thenExecute(() -> scene.client.look(SOUTH, 0.0F)).thenExecuteFor(15, () -> scene.client.tick())
				.thenExecute(() -> {
					helper.assertTrue(scene.client.way().horizontalDistance() < 0.05D,
							"With no key held the cow must stand; it went " + scene.client.way());
					scene.client.hold(FORWARD);
				}).thenExecuteFor(30, () -> scene.client.tick()).thenExecute(() -> {
					Vec3 way = scene.client.way();
					helper.assertTrue(way.z > 2.0D && Math.abs(way.x) < 0.1D, "The cow must walk south; it went " + way);
					scene.client.assertObeyed();
				}).thenSucceed();
	}

	@GameTest(template = "empty", timeoutTicks = 200)
	public static void aFlyerGoesUpAlongTheLookAndHangsThere(GameTestHelper helper) {
		PuppetScene scene = new PuppetScene(helper, 411);
		Mob ghast = scene.ground.mob(EntityType.GHAST, scene.ground.at(0, 6).add(0.0D, 1.0D, 0.0D), true);
		scene.steer(ghast).thenExecute(() -> {
			scene.client.look(SOUTH, -45.0F);
			scene.client.hold(FORWARD);
		}).thenExecuteFor(20, () -> scene.client.tick()).thenExecute(() -> {
			Vec3 way = scene.client.way();
			helper.assertTrue(way.y > 1.0D && way.z > 1.0D, "The ghast must fly up and south; it went " + way);
			scene.client.hold(SteeringKeys.NONE);
		}).thenExecuteFor(40, () -> scene.client.tick()).thenExecute(() -> {
			helper.assertTrue(scene.client.way().y > -0.1D && ghast.getDeltaMovement().length() < 0.02D,
					"Without a key the ghast must come to rest in the air; it went " + scene.client.way() + " and still moves "
							+ ghast.getDeltaMovement());
			scene.client.assertObeyed();
		}).thenSucceed();
	}

	@GameTest(template = "empty", timeoutTicks = 200)
	public static void aSwimmerGoesUpAlongTheLookInWater(GameTestHelper helper) {
		PuppetScene scene = new PuppetScene(helper, 412);
		Mob cod = scene.ground.mob(EntityType.COD, scene.ground.at(0, 4), true);
		// the glass comes after Hierophant Green went in: behind it the cod would be out of its reach
		scene.goInto(cod).thenExecute(() -> {
			fillTank(scene);
			cod.moveTo(scene.ground.at(0, 4));
			scene.client = scene.new Client(cod);
		}).thenExecute(() -> {
			scene.client.look(SOUTH, -30.0F);
			scene.client.hold(FORWARD);
		}).thenExecuteFor(20, () -> scene.client.tick()).thenExecute(() -> {
			Vec3 way = scene.client.way();
			helper.assertTrue(way.y > 0.5D && way.z > 1.0D && cod.isInWater(), "The cod must swim up and south; it went " + way);
			scene.client.assertObeyed();
		}).thenSucceed();
	}

	@GameTest(template = "empty", timeoutTicks = 200)
	public static void aSlimeLeapsWhereItsGuideLooks(GameTestHelper helper) {
		PuppetScene scene = new PuppetScene(helper, 413);
		Slime slime = scene.ground.mob(EntityType.SLIME, scene.ground.at(0, 3), true);
		slime.setSize(2, true);
		double[] highest = new double[1];
		scene.steer(slime).thenExecute(() -> {
			scene.client.look(SOUTH, 0.0F);
			scene.client.hold(FORWARD);
		}).thenExecuteFor(40, () -> {
			scene.client.tick();
			highest[0] = Math.max(highest[0], scene.client.way().y);
		}).thenExecute(() -> {
			helper.assertTrue(scene.client.way().z > 2.0D && highest[0] > 0.5D,
					"The slime must leap south; it went " + scene.client.way() + ", at most " + highest[0] + " up");
			scene.client.assertObeyed();
		}).thenSucceed();
	}

	@GameTest(template = "empty", timeoutTicks = 200)
	public static void aWallHoldsAPuppet(GameTestHelper helper) {
		PuppetScene scene = new PuppetScene(helper, 414);
		for (int x = -4; x <= 4; x++) {
			for (int y = 0; y <= 3; y++) {
				scene.ground.block(scene.ground.blockAt(x, 7).above(y), Blocks.STONE.defaultBlockState());
			}
		}
		Mob cow = scene.ground.mob(EntityType.COW, scene.ground.at(0, 4), true);
		double wall = scene.ground.blockAt(0, 7).getZ();
		scene.steer(cow).thenExecute(() -> {
			scene.client.look(SOUTH, 0.0F);
			scene.client.hold(FORWARD);
		}).thenExecuteFor(50, () -> scene.client.tick()).thenExecute(() -> {
			helper.assertTrue(Math.abs(cow.getBoundingBox().maxZ - wall) < 0.01D,
					"The cow must stand at the wall at " + wall + "; it reaches to " + cow.getBoundingBox().maxZ);
			scene.client.assertObeyed();
			notTaken(scene, cow, new Vec3(0.0D, 0.0D, 3.0D), "through the wall");
			notTaken(scene, cow, new Vec3(-9.0D, 0.0D, 0.0D), "of nine blocks at once");
		}).thenSucceed();
	}

	private static void notTaken(PuppetScene scene, Mob body, Vec3 step, String what) {
		Vec3 before = body.position();
		scene.user.sent.clear();
		scene.client.report(before.add(step), true);
		scene.helper.assertTrue(body.position().equals(before)
				&& scene.user.sent(TrDirectEntityPosPacket.class).stream().anyMatch(told -> told.pos().equals(before)),
				"A step " + what + " must not be taken, and the client told so; the body went from " + before + " to "
						+ body.position() + ", told " + scene.user.sent(TrDirectEntityPosPacket.class));
	}

	private static void fillTank(PuppetScene scene) {
		BlockState glass = Blocks.GLASS.defaultBlockState();
		BlockState water = Blocks.WATER.defaultBlockState();
		for (BlockState filling : new BlockState[] { glass, water }) {
			for (int x = -2; x <= 2; x++) {
				for (int z = 2; z <= 12; z++) {
					boolean isWall = Math.abs(x) == 2 || z == 2 || z == 12;
					if (isWall == (filling == glass)) {
						BlockPos foot = scene.ground.blockAt(x, z);
						for (int y = 0; y <= 4; y++) {
							scene.ground.block(foot.above(y), filling);
						}
					}
				}
			}
		}
	}
}
