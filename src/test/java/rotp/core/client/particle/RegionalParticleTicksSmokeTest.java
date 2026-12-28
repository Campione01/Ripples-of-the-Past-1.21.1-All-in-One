package rotp.core.client.particle;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import javax.annotation.Nullable;

import rotp.core.api.client.time.ClientRegionalTimeDilationTickAccumulator;
import rotp.core.mixin.client.time.ParticleEngineRegionalTimeDilationMixin;
import rotp.core.mixin.client.time.ParticleRegionalTimeDilationStateMixin;

/**
 * One particle engine ticked the way AsyncParticles ticks it: every round its live particles are split among worker
 * threads, each particle on one thread and on another one the next round; after a round the engine drops the dead
 * particles, and every generation it clears them all and adds new ones.
 */
public final class RegionalParticleTicksSmokeTest {
	private static final int THREADS = 8;
	private static final int PARTICLES = 12_000;
	private static final int GENERATIONS = 8;
	private static final int ROUNDS_PER_GENERATION = 30;
	private static final long TIMEOUT_SECONDS = 60L;

	private RegionalParticleTicksSmokeTest() {}

	public static void main(String[] args) {
		run();
	}

	public static void run() {
		verifyParallelEngine();
		verifyVanillaFactorWritesNothing();
		verifyBudgetLivesOnTheParticle();
		verifyNoSharedTable();
		verifyPhantomTintStaysOnClientThread();
		verifySlowTimerCountsOnce();
	}

	/**
	 * RB-08: inside a 0.25 field the local client timer already runs at 0.25 and the engine hook took another 0.25 off
	 * every particle, so they moved at 1/16. Real ticks here: a client tick comes every 1 / timer real ticks.
	 */
	private static void verifySlowTimerCountsOnce() {
		float[][] cases = {
				{ 0.25F, 0.25F, 0.25F },
				{ 0.25F, 1.0F, 0.25F },
				{ 0.125F, 0.5F, 0.125F },
				{ 1.0F, 0.25F, 0.25F },
				{ 0.5F, 0.25F, 0.25F },
				{ 1.0F, 1.0F, 1.0F }
		};
		int realTicks = 400;
		for (float[] row : cases) {
			float particleFactor = row[0];
			float timerFactor = row[1];
			int clientTicks = Math.round(realTicks * timerFactor);
			FakeParticle particle = new FakeParticle(Kind.VANILLA);
			int logicalTicks = 0;
			for (int tick = 0; tick < clientTicks; tick++) {
				if (!RegionalParticleTicks.skipsTick(particle,
						RegionalParticleTicks.tickFactor(particleFactor, timerFactor))) {
					logicalTicks++;
				}
			}
			int expected = Math.round(realTicks * row[2]);
			check(logicalTicks == expected,
					"particle factor " + particleFactor + " under timer " + timerFactor + " ran " + logicalTicks
							+ " ticks in " + realTicks + " real ticks, expected " + expected);
		}

		Path root = Path.of(System.getProperty("user.dir"));
		String engine = read(root.resolve(
				"src/main/java/rotp/core/mixin/client/time/ParticleEngineRegionalTimeDilationMixin.java"));
		check(engine.contains("float factor = RegionalParticleTicks.tickFactor(")
						&& engine.contains("ClientTimerRegionalFactor.current());"),
				"the particle hook applies the client timer's slowdown a second time");
		String timer = read(root.resolve(
				"src/main/java/rotp/core/mixin/client/time/DeltaTrackerTimerRegionalTimeDilationMixin.java"))
				.replace("\r\n", "\n");
		check(timer.contains("ClientTimerRegionalFactor.set(factor);\n\t\treturn targetMillisecondsPerTick / factor;"),
				"the timer hook no longer tells particles the factor it runs at");
	}

