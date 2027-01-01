package rotp.core.gametest;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import rotp.core.core.JojoMod;
import rotp.core.util.functions.MathUtil;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.hamon.ModHamonSkills;
import rotp.core.impl.powers.hamon.abilities.HamonSendoWaveKickAbility;
import rotp.core.impl.powers.hamon.entity.HamonSendoOverdriveEntity;
import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SendoWaveKickLifecycleGameTests {

	private SendoWaveKickLifecycleGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 80)
	public static void airborneKickKeepsSameActionBeyondTenTicks(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, "SendoAirborne")) {
			EntityActionInstance action = f.start();
			int id = action.id;
			long generation = action.networkGeneration();
			var animation = action.getEntityAnim();
			action.onKeyRelease(f.user);
			f.tick(60);
			helper.assertTrue(!f.user.onGround(), "Airborne fixture unexpectedly landed");
			helper.assertTrue(f.component.getAction() == action && !action.isOver()
					&& action.getPhase() == ActionPhase.PERFORM
					&& action.id == id && action.networkGeneration() == generation,
					"Airborne click action ended or restarted after its nominal ten-tick phase");
			helper.assertTrue(animation != null && action.getEntityAnim() == animation,
					"Sustained kick lost its action animation identifier");
			helper.succeed();
		}
	}

	@GameTest(template = "empty", timeoutTicks = 80)
	public static void landingEndsSustainedKick(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, "SendoLanding")) {
			EntityActionInstance action = f.start();
			f.tick(20);
			f.assertPerforming(action);
			f.user.setOnGround(true);
			f.tick(1);
			f.assertEnded(action, "Landing");
			helper.succeed();
		}
	}

	/**
	 * A real player's client leaps only once the action has reached it, and every tick until then the server's own tick of
	 * the player finds them on the ground: the kick ended there, before the leap, and struck nobody on its way (R778).
	 */
	@GameTest(template = "empty", timeoutTicks = 80)
	public static void theKickWaitsForTheLeapOfItsUsersClient(GameTestHelper helper) {
		assertKickWaitsForTheLeap(helper, 0, 4);
		helper.succeed();
	}

	/** On a slow line the leap is back later than the kick's usual length. */
	@GameTest(template = "empty", timeoutTicks = 80)
	public static void theKickWaitsForTheLeapOnASlowLine(GameTestHelper helper) {
		assertKickWaitsForTheLeap(helper, 600, 15);
		helper.succeed();
	}

	/** The latency is the client's own to stretch, by late answers to the keep-alive packets. */
	@GameTest(template = "empty", timeoutTicks = 80)
	public static void theKickWaitsNoLongerForAClientThatAnswersLate(GameTestHelper helper) {
		assertKickWaitsForTheLeap(helper, 15000, 45);
		helper.succeed();
	}

	private static void assertKickWaitsForTheLeap(GameTestHelper helper, int latencyMillis, int ticksUntilTheLeap) {
		LeapJumpFlagGameTests.floor(helper);
		ServerPlayer user = LeapJumpFlagGameTests.player(helper, "SendoRealPlayer", new BlockPos(2, 2, 0), packet -> {});
		Cow target = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(2, 2, 4));
		LivingComponentAction component = LivingComponentAction.getComponent(user);
		try {
			setLatency(user, latencyMillis);
			PlayerPower power = PowerClass.PLAYER_POWER.attachGet(user);
			power.setPowerType(ModPlayerPowers.HAMON.get());
			HamonData hamon = PlayerPower.getPowerData(user, ModPlayerPowers.HAMON).orElseThrow();
			helper.assertTrue(hamon.learnSkill(ModHamonSkills.SENDO_WAVE_KICK.get()), "Could not grant kick skill");
			hamon.setBreathStability(hamon.getMaxBreathStability());
			hamon.setEnergy(hamon.getMaxEnergy());
			for (int tick = 0; tick < 5 && !user.onGround(); tick++) {
				user.connection.tick();
			}
			HamonSendoWaveKickAbility ability = (HamonSendoWaveKickAbility) power.getAbility("sendo_wave_kick");
			helper.assertTrue(ability.checkSpecificConditions(power).isPositive(), "Kick fixture cannot start");
			Vec3 from = user.position();

			EntityActionInstance action = ability.initActionOnAbilityUse(helper.getLevel(), user, user, null);
			component.setAction(action, user, SyncType.NO_SYNC);
			for (int tick = 0; tick < ticksUntilTheLeap; tick++) {
				serverTick(user, component);
				helper.assertTrue(user.onGround(), "Fixture: the server does not see the user on the ground before the leap arrives");
				helper.assertTrue(component.getAction() == action && action.getPhase() == ActionPhase.PERFORM,
						"The kick ended in tick " + tick + ", before its user's client could leap");
			}
			float health = target.getHealth();
			double[] height = { 0.31D, 0.53D, 0.67D, 0.73D, 0.70D, 0.60D, 0.42D, 0.16D };
			for (int step = 0; step < height.length; step++) {
				clientMoves(user, from.add(0.0D, height[step], 0.35D * (step + 1)), false);
				serverTick(user, component);
				helper.assertTrue(component.getAction() == action && action.getPhase() == ActionPhase.PERFORM,
						"The kick ended in flight, at step " + step);
			}
			helper.assertTrue(target.getHealth() < health, "The kick struck nobody on its way");
			clientMoves(user, from.add(0.0D, 0.0D, 3.0D), true);
			serverTick(user, component);
			helper.assertTrue(action.isOver() && component.getAction() == null, "Landing did not end the kick");

			hamon.setEnergy(hamon.getMaxEnergy());
			HamonFormGameTests.raise(user);
			helper.assertTrue(HamonData.formOf(user).kickLandingWaves() > 0, "Fixture: the raised user's landing sends no wave");
			EntityActionInstance held = ability.initActionOnAbilityUse(helper.getLevel(), user, user, null);
			component.setAction(held, user, SyncType.NO_SYNC);
			for (int tick = 0; tick < 20 + Math.min(40, 2 * latencyMillis / 50); tick++) {
				serverTick(user, component);
			}
			helper.assertTrue(held.isOver(), "A kick whose leap never arrives goes on for ever");
			helper.assertTrue(helper.getLevel().getEntitiesOfClass(HamonSendoOverdriveEntity.class, user.getBoundingBox().inflate(4.0D)).isEmpty(),
					"A kick that never left the ground sent a landing wave");
		}
		finally {
			component.setAction(null, SyncType.NO_SYNC);
			helper.getLevel().getEntitiesOfClass(HamonSendoOverdriveEntity.class, user.getBoundingBox().inflate(4.0D))
					.forEach(HamonSendoOverdriveEntity::discard);
			target.discard();
			user.discard();
		}
	}

	// what the keep-alive packets would have told by then
	private static void setLatency(ServerPlayer user, int millis) {
		try {
			Field latency = ServerCommonPacketListenerImpl.class.getDeclaredField("latency");
			latency.setAccessible(true);
			latency.setInt(user.connection, millis);
		}
		catch (ReflectiveOperationException e) {
			throw new IllegalStateException("ServerCommonPacketListenerImpl.latency is not reachable", e);
		}
	}

	// as the server does it: the level's tick with the actions first, then the connection's with the player's own
	private static void serverTick(ServerPlayer user, LivingComponentAction component) {
		user.tickCount++;
		component.tick();
		user.connection.tick();
	}

	private static void clientMoves(ServerPlayer user, Vec3 to, boolean onGround) {
		user.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(to.x, to.y, to.z, onGround));
	}

	@GameTest(template = "empty", timeoutTicks = 80)
	public static void waterEndsSustainedKick(GameTestHelper helper) {
		assertFluidEndsKick(helper, Blocks.WATER.defaultBlockState(), "SendoWater");
	}

	@GameTest(template = "empty", timeoutTicks = 80)
	public static void lavaEndsSustainedKick(GameTestHelper helper) {
		assertFluidEndsKick(helper, Blocks.LAVA.defaultBlockState(), "SendoLava");
	}

	@GameTest(template = "empty", timeoutTicks = 80)
	public static void explicitStopAndRemovalEndSustainedKick(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, "SendoAbort")) {
			EntityActionInstance action = f.start();
			f.tick(20);
			f.assertPerforming(action);
			f.user.fallDistance = 5.0F;
			action.forceStop();
			f.tick(1);
			f.assertEnded(action, "Explicit stop");
			assertClose(helper, f.user.fallDistance, 0.0F, "Stopped kick did not clear fall distance");

			f.refillAndGround();
			EntityActionInstance removed = f.start();
			f.tick(20);
			f.assertPerforming(removed);
			f.user.fallDistance = 5.0F;
			f.component.setAction(null, SyncType.NO_SYNC);
			f.tick(1);
			f.assertEnded(removed, "External removal");
			assertClose(helper, f.user.fallDistance, 0.0F, "Removed kick did not clear fall distance");

			f.refillAndGround();
			EntityActionInstance recovering = f.start();
			f.tick(20);
			f.assertPerforming(recovering);
			recovering.startRecovery();
			f.tick(1);
			f.assertEnded(recovering, "Explicit recovery");
			helper.succeed();
		}
	}

	@GameTest(template = "empty", timeoutTicks = 80)
	public static void deadUserEndsSustainedKick(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, "SendoDeath")) {
			EntityActionInstance action = f.start();
			f.tick(20);
			f.assertPerforming(action);
			f.user.setHealth(0.0F);
			f.tick(1);
			f.assertEnded(action, "User death");
			helper.succeed();
		}
	}

	@GameTest(template = "empty", timeoutTicks = 80)
	public static void kickRequiresGroundAndAvailableHamon(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, "SendoConditions")) {
			helper.assertTrue(f.ability.checkSpecificConditions(f.power).isPositive(),
					"Grounded funded kick was rejected");
			f.user.setOnGround(false);
			helper.assertTrue(!f.ability.checkSpecificConditions(f.power).isPositive(),
					"Kick accepted an airborne start");
			f.user.setOnGround(true);
			f.hamon.setBreathStability(0.0F);
			f.hamon.setEnergy(0.0F);
			helper.assertTrue(!f.ability.checkSpecificConditions(f.power).isPositive(),
					"Kick accepted a start without energy or breath reserve");
			EntityActionInstance unpaid = f.ability.initActionOnAbilityUse(
					helper.getLevel(), f.user, f.user, null);
			f.component.setAction(unpaid, f.user, SyncType.NO_SYNC);
			f.tick(1);
			f.assertEnded(unpaid, "Failed initial payment");
			helper.assertTrue(f.user.onGround(), "Failed initial payment launched the user");
			helper.succeed();
		}
	}

	@GameTest(template = "empty", timeoutTicks = 80)
	public static void sustainedKickPaysOnceAndHitsEachTargetOnce(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, "SendoSingleHit")) {
			Cow target = EntityType.COW.create(helper.getLevel());
			helper.assertTrue(target != null, "Could not create kick target");
			try {
				Vec3 targetPos = f.user.position().add(0.0D, 0.0D, 0.6D);
				target.setPos(targetPos.x, targetPos.y, targetPos.z);
				target.setNoAi(true);
				target.setNoGravity(true);
				helper.assertTrue(helper.getLevel().addFreshEntity(target), "Could not add kick target");
				float energy = f.hamon.getEnergy();
				float stability = f.hamon.getBreathStability();
				float health = target.getHealth();
				EntityActionInstance action = f.start();
				f.tick(1);
				helper.assertTrue(target.getHealth() < health, "Initial kick did not damage its target");
				float hitHealth = target.getHealth();
				assertClose(helper, f.hamon.getEnergy(), energy - 1000.0F,
						"Initial kick did not consume exactly 1000 energy");
				for (int tick = 0; tick < 40; tick++) {
					// Reset immunity and position so neither can conceal a repeated hit.
					target.invulnerableTime = 0;
					target.setDeltaMovement(Vec3.ZERO);
					target.setPos(targetPos.x, targetPos.y, targetPos.z);
					f.tick(1);
					assertClose(helper, target.getHealth(), hitHealth, "Sustained kick damaged the same target again");
				}
				f.assertPerforming(action);
				assertClose(helper, f.hamon.getEnergy(), energy - 1000.0F, "Sustained kick charged energy again");
				assertClose(helper, f.hamon.getBreathStability(), stability, "Sustained kick charged breath reserve");
				helper.succeed();
			}
			finally {
				target.discard();
			}
		}
	}

	/**
	 * 1.16 HamonSendoWaveKick (:146-152) picks the side of the knockback from user.yBodyRot. The vanilla tick leaves
	 * the body of a standing player up to 50 degrees behind its look yaw, and 1.16 did not turn it in the action tick.
	 */
	@GameTest(template = "empty", timeoutTicks = 80)
	public static void kickSideKnockbackFollowsBodyYawNotLookYaw(GameTestHelper helper) {
		assertSideKnockback(helper, 0.0F, "SendoSideAligned");
		assertSideKnockback(helper, 45.0F, "SendoSideLateLook");
		helper.succeed();
	}

	private static void assertSideKnockback(GameTestHelper helper, float lookYaw, String name) {
		try (Fixture f = new Fixture(helper, name)) {
			Cow target = EntityType.COW.create(helper.getLevel());
			helper.assertTrue(target != null, "Could not create kick target");
			List<double[]> sidePushes = new ArrayList<>();
			Consumer<LivingKnockBackEvent> listener = event -> {
				if (event.getEntity() == target && event.getOriginalStrength() == 0.75F) {
					sidePushes.add(new double[] { event.getOriginalRatioX(), event.getOriginalRatioZ() });
				}
			};
			NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, true, LivingKnockBackEvent.class, listener);
			try {
				// 22 degrees to the left of the body, between the body yaw 0 and the look yaw 45
				Vec3 toTarget = new Vec3(-0.45D, 0.0D, 1.11D);
				Vec3 targetPos = f.user.position().add(toTarget);
				target.setPos(targetPos.x, targetPos.y, targetPos.z);
				target.setNoAi(true);
				target.setNoGravity(true);
				helper.assertTrue(helper.getLevel().addFreshEntity(target), "Could not add kick target");
				f.user.setYRot(lookYaw);
				f.user.setYHeadRot(lookYaw);
				f.user.yBodyRot = 0.0F;
				float bodyYaw = f.user.yBodyRot;
				f.start();
				f.tick(1);
				String state = "look yaw " + lookYaw + ", body yaw " + bodyYaw;
				helper.assertTrue(sidePushes.size() == 1, "Fixture: the kick pushes its target sideways once (" + state + "), got "
						+ sidePushes.size());
				float bearing = MathUtil.yRotDegFromVec(toTarget);
				boolean leftOfBody = Mth.wrapDegrees(bodyYaw - bearing) < 0.0F;
				boolean leftOfLook = Mth.wrapDegrees(lookYaw - bearing) < 0.0F;
				helper.assertTrue((lookYaw == bodyYaw) == (leftOfBody == leftOfLook),
						"Fixture: the target stands between the body yaw and the look yaw only when they differ (" + state + ")");
				float knockbackYaw = (float) Mth.atan2(sidePushes.get(0)[0], -sidePushes.get(0)[1]) * MathUtil.RAD_TO_DEG;
				// +60..90 for "left", -60..-90 otherwise
				float side = Mth.wrapDegrees(knockbackYaw - (float) -Mth.atan2(toTarget.x, toTarget.z) * MathUtil.RAD_TO_DEG);
				helper.assertTrue(Math.abs(side) >= 59.9F && Math.abs(side) <= 90.1F,
						"Fixture: the side knockback angle is 60..90 degrees, got " + side);
				helper.assertTrue((side > 0.0F) == leftOfBody,
						"Sendo Wave Kick knocks its target to the side it is on relative to the user's body yaw (1.16.5), but the"
								+ " side angle was " + side + " with " + state + ", target bearing " + bearing);
			}
			finally {
				NeoForge.EVENT_BUS.unregister(listener);
				target.discard();
			}
		}
	}

	private static void assertFluidEndsKick(GameTestHelper helper, BlockState fluid, String name) {
		try (Fixture f = new Fixture(helper, name)) {
			EntityActionInstance action = f.start();
			f.tick(20);
			f.assertPerforming(action);
			BlockPos pos = f.user.blockPosition();
			BlockState original = helper.getLevel().getBlockState(pos);
			try {
				helper.getLevel().setBlockAndUpdate(pos, fluid);
				helper.assertTrue(!helper.getLevel().getFluidState(pos).isEmpty(), "Fluid fixture is dry");
				f.tick(1);
				f.assertEnded(action, name);
			}
			finally {
				helper.getLevel().setBlockAndUpdate(pos, original);
			}
			helper.succeed();
		}
	}

	private static void assertClose(GameTestHelper helper, float actual, float expected, String message) {
		helper.assertTrue(Math.abs(actual - expected) < 0.0001F,
				message + ": expected=" + expected + ", actual=" + actual);
	}

	private static final class Fixture implements AutoCloseable {
		private final GameTestHelper helper;
		private final Player user;
		private final PlayerPower power;
		private final HamonData hamon;
		private final HamonSendoWaveKickAbility ability;
		private final LivingComponentAction component;

		private Fixture(GameTestHelper helper, String name) {
			this.helper = helper;
			user = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), name));
			Vec3 origin = Vec3.atCenterOf(helper.absolutePos(new BlockPos(2, 3, 2)));
			user.setPos(origin.x, origin.y, origin.z);
			user.setYRot(0.0F);
			user.getAbilities().instabuild = false;
			user.getAbilities().flying = false;
			user.setNoGravity(true);
			helper.assertTrue(helper.getLevel().addFreshEntity(user), "Could not add kick test player");
			power = PowerClass.PLAYER_POWER.attachGet(user);
			power.setPowerType(ModPlayerPowers.HAMON.get());
			hamon = PlayerPower.getPowerData(user, ModPlayerPowers.HAMON).orElseThrow();
			helper.assertTrue(hamon.learnSkill(ModHamonSkills.SENDO_WAVE_KICK.get()), "Could not grant kick skill");
			Ability found = power.getAbility("sendo_wave_kick");
			helper.assertTrue(found instanceof HamonSendoWaveKickAbility, "Missing registered kick ability");
			ability = (HamonSendoWaveKickAbility) found;
			component = LivingComponentAction.getComponent(user);
			refillAndGround();
		}

		private void refillAndGround() {
			hamon.setBreathStability(hamon.getMaxBreathStability());
			hamon.setEnergy(hamon.getMaxEnergy());
			helper.assertTrue(hamon.getEnergy() >= 1000.0F, "Kick fixture lacks full initial energy");
			user.setOnGround(true);
		}

		private EntityActionInstance start() {
			helper.assertTrue(ability.checkSpecificConditions(power).isPositive(), "Kick fixture cannot start");
			EntityActionInstance action = ability.initActionOnAbilityUse(helper.getLevel(), user, user, null);
			component.setAction(action, user, SyncType.NO_SYNC);
			return action;
		}

		private void tick(int count) {
			// Drive the real action lifecycle without entity physics or passive Hamon regeneration.
			for (int tick = 0; tick < count; tick++) {
				user.tickCount++;
				component.tick();
			}
		}

		private void assertPerforming(EntityActionInstance action) {
			helper.assertTrue(component.getAction() == action && action.getPhase() == ActionPhase.PERFORM,
					"Kick ended before the termination condition was applied");
		}

		private void assertEnded(EntityActionInstance action, String cause) {
			helper.assertTrue(action.isOver() && component.getAction() == null, cause + " did not clear the kick");
		}

		@Override
		public void close() {
			component.setAction(null, SyncType.NO_SYNC);
			user.discard();
		}
	}
}
