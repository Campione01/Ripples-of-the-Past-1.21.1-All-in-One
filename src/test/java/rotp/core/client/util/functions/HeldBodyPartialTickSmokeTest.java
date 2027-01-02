package rotp.core.client.util.functions;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import com.google.common.collect.ImmutableList;

import net.minecraft.SharedConstants;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.TickRateManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.LoadingModList;

import rotp.core.api.client.WorldOnScreen;
import rotp.core.client.timeflow.ClientEntityTimeFlow;
import rotp.core.client.ui.marker.MarkerRenderer;
import rotp.core.network.s2c.TrTimeFlowEntityPacket;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.timestop.TimeStopState;

/**
 * Where a body is taken to be by what is drawn on it outside the level's own pass, and by the view out of its eyes: the same
 * place frame after frame while a stop of time holds it, and one smooth way through a slowed tick, as the level draws the body
 * itself.
 */
public final class HeldBodyPartialTickSmokeTest {
	private static final float[] FRAMES = {0.25F, 0.5F, 0.75F, 0.95F};

	private static DeltaTracker.Timer timer;
	private static FixtureLevel level;

	private HeldBodyPartialTickSmokeTest() {}

	public static void main(String[] args) throws Exception {
		LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		Minecraft minecraft = allocate(Minecraft.class);
		set(Minecraft.class, null, "instance", minecraft);
		timer = new DeltaTracker.Timer(20.0F, 0L, milliseconds -> milliseconds);
		set(Minecraft.class, minecraft, "timer", timer);
		level = allocate(FixtureLevel.class);
		level.ticks = new TickRateManager();
		set(Level.class, level, "isClientSide", true);
		minecraft.level = level;

		List<String> failures = new ArrayList<>();
		check(failures, "a pause", HeldBodyPartialTickSmokeTest::aPauseKeepsTheFrame);
		check(failures, "a free body", HeldBodyPartialTickSmokeTest::aFreeBodyFollowsTheFrame);
		check(failures, "a held body", HeldBodyPartialTickSmokeTest::aHeldBodyStandsStill);
		check(failures, "a slowed body", HeldBodyPartialTickSmokeTest::aSlowedBodyGoesOneWay);
		check(failures, "a frozen level", HeldBodyPartialTickSmokeTest::theGamesOwnFreezeStillCounts);
		if (!failures.isEmpty()) {
			throw new AssertionError(failures.size() + " failed:\n" + String.join("\n", failures));
		}
		System.out.println("HeldBodyPartialTickSmokeTest passed");
	}

	private interface Scene {
		void play() throws Exception;
	}

	private static void check(List<String> failures, String what, Scene scene) throws Exception {
		try {
			scene.play();
		}
		catch (AssertionError failure) {
			failures.add(what + ": " + failure.getMessage());
		}
	}

	private static void aFreeBodyFollowsTheFrame() throws Exception {
		Entity body = body(FixtureBody.class);
		step(body);
		for (float frame : FRAMES) {
			timer.deltaTickResidual = frame;
			for (double at : places(body)) {
				require(Math.abs(at - frame) < 1.0E-5, "drawn at " + at + " in a frame of " + frame);
			}
		}
	}

	/** The Stand of a user this client has not loaded: nobody lets it move. */
	private static void aHeldBodyStandsStill() throws Exception {
		Entity body = body(FixtureStand.class);
		step(body);
		TimeStopState.bindClientPhysicsLevel(level);
		TimeStopState.putClientInstance(level, new TimeStopState.Instance(1, 3, 3, ChunkPos.ZERO, 1, 1, "the_world_time_stop"));
		try {
			double held = Double.NaN;
			for (float frame : FRAMES) {
				timer.deltaTickResidual = frame;
				for (double at : places(body)) {
					held = Double.isNaN(held) ? at : held;
					require(at == held, "slides from " + held + " to " + at + " in a frame of " + frame);
				}
			}
		}
		finally {
			TimeStopState.removeClientInstance(1);
			TimeStopState.bindClientPhysicsLevel(null);
		}
	}

	/** A quarter of the usual rate: one step, a block long, in four of the client's ticks. */
	private static void aSlowedBodyGoesOneWay() throws Exception {
		Entity body = body(FixtureBody.class);
		level.body = body;
		timer.deltaTickResidual = 0.0F;
		ClientEntityTimeFlow.onRate(TrTimeFlowEntityPacket.paced(body.getId(), 0.25F));
		try {
			double[] last = null;
			int steps = 0;
			for (int tick = 0; tick < 16; tick++) {
				level.time++;
				ClientEntityTimeFlow.beginLevelTick(level);
				if (ClientEntityTimeFlow.beginTick(body)) {
					step(body);
					steps++;
				}
				for (float frame : FRAMES) {
					timer.deltaTickResidual = frame;
					double[] now = places(body);
					for (int i = 0; last != null && steps > 1 && i < now.length; i++) {
						double way = now[i] - last[i];
						require(way > -1.0E-5 && way < 0.08, "goes " + way + " blocks from one quarter of a tick to the next, in tick " + tick);
					}
					last = now;
				}
			}
			require(steps == 4, "took " + steps + " steps in 16 ticks at a quarter of the rate");
		}
		finally {
			ClientEntityTimeFlow.onRate(TrTimeFlowEntityPacket.released(body.getId()));
			level.body = null;
		}
	}