	private static void verifyParallelEngine() {
		Engine engine = new Engine();
		int rounds = GENERATIONS * ROUNDS_PER_GENERATION;
		AtomicInteger failures = new AtomicInteger();
		AtomicReference<Throwable> firstFailure = new AtomicReference<>();
		CyclicBarrier barrier = new CyclicBarrier(THREADS, engine::endRound);
		CountDownLatch finished = new CountDownLatch(THREADS);
		List<Thread> workers = new ArrayList<>(THREADS);
		for (int worker = 0; worker < THREADS; worker++) {
			int lane = worker;
			Thread thread = new Thread(() -> {
				try {
					for (int round = 0; round < rounds; round++) {
						List<FakeParticle> live = engine.live;
						for (int index = 0; index < live.size(); index++) {
							if ((index + round) % THREADS == lane) {
								try {
									tickParticle(live.get(index));
								}
								catch (RuntimeException | Error failure) {
									failures.incrementAndGet();
									firstFailure.compareAndSet(null, failure);
								}
							}
						}
						barrier.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
					}
				}
				catch (InterruptedException | BrokenBarrierException | TimeoutException stalled) {
					failures.incrementAndGet();
					firstFailure.compareAndSet(null, stalled);
				}
				finally {
					finished.countDown();
				}
			}, "regional-particle-worker-" + worker);
			thread.setDaemon(true);
			workers.add(thread);
			thread.start();
		}
		try {
			check(finished.await(TIMEOUT_SECONDS * 2L, TimeUnit.SECONDS),
					"a particle worker never finished its rounds:" + stuckWorkers(workers));
		}
		catch (InterruptedException interrupted) {
			throw new AssertionError("interrupted while waiting for the particle workers", interrupted);
		}
		if (failures.get() != 0) {
			throw new AssertionError(failures.get() + " failures on parallel particle workers, first:",
					firstFailure.get());
		}

		check(engine.retired.size() == GENERATIONS * PARTICLES && engine.live.isEmpty(),
				"the engine lost track of its particle generations");
		int mismatches = 0;
		String first = null;
		for (FakeParticle particle : engine.retired) {
			Tally actual = particle.tally();
			Tally expected = expected(particle.kind);
			if (!actual.equals(expected) || particle.deadTicks != 0) {
				mismatches++;
				if (first == null) {
					first = particle.kind + " " + actual + " dead ticks " + particle.deadTicks
							+ ", expected " + expected;
				}
			}
		}
		check(mismatches == 0,
				mismatches + " particles ticked differently on parallel workers, first: " + first);
	}

	private static String stuckWorkers(List<Thread> workers) {
		StringBuilder stuck = new StringBuilder();
		for (Thread worker : workers) {
			if (worker.isAlive()) {
				stuck.append('\n').append(worker.getName());
				StackTraceElement[] frames = worker.getStackTrace();
				for (int frame = 0; frame < Math.min(frames.length, 8); frame++) {
					stuck.append("\n\tat ").append(frames[frame]);
				}
			}
		}
		return stuck.toString();
	}

	/** ParticleEngine.tickParticle: the regional HEAD hook, then the particle's own tick when it is not skipped. */
	private static void tickParticle(FakeParticle particle) {
		if (!particle.alive) {
			particle.deadTicks++;
			return;
		}
		float factor = particle.kind.factor(particle.age++);
		if (RegionalParticleTicks.skipsTick(particle, factor)) {
			particle.skippedTicks++;
			return;
		}
		if (++particle.logicalTicks >= particle.kind.lifetime()) {
			particle.alive = false;
		}
	}

	private static Tally expected(Kind kind) {
		return switch (kind) {
			case VANILLA -> new Tally(30, 30, 0, 0);
			case HALF -> new Tally(30, 15, 15, 1);
			case QUARTER -> new Tally(30, 7, 23, 1);
			case SWITCHING -> new Tally(30, 20, 10, 10);
			case MORTAL -> new Tally(20, 2, 18, 1);
		};
	}

	private static void verifyVanillaFactorWritesNothing() {
		FakeParticle particle = new FakeParticle(Kind.VANILLA);
		for (int tick = 0; tick < 1000; tick++) {
			check(!RegionalParticleTicks.skipsTick(particle, 1.0F),
					"a vanilla factor skipped a particle tick");
		}
		check(particle.writes == 0 && particle.budget == null,
				"a vanilla factor wrote particle tick state");
	}

	private static void verifyBudgetLivesOnTheParticle() {
		FakeParticle first = new FakeParticle(Kind.HALF);
		FakeParticle second = new FakeParticle(Kind.HALF);
		check(RegionalParticleTicks.skipsTick(first, 0.75F)
						&& first.writes == 1
						&& first.budget != null,
				"the first dilated tick did not keep its budget on the particle");
		ClientRegionalTimeDilationTickAccumulator kept = first.budget;
		check(RegionalParticleTicks.skipsTick(second, 0.5F)
						&& !RegionalParticleTicks.skipsTick(second, 0.5F)
						&& second.writes == 1,
				"a second particle did not keep a budget of its own");
		check(!RegionalParticleTicks.skipsTick(first, 0.25F)
						&& first.budget == kept
						&& first.writes == 1,
				"a particle's budget was replaced or shared with another particle");
		check(!RegionalParticleTicks.skipsTick(first, 1.0F)
						&& first.budget == null
						&& first.writes == 2,
				"leaving the region did not drop the particle's budget");
		check(!RegionalParticleTicks.skipsTick(first, 1.0F) && first.writes == 2,
				"a dropped budget was written again at a vanilla factor");
		check(RegionalParticleTicks.skipsTick(first, 0.75F) && first.writes == 3,
				"re-entering a region reused a stale budget");
	}

