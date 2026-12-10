package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import io.netty.buffer.Unpooled;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.gametest.TimeFlowSyncedBodies.Arena;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.condition.AvailableAbilities.AbilityConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.entity_grab.LivingComponentGrab;
import rotp.core.subsystems.time.TimeFlowPlayerActions;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TimeFlowHorizontalMotionGameTests {
	private static final int WALK_RELEASE_TICK = 12;
	private static final Vec3 TWIN_OFFSET = new Vec3(0, 0, 12);
	private static final short GRAB_KEY = 1;
	private static final short THROW_KEY = 2;
	private static final int MAX_ACTION_TICKS = 60;

	private TimeFlowHorizontalMotionGameTests() {}

	private enum Course {
		WALK(24, false, 0.01),
		AIR_GLIDE(16, true, 0.005),
		SPRINT_JUMP(8, false, 0.035),
		KNOCKBACK(16, true, 0.005),
		EXPLOSION(16, true, 0.005),
		GRAB_THROW(16, true, 0.005);

		final int filmTicks;
		final boolean airborne;
		final double tolerance;

		Course(int filmTicks, boolean airborne, double tolerance) {
			this.filmTicks = filmTicks;
			this.airborne = airborne;
			this.tolerance = tolerance;
		}
	}

	@GameTest(template = "empty", batch = "time_flow_horizontal_motion", timeoutTicks = 200)
	public static void timeFlowHorizontalMotionFollowsFilmTicks(GameTestHelper helper) {
		try (Arena arena = new Arena(helper)) {
			arena.floor();
			for (Course course : Course.values()) {
				List<Vec3> vanilla = trajectory(helper, arena, course, 1.0F);
				helper.assertTrue(vanilla.getFirst().horizontalDistance() > 0.05,
						"Fixture: " + course + " did not start moving in vanilla");
				if (course == Course.WALK) {
					helper.assertTrue(horizontalGap(vanilla.get(WALK_RELEASE_TICK - 1), vanilla.get(WALK_RELEASE_TICK - 2)) > 0.15
							&& horizontalGap(vanilla.getLast(), vanilla.get(vanilla.size() - 2)) < 0.005,
							"Fixture: the walker did not accelerate and coast to a stop after release");
				}
				for (float rate : new float[] { 4.0F, 2.0F, 0.5F, 0.25F }) {
					List<Vec3> actual = trajectory(helper, arena, course, rate);
					int stride = Math.max(1, (int) rate);
					for (int index = 0; index < actual.size(); index++) {
						int filmTick = (index + 1) * stride;
						Vec3 expected = vanilla.get(filmTick - 1);
						Vec3 observed = actual.get(index);
						helper.assertTrue(horizontalGap(expected, observed) <= course.tolerance,
								course + " at x" + rate + " left the vanilla path at film tick " + filmTick
										+ ": expected " + expected + ", observed " + observed);
					}
				}
			}
		}
		helper.succeed();
	}

	private static List<Vec3> trajectory(GameTestHelper helper, Arena arena, Course course, float rate) {
		// The grab can launch downward. Keep both tracks above terrain for the full horizontal comparison.
		Vec3 start = arena.start().add(0, course.airborne ? 72 : 0, 0);
		List<Vec3> path = new ArrayList<>();
		try (TimeFlowSyncedBodies bodies = new TimeFlowSyncedBodies(helper, start)) {
			prepare(bodies.server, start, course.airborne);
			prepare(bodies.twin, start.add(TWIN_OFFSET), course.airborne);
			bodies.setRate(rate);
			// Spend four complete film ticks at rest, so both sides have their rate before input or impact.
			for (int wallTick = 0; wallTick < (int) (4 / rate); wallTick++) {
				tick(bodies);
			}
			helper.assertTrue(TimeFlowPlayerActions.motionRate(bodies.server) == rate
					&& TimeFlowPlayerActions.motionRate(bodies.twin) == rate,
					"Fixture: " + course + " did not sync its x" + rate + " motion rate before movement");
			startCourse(helper, bodies, course);
			Vec3 serverStart = bodies.server.position();
			Vec3 twinStart = bodies.twin.position();
			for (int wallTick = 0; wallTick < (int) (course.filmTicks / rate); wallTick++) {
				steer(bodies.server, course, wallTick * rate, wallTick == 0);
				steer(bodies.twin, course, wallTick * rate, wallTick == 0);
				tick(bodies);
				if (course == Course.SPRINT_JUMP && wallTick == 0) {
					helper.assertTrue(!bodies.server.onGround() && bodies.server.getY() > serverStart.y,
							"Fixture: the sprint jump did not take off at x" + rate);
				}
				Vec3 serverMoved = bodies.server.position().subtract(serverStart);
				Vec3 twinMoved = bodies.twin.position().subtract(twinStart);
				float filmTick = (wallTick + 1) * rate;
				// Vanilla's tracked motion packet quantizes each component to 1/8000 of a block per tick.
				helper.assertTrue(horizontalGap(serverMoved, twinMoved) <= 0.002,
						course + " at x" + rate + " diverged from the client body at film tick " + filmTick
								+ ": server " + serverMoved + ", client " + twinMoved);
				if (filmTick == (int) filmTick) {
					path.add(serverMoved);
				}
			}
		}
		return path;
	}

	private static void prepare(Player body, Vec3 start, boolean airborne) {
		body.moveTo(start.x, start.y, start.z, 12.0F, 0.0F);
		body.setNoGravity(airborne);
		body.setOnGround(!airborne);
		if (!airborne) {
			body.setDeltaMovement(0, -0.08, 0);
		}
	}

	private static void steer(Player body, Course course, float filmTick, boolean firstStep) {
		body.zza = course == Course.SPRINT_JUMP || course == Course.WALK && filmTick < WALK_RELEASE_TICK ? 1.0F : 0.0F;
		body.setJumping(course == Course.SPRINT_JUMP && firstStep);
	}

	private static void tick(TimeFlowSyncedBodies bodies) {
		bodies.tickServer();
		bodies.deliver(bodies.drain());
		bodies.twin.tick();
	}

	private static void startCourse(GameTestHelper helper, TimeFlowSyncedBodies bodies, Course course) {
		switch (course) {
			case WALK -> {}
			case SPRINT_JUMP -> {
				bodies.server.setSprinting(true);
				bodies.twin.setSprinting(true);
			}
			case AIR_GLIDE -> {
				Vec3 drift = new Vec3(0.35, 0, -0.475);
				bodies.server.setDeltaMovement(drift);
				bodies.twin.setDeltaMovement(drift);
			}
			case KNOCKBACK -> {
				bodies.server.knockback(0.8, -3, 4);
				// A bare knockback skips the damage path that marks a player's velocity for self-sync.
				bodies.server.hurtMarked = true;
				deliverTrackedMotion(helper, bodies);
			}
			case EXPLOSION -> explode(helper, bodies);
			case GRAB_THROW -> {
				grabAndThrow(helper, bodies);
				// This test starts at release. Put the twin at its release point in the parallel course.
				bodies.twin.setPos(bodies.server.position().add(TWIN_OFFSET));
				deliverTrackedMotion(helper, bodies);
			}
		}
	}

	private static void deliverTrackedMotion(GameTestHelper helper, TimeFlowSyncedBodies bodies) {
		// Watchers get the tracker's broadcast, and the affected player gets a packet on its own connection.
		new ServerEntity(bodies.level, bodies.server, 1, true, packet -> {}).sendChanges();
		List<Packet<?>> packets = bodies.drain();
		bodies.deliver(packets);
		for (Packet<?> packet : packets) {
			if (packet instanceof ClientboundSetEntityMotionPacket motion && motion.getId() == bodies.server.getId()) {
				FriendlyByteBuf wire = new FriendlyByteBuf(Unpooled.buffer());
				try {
					ClientboundSetEntityMotionPacket.STREAM_CODEC.encode(wire, motion);
					ClientboundSetEntityMotionPacket received = ClientboundSetEntityMotionPacket.STREAM_CODEC.decode(wire);
					bodies.twin.lerpMotion(received.getXa(), received.getYa(), received.getZa());
					return;
				}
				finally {
					wire.release();
				}
			}
		}
		helper.fail("Fixture: the entity tracker did not send the player its own velocity");
	}

	private static void explode(GameTestHelper helper, TimeFlowSyncedBodies bodies) {
		ServerPlayer target = bodies.server;
		Vec3 center = target.position().add(-1.5, target.getEyeHeight() - 0.25, -1.75);
		bodies.level.explode(null, center.x, center.y, center.z, 2.0F, Level.ExplosionInteraction.NONE);
		for (Packet<?> packet : bodies.drain()) {
			if (packet instanceof ClientboundExplodePacket blast) {
				RegistryFriendlyByteBuf wire = new RegistryFriendlyByteBuf(Unpooled.buffer(), bodies.level.registryAccess());
				try {
					ClientboundExplodePacket.STREAM_CODEC.encode(wire, blast);
					ClientboundExplodePacket received = ClientboundExplodePacket.STREAM_CODEC.decode(wire);
					Vec3 before = bodies.twin.getDeltaMovement();
					// ClientPacketListenerTimeFlowImpulseMixin, as the client applies the packet's push.
					bodies.twin.setDeltaMovement(TimeFlowPlayerActions.motionWithImpulse(bodies.twin, before, before.add(
							received.getKnockbackX(), received.getKnockbackY(), received.getKnockbackZ())));
					return;
				}
				finally {
					wire.release();
				}
			}
		}
		helper.fail("Fixture: the vanilla explosion did not send the player a blast packet");
	}

	private static void grabAndThrow(GameTestHelper helper, TimeFlowSyncedBodies bodies) {
		ServerPlayer target = bodies.server;
		FakePlayer user = new FakePlayer(bodies.level, new GameProfile(UUID.randomUUID(), "tf-thrower"));
		Vec3 standStart = target.position().add(0.8, 0, -1.65);
		user.moveTo(standStart.x, standStart.y, standStart.z);
		user.setNoGravity(true);
		user.lookAt(EntityAnchorArgument.Anchor.EYES, target.getBoundingBox().getCenter());
		StandType type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("star_platinum"));
		StandPower power = PowerClass.STAND.attachGet(user);
		try {
			helper.assertTrue(bodies.level.addFreshEntity(user), "Fixture: could not add Star Platinum's user");
			helper.assertTrue(type != null && StandPowerTransitions.insert(power, new StandInstance(type)).status()
					== StandPowerTransitions.Status.APPLIED, "Fixture: could not grant Star Platinum");
			power.setResolveLevel(4);
			helper.assertTrue(type.summon(user, power), "Fixture: could not summon Star Platinum");
			power.getCurTypeData()._lockedAbilities.remove("grab_throw");
			power.setStamina(power.getMaxStamina());
			StandEntity stand = power.getSummonedStandEntity();
			helper.assertTrue(stand != null, "Fixture: no summoned Star Platinum");
			stand.summonLockTicks = 0;
			stand.moveTo(standStart.x, standStart.y, standStart.z);
			stand.lookAt(EntityAnchorArgument.Anchor.EYES, target.getBoundingBox().getCenter());
			stand.setYHeadRot(stand.getYRot());
			stand.setYBodyRot(stand.getYRot());
			LivingComponentAction action = LivingComponentAction.getComponent(stand);
			LivingComponentGrab grip = stand.getData(ModDataAttachmentTypes.LIVING_GRAB.get());
			press(helper, power, "grab", InputMethod.CLICK, GRAB_KEY);
			AbilityInput.keyRelease(GRAB_KEY, user);
			for (int tick = 0; tick < MAX_ACTION_TICKS && action.getAction() != null; tick++) {
				action.tick();
			}
			helper.assertTrue(action.getAction() == null && grip.getGrabbedEntity() == target
					&& LivingComponentGrab.getEntityGrabbing(target) == stand,
					"Fixture: Star Platinum's grab key did not grab the Survival player");
			target.getData(ModDataAttachmentTypes.LIVING_GRAB.get()).setGrabbedPos();

			power.tick(); // The second key sees the available moves after the grab.
			press(helper, power, "grab_throw", InputMethod.HOLD, THROW_KEY);
			EntityActionInstance throwing = action.getAction();
			helper.assertTrue(throwing != null && throwing.getPhase() == ActionPhase.BUTTON_CHARGE,
					"Fixture: the throw key did not start charging");
			for (int tick = 0; tick < MAX_ACTION_TICKS && throwing.getPhase() == ActionPhase.BUTTON_CHARGE; tick++) {
				action.tick();
			}
			helper.assertTrue(throwing.getPhase() == ActionPhase.WINDUP, "Fixture: the held throw did not reach windup");
			AbilityInput.keyRelease(THROW_KEY, user);
			for (int tick = 0; tick < MAX_ACTION_TICKS && grip.getGrabbedEntity() != null; tick++) {
				action.tick();
			}
			helper.assertTrue(grip.getGrabbedEntity() == null && LivingComponentGrab.getEntityGrabbing(target) == null
					&& target.hurtMarked && target.getDeltaMovement().horizontalDistance() > 1.0,
					"Fixture: releasing the throw key did not launch the player");
		}
		finally {
			try {
				if (type != null && power.isSummoned()) {
					type.forceUnsummon(user, power);
				}
			}
			finally {
				user.discard();
			}
		}
	}

	private static void press(GameTestHelper helper, StandPower power, String name, InputMethod method, short key) {
		Ability base = power.getAbility(name);
		helper.assertTrue(base != null, "Fixture: Star Platinum is missing " + name);
		AbilityConditionCheck ready = power.updateAvailableMoves().getContextVariationContainer(base);
		helper.assertTrue(AbilityInput.withConditionCheck(ready, power.getUser(), method),
				"Fixture: Star Platinum could not use " + name);
		BufferingState pressed = BufferingState.clickCanBuffer();
		AbilityInput.keyPress(key, ready.ability, power.getUser(), null, method, 0, pressed, base.getAbilityId());
		helper.assertTrue(pressed.isActionSuccess && !pressed.shouldBuffer,
				"Fixture: pressing " + name + " did not start it");
	}

	private static double horizontalGap(Vec3 first, Vec3 second) {
		return Math.hypot(first.x - second.x, first.z - second.z);
	}
}
