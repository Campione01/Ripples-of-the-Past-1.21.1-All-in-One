package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;

import rotp.core.api.entity.SteeredMotion;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.core.JojoMod;
import rotp.core.gametest.HierophantGrappleMotionRateGameTests.MovingShield;
import rotp.core.network.s2c.MotionImpulsePayload;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerPlayer;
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
		new GameTestClientLevel(helper.getLevel()).play(() -> SteeredMotion.addTo(player,
				new Vec3(told.x(), told.y(), told.z()), told.maxSpeed()), player);
	}

	private static void assertMotion(GameTestHelper helper, ServerPlayer player, Vec3 expected, String what) {
		helper.assertTrue(player.getDeltaMovement().distanceTo(expected) < EPSILON,
				"Of " + what + " came " + player.getDeltaMovement() + ", not " + expected);
	}
}
