package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.api.time.EntityTimeRates.Channel;
import rotp.core.api.time.TimeFlowFields;
import rotp.core.api.time.TimeFlowFields.Field;
import rotp.core.api.time.TimeFlowFields.Scope;
import rotp.core.api.time.TimeFlowFields.Thought;
import rotp.core.api.time.TimeFlowFields.ThoughtStage;
import rotp.core.core.JojoMod;
import rotp.core.subsystems.time.LevelTickRateState;
import rotp.core.subsystems.time.TimeFlowEntitySync;
import rotp.core.subsystems.movement_input_sync.ClPlayerMovementInputPacket;
import rotp.core.subsystems.movement_input_sync.PlayerMovementInputData;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TimeFlowEntityGameTests {
	private static final String BATCH = "time_flow_entity";
	private static final String LEGACY = "gametest.time_flow.legacy";
	private static final AtomicBoolean LEGACY_REGISTERED = new AtomicBoolean();
	private static final List<ThoughtStage> MIH_STAGES = List.of(new ThoughtStage(0.20F, 0.5F),
			new ThoughtStage(0.40F, 0.25F), new ThoughtStage(0.60F, 0.125F),
			new ThoughtStage(0.80F, 0.0625F), new ThoughtStage(0.95F, 0.025F));

	private TimeFlowEntityGameTests() {}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowTicksAffectedEntitiesAndKeepsExemptEntitiesAtVanillaRate(GameTestHelper helper) {
		Fixture fixture = new Fixture(helper);
		BlockPos start = helper.absolutePos(new BlockPos(1, 2, 1));
		ChunkPos chunk = new ChunkPos(start);
		BlockPos inside = new BlockPos(chunk.getMinBlockX() + 2, start.getY(), chunk.getMinBlockZ() + 2);
		Cow affected = fixture.cowAt(inside);
		Cow exempt = fixture.cowAt(inside.offset(2, 0, 0));
		Cow outside = fixture.cowAt(inside.offset(16, 0, 0));
		Scope area = Scope.area(fixture.level.dimension(), chunk, 0);
		var marker = fixture.spawnAt(EntityType.MARKER, inside.offset(4, 0, 0));
		UUID id = fixture.add(new Field(JojoMod.resLoc("test_time_flow_ticks"), area, 3.0F, entity -> entity != exempt));
		int[] old = { affected.tickCount, exempt.tickCount, outside.tickCount, marker.tickCount };
		helper.runAfterDelay(8, () -> {
			int[] fast = { affected.tickCount, exempt.tickCount, outside.tickCount, marker.tickCount };
			int vanilla = fast[1] - old[1];
			helper.assertTrue(vanilla == 8 && fast[0] - old[0] == 24 && fast[3] - old[3] == 24,
					"Expected 24 accelerated cow/marker ticks and 8 exempt ticks, got "
							+ (fast[0] - old[0]) + "/" + (fast[3] - old[3]) + "/" + vanilla);
			helper.assertTrue(fast[2] - old[2] == 8, "A covered entity field changed an outside cow");
			TimeFlowFields.update(fixture.level.getServer(), id,
					new Field(JojoMod.resLoc("test_time_flow_ticks"), area, 0.25F, entity -> entity != exempt));
			helper.runAfterDelay(8, () -> {
				helper.assertTrue(affected.tickCount - fast[0] == 2 && exempt.tickCount - fast[1] == 8
						&& marker.tickCount - fast[3] == 2, "Expected two slowed entity ticks and eight exempt ticks");
				helper.succeed();
			});
		});
	}

	@GameTest(template = "empty", batch = "time_flow_still_bodies")
	public static void stillFieldHoldsOnlySelectedBodiesWithoutCatchUp(GameTestHelper helper) {
		Fixture fixture = new Fixture(helper);
		var level = fixture.level;
		ChunkPos chunk = new ChunkPos(helper.absolutePos(new BlockPos(1, 2, 1)));
		BlockPos pos = chunk.getBlockAt(5, 255, 5);
		Cow caster = fixture.cowAt(pos);
		// Vanilla skips travel entirely on a no-AI mob. The target must be able to coast on release.
		Cow target = fixture.spawnAt(EntityType.COW, pos.east(2));
		target.setNoGravity(true);
		Cow outside = fixture.cowAt(pos.east(16));
		var mount = fixture.spawnAt(EntityType.BOAT, pos.south(3));
		Cow rider = fixture.cowAt(pos.south(4));
		helper.assertTrue(rider.startRiding(mount, true), "Could not mount the affected rider");
		Scope area = Scope.area(level.dimension(), chunk, 0);
		var source = JojoMod.resLoc("test_still_bodies");
		UUID fast = fixture.add(new Field(source, area, 4, e -> e == target));
		UUID id = fixture.add(new Field(source, area, 0F, e -> e != caster));
		int age = target.tickCount, ownAge = caster.tickCount, outsideAge = outside.tickCount;
		int mountAge = mount.tickCount, riderAge = rider.tickCount;
		Vec3 start = target.position();
		target.setDeltaMovement(0.2, 0, 0);
		target.move(MoverType.PISTON, new Vec3(0.3, 0, 0));
		helper.runAfterDelay(5, () -> {
			helper.assertTrue(target.position().equals(start) && target.tickCount == age && target.getDeltaMovement().x == 0.2
					&& mount.tickCount == mountAge && rider.tickCount == riderAge && TimeFlowEntitySync.toldRate(target) == 0
					&& LevelTickRateState.entityPhase(level, target).owed() == 0,
					"Stillness moved or aged a body, lost momentum, or earned catch-up steps");
			helper.assertTrue(caster.tickCount == ownAge + 5 && outside.tickCount == outsideAge + 5
					&& Float.isNaN(TimeFlowFields.entityRate(caster)) && !TimeFlowFields.isStill(outside),
					"A field exemption or the chunk boundary was ignored");
			TimeFlowFields.remove(level.getServer(), fast);
			TimeFlowFields.remove(level.getServer(), id);
			helper.runAfterDelay(2, () -> {
				helper.assertTrue(target.tickCount == age + 2 && target.getX() > start.x
						&& Float.isNaN(TimeFlowEntitySync.toldRate(target)), "On release, age delta " + (target.tickCount - age)
								+ ", displacement " + (target.getX() - start.x) + ", sent rate " + TimeFlowEntitySync.toldRate(target));
				helper.succeed();
			});
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowArbitratesWithAnExistingBeingRate(GameTestHelper helper) {
		if (LEGACY_REGISTERED.compareAndSet(false, true)) {
			EntityTimeRates.register(JojoMod.resLoc("test_existing_being_rate"), (entity, channel) ->
					entity.getTags().contains(LEGACY) && channel == Channel.BEING ? 0.5F : EntityTimeRates.NO_RATE);
		}
		Fixture fixture = new Fixture(helper);
		Cow cow = fixture.cow(new BlockPos(1, 2, 1));
		cow.addTag(LEGACY);
		UUID id = fixture.add(new Field(JojoMod.resLoc("test_time_flow_legacy"), Scope.universe(), 4.0F, entity -> entity == cow));
		helper.assertTrue(EntityTimeRates.rate(Channel.BEING, cow) == 0.5F
				&& Float.isNaN(EntityTimeRates.fieldRate(Channel.ENTITY_TICK, cow)),
				"A faster field displaced a slower existing being rate");
		TimeFlowFields.update(fixture.level.getServer(), id,
				new Field(JojoMod.resLoc("test_time_flow_legacy"), Scope.universe(), 0.25F, entity -> entity == cow));
		helper.assertTrue(EntityTimeRates.governs(Channel.BEING, cow, TimeFlowFields.OWNER)
				&& EntityTimeRates.fieldRate(Channel.ENTITY_TICK, cow) == 0.25F,
				"The slower field did not govern the existing rate");
		helper.assertTrue(EntityTimeRates.rateExcluding(Channel.BEING, cow, TimeFlowFields.OWNER) == 0.5F,
				"Excluding the flow source did not reveal the previous rate");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "time_flow_thought_motion", timeoutTicks = 90)
	public static void timeFlowThoughtUsesInputTenStillTicksAndTwoMovingTicks(GameTestHelper helper) {
		Fixture fixture = new Fixture(helper);
		ServerPlayer trigger = fixture.player(new BlockPos(1, 2, 1));
		Cow target = fixture.cow(new BlockPos(3, 2, 1));
		Cow exempt = fixture.cow(new BlockPos(4, 2, 1));
		var server = fixture.level.getServer();
		UUID id = fixture.add(thoughtField(trigger, target, 0.20F));
		// Report held direction with a stationary server position, as when pushing against a wall.
		input(trigger, 1.0F);
		helper.runAfterDelay(13, () -> {
			helper.assertTrue(TimeFlowFields.activeThoughtTrigger(server) == null,
					"Held movement input was counted as stillness");
			input(trigger, 0.0F);
			helper.runAfterDelay(9, () -> {
				helper.assertTrue(TimeFlowFields.activeThoughtTrigger(server) == null, "Thinking started before ten still ticks");
				helper.runAfterDelay(1, () -> {
					helper.assertTrue(trigger.getUUID().equals(TimeFlowFields.activeThoughtTrigger(server)),
							"Ten still ticks did not activate thinking");
					helper.assertTrue(TimeFlowFields.entityRate(target) == 0.5F
							&& TimeFlowFields.entityRate(trigger) == 4.0F
							&& Float.isNaN(TimeFlowFields.entityRate(exempt)),
							"Thinking ignored its stage, trigger exclusion or target exemption");
					TimeFlowFields.update(server, id, thoughtField(trigger, target, 0.95F));
					int before = target.tickCount;
					helper.runAfterDelay(40, () -> {
						helper.assertTrue(TimeFlowFields.entityRate(target) == 0.025F && target.tickCount - before == 1,
								"Final thought stage did not run exactly one target tick in forty");
						move(trigger);
						helper.runAfterDelay(1, () -> {
							helper.assertTrue(trigger.getUUID().equals(TimeFlowFields.activeThoughtTrigger(server)),
									"One qualifying motion sample prematurely resumed the trigger");
							move(trigger);
							helper.runAfterDelay(1, () -> {
								helper.assertTrue(TimeFlowFields.activeThoughtTrigger(server) == null
										&& Float.isNaN(TimeFlowFields.entityRate(target)),
										"Two qualifying motion samples did not end thinking");
								helper.succeed();
							});
						});
					});
				});
			});
		});
	}

	@GameTest(template = "empty", batch = "time_flow_thought_arbitration", timeoutTicks = 70)
	public static void timeFlowThoughtSelectsOneTriggerAndResetsOnTeleport(GameTestHelper helper) {
		Fixture fixture = new Fixture(helper);
		ServerPlayer first = fixture.player(new BlockPos(1, 2, 1));
		ServerPlayer second = fixture.player(new BlockPos(2, 2, 1));
		Cow target = fixture.cow(new BlockPos(3, 2, 1));
		var server = fixture.level.getServer();
		fixture.add(thoughtField(first, target, 0.20F));
		fixture.add(thoughtField(second, target, 0.95F));
		helper.runAfterDelay(12, () -> {
			helper.assertTrue(first.getUUID().equals(TimeFlowFields.activeThoughtTrigger(server))
					&& TimeFlowFields.entityRate(target) == 0.5F, "Multiple thought triggers competed for the same target");
			first.connection.teleport(first.getX(), first.getY(), first.getZ(), 0, 0);
			helper.assertTrue(TimeFlowFields.activeThoughtTrigger(server) == null, "Teleport retained the old thought sample");
			helper.runAfterDelay(1, () -> {
				helper.assertTrue(second.getUUID().equals(TimeFlowFields.activeThoughtTrigger(server))
						&& TimeFlowFields.entityRate(target) == 0.025F, "The remaining still trigger did not take over");
				helper.succeed();
			});
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowThoughtUsesTheCallersExactTable(GameTestHelper helper) {
		float[] progress = {0.199F, 0.2F, 0.399F, 0.4F, 0.6F, 0.8F, 0.95F};
		float[] rates = {Float.NaN, 0.5F, 0.5F, 0.25F, 0.125F, 0.0625F, 0.025F};
		UUID owner = UUID.randomUUID();
		for (int i = 0; i < progress.length; i++) {
			float actual = new Thought(owner, progress[i], MIH_STAGES, entity -> true).rate();
			helper.assertTrue(Float.compare(actual, rates[i]) == 0, "The thought threshold was wrong at " + progress[i]);
		}
		var fixed = new Thought(owner, 0F, List.of(new ThoughtStage(0F, 1F / 7F)), entity -> true);
		helper.assertTrue(fixed.rate() == 1F / 7F, "The fixed thought rate was replaced by a preset");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "time_flow_thought_displacement", timeoutTicks = 60)
	public static void timeFlowThoughtUsesTheExactHorizontalDisplacementThreshold(GameTestHelper helper) {
		Fixture fixture = new Fixture(helper);
		ServerPlayer trigger = fixture.player(new BlockPos(1, 2, 1));
		Cow target = fixture.cow(new BlockPos(3, 2, 1));
		var server = fixture.level.getServer();
		fixture.add(thoughtField(trigger, target, 0.20F));
		double[] step = {0.0028};
		helper.onEachTick(() -> trigger.setPos(trigger.getX() + step[0], trigger.getY(), trigger.getZ()));
		helper.runAfterDelay(12, () -> {
			helper.assertTrue(trigger.getUUID().equals(TimeFlowFields.activeThoughtTrigger(server)),
					"Movement below 0.003 did not count as stillness");
			step[0] = 0.0032;
			helper.runAfterDelay(3, () -> {
				helper.assertTrue(TimeFlowFields.activeThoughtTrigger(server) == null,
						"Movement above 0.003 did not restore normal time");
				helper.succeed();
			});
		});
	}

	@GameTest(template = "empty", batch = "time_flow_thought_fall", timeoutTicks = 40)
	public static void timeFlowThoughtCountsAFallAsMoving(GameTestHelper helper) {
		Fixture fixture = new Fixture(helper);
		ServerPlayer trigger = fixture.player(new BlockPos(1, 2, 1));
		Cow target = fixture.cow(new BlockPos(3, 2, 1));
		var server = fixture.level.getServer();
		fixture.add(thoughtField(trigger, target, 0.20F));
		double[] fall = {-0.08};
		helper.onEachTick(() -> trigger.setPos(trigger.getX(), trigger.getY() + fall[0], trigger.getZ()));
		helper.runAfterDelay(14, () -> {
			helper.assertTrue(TimeFlowFields.activeThoughtTrigger(server) == null,
					"A falling player with no input was counted as still");
			fall[0] = 0;
			helper.runAfterDelay(12, () -> {
				helper.assertTrue(trigger.getUUID().equals(TimeFlowFields.activeThoughtTrigger(server)),
						"Fixture: the player did not become still once he stopped falling");
				helper.succeed();
			});
		});
	}

	private static Field thoughtField(ServerPlayer trigger, Cow target, float progress) {
		return new Field(JojoMod.resLoc("test_time_flow_thought"), Scope.universe(), 4.0F,
				entity -> entity == trigger, new Thought(trigger.getUUID(), progress, MIH_STAGES,
						entity -> entity == target || entity == trigger));
	}

	private static void input(ServerPlayer player, float forward) {
		PlayerMovementInputData.handleServerboundPacket(new ClPlayerMovementInputPacket(player.getId(), 0,
				forward, false, false, false), player);
	}

	private static void move(ServerPlayer player) {
		player.setPos(player.getX() + 0.01, player.getY(), player.getZ());
	}

	private static final class Fixture implements GameTestListener {
		private final GameTestHelper helper;
		private final ServerLevel level;
		private final List<Entity> entities = new ArrayList<>();
		private final List<ServerPlayer> players = new ArrayList<>();
		private final List<UUID> fields = new ArrayList<>();

		private Fixture(GameTestHelper helper) {
			this.helper = helper;
			level = helper.getLevel();
			helper.testInfo.addListener(this);
		}

		private Cow cow(BlockPos offset) {
			return cowAt(helper.absolutePos(offset));
		}

		private Cow cowAt(BlockPos absolutePos) {
			Cow cow = spawnAt(EntityType.COW, absolutePos);
			cow.setNoAi(true);
			cow.setNoGravity(true);
			return cow;
		}

		private <T extends Entity> T spawnAt(EntityType<T> type, BlockPos pos) {
			T entity = type.create(level);
			helper.assertTrue(entity != null, "Could not create " + type);
			Vec3 center = Vec3.atBottomCenterOf(pos);
			entity.moveTo(center.x, center.y, center.z);
			entities.add(entity);
			helper.assertTrue(level.addFreshEntity(entity), "Could not add " + type);
			return entity;
		}

		private ServerPlayer player(BlockPos offset) {
			GameProfile profile = new GameProfile(UUID.randomUUID(), "flow-test");
			ServerPlayer player = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault());
			Connection connection = new Connection(PacketFlow.SERVERBOUND);
			new EmbeddedChannel(connection);
			player.connection = new ServerGamePacketListenerImpl(level.getServer(), connection, player,
					CommonListenerCookie.createInitial(profile, false)) {
				@Override public void send(Packet<?> packet, PacketSendListener listener) {}
			};
			testPlayers(level).put(player.getUUID(), player);
			players.add(player);
			player.setNoGravity(true);
			Vec3 pos = Vec3.atBottomCenterOf(helper.absolutePos(offset));
			player.moveTo(pos.x, pos.y, pos.z);
			return player;
		}

		private UUID add(Field field) {
			UUID id = TimeFlowFields.add(level.getServer(), field);
			fields.add(id);
			return id;
		}

		private void close() {
			fields.forEach(id -> TimeFlowFields.remove(level.getServer(), id));
			entities.forEach(Entity::discard);
			players.forEach(player -> testPlayers(level).remove(player.getUUID(), player));
		}

		// Like the existing MrPresident fixtures, provide the mock through the vanilla UUID lookup.
		@SuppressWarnings("unchecked")
		private static Map<UUID, ServerPlayer> testPlayers(ServerLevel level) {
			try {
				var field = PlayerList.class.getDeclaredField("playersByUUID");
				field.setAccessible(true);
				return (Map<UUID, ServerPlayer>) field.get(level.getServer().getPlayerList());
			}
			catch (ReflectiveOperationException error) {
				throw new AssertionError("Could not install a simulated online player", error);
			}
		}

		@Override public void testStructureLoaded(GameTestInfo info) {}
		@Override public void testPassed(GameTestInfo info, GameTestRunner runner) { close(); }
		@Override public void testFailed(GameTestInfo info, GameTestRunner runner) { close(); }
		@Override public void testAddedForRerun(GameTestInfo old, GameTestInfo next, GameTestRunner runner) { close(); }
	}
}
