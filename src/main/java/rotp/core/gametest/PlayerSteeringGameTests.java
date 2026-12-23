package rotp.core.gametest;

import java.util.List;

import rotp.core.api.control.PlayerSteering;
import rotp.core.api.control.PlayerSteering.Aim;
import rotp.core.api.control.PlayerSteering.Claim;
import rotp.core.api.control.PlayerSteering.EndReason;
import rotp.core.api.control.PlayerSteering.Lease;
import rotp.core.api.control.PlayerSteering.Refusal;
import rotp.core.api.control.PlayerSteering.Wish;
import rotp.core.core.JojoMod;
import rotp.core.gametest.CreatureScene.TestPlayer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Another mind in a player's body: it walks and turns it, or only bends its way, and its player can get rid of it. */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PlayerSteeringGameTests {
	private static final ResourceLocation MIND = JojoMod.resLoc("test_mind");
	private static final ResourceLocation OTHER_MIND = JojoMod.resLoc("test_other_mind");
	private static final float SOUTH = 0.0F;
	private static final float EAST = -90.0F;

	private PlayerSteeringGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 120)
	public static void aMindWalksAndTurnsABodyUntilItsTimeIsUp(GameTestHelper helper) {
		CreatureScene ground = CreatureScene.open(helper, 415);
		TestPlayer body = ground.player("Steered", ground.at(0, 0));
		SteeredPlayerClient client = SteeredPlayerClient.of(body);
		Vec3 from = body.position();
		Lease lease = taken(helper, body, Claim.full(MIND, null, 30, 0, false, false));
		helper.assertTrue(PlayerSteering.take(body, Claim.full(OTHER_MIND, null, 30, 0, false, false)).refusal() == Refusal.STEERED,
				"Of two minds that want the whole body the first must keep it");
		helper.startSequence().thenExecuteFor(20, () -> {
			lease.steer(walk(EAST, 1.0F));
			client.tick();
		}).thenExecute(() -> {
			Vec3 way = body.position().subtract(from);
			helper.assertTrue(way.x > 2.0D && Math.abs(way.z) < 0.2D && Math.abs(body.getYRot() - EAST) < 1.0F,
					"The body must turn and walk east; it went " + way + " and looks to " + body.getYRot());
			helper.assertTrue(PlayerSteering.ticksSinceHeld(body) == 0 && !lease.isOver(), "The hold ended early: " + lease.endReason());
		}).thenWaitUntil(() -> helper.assertTrue(lease.isOver(), "The hold goes on")).thenExecute(() -> {
			helper.assertTrue(lease.endReason() == EndReason.TIME && !lease.steer(walk(EAST, 1.0F))
					&& PlayerSteering.view(body) == null && PlayerSteering.ticksSinceHeld(body) < 5,
					"After its time the body must be free; the hold ended by " + lease.endReason());
		}).thenSucceed();
	}

	@GameTest(template = "empty", timeoutTicks = 120)
	public static void aPullOnlyBendsTheWayThePlayerWalks(GameTestHelper helper) {
		CreatureScene ground = CreatureScene.open(helper, 416);
		TestPlayer body = ground.player("Pulled", ground.at(0, 0));
		SteeredPlayerClient client = SteeredPlayerClient.of(body);
		Vec3[] from = { body.position() };
		Lease pull = taken(helper, body, Claim.bending(MIND, null, 0.35F, false));
		helper.startSequence().thenExecuteFor(10, () -> {
			pull.steer(walk(EAST, 0.35F));
			client.tick();
		}).thenExecute(() -> {
			helper.assertTrue(body.position().distanceTo(from[0]) < 0.05D, "A player who stands still must not be walked; they went "
					+ body.position().subtract(from[0]));
			body.setYRot(SOUTH);
			client.hold(1.0F, 0.0F, false, false);
		}).thenExecuteFor(20, () -> {
			pull.steer(new Wish(Aim.direction(EAST, 0.0F), 0.0F, 0.0F, 1.0F, 0.0F, 0.35F, 0.0F, false, false, false));
			client.tick();
		}).thenExecute(() -> {
			Vec3 way = body.position().subtract(from[0]);
			helper.assertTrue(way.z > 1.5D && way.x > 0.3D && way.x < way.z,
					"A player who walks south must be drawn east by a third; they went " + way);
			taken(helper, body, Claim.full(OTHER_MIND, null, 30, 0, false, false));
			helper.assertTrue(pull.endReason() == EndReason.DISPLACED, "A mind that takes the whole body must push the pull aside; it is "
					+ pull.endReason());
		}).thenSucceed();
	}

	@GameTest(template = "empty", timeoutTicks = 160)
	public static void aPlayerWalksTheMindOutOfTheirBody(GameTestHelper helper) {
		CreatureScene ground = CreatureScene.open(helper, 417);
		TestPlayer body = ground.player("Struggler", ground.at(0, 0));
		SteeredPlayerClient client = SteeredPlayerClient.of(body);
		Lease lease = taken(helper, body, Claim.full(MIND, null, 100, 20, true, false));
		client.hold(-1.0F, 0.0F, false, false);
		helper.startSequence().thenExecuteFor(10, () -> {
			lease.steer(walk(SOUTH, 1.0F));
			client.tick();
		}).thenExecute(() -> {
			helper.assertTrue(!lease.isOver() && lease.struggleShare() > 0.3F && lease.struggleShare() < 0.7F
					&& body.getZ() > ground.at(0, 0).z + 1.0D,
					"Halfway through, the mind must still walk the body; the struggle is at " + lease.struggleShare());
		}).thenExecuteFor(15, () -> {
			lease.steer(walk(SOUTH, 1.0F));
			client.tick();
		}).thenExecute(() -> helper.assertTrue(lease.endReason() == EndReason.STRUGGLE && client.view() == null,
				"Walking against it for its whole measure must free the body; it is " + lease.endReason())).thenSucceed();
	}

	@GameTest(template = "empty", timeoutTicks = 160)
	public static void aMindWalksNobodyOffACliffOrIntoLava(GameTestHelper helper) {
		CreatureScene ground = CreatureScene.open(helper, 418);
		for (int x = -1; x <= 1; x++) {
			for (int z = 0; z <= 4; z++) {
				for (int y = 0; y < 5; y++) {
					ground.block(ground.blockAt(x - 6, z).above(y), Blocks.STONE.defaultBlockState());
				}
			}
			ground.block(ground.blockAt(x + 6, 5).below(), Blocks.LAVA.defaultBlockState());
		}
		TestPlayer high = ground.player("AtTheEdge", ground.at(-6, 1).add(0.0D, 5.0D, 0.0D));
		// at full health five blocks are no harm; on less than 18 food theirs does not come back
		high.setHealth(1.0F);
		high.getFoodData().setFoodLevel(17);
		TestPlayer hot = ground.player("AtTheLava", ground.at(6, 1));
		List<SteeredPlayerClient> clients = List.of(SteeredPlayerClient.of(high), SteeredPlayerClient.of(hot));
		List<Lease> leases = List.of(taken(helper, high, Claim.full(MIND, null, 100, 0, false, false)),
				taken(helper, hot, Claim.full(MIND, null, 100, 0, false, false)));
		helper.startSequence().thenExecuteFor(60, () -> {
			leases.forEach(lease -> lease.steer(new Wish(Aim.direction(SOUTH, 0.0F), 45.0F, 1.0F, 1.0F, 0.0F, 1.0F, 0.0F, true, false, true)));
			clients.forEach(SteeredPlayerClient::tick);
		}).thenExecute(() -> {
			double edge = ground.blockAt(0, 5).getZ();
			for (TestPlayer body : List.of(high, hot)) {
				helper.assertTrue(body.isAlive() && !body.isInLava() && body.getZ() > edge - 2.0D && body.getZ() < edge + 0.31D,
						body.getScoreboardName() + " must run up to the edge at " + edge + " and no further; they are at " + body.position());
			}
			helper.assertTrue(high.getY() > ground.at(0, 0).y + 4.9D, "The body went over the edge to " + high.position());
		}).thenSucceed();
	}

	@GameTest(template = "empty", timeoutTicks = 160)
	public static void aMindWalksNobodyDownOntoStalagmites(GameTestHelper helper) {
		CreatureScene ground = CreatureScene.open(helper, 431);
		for (int x = -1; x <= 1; x++) {
			for (int z = 0; z <= 2; z++) {
				for (int y = 0; y < 3; y++) {
					ground.block(ground.blockAt(x - 4, z).above(y), Blocks.STONE.defaultBlockState());
					ground.block(ground.blockAt(x + 4, z).above(y), Blocks.STONE.defaultBlockState());
				}
			}
			for (int z = 3; z <= 5; z++) {
				ground.block(ground.blockAt(x + 4, z), Blocks.POINTED_DRIPSTONE.defaultBlockState());
			}
		}
		TestPlayer overGrass = ground.player("OverGrass", ground.at(-4, 0).add(0.0D, 3.0D, 0.0D));
		TestPlayer overSpikes = ground.player("OverSpikes", ground.at(4, 0).add(0.0D, 3.0D, 0.0D));
		List<SteeredPlayerClient> clients = List.of(SteeredPlayerClient.of(overGrass), SteeredPlayerClient.of(overSpikes));
		List<Lease> leases = List.of(taken(helper, overGrass, Claim.full(MIND, null, 100, 0, false, false)),
				taken(helper, overSpikes, Claim.full(MIND, null, 100, 0, false, false)));
		helper.startSequence().thenExecuteFor(40, () -> {
			leases.forEach(lease -> lease.steer(walk(SOUTH, 1.0F)));
			clients.forEach(SteeredPlayerClient::tick);
		}).thenExecute(() -> {
			double edge = ground.blockAt(4, 3).getZ();
			helper.assertTrue(overGrass.getY() < ground.at(0, 0).y + 0.01D,
					"Three blocks down onto grass do no harm: the body must have gone; it is at " + overGrass.position());
			helper.assertTrue(overSpikes.getY() > ground.at(0, 0).y + 2.99D && overSpikes.getZ() > edge - 1.0D,
					"Above the stalagmites the body must stop at the edge at " + edge + "; it is at " + overSpikes.position());
		}).thenSucceed();
	}

	@GameTest(template = "empty", timeoutTicks = 60)
	public static void takenHandsDropAndSwapNothing(GameTestHelper helper) {
		CreatureScene ground = CreatureScene.open(helper, 419);
		TestPlayer body = ground.player("Handless", ground.at(0, 0));
		SteeredPlayerClient client = SteeredPlayerClient.of(body);
		ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
		body.getInventory().setItem(0, sword);
		Lease lease = taken(helper, body, Claim.full(MIND, null, 100, 0, true, false));
		lease.steer(walk(SOUTH, 1.0F));
		client.tick();
		press(body, Action.DROP_ALL_ITEMS);
		press(body, Action.SWAP_ITEM_WITH_OFFHAND);
		helper.assertTrue(body.getMainHandItem() == sword, "Their hands are taken, yet the sword is gone from them: "
				+ body.getInventory().items);
		lease.end();
		press(body, Action.SWAP_ITEM_WITH_OFFHAND);
		helper.assertTrue(body.getOffhandItem() == sword, "Free again, the player must have their hands back");
		helper.succeed();
	}

	private static void press(TestPlayer body, Action action) {
		body.connection.handlePlayerAction(new ServerboundPlayerActionPacket(action, BlockPos.ZERO, Direction.DOWN));
	}

	private static Wish walk(float yawDegrees, float share) {
		return new Wish(Aim.direction(yawDegrees, 0.0F), 45.0F, share, 1.0F, 0.0F, share, 0.0F, false, false, false);
	}

	private static Lease taken(GameTestHelper helper, TestPlayer body, Claim claim) {
		PlayerSteering.Grant grant = PlayerSteering.take(body, claim);
		helper.assertTrue(grant.lease() != null, "Fixture: the body was refused, " + grant.refusal());
		return grant.lease();
	}
}
