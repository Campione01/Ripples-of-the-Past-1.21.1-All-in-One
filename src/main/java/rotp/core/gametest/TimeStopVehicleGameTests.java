package rotp.core.gametest;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PoweredRailBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.JojoModConfig;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.customobjects.RoadRollerEntity;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.input.AbilityInput.InputEventType;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.timestop.TimeStopState;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TimeStopVehicleGameTests {
	private static int nextStopId = -7_790_000;

	private TimeStopVehicleGameTests() {}

	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void roadRollerFallsOnlyWithAnUpdatingFirstRiderAndPinsOnDismount(GameTestHelper helper) {
		RoadRollerEntity roller = makeRoller(helper, true);
		LivingEntity frozenRider = EntityType.ZOMBIE.create(helper.getLevel());
		LivingEntity movingRider = EntityType.ZOMBIE.create(helper.getLevel());
		ModConfigSpec.ConfigValue<Object> setting = vehicleSetting();
		Object previous = useDefault(setting);
		TimeStopState state = state(helper);
		int stop = nextStopId--;
		try {
			placeAt(frozenRider, roller.position());
			placeAt(movingRider, roller.position());
			allowTimeStopMovement(movingRider);
			roller.setOwner(movingRider);
			start(helper, stop, roller, -1);
			Vec3 initial = roller.position();
			int initialAge = roller.tickCount;
			tick(helper, roller);
			helper.assertTrue(roller.position().equals(initial), "An absent owner-rider woke the Road Roller");

			helper.assertTrue(frozenRider.startRiding(roller, true) && movingRider.startRiding(roller, true)
					&& roller.getFirstPassenger() == frozenRider, "Fixture: frozen rider must sit in front");
			tick(helper, roller);
			helper.assertTrue(roller.position().equals(initial), "A mobile second rider woke the Road Roller");

			frozenRider.stopRiding();
			tick(helper, roller);
			Vec3 falling = roller.position();
			helper.assertTrue(falling.y < initial.y, "The Road Roller did not fall with a mobile first rider");
			helper.assertTrue(roller.tickCount == initialAge, "The donor's rider exception advanced the roller's age");

			movingRider.stopRiding();
			tick(helper, roller);
			helper.assertTrue(roller.position().equals(falling), "Dismount failed to pin the Road Roller at its fall position");
			state.removeInstance(stop);
			tick(helper, roller);
			helper.assertTrue(roller.getY() < falling.y && roller.tickCount == initialAge + 1,
					"The dismounted roller did not continue falling and aging when time resumed");
		}
		finally {
			state.removeInstance(stop);
			roller.discard();
			frozenRider.discard();
			movingRider.discard();
			if (setting != null) setting.set(previous);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void roadRollerTrackingSnapshotAndDismountReachTheClientTickRule(GameTestHelper helper) {
		RoadRollerEntity roller = makeRoller(helper, true);
		RoadRollerEntity receiver = makeRoller(helper, false);
		LivingEntity rider = EntityType.ZOMBIE.create(helper.getLevel());
		ModConfigSpec.ConfigValue<Object> setting = vehicleSetting();
		Object previous = useDefault(setting);
		TimeStopState state = state(helper);
		int stop = nextStopId--;
		try {
			placeAt(rider, roller.position());
			allowTimeStopMovement(rider);
			helper.assertTrue(rider.startRiding(roller, true), "Fixture: a mobile first rider must sit on the roller");
			TimeStopState.putClientInstance(helper.getLevel(), new TimeStopState.Instance(stop, 200, 200,
					new ChunkPos(receiver.blockPosition()), 2, -1, "vehicle_sync_gametest"));
			helper.assertTrue(TimeStopState.shouldFreezeClientEntity(receiver), "Fixture: the still-unknown roller must be frozen");
			start(helper, stop, roller, -1);
			var initialValues = roller.getEntityData().getNonDefaultValues();
			helper.assertTrue(initialValues != null, "The stop opener did not publish the ridden roller's movement data");
			receiver.getEntityData().assignValues(initialValues);
			helper.assertFalse(TimeStopState.shouldFreezeClientEntity(receiver),
					"The tracking snapshot could not wake a client roller before its rider became available");
			roller.getEntityData().packDirty();

			rider.stopRiding();
			var dismountValues = roller.getEntityData().packDirty();
			helper.assertTrue(dismountValues != null, "Dismount did not mark the roller's movement data dirty");
			receiver.getEntityData().assignValues(dismountValues);
			helper.assertTrue(TimeStopState.shouldFreezeClientEntity(receiver), "Dismount did not re-freeze the client roller");
		}
		finally {
			state.removeInstance(stop);
			TimeStopState.removeClientInstance(stop);
			roller.discard();
			receiver.discard();
			rider.discard();
			if (setting != null) setting.set(previous);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void controlledMountsAreOptInAndBoundToTheirDirectTimeStopDriver(GameTestHelper helper) {
		ModConfigSpec.ConfigValue<Object> setting = vehicleSetting();
		helper.assertTrue(setting != null && setting.getDefault() instanceof Enum<?>, "Missing Time Stop.ownerVehicleMode enum");
		Enum<?> defaultMode = (Enum<?>) setting.getDefault();
		helper.assertTrue(defaultMode.name().equals("DONOR_SPECIALS"), "DONOR_SPECIALS must be the default");
		Object previous = setting.get();
		Player caster = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		Player creative = GameTestPlayers.makeServerMockPlayer(helper, GameType.CREATIVE);
		RoadRollerEntity roller = makeRoller(helper, true);
		Boat boat = EntityType.BOAT.create(helper.getLevel());
		TimeStopState state = state(helper);
		int stop = nextStopId--;
		try {
			placeAt(boat, roller.position());
			placeAt(caster, roller.position());
			placeAt(creative, roller.position());
			allowTimeStopMovement(caster);
			start(helper, stop, roller, caster.getId());
			TimeStopState.putClientInstance(helper.getLevel(), new TimeStopState.Instance(stop, 200, 200,
					new ChunkPos(roller.blockPosition()), 2, caster.getId(), "vehicle_sync_gametest"));
			TimeStopState.putClientMovementGrant(helper.getLevel(), caster.getId(), List.of());
			helper.assertTrue(caster.startRiding(roller, true), "Fixture: caster could not mount the roller");
			setModeAndSync(helper, setting, defaultMode, "LEGACY_FROZEN");
			helper.assertTrue(state.shouldFreeze(roller), "LEGACY_FROZEN woke a ridden Road Roller");
			setModeAndSync(helper, setting, defaultMode, "DONOR_SPECIALS");
			helper.assertFalse(state.shouldFreeze(roller), "DONOR_SPECIALS froze the ridden Road Roller");

			caster.stopRiding();
			helper.assertTrue(caster.startRiding(boat, true) && boat.getControllingPassenger() == caster,
					"Fixture: caster must be the boat driver");
			helper.assertTrue(state.interruptTickEarly(boat) && TimeStopState.shouldFreezeClientEntity(boat),
					"DONOR_SPECIALS woke an ordinary boat");
			setModeAndSync(helper, setting, defaultMode, "CONTROLLED_MOUNTS");
			helper.assertFalse(state.interruptTickEarly(boat), "CONTROLLED_MOUNTS froze the caster's controlled boat");
			helper.assertFalse(TimeStopState.shouldFreezeClientEntity(boat), "The opt-in boat mode did not reach the client");

			Vec3 controlledPosition = boat.position().add(0.5, 0, 0);
			boat.setPos(controlledPosition);
			caster.stopRiding();
			helper.assertTrue(state.interruptTickEarly(boat) && boat.position().equals(controlledPosition),
					"Dismount restored the boat's old anchor instead of pinning its controlled position");
			helper.assertTrue(creative.startRiding(boat, true) && boat.getControllingPassenger() == creative,
					"Fixture: Creative guest must be the boat driver");
			helper.assertTrue(caster.startRiding(boat, true) && boat.getControllingPassenger() == creative,
					"Fixture: caster must be a passenger without the controls");
			helper.assertTrue(state.shouldFreeze(boat) && TimeStopState.shouldFreezeClientEntity(boat),
					"A Creative guest or non-controlling caster moved the boat");
			caster.stopRiding();
			creative.stopRiding();
			helper.assertTrue(state.shouldFreeze(boat), "An unattended boat stayed mobile");
		}
		finally {
			state.removeInstance(stop);
			TimeStopState.removeClientInstance(stop);
			TimeStopState.putClientMovementGrant(helper.getLevel(), caster.getId(), null);
			roller.discard();
			boat.discard();
			caster.discard();
			creative.discard();
			setting.set(previous);
			JojoModConfig.resetSyncedConfig();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void whoMayMoveTicksOnAHeldMountAndGetsOff(GameTestHelper helper) {
		ModConfigSpec.ConfigValue<Object> setting = vehicleSetting();
		Object previous = useDefault(setting);
		try {
			for (EntityType<?> mountType : List.of(EntityType.BOAT, EntityType.MINECART, EntityType.HORSE)) {
				assertMoverOnHeldMount(helper, mountType);
			}
		}
		finally {
			if (setting != null) setting.set(previous);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP_MOVING_CART)
	public static void aMovingCartWaitsForTimeToResumeWhenItsRiderGetsOff(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 469);
		ModConfigSpec.ConfigValue<Object> setting = vehicleSetting();
		Object previous = useDefault(setting);
		scene.onClose(() -> setting.set(previous));
		for (int z = -1; z <= 2; z++) {
			BlockPos rail = scene.blockAt(0, z);
			scene.block(rail.below(), Blocks.REDSTONE_BLOCK.defaultBlockState());
			scene.block(rail, Blocks.POWERED_RAIL.defaultBlockState().setValue(PoweredRailBlock.POWERED, true));
		}
		Vec3 at = scene.at(0, 0).add(0, 0.0625, 0);
		var cart = scene.entity(EntityType.MINECART, at);
		ServerPlayer caster = GameTestPlayers.addServerPlayer(helper, "CartRider", at, packet -> {});
		int stop = caster.getId();
		scene.onClose(() -> state(helper).removeInstance(stop));
		scene.onClose(() -> GameTestPlayers.discardAfterFailedSetup(caster));
		StandPower power = PowerClass.STAND.attachGet(caster);
		StandType star = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("star_platinum"));
		helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(star)).applied(), "Fixture: no Star Platinum");
		power.skipProgression();
		helper.assertTrue(power.getAbility("time_stop").isAbilityUnlocked(power), "Fixture: time stop is locked");
		helper.assertTrue(caster.startRiding(cart, true), "Fixture: could not board the cart");
		cart.setDeltaMovement(0, 0, 0.6);
		tick(helper, cart);
		Vec3 stopped = cart.position();
		Vec3 speed = cart.getDeltaMovement();
		helper.assertTrue(Math.abs(stopped.z - at.z - 0.4) < 1.0E-6, "Fixture: the ridden cart did not reach rail speed");
		allowTimeStopMovement(caster);
		start(helper, stop, cart, caster.getId());
		GameTestClientPackets.press(caster, (short) 88, power.getAbility("punch"), InputEventType.PRESS_CLICK);
		GameTestClientPackets.release(caster, (short) 88);
		var stand = power.getSummonedStandEntity();
		helper.assertTrue(stand != null && stand.getCurStandAction() != null && stand.getCurStandAction().ability == power.getAbility("punch"),
				"Fixture: no punch from the cart");
		helper.startSequence().thenIdle(3).thenExecute(() -> {
			helper.assertTrue(state(helper).shouldFreeze(cart) && caster.getVehicle() == cart, "Fixture: no stop with the rider aboard");
			helper.assertTrue(cart.position().equals(stopped), "The ridden cart moved from " + stopped + " to " + cart.position());
			caster.connection.handlePlayerInput(new ServerboundPlayerInputPacket(0, 0, false, true));
		}).thenWaitUntil(() -> helper.assertFalse(caster.isPassenger(), "Sneaking did not get the rider off the cart"))
				.thenExecute(() -> {
					helper.assertTrue(state(helper).shouldFreeze(cart), "The stop ended during dismount");
					helper.assertTrue(cart.position().equals(stopped), "Dismount moved the cart from " + stopped + " to " + cart.position());
				}).thenIdle(1).thenExecute(() -> {
					helper.assertTrue(cart.position().equals(stopped), "The empty cart moved to " + cart.position() + " in the stop");
					helper.assertTrue(cart.getDeltaMovement().equals(speed), "Dismount changed the cart's waiting motion");
					state(helper).removeInstance(stop);
					tick(helper, cart);
					helper.assertTrue(Math.abs(cart.getZ() - stopped.z - 0.4) < 1.0E-6, "The cart did not resume at rail speed");
				}).thenSucceed();
	}

	private static void assertMoverOnHeldMount(GameTestHelper helper, EntityType<?> mountType) {
		Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 6, 2)));
		TimeStopState state = state(helper);
		int stop = nextStopId--;
		List<Entity> scene = new ArrayList<>();
		String on = " on a held " + EntityType.getKey(mountType).getPath();
		try {
			Entity mount = mountType.create(helper.getLevel());
			ServerPlayer caster = GameTestPlayers.addServerPlayer(helper, "StopRider", at, packet -> {});
			scene.add(caster);
			Zombie held = EntityType.ZOMBIE.create(helper.getLevel());
			Zombie upper = EntityType.ZOMBIE.create(helper.getLevel());
			for (Entity entity : List.of(mount, held, upper)) {
				placeAt(entity, at);
				scene.add(entity);
				helper.assertTrue(helper.getLevel().addFreshEntity(entity), "Fixture: could not add " + entity);
			}
			StandPower power = PowerClass.STAND.attachGet(caster);
			StandType star = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("star_platinum"));
			helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(star)).status()
					== StandPowerTransitions.Status.APPLIED, "Fixture: could not grant Star Platinum");
			helper.assertTrue(caster.startRiding(mount, true) && held.startRiding(mount, true) && upper.startRiding(held, true),
					"Fixture: could not seat the riders" + on);
			mount.positionRider(caster);
			mount.positionRider(held);
			held.positionRider(upper);
			if (mount instanceof Boat boat) {
				setTurn(boat, 5.0F);
			}
			allowTimeStopMovement(caster);
			allowTimeStopMovement(upper);
			start(helper, stop, mount, caster.getId());
			helper.assertTrue(state.shouldFreeze(mount) && state.shouldFreeze(held) && !state.shouldFreeze(caster)
					&& !state.shouldFreeze(upper), "Fixture: the stop holds the wrong ones" + on);

			power.restoreAbilityCooldown("punch", 100);
			Vec3 mountAt = mount.position();
			Vec3 casterAt = caster.position();
			Vec3 heldAt = held.position();
			float casterYaw = caster.getYRot();
			int mountAge = mount.tickCount;
			int casterAge = caster.tickCount;
			int heldAge = held.tickCount;
			int upperAge = upper.tickCount;
			for (int i = 0; i < 3; i++) {
				tick(helper, mount);
			}
			helper.assertTrue(power.getAbilityCooldown("punch") == 97, "The power of one who may move stood still" + on
					+ ": cooldown " + power.getAbilityCooldown("punch"));
			helper.assertTrue(caster.tickCount > casterAge && upper.tickCount == upperAge + 3,
					"Riders who may move did not tick" + on + ": " + (caster.tickCount - casterAge) + ", " + (upper.tickCount - upperAge));
			helper.assertTrue(caster.getVehicle() == mount && caster.position().equals(casterAt) && caster.getYRot() == casterYaw,
					"The rider who may move did not sit still" + on + ": " + caster.position() + ", yaw " + caster.getYRot());
			assertHeld(helper, mount, mountAt, mountAge, held, heldAt, heldAge, on);

			caster.connection.handlePlayerInput(new ServerboundPlayerInputPacket(0, 0, false, true));
			tick(helper, mount);
			helper.assertFalse(caster.isPassenger(), "Sneaking did not get the rider off" + on);
			assertHeld(helper, mount, mountAt, mountAge, held, heldAt, heldAge, on);
		}
		finally {
			state.removeInstance(stop);
			scene.forEach(Entity::discard);
		}
	}

	private static void assertHeld(GameTestHelper helper, Entity mount, Vec3 mountAt, int mountAge, Entity rider, Vec3 riderAt,
			int riderAge, String on) {
		helper.assertTrue(mount.position().equals(mountAt) && mount.tickCount == mountAge, "The stop let the mount go" + on);
		helper.assertTrue(rider.getVehicle() == mount && rider.position().equals(riderAt) && rider.tickCount == riderAge,
				"The stop let the held rider go" + on);
	}

	private static void setTurn(Boat boat, float degreesPerTick) {
		try {
			Field turn = Boat.class.getDeclaredField("deltaRotation");
			turn.setAccessible(true);
			turn.setFloat(boat, degreesPerTick);
		}
		catch (ReflectiveOperationException error) {
			throw new AssertionError("Could not turn the boat", error);
		}
	}

	private static ModConfigSpec.ConfigValue<Object> vehicleSetting() {
		return JojoModConfig.COMMON_SPEC.getValues().get(List.of("Stand settings", "Time Stop", "ownerVehicleMode"));
	}

	private static Object useDefault(ModConfigSpec.ConfigValue<Object> setting) {
		if (setting == null) {
			return null;
		}
		Object previous = setting.get();
		setting.set(setting.getDefault());
		return previous;
	}

	static void setModeAndSync(GameTestHelper helper, ModConfigSpec.ConfigValue<Object> setting,
			Enum<?> defaultMode, String name) {
		setting.set(Arrays.stream(defaultMode.getDeclaringClass().getEnumConstants())
				.filter(mode -> mode.name().equals(name)).findFirst().orElseThrow());
		RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
		try {
			new JojoModConfig.Common.SyncedValues(JojoModConfig.getCommonConfigInstance(false)).writeToBuf(buf);
			JojoModConfig.applySyncedConfig(new JojoModConfig.Common.SyncedValues(buf));
			helper.assertFalse(buf.isReadable(), "Common config left unread bytes after the vehicle mode round trip");
		}
		finally {
			buf.release();
		}
	}

	private static RoadRollerEntity makeRoller(GameTestHelper helper, boolean inLevel) {
		RoadRollerEntity roller = new RoadRollerEntity(helper.getLevel());
		placeAt(roller, Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 6, 2))));
		if (inLevel) {
			helper.assertTrue(helper.getLevel().addFreshEntity(roller), "Fixture: could not add a Road Roller");
		}
		return roller;
	}

	private static void placeAt(Entity entity, Vec3 position) {
		entity.moveTo(position.x, position.y, position.z, 0, 0);
	}

	private static void allowTimeStopMovement(LivingEntity rider) {
		rider.addEffect(new MobEffectInstance(ModStatusEffects.TIME_STOP, 200, 0, false, false, true));
	}

	private static TimeStopState state(GameTestHelper helper) {
		return helper.getLevel().getData(ModDataAttachmentTypes.TIME_STOP.get());
	}

	private static void start(GameTestHelper helper, int id, Entity anchor, int userId) {
		helper.assertTrue(state(helper).tryPutInstance(new TimeStopState.Instance(id, 200, 200,
				new ChunkPos(anchor.blockPosition()), 2, userId, "vehicle_gametest")), "Fixture: could not stop time");
	}

	private static void tick(GameTestHelper helper, Entity entity) {
		helper.getLevel().tickNonPassenger(entity);
	}
}
