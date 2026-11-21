package rotp.core.gametest;

import java.util.Arrays;
import java.util.List;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.JojoModConfig;
import rotp.core.core.JojoMod;
import rotp.core.customobjects.RoadRollerEntity;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModStatusEffects;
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
