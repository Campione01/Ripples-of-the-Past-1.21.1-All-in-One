package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.api.entity.SteeredMotion;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.core.JojoMod;
import rotp.core.gametest.HierophantGrappleMotionRateGameTests.MovingShield;
import rotp.core.network.s2c.MotionImpulsePayload;
import rotp.core.subsystems.movement_input_sync.ReceivedPushes;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** What somebody else's power adds to a player each tick leaves them the steps they make themselves. */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MotionImpulseGameTests {
	private static final Vec3 OWN_STEPS = new Vec3(0.05, 0.0, -0.2);
	private static final Vec3 PULL = new Vec3(0.0, 0.0, 0.02);
	private static final double EPSILON = 1.0E-6;
	private static final double GROUND_FRICTION = 0.6 * 0.91;
	private static final int FLOOR_BLOCKS = 8;

	private MotionImpulseGameTests() {}

	@GameTest(template = "empty")
	public static void aPullIsAddedToThePlayersOwnStepsByTheirClient(GameTestHelper helper) {
		List<Packet<?>> sent = new ArrayList<>();
		ServerPlayer player = add(helper, "Pulled", sent);
		try {
			helper.assertTrue(SteeredMotion.push(null, player, PULL, 2), "The pull was refused");
			helper.assertTrue(!player.hurtMarked && sent.stream().noneMatch(ClientboundSetEntityMotionPacket.class::isInstance),
					"The server sends the pulled player a motion in place of their steps");
			MotionImpulsePayload told = received(helper, sent);

			onTheirClient(helper, player, OWN_STEPS, told);
			assertMotion(helper, player, OWN_STEPS.add(PULL), "steps against the pull");
			Vec3 fast = new Vec3(0.0, 0.0, 3.0);
			onTheirClient(helper, player, fast, told);
			assertMotion(helper, player, fast, "a flight faster than the pull may make anybody");
			onTheirClient(helper, player, new Vec3(0.0, 0.0, 1.99), told);
			assertMotion(helper, player, new Vec3(0.0, 0.0, 2.0), "a flight just below that speed");
		}
		finally {
			player.discard();
		}
		helper.succeed();
	}

	/** On the ground a push of p a tick is worth p / (1 - friction) of every step, on top of the steps themselves. */
	@GameTest(template = "empty")
	public static void whoeverWalksAgainstAPullLosesOnlyThePull(GameTestHelper helper) {
		List<Packet<?>> sent = new ArrayList<>();
		ServerPlayer player = add(helper, "Walker", sent);
		BlockPos floor = player.blockPosition().below();
		try {
			for (int z = 0; z < FLOOR_BLOCKS; z++) {
				helper.getLevel().setBlockAndUpdate(floor.south(z), Blocks.STONE.defaultBlockState());
			}
			double free = stepWhileWalking(helper, floor, null);
			SteeredMotion.push(null, player, PULL.reverse(), 2);
			double pulled = stepWhileWalking(helper, floor, received(helper, sent));
			helper.assertTrue(free > 0.2, "Fixture: the player walks " + free + " blocks a tick");
			helper.assertTrue(Math.abs(free - PULL.z / (1 - GROUND_FRICTION) - pulled) < 1.0E-3,
					"Walking " + free + " a tick, against a pull of " + PULL.z + " a tick the player walks " + pulled);
		}
		finally {
			for (int z = 0; z < FLOOR_BLOCKS; z++) {
				helper.getLevel().setBlockAndUpdate(floor.south(z), Blocks.AIR.defaultBlockState());
			}
			player.discard();
		}
		helper.succeed();
	}

	/** The length of a player's step on their own client once it is even, with the push of a new server tick in each. */
	private static double stepWhileWalking(GameTestHelper helper, BlockPos floor, @Nullable MotionImpulsePayload push) {
		// a server player cannot move in a client's level
		Player own = new Player(helper.getLevel(), BlockPos.ZERO, 0.0F, new GameProfile(UUID.randomUUID(), "own-player")) {
			@Override public boolean isSpectator() { return false; }
			@Override public boolean isCreative() { return false; }
			@Override public boolean isControlledByLocalInstance() { return true; }
		};
		own.setPos(Vec3.atBottomCenterOf(floor.above()));
		double[] step = new double[1];
		new GameTestClientLevel(helper.getLevel()).play(() -> {
			own.setSpeed(0.1F);
			for (int tick = 0; tick < 25; tick++) {
				if (push != null) {
					ReceivedPushes.receive(own, ofTick(push, tick));
				}
				own.setOnGround(true);
				double before = own.getZ();
				ReceivedPushes.putIntoEffect(own);
				own.travel(new Vec3(0, 0, 1));
				step[0] = own.getZ() - before;
			}
		}, own);
		return step[0];
	}

	@GameTest(template = "empty")
	public static void aStalledLineDoesNotThrowThePlayer(GameTestHelper helper) {
		List<Packet<?>> sent = new ArrayList<>();
		ServerPlayer player = add(helper, "Stalled", sent);
		try {
			SteeredMotion.push(null, player, PULL, Double.POSITIVE_INFINITY);
			MotionImpulsePayload told = received(helper, sent);
			player.setDeltaMovement(Vec3.ZERO);
			new GameTestClientLevel(helper.getLevel()).play(() -> {
				for (int tick = 0; tick < 20; tick++) {
					// two pullers in each of the server's ticks
					ReceivedPushes.receive(player, ofTick(told, tick));
					ReceivedPushes.receive(player, ofTick(told, tick));
				}
				for (int tick = 1; tick <= 5; tick++) {
					ReceivedPushes.putIntoEffect(player);
					assertMotion(helper, player, PULL.scale(2 * Math.min(tick, 3)), "a second of pulls that came at once, tick " + tick);
				}
			}, player);
		}
		finally {
			player.discard();
		}
		helper.succeed();
	}

	private static MotionImpulsePayload ofTick(MotionImpulsePayload push, int serverTick) {
		return new MotionImpulsePayload(serverTick, push.x(), push.y(), push.z(), push.maxSpeed());
	}

	@GameTest(template = "empty")
	public static void whoeverIsProofIsSentNoPull(GameTestHelper helper) {
		List<Packet<?>> sent = new ArrayList<>();
		ServerPlayer player = add(helper, "PullProof", sent);
		var shield = new MovingShield(player);
		try (var registration = PowerEffectImmunity.register(JojoMod.resLoc("gametest_impulse_proof"), 100, shield)) {
			PowerEffectImmunity.protect(player);
			player.setDeltaMovement(OWN_STEPS);
			helper.assertTrue(!SteeredMotion.push(null, player, PULL, 2) && sent.isEmpty() && shield.answers == 0,
					"The proof player is sent " + sent + " and their protection answered " + shield.answers + " times");
			assertMotion(helper, player, OWN_STEPS, "the proof player's steps");
		}
		finally {
			PowerEffectImmunity.unprotect(player);
			player.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void aMotionPutInPlaceIsSentAtOnceAndWhole(GameTestHelper helper) {
		List<Packet<?>> sent = new ArrayList<>();
		ServerPlayer player = add(helper, "Dasher", sent);
		try {
			Vec3 dash = new Vec3(1.5, 0.25, 0.0);
			SteeredMotion.replace(player, dash);
			helper.assertTrue(sent.size() == 1 && sent.getFirst() instanceof ClientboundSetEntityMotionPacket motion
							&& motion.getId() == player.getId()
							&& new Vec3(motion.getXa(), motion.getYa(), motion.getZa()).distanceTo(dash) < 1.0E-3,
					"The dash of " + dash + " was sent as " + sent);
			helper.assertTrue(!player.hurtMarked, "The dash is sent a second time, cut by the server's own tick");
		}
		finally {
			player.discard();
		}
		helper.succeed();
	}

	private static ServerPlayer add(GameTestHelper helper, String name, List<Packet<?>> sent) {
		ServerPlayer player = GameTestPlayers.addServerPlayer(helper, name,
				Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 8, 1))), sent::add);
		player.hurtMarked = false;
		sent.clear();
		return player;
	}

	/** The one impulse sent, read back from its bytes. */
	private static MotionImpulsePayload received(GameTestHelper helper, List<Packet<?>> sent) {
		List<MotionImpulsePayload> impulses = sent.stream()
				.filter(ClientboundCustomPayloadPacket.class::isInstance)
				.map(packet -> ((ClientboundCustomPayloadPacket) packet).payload())
				.filter(MotionImpulsePayload.class::isInstance).map(MotionImpulsePayload.class::cast).toList();
		helper.assertTrue(impulses.size() == 1, "The pulled player was sent " + impulses);
		ByteBuf wire = Unpooled.buffer();
		try {
			MotionImpulsePayload.STREAM_CODEC.encode(wire, impulses.getFirst());
			return MotionImpulsePayload.STREAM_CODEC.decode(wire);
		}
		finally {
			wire.release();
		}
	}

	private static void onTheirClient(GameTestHelper helper, ServerPlayer player, Vec3 own, MotionImpulsePayload told) {
		player.setDeltaMovement(own);
		new GameTestClientLevel(helper.getLevel()).play(() -> {
			ReceivedPushes.receive(player, told);
			ReceivedPushes.putIntoEffect(player);
		}, player);
	}

	private static void assertMotion(GameTestHelper helper, ServerPlayer player, Vec3 expected, String what) {
		helper.assertTrue(player.getDeltaMovement().distanceTo(expected) < EPSILON,
				"Of " + what + " came " + player.getDeltaMovement() + ", not " + expected);
	}
}
