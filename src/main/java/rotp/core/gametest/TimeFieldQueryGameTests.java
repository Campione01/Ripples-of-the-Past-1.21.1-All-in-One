package rotp.core.gametest;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.api.time.LevelTimeRates;
import rotp.core.api.time.TimeEraseWitnesses;
import rotp.core.api.time.TimeFields;
import rotp.core.api.time.TimeFields.Phase;
import rotp.core.api.time.TimeFields.Shape;
import rotp.core.api.time.TimeFields.StopDisposition;
import rotp.core.api.time.TimeFlowFields;
import rotp.core.api.time.TimeFlowFields.Field;
import rotp.core.api.time.TimeFlowFields.Scope;
import rotp.core.api.time.TimeImmunities;
import rotp.core.api.timestop.TimeStopAwareness;
import rotp.core.api.timestop.TimeStopAwarenessProviders;
import rotp.core.core.JojoMod;
import rotp.core.gametest.TimeFlowVehicleSyncGameTests.Driver;
import rotp.core.gametest.TimeFlowVehicleSyncGameTests.Scene;
import rotp.core.network.s2c.TrTimeFieldsPacket;
import rotp.core.network.s2c.TrTimeFlowEntityPacket;
import rotp.core.subsystems.time.TimeFlowEntitySync;
import rotp.core.network.s2c.TrTimePhasesPacket;
import rotp.core.subsystems.time.TimeFieldMirror;
import rotp.core.subsystems.time.TimeFieldSync;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TimeFieldQueryGameTests {
	private static final String TAG = "gametest_field_query";
	private static final ResourceLocation RULE = JojoMod.resLoc(TAG);
	private static final ResourceLocation SOURCE = JojoMod.resLoc("gametest_region");

	static {
		EntityTimeRates.register(RULE, (body, channel) -> body.getTags().contains(TAG)
				&& channel == EntityTimeRates.Channel.BEING ? 4 : EntityTimeRates.NO_RATE);
		EntityTimeRates.registerPersonalClock(RULE, body -> body.getTags().contains(TAG) ? 2 : EntityTimeRates.NO_RATE);
		TimeStopAwarenessProviders.register(RULE, player -> player.getTags().contains(TAG)
				? TimeStopAwareness.SEE_ONLY : TimeStopAwareness.NONE);
		TimeEraseWitnesses.register(RULE, (player, eraser, question) -> player.getTags().contains(TAG),
				TimeEraseWitnesses.Question.KEEPS_PLACE);
		TimeImmunities.register(RULE, (entity, question, point) -> entity.getTags().contains(TAG)
				&& question == TimeImmunities.Question.EXEMPT_FROM_REWIND && point == 37);
	}

	private TimeFieldQueryGameTests() {}

	@GameTest(template = "empty", batch = "time_field_query")
	public static void timeFieldQuerySelectsAtRequestedPosition(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		var body = EntityType.COW.create(level);
		BlockPos inside = new BlockPos(-31, 70, 34);
		BlockPos edge = inside.offset(-16, 0, 16);
		body.setPos(Vec3.atCenterOf(inside.offset(32, 0, 0)));
		body.addTag(TAG);
		var area = Scope.area(level.dimension(), new ChunkPos(inside), 1);
		var server = level.getServer();
		UUID first = TimeFlowFields.add(server, new Field(SOURCE, area, 2, entity -> true));
		UUID second = TimeFlowFields.add(server, new Field(RULE, area, 0.5F, entity -> entity != body));
		try {
			var sample = TimeFields.sample(level, edge, body, EntityTimeRates.Channel.BEING);
			helper.assertTrue(first.equals(sample.fieldId()) && SOURCE.equals(sample.source())
					&& RULE.equals(sample.personalSource()) && sample.effectiveRate() == 4,
					"Projection lost the eligible field or its independent personal clock: " + sample);
			var blocks = TimeFields.sample(level, edge, LevelTimeRates.Channel.BLOCK_TICKS);
			helper.assertTrue(second.equals(blocks.fieldId()) && blocks.effectiveRate() == 0.5F
					&& TimeFields.sample(level, edge, LevelTimeRates.Channel.TIME).fieldId() == null,
					"The area was ignored for local work or changed the dimension clock");
			helper.assertTrue(TimeFields.sample(level, body.blockPosition(), body, EntityTimeRates.Channel.BEING).fieldId() == null,
					"Querying a different chunk changed the live body's location");
			TimeFlowFields.update(server, first, new Field(SOURCE, area, 4, entity -> true));
			var tie = TimeFields.sample(level, inside, body, EntityTimeRates.Channel.BEING);
			helper.assertTrue(tie.fieldId() == null && RULE.equals(tie.source()) && tie.effectiveRate() == 8,
					"A tied field displaced the earlier provider");
		}
		finally {
			TimeFlowFields.remove(server, second);
			TimeFlowFields.remove(server, first);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "time_field_stop_baseline")
	public static void timeFieldStopRightsAndReleaseStaySeparate(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
		ChunkPos center = new ChunkPos(pos);
		try (Driver viewer = new Driver(level)) {
			viewer.player.setPos(Vec3.atCenterOf(pos.offset(32, 0, 0)));
			viewer.player.addTag(TAG);
			var held = GameTestTimeStops.hold(helper, center, 1, 20);
			try {
				var sample = TimeFields.sample(level, pos, viewer.player, EntityTimeRates.Channel.BEING);
				var rights = TimeFields.rights(viewer.player, viewer.player, 37);
				helper.assertTrue(sample.stop() == StopDisposition.HELD && sample.aware() && !sample.canMove()
						&& sample.effectiveRate() == 0 && sample.segmentId() > 0,
						"Seeing a stop at a projected position granted movement: " + sample);
				helper.assertTrue(!rights.seesEraser() && rights.keepsPlace() && !rights.actsFreely() && rights.exemptFromRewind()
						&& !TimeFields.rights(viewer.player, viewer.player, 38).exemptFromRewind(),
						"Witness permissions or rewind points were conflated");
				TimeFieldSync.join(new PlayerEvent.PlayerLoggedInEvent(viewer.player));
				TimeFieldMirror mirror = new TimeFieldMirror();
				var baseline = readSnapshot(level, viewer, mirror);
				var stop = mirror.fields().stream().filter(v -> v.segmentId() == sample.segmentId()).findFirst()
						.orElseThrow(() -> new AssertionError("Join did not include segment " + sample.segmentId() + ": " + mirror.fields()));
				helper.assertTrue(stop.geometry().covers(center.x, center.z) && !stop.geometry().covers(center.x + 1, center.z)
						&& stop.endTick() - stop.startTick() == 20 && !stop.fading(),
						"Stop footprint or paid time changed in transit");
				held.release();
				TimeFieldSync.tracking(new PlayerEvent.StartTracking(viewer.player, viewer.player));
				var release = readSnapshot(level, viewer, mirror);
				mirror.apply(level, baseline);
				var fade = mirror.fields().stream().filter(v -> v.segmentId() == sample.segmentId()).findFirst()
						.orElseThrow(() -> new AssertionError("Release lost its fade: " + mirror.fields()));
				helper.assertTrue(fade.fading() && fade.opacity(release.tick() + fade.fadeTicks()) == 0
						&& TimeFields.sample(level, pos, LevelTimeRates.Channel.FLUID_TICKS).stop() == StopDisposition.CLEAR,
						"An old generation or visual fade kept a released stop alive");
				TimeFieldSync.dimension(new PlayerEvent.PlayerChangedDimensionEvent(viewer.player, Level.NETHER, level.dimension()));
				var fresh = readSnapshot(level, viewer, mirror);
				mirror.apply(level, release);
				helper.assertTrue(fresh.session() > baseline.session() && mirror.fields().stream().noneMatch(v -> v.fading()),
						"Dimension travel accepted a packet from the previous visit");
			}
			finally {
				held.release();
				TimeFieldSync.left(new PlayerEvent.PlayerLoggedOutEvent(viewer.player));
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "time_field_query")
	public static void timeFieldTrackerReceivesGeometryAndExecutedPhase(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Vec3 location = Vec3.atCenterOf(helper.absolutePos(new BlockPos(1, 4, 1)));
		try (Driver viewer = new Driver(level); Scene scene = new Scene(helper)) {
			viewer.player.setPos(location);
			var body = scene.spawn(EntityType.ARMOR_STAND, location);
			var boat = scene.spawn(EntityType.BOAT, location.add(2, 0, 0));
			ChunkPos center = body.chunkPosition();
			Scope arena = Scope.realmCircle(level.dimension(), center.getMiddleBlockX(), center.getMiddleBlockZ(), 9);
			Scope opaque = (world, x, z) -> world == level && x == center.x && z == center.z;
			UUID region = TimeFlowFields.add(level.getServer(), new Field(SOURCE, arena, 4, entity -> entity == body || entity == boat));
			UUID custom = TimeFlowFields.add(level.getServer(), new Field(RULE, opaque, 2, entity -> false));
			try {
				int before = body.tickCount;
				level.tickNonPassenger(body);
				var motion = TimeFields.sample(level, boat.blockPosition(), boat, EntityTimeRates.Channel.MOTION);
				helper.assertTrue(motion.effectiveRate() == 4 && region.equals(motion.fieldId())
						&& TimeFields.sample(level, boat.blockPosition(), boat, EntityTimeRates.Channel.ENTITY_TICK).effectiveRate() == 1,
						"The boat's motion rate was applied to its entire tick");
				var sampled = TimeFields.sample(level, body.blockPosition(), body, EntityTimeRates.Channel.ENTITY_TICK);
				TimeFieldSync.tracking(new PlayerEvent.StartTracking(viewer.player, body));
				var fields = roundTrip(level, TrTimeFieldsPacket.STREAM_CODEC, last(viewer, TrTimeFieldsPacket.class));
				var phases = roundTrip(level, TrTimePhasesPacket.STREAM_CODEC, last(viewer, TrTimePhasesPacket.class));
				TimeFieldMirror mirror = new TimeFieldMirror();
				mirror.apply(level, fields);
				var circle = mirror.fields().stream().filter(v -> region.equals(v.fieldId())).findFirst().orElseThrow();
				var chunks = mirror.fields().stream().filter(v -> custom.equals(v.fieldId())).findFirst().orElseThrow();
				helper.assertTrue(circle.geometry().shape() == Shape.REALM_CIRCLE
						&& circle.geometry().covers(center.x + 1, center.z) && !circle.geometry().covers(center.x + 1, center.z + 1)
						&& chunks.geometry().shape() == Shape.CHUNKS && chunks.geometry().chunks().equals(Set.of(center.toLong())),
						"A tracked circle or opaque scope became a square or a dimension");
				var impostor = new TrTimePhasesPacket.Entry(body.getId(), UUID.randomUUID(), sampled.phase());
				mirror.apply(level, new TrTimePhasesPacket(fields.dimension(), fields.session(), phases.generation(), phases.tick(),
						List.of(impostor)));
				helper.assertTrue(mirror.phaseFor(body).equals(Phase.NONE), "An unrelated spawn inherited a phase by entity id");
				mirror.apply(level, new TrTimePhasesPacket(phases.dimension(), phases.session(), phases.generation() + 1,
						phases.tick(), phases.entries()));
				helper.assertTrue(body.tickCount - before == 4 && sampled.phase().executed() == 3
						&& sampled.phase().equals(mirror.phaseFor(body)) && sampled.effectiveRate() == 4,
						"The tracking baseline disagreed with executed entity steps: " + sampled);
			}
			finally {
				TimeFieldSync.left(new PlayerEvent.PlayerLoggedOutEvent(viewer.player));
				TimeFlowFields.remove(level.getServer(), custom);
				TimeFlowFields.remove(level.getServer(), region);
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "time_field_still_sync")
	public static void stillFieldSynchronizesPlayerAndGeometrySeparately(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos pos = helper.absolutePos(new BlockPos(1, 3, 1));
		Scope area = Scope.area(level.dimension(), new ChunkPos(pos), 0);
		try {
			new Field(SOURCE, area, TimeFlowFields.MIN_RATE / 2, e -> true);
			helper.fail("A sub-minimum moving rate was accepted as still");
		}
		catch (IllegalArgumentException expected) {
			// Only exact zero is added to the moving range.
		}
		try (Driver viewer = new Driver(level)) {
			var player = viewer.player;
			Vec3 start = Vec3.atCenterOf(pos);
			player.moveTo(start.x, start.y, start.z, 0, 0);
			UUID id = TimeFlowFields.add(level.getServer(), new Field(SOURCE, area, 0F, e -> e == player));
			try {
				TimeFieldSync.join(new PlayerEvent.PlayerLoggedInEvent(player));
				TimeFieldMirror mirror = new TimeFieldMirror();
				readSnapshot(level, viewer, mirror);
				var visual = mirror.fields().stream().filter(v -> id.equals(v.fieldId())).findFirst().orElseThrow();
				var sample = TimeFields.sample(level, pos, player, EntityTimeRates.Channel.MOTION);
				var local = TimeFields.sample(level, pos, LevelTimeRates.Channel.BLOCK_ENTITIES);
				helper.assertTrue(visual.still() && !visual.stop() && visual.rate() == 0 && id.equals(sample.fieldId())
						&& sample.segmentId() == 0 && sample.effectiveRate() == 0 && sample.aware() && !sample.canMove()
						&& sample.stop() == StopDisposition.HELD && id.equals(local.fieldId()) && local.effectiveRate() == 0
						&& TimeFields.sample(level, pos.east(16), player, EntityTimeRates.Channel.MOTION).effectiveRate() == 1
						&& TimeFields.sample(level, pos, LevelTimeRates.Channel.TIME).effectiveRate() == 1,
						"Zero did not retain field identity, scope or local movement rights");
				int age = player.tickCount;
				level.tickNonPassenger(player);
				player.doTick();
				player.connection.handleMovePlayer(new ServerboundMovePlayerPacket.PosRot(start.x + 1, start.y,
						start.z, 51, 12, false));
				helper.assertTrue(player.position().equals(start) && player.tickCount == age && player.getYRot() == 0
						&& last(viewer, TrTimeFlowEntityPacket.class).rate() == 0 && EntityTimeRates.personalRate(player) == 1,
						"A player moved or aged, or the zero clock replaced the personal multiplier");
				TimeFlowFields.remove(level.getServer(), id);
				TimeFlowEntitySync.beforeTick(player);
				helper.assertTrue(!last(viewer, TrTimeFlowEntityPacket.class).isPaced() && !EntityTimeRates.isPersonallyFrozen(player),
						"The player did not receive the release");
			}
			finally {
				TimeFlowFields.remove(level.getServer(), id);
				TimeFieldSync.left(new PlayerEvent.PlayerLoggedOutEvent(player));
			}
		}
		helper.succeed();
	}

	// Every connected viewer is refreshed every tick: an opaque scope must not be walked over his whole view each time.
	@GameTest(template = "empty", batch = "time_field_clip", timeoutTicks = 60)
	public static void aStillViewerDoesNotRescanAnOpaqueScope(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ChunkPos center = new ChunkPos(helper.absolutePos(BlockPos.ZERO));
		int[] calls = { 0 };
		Scope opaque = (world, x, z) -> {
			calls[0]++;
			return world == level && Math.abs(x - center.x) <= 1 && Math.abs(z - center.z) <= 1;
		};
		Driver viewer = new Driver(level);
		viewer.player.setPos(Vec3.atCenterOf(center.getMiddleBlockPosition(helper.absolutePos(BlockPos.ZERO).getY())));
		viewer.player.setChunkTrackingView(ChunkTrackingView.of(center, 4));
		UUID id = TimeFlowFields.add(level.getServer(), new Field(SOURCE, opaque, 1, entity -> false));
		Runnable cleanUp = () -> {
			TimeFlowFields.remove(level.getServer(), id);
			viewer.close();
		};
		List<TimeFields.Visual> first;
		try {
			calls[0] = 0;
			first = TimeFields.activeFor(viewer.player).stream().filter(v -> id.equals(v.fieldId())).toList();
			helper.assertTrue(calls[0] >= 81 && first.size() == 1 && first.get(0).geometry().chunks().size() == 9,
					"Fixture: the opaque scope was not clipped to the view: " + calls[0] + " " + first);
		}
		catch (RuntimeException failure) {
			cleanUp.run();
			throw failure;
		}
		helper.runAfterDelay(5, () -> {
			try {
				calls[0] = 0;
				List<TimeFields.Visual> later = TimeFields.activeFor(viewer.player).stream().filter(v -> id.equals(v.fieldId())).toList();
				helper.assertTrue(calls[0] == 0 && later.equals(first),
						"an unchanged viewer walked the opaque scope again on a later tick: " + calls[0] + " calls");
				viewer.player.setChunkTrackingView(ChunkTrackingView.of(new ChunkPos(center.x + 1, center.z), 4));
				calls[0] = 0;
				TimeFields.activeFor(viewer.player);
				helper.assertTrue(calls[0] > 0, "a moved view kept the old clip");
			}
			catch (RuntimeException failure) {
				cleanUp.run();
				throw failure;
			}
			// a custom scope can change on its own: it is walked again within a second
			helper.runAfterDelay(21, () -> {
				try {
					calls[0] = 0;
					TimeFields.activeFor(viewer.player);
					helper.assertTrue(calls[0] > 0, "an opaque scope was never walked again");
				}
				finally {
					cleanUp.run();
				}
				helper.succeed();
			});
		});
	}

	// Entities come into view all the time: that alone must not send the viewer's unchanged geometry again.
	@GameTest(template = "empty", batch = "time_field_tracking")
	public static void startingToTrackSendsNoUnchangedGeometry(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
		try (Driver viewer = new Driver(level)) {
			viewer.player.setPos(Vec3.atCenterOf(pos));
			UUID id = TimeFlowFields.add(level.getServer(),
					new Field(SOURCE, Scope.area(level.dimension(), new ChunkPos(pos), 1), 2, entity -> false));
			try {
				TimeFieldSync.join(new PlayerEvent.PlayerLoggedInEvent(viewer.player));
				long baseline = viewer.outbound.stream().filter(packet -> packet instanceof ClientboundCustomPayloadPacket custom
						&& custom.payload() instanceof TrTimeFieldsPacket).count();
				var cow = EntityType.COW.create(level);
				cow.setPos(Vec3.atCenterOf(pos));
				TimeFieldSync.tracking(new PlayerEvent.StartTracking(viewer.player, cow));
				long after = viewer.outbound.stream().filter(packet -> packet instanceof ClientboundCustomPayloadPacket custom
						&& custom.payload() instanceof TrTimeFieldsPacket).count();
				helper.assertTrue(baseline > 0 && after == baseline,
						"tracking an entity sent the unchanged geometry again: " + baseline + " then " + after);
			}
			finally {
				TimeFieldSync.left(new PlayerEvent.PlayerLoggedOutEvent(viewer.player));
				TimeFlowFields.remove(level.getServer(), id);
			}
		}
		helper.succeed();
	}

	private static TrTimeFieldsPacket readSnapshot(ServerLevel level, Driver viewer, TimeFieldMirror mirror) {
		var last = last(viewer, TrTimeFieldsPacket.class);
		for (var packet : viewer.outbound) {
			if (packet instanceof ClientboundCustomPayloadPacket payload && payload.payload() instanceof TrTimeFieldsPacket page
					&& page.session() == last.session() && page.generation() == last.generation()) {
				mirror.apply(level, roundTrip(level, TrTimeFieldsPacket.STREAM_CODEC, page));
			}
		}
		return last;
	}

	private static <T> T last(Driver viewer, Class<T> type) {
		return viewer.outbound.reversed().stream().filter(ClientboundCustomPayloadPacket.class::isInstance)
				.map(ClientboundCustomPayloadPacket.class::cast).map(ClientboundCustomPayloadPacket::payload)
				.filter(type::isInstance).map(type::cast).findFirst()
				.orElseThrow(() -> new AssertionError("Missing outbound packet " + type.getSimpleName()));
	}

	private static <T> T roundTrip(ServerLevel level, StreamCodec<RegistryFriendlyByteBuf, T> codec, T packet) {
		var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
		try {
			codec.encode(buf, packet);
			T copy = codec.decode(buf);
			if (!packet.equals(copy) || buf.isReadable()) throw new AssertionError("Time field packet did not round-trip");
			return copy;
		}
		finally {
			buf.release();
		}
	}
}
