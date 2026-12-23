package rotp.core.gametest;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import rotp.core.api.time.EntityTimeRates;
import rotp.core.api.time.TimeFlowFields;
import rotp.core.core.JojoMod;
import rotp.core.network.s2c.TrTimeFlowEntityPacket;
import rotp.core.subsystems.time.LevelTickRateState;
import rotp.core.subsystems.time.PersonalTime;
import rotp.core.subsystems.time.TimeFlowEntitySync;
import rotp.core.subsystems.time.TimeFlowPlayerActions;
import rotp.core.subsystems.time.TimeFlowVehicleSync;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PersonalTimeGameTests {
	private static final Map<Entity, Float> RATES = new IdentityHashMap<>();

	static {
		EntityTimeRates.registerPersonalClock(JojoMod.resLoc("gametest_personal_time"),
				entity -> RATES.getOrDefault(entity, EntityTimeRates.NO_RATE));
	}

	private PersonalTimeGameTests() {}

	@GameTest(template = "empty", batch = "personal_time")
	public static void personalZeroStopsBodiesAndKeepsDamage(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Vec3 start = start(helper);
		Pig pig = new Pig(EntityType.PIG, level);
		pig.setPos(start);
		ItemEntity item = new ItemEntity(level, start.x + 2, start.y, start.z, new ItemStack(Items.STICK));
		Snowball projectile = new Snowball(level, start.x + 3, start.y, start.z);
		Boat boat = new Boat(level, start.x + 5, start.y, start.z);
		List<Entity> bodies = List.of(pig, item, projectile, boat);
		try {
			helper.assertTrue(level.addFreshEntity(pig) && level.addFreshEntity(boat)
					&& level.addFreshEntity(item) && level.addFreshEntity(projectile), "Fixture bodies could not spawn");
			helper.assertTrue(pig.startRiding(boat, true), "Fixture pig could not ride the boat");
			for (Entity entity : bodies) {
				entity.setDeltaMovement(0.25, 0.0, 0.0);
				RATES.put(entity, 0.0F);
			}
			Vec3 riderPosition = pig.position();
			for (Entity entity : bodies) {
				int age = entity.tickCount;
				Vec3 position = entity.position();
				level.tickNonPassenger(entity);
				entity.move(MoverType.PISTON, new Vec3(0.4, 0.0, 0.0));
				helper.assertTrue(entity.tickCount == age && entity.position().equals(position)
						&& TimeFlowEntitySync.toldRate(entity) == 0.0F, "Personal zero moved or ticked " + entity.getType());
			}
			RATES.remove(boat);
			boat.setPos(boat.position().add(1.0, 0.0, 0.0));
			boat.positionRider(pig);
			helper.assertTrue(pig.position().equals(riderPosition), "The moving mount dragged a stopped passenger");
			helper.assertFalse(HopperBlockEntity.addItem(new SimpleContainer(1), item), "A hopper took a stopped item");
			pig.stopRiding();
			pig.hurt(level.damageSources().magic(), 2.0F);
			helper.assertTrue(pig.getHealth() < pig.getMaxHealth(), "Personal zero prevented damage");
			for (int tick = 0; tick < 20; tick++) level.tickNonPassenger(pig);
			float health = pig.getHealth();
			pig.hurt(level.damageSources().magic(), 2.0F);
			helper.assertTrue(pig.getHealth() < health, "The stopped pig's hurt cooldown did not expire");
			pig.invulnerableTime = 0;
			pig.hurt(level.damageSources().magic(), 100.0F);
			helper.assertTrue(pig.isDeadOrDying(), "Lethal damage was deferred by personal zero");
			for (int tick = 0; tick < 20; tick++) level.tickNonPassenger(pig);
			helper.assertTrue(pig.isRemoved(), "The stopped corpse did not finish its death clock");
			RATES.remove(projectile);
			Vec3 before = projectile.position();
			level.tickNonPassenger(projectile);
			helper.assertTrue(projectile.getX() > before.x + 0.2, "Release lost the stopped projectile's motion");
		}
		finally {
			bodies.forEach(entity -> {
				RATES.remove(entity);
				entity.discard();
			});
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "personal_time")
	public static void personalRateMultipliesTheSelectedField(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Vec3 start = start(helper);
		ItemEntity item = new ItemEntity(level, start.x, start.y, start.z, new ItemStack(Items.GOLD_NUGGET));
		item.setNoGravity(true);
		item.setDeltaMovement(Vec3.ZERO);
		ChunkPos chunk = item.chunkPosition();
		UUID field = TimeFlowFields.add(level.getServer(), new TimeFlowFields.Field(JojoMod.resLoc("gametest_personal_field"),
				TimeFlowFields.Scope.area(level.dimension(), chunk, 0), 0.5F, entity -> entity == item));
		try {
			RATES.put(item, 4.0F);
			assertTicks(helper, item, 2);
			item.setPos(item.getX() + 17.0, item.getY(), item.getZ());
			assertTicks(helper, item, 4);
			RATES.put(item, 2.0F);
			assertTicks(helper, item, 2);
			RATES.put(item, 0.5F);
			assertTicks(helper, item, LevelTickRateState.stepsAt(level.getGameTime(), 0.5F, 1));
			helper.assertTrue(TimeFlowEntitySync.rateFor(item) == 0.5F, "Off-field personal slowdown was not sent");
		}
		finally {
			TimeFlowFields.remove(level.getServer(), field);
			RATES.remove(item);
			TimeFlowEntitySync.beforeTick(item);
			item.discard();
		}
		try (TimeFlowSyncedBodies bodies = new TimeFlowSyncedBodies(helper, start)) {
			RATES.put(bodies.server, 4.0F);
			try {
				bodies.setRate(0.5F);
				bodies.tickServer();
				bodies.deliver(bodies.drain());
				helper.assertTrue(TimeFlowPlayerActions.motionRate(bodies.server) == 2.0F
						&& TimeFlowPlayerActions.motionRate(bodies.twin) == 2.0F
						&& TimeFlowPlayerActions.actionRate(bodies.twin) == 2.0F
						&& EntityTimeRates.personalRate(bodies.twin) == 4.0F
						&& EntityTimeRates.rate(EntityTimeRates.Channel.STAND_ACTIONS, bodies.twin) == 2.0F,
						"The player did not receive the field and personal multipliers independently");
			}
			finally {
				RATES.remove(bodies.server);
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "personal_time")
	public static void personalStopRejectsPlayerPacketsButAcceptsDamage(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Vec3 start = start(helper);
		Pig target = new Pig(EntityType.PIG, level);
		target.setPos(start.add(1.75, 0.0, 0.0));
		List<TrTimeFlowEntityPacket> received = new ArrayList<>();
		TimeFlowVehicleSync.Transport original = TimeFlowVehicleSync.swapTransport(new TimeFlowVehicleSync.Transport() {
			public void toTrackers(Entity entity, CustomPacketPayload payload) {}
			public void toPlayer(ServerPlayer player, CustomPacketPayload payload) {
				if (payload instanceof TrTimeFlowEntityPacket packet) received.add(packet);
			}
		});
		try (TimeFlowSyncedBodies bodies = new TimeFlowSyncedBodies(helper, start)) {
			ServerPlayer player = bodies.server;
			helper.assertTrue(level.addFreshEntity(target), "Fixture target could not spawn");
			player.setInvulnerable(false);
			player.getInventory().setItem(0, new ItemStack(Items.SHIELD));
			RATES.put(player, 0.0F);
			try {
				int age = player.tickCount;
				level.tickNonPassenger(player);
				helper.assertTrue(player.tickCount == age, "The stopped player's game tick advanced");
				TimeFlowEntitySync.startTracking(new PlayerEvent.StartTracking(player, player));
				helper.assertTrue(received.size() >= 2 && received.stream().allMatch(packet ->
						packet.entityId() == player.getId() && packet.rate() == 0.0F && packet.isPaced()),
						"Player and a late tracker did not get the stopped clock");
				player.connection.handleMovePlayer(new ServerboundMovePlayerPacket.PosRot(start.x + 1, start.y, start.z,
						71.0F, -13.0F, false));
				helper.assertTrue(player.position().equals(start) && player.getYRot() == 71.0F && player.getXRot() == -13.0F,
						"Personal stop accepted movement or discarded rotation");
				player.connection.handleUseItem(new ServerboundUseItemPacket(InteractionHand.MAIN_HAND, 1, 71.0F, -13.0F));
				player.connection.handlePlayerAction(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.DROP_ITEM,
						BlockPos.ZERO, Direction.DOWN, 0));
				player.connection.handleInteract(ServerboundInteractPacket.createAttackPacket(target, false));
				helper.assertTrue(!player.isUsingItem() && player.getMainHandItem().is(Items.SHIELD)
						&& target.getHealth() == target.getMaxHealth(), "A stopped actor used an item, dropped it or attacked");
				player.connection.handleAnimate(new ServerboundSwingPacket(InteractionHand.MAIN_HAND));
				helper.assertTrue(!player.swinging, "A stopped player swung their arm");
				float health = player.getHealth();
				for (int tick = 0; tick < 80; tick++) ((PersonalTime.RespawnProtection) player).jojo_ripples$tickSpawnProtection();
				player.hurt(level.damageSources().magic(), 4.0F);
				player.setDeltaMovement(0.25, 0.0, 0.0);
				player.doTick();
				helper.assertTrue(player.getHealth() < health && player.position().equals(start),
						"Damage was refused or its impulse moved the stopped player");
				bodies.drain();
				RATES.remove(player);
				TimeFlowEntitySync.beforeTick(player);
				TimeFlowEntitySync.beforeTick(player);
				long motions = bodies.drain().stream().filter(ClientboundSetEntityMotionPacket.class::isInstance).count();
				helper.assertTrue(motions == 1 && !received.getLast().isPaced(), "Release did not send exactly one pending velocity");
				player.connection.handleAnimate(new ServerboundSwingPacket(InteractionHand.MAIN_HAND));
				helper.assertTrue(player.swinging, "A player whose time moves again could not swing their arm");
			}
			finally {
				RATES.remove(player);
			}
		}
		finally {
			target.discard();
			TimeFlowVehicleSync.swapTransport(original);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "personal_time_budget")
	public static void personalAccelerationKeepsBothTickCaps(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Vec3 start = start(helper);
		int extra = 0;
		for (int i = 0; i < 40; i++) {
			Snowball projectile = new Snowball(level, start.x, start.y, start.z) {
				@Override public void tick() {}
			};
			RATES.put(projectile, 4096.0F);
			try {
				level.tickNonPassenger(projectile);
				helper.assertTrue(projectile.tickCount >= 1 && projectile.tickCount <= EntityTimeRates.MAX_RATE,
						"A personal clock escaped the per-entity step cap");
				extra += projectile.tickCount - 1;
			}
			finally {
				RATES.remove(projectile);
				TimeFlowEntitySync.beforeTick(projectile);
				projectile.discard();
			}
		}
		helper.assertTrue(extra == EntityTimeRates.MAX_EXTRA_ENTITY_TICKS, "Personal clocks used " + extra + " extra ticks");
		helper.succeed();
	}

	private static void assertTicks(GameTestHelper helper, Entity entity, int count) {
		int before = entity.tickCount;
		helper.getLevel().tickNonPassenger(entity);
		helper.assertTrue(entity.tickCount - before == count,
				"Expected " + count + " physical ticks, got " + (entity.tickCount - before));
	}

	private static Vec3 start(GameTestHelper helper) {
		return Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(0, 5, 0)));
	}
}