	private static void theGamesOwnFreezeStillCounts() throws Exception {
		Entity body = body(FixtureBody.class);
		step(body);
		level.ticks.setFrozen(true);
		// it takes the freeze over with its next tick
		level.ticks.tick();
		timer.updateFrozenState(true);
		try {
			timer.deltaTickResidual = 0.4F;
			for (double at : places(body)) {
				require(at == 1.0, "is drawn at " + at + " while the level is frozen");
			}
		}
		finally {
			level.ticks.setFrozen(false);
			level.ticks.tick();
			timer.updateFrozenState(false);
		}
	}

	/** The rest of the last tick, not the ticks the frame took; and in a pause what it was when the pause began. */
	private static void aPauseKeepsTheFrame() throws Exception {
		Entity body = body(FixtureBody.class);
		step(body);
		timer.deltaTickResidual = 0.0F;
		timer.advanceTime(80L, true);
		double running = places(body)[0];
		require(Math.abs(running - 0.6) < 1.0E-5, "is drawn at " + running + ", 1.6 ticks after the last");
		timer.updatePauseState(true);
		try {
			timer.advanceTime(140L, true);
			for (double at : places(body)) {
				require(Math.abs(at - 0.6) < 1.0E-5, "goes on to " + at + " in a pause");
			}
		}
		finally {
			timer.updatePauseState(false);
		}
	}

	/** How far along x the body is drawn, as each of those who draw on it asks for its place. */
	private static double[] places(Entity body) {
		List<Supplier<Double>> asked = List.of(
				() -> body.getPosition(ClientUtil.partialTick(body)).x,
				() -> body.getPosition(ClientUtil.partialTick(timer, body)).x,
				// the end of a string that is not held itself
				() -> body.getPosition(ClientUtil.partialTickOfOther(body, timer.getGameTimeDeltaPartialTick(true))).x,
				() -> WorldOnScreen.drawnBox(body).getCenter().x,
				() -> MarkerRenderer.entityMarkerPos(body, timer.getGameTimeDeltaPartialTick(true)).x,
				() -> viewFrom(body));
		return asked.stream().mapToDouble(Supplier::get).toArray();
	}

	/** Where the view of one who looks out of this body stands: the game's camera, given the tick the game gives it, by our hook's. */
	private static double viewFrom(Entity body) {
		float frame = level.tickRateManager().isEntityFrozen(body) ? 1.0F : timer.getGameTimeDeltaPartialTick(true);
		Camera camera = new Camera();
		camera.setup(level, body, false, false, ClientUtil.ownPartialTick(body, frame));
		return camera.getPosition().x;
	}

	/** One tick of the body: a block along x. */
	private static void step(Entity body) throws Exception {
		Vec3 from = body.position();
		body.xo = body.xOld = from.x;
		Vec3 to = from.add(1, 0, 0);
		set(Entity.class, body, "position", to);
		body.setBoundingBox(AABB.ofSize(to, 1, 2, 1));
	}

	private static <T extends Entity> T body(Class<T> type) throws Exception {
		T body = allocate(type);
		set(Entity.class, body, "position", Vec3.ZERO);
		set(Entity.class, body, "chunkPosition", ChunkPos.ZERO);
		set(Entity.class, body, "passengers", ImmutableList.of());
		set(Entity.class, body, "dimensions", EntityDimensions.fixed(1, 2));
		set(Entity.class, body, "level", level);
		body.setBoundingBox(AABB.ofSize(Vec3.ZERO, 1, 2, 1));
		body.setId(77);
		return body;
	}

	private static void require(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}

	private static <T> T allocate(Class<T> type) throws ReflectiveOperationException {
		Class<?> unsafe = Class.forName("sun.misc.Unsafe");
		Field instance = unsafe.getDeclaredField("theUnsafe");
		instance.setAccessible(true);
		return type.cast(unsafe.getMethod("allocateInstance", Class.class).invoke(instance.get(null), type));
	}

	private static void set(Class<?> type, Object target, String name, Object value) throws ReflectiveOperationException {
		Field field = type.getDeclaredField(name);
		field.setAccessible(true);
		field.set(target, value);
	}

	/** Never constructed, only allocated, as the Stand below. */
	private static final class FixtureLevel extends ClientLevel {
		private TickRateManager ticks;
		private Entity body;
		private long time;

		private FixtureLevel() {
			super(null, null, null, null, 0, 0, null, null, false, 0L);
		}

		@Override
		public TickRateManager tickRateManager() {
			return ticks;
		}

		@Override
		public Entity getEntity(int id) {
			return body != null && body.getId() == id ? body : null;
		}

		@Override
		public long getGameTime() {
			return time;
		}

		@Override
		public ResourceKey<Level> dimension() {
			return Level.OVERWORLD;
		}
	}

	private static final class FixtureStand extends StandEntity {
		private FixtureStand() {
			super(null, null);
		}

		@Override
		public LivingEntity getUser() {
			return null;
		}

		@Override
		public boolean isSleeping() {
			return false;
		}
	}

	private static final class FixtureBody extends ArmorStand {
		private FixtureBody() {
			super(null, 0, 0, 0);
		}

		@Override
		public boolean isSleeping() {
			return false;
		}
	}
}