	private static void verifyNoSharedTable() {
		check(ParticleEngineRegionalTimeDilationMixin.class.getDeclaredFields().length == 0,
				"the ParticleEngine mixin keeps particle tick state on the engine again");
		check(RegionalParticleTicks.class.getDeclaredFields().length == 0,
				"regional particle ticks keep state shared between particles");
		Field[] fields = ParticleRegionalTimeDilationStateMixin.class.getDeclaredFields();
		check(fields.length == 1
						&& fields[0].getType() == ClientRegionalTimeDilationTickAccumulator.class
						&& Modifier.isPrivate(fields[0].getModifiers())
						&& !Modifier.isStatic(fields[0].getModifiers())
						&& RegionalParticleTicks.Holder.class.isAssignableFrom(
								ParticleRegionalTimeDilationStateMixin.class),
				"the particle no longer holds its own regional tick budget");
	}

	private static void verifyPhantomTintStaysOnClientThread() {
		String phantom = read(Path.of(System.getProperty("user.dir")).resolve(
				"src/main/java/rotp/core/mixin/client/phantom/ParticleEnginePhantomMixin.java"));
		check(phantom.contains("if (!PhantomContext.active || !Minecraft.getInstance().isSameThread()) {"),
				"a particle added off the client thread can take a phantom moment's look");
	}

	private static String read(Path path) {
		try {
			return Files.readString(path);
		}
		catch (IOException error) {
			throw new AssertionError("failed to read " + path, error);
		}
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}

	private enum Kind {
		VANILLA,
		HALF,
		QUARTER,
		SWITCHING,
		MORTAL;

		private float factor(int age) {
			return switch (this) {
				case VANILLA -> 1.0F;
				case HALF -> 0.5F;
				case QUARTER -> 0.25F;
				case SWITCHING -> age / 3 % 2 == 0 ? 0.5F : 1.0F;
				case MORTAL -> 0.1F;
			};
		}

		private int lifetime() {
			return this == MORTAL ? 2 : Integer.MAX_VALUE;
		}
	}

	private record Tally(int age, int logicalTicks, int skippedTicks, int writes) {}

	/** Owned by whichever thread runs the barrier action, which happens before every worker's next round. */
	private static final class Engine {
		private final List<FakeParticle> retired = new ArrayList<>();
		private List<FakeParticle> generation = List.of();
		private List<FakeParticle> live = List.of();
		private int round;

		private Engine() {
			startGeneration();
		}

		private void endRound() {
			round++;
			List<FakeParticle> survivors = new ArrayList<>(live.size());
			for (FakeParticle particle : live) {
				if (particle.alive) {
					survivors.add(particle);
				}
			}
			live = survivors;
			if (round % ROUNDS_PER_GENERATION == 0) {
				retired.addAll(generation);
				if (round < GENERATIONS * ROUNDS_PER_GENERATION) {
					startGeneration();
				}
				else {
					generation = List.of();
					live = List.of();
				}
			}
		}

		private void startGeneration() {
			Kind[] kinds = Kind.values();
			List<FakeParticle> particles = new ArrayList<>(PARTICLES);
			for (int index = 0; index < PARTICLES; index++) {
				particles.add(new FakeParticle(kinds[index % kinds.length]));
			}
			generation = particles;
			live = new ArrayList<>(particles);
		}
	}

	private static final class FakeParticle implements RegionalParticleTicks.Holder {
		private final Kind kind;
		@Nullable
		private ClientRegionalTimeDilationTickAccumulator budget;
		private boolean alive = true;
		private int age;
		private int logicalTicks;
		private int skippedTicks;
		private int writes;
		private int deadTicks;

		private FakeParticle(Kind kind) {
			this.kind = kind;
		}

		private Tally tally() {
			return new Tally(age, logicalTicks, skippedTicks, writes);
		}

		@Override
		@Nullable
		public ClientRegionalTimeDilationTickAccumulator jojo_ripples$regionalTickBudget() {
			return budget;
		}

		@Override
		public void jojo_ripples$setRegionalTickBudget(@Nullable ClientRegionalTimeDilationTickAccumulator budget) {
			this.budget = budget;
			writes++;
		}
	}
}
