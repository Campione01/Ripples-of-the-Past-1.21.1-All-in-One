package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import rotp.core.api.history.WorldCopies;
import rotp.core.core.JojoMod;
import rotp.core.subsystems.history.copy.OwnData;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.util.OOPMoment;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * What more than one thread reaches on purpose. Pack log of 2026-11-06: a LegacyRandomSource throws when two threads
 * collide on it, and a HashMap iterated from a sound's listener throws when the client thread changes it meanwhile.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OffThreadSharedStateGameTests {
	private static final int RANDOM_DRAWS = 2_000_000;
	private static final int COPY_ROUNDS = 5_000;
	private static final int MAP_ROUNDS = 20_000;
	private static final int MAP_ENTRIES = 32;
	private static final int FIRST_STOP_ID = 1_500_000_000;
	private static final long JOIN_MILLIS = 10_000L;

	private OffThreadSharedStateGameTests() {}

	// In single player the client and server threads both draw from this.
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void sharedRandomHoldsUnderTwoThreads(GameTestHelper helper) throws InterruptedException {
		AtomicReference<Throwable> thrown = new AtomicReference<>();
		Runnable draws = () -> {
			try {
				for (int i = 0; i < RANDOM_DRAWS && thrown.get() == null; i++) {
					OOPMoment.RANDOM.nextInt();
				}
			}
			catch (Throwable failure) {
				thrown.compareAndSet(null, failure);
			}
		};
		Thread first = new Thread(draws, "shared-random-test-1");
		Thread second = new Thread(draws, "shared-random-test-2");
		first.start();
		second.start();
		first.join(JOIN_MILLIS);
		second.join(JOIN_MILLIS);
		helper.assertTrue(!first.isAlive() && !second.isAlive(), "the shared random's draws did not end");
		helper.assertTrue(thrown.get() == null, "two threads collided on the shared random: " + thrown.get());
		helper.succeed();
	}

	// A mod may generate worlds beside the server thread, and each creature saved or read there asks OwnData too. Pack log of
	// 2026-12-28: a chunk was not generated because a copy ended in the middle of that question.
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void aCopyIsWatchedOnItsOwnThreadAlone(GameTestHelper helper) throws InterruptedException {
		List<Boolean> watchedHereAndElsewhere = new ArrayList<>();
		Pig copied = new Pig(EntityType.PIG, helper.getLevel()) {
			@Override
			public void addAdditionalSaveData(CompoundTag tag) {
				super.addAdditionalSaveData(tag);
				if (watchedHereAndElsewhere.isEmpty()) {
					watchedHereAndElsewhere.add(OwnData.watches(this));
					watchedHereAndElsewhere.add(CompletableFuture.supplyAsync(() -> OwnData.watches(this)).join());
				}
			}
		};
		Pig generated = new Pig(EntityType.PIG, helper.getLevel());
		AtomicBoolean done = new AtomicBoolean();
		AtomicReference<Throwable> thrown = new AtomicReference<>();
		Thread generator = new Thread(() -> {
			try {
				while (!done.get()) {
					OwnData.watches(generated);
				}
			}
			catch (Throwable failure) {
				thrown.compareAndSet(null, failure);
			}
		}, "copy-watch-test");
		generator.start();
		try {
			for (int round = 0; round < COPY_ROUNDS && thrown.get() == null; round++) {
				WorldCopies.takeEntity(copied);
			}
		}
		finally {
			done.set(true);
			generator.join(JOIN_MILLIS);
		}
		helper.assertTrue(!generator.isAlive(), "the other thread did not end");
		helper.assertTrue(thrown.get() == null && watchedHereAndElsewhere.equals(List.of(true, false)),
				"a copy has to be watched on its own thread alone, but was here and elsewhere: " + watchedHereAndElsewhere
						+ ", and the other thread broke off with " + thrown.get());
		helper.succeed();
	}

	// PlaySoundEvent asks whether time is stopped here, from whatever thread played the sound.
	@GameTest(template = "empty", timeoutTicks = 20, batch = GameTestBatches.TIME_STOP)
	public static void clientTimeStopReadHoldsWhileTheClientThreadChangesIt(GameTestHelper helper)
			throws InterruptedException {
		ChunkPos far = new ChunkPos(1_000_000, 1_000_000);
		AtomicBoolean done = new AtomicBoolean();
		AtomicReference<Throwable> thrown = new AtomicReference<>();
		Thread reader = new Thread(() -> {
			try {
				while (!done.get()) {
					TimeStopState.getClientDisplayInstance(far);
				}
			}
			catch (Throwable failure) {
				thrown.compareAndSet(null, failure);
			}
		}, "client-time-stop-read-test");
		reader.start();
		try {
			for (int round = 0; round < MAP_ROUNDS && thrown.get() == null; round++) {
				for (int id = FIRST_STOP_ID; id < FIRST_STOP_ID + MAP_ENTRIES; id++) {
					TimeStopState.putClientInstance(new TimeStopState.Instance(id, 200, 200, far, 1, -1,
							"off_thread_read_gametest"));
				}
				for (int id = FIRST_STOP_ID; id < FIRST_STOP_ID + MAP_ENTRIES; id++) {
					TimeStopState.removeClientInstance(id);
				}
			}
		}
		finally {
			done.set(true);
			reader.join(JOIN_MILLIS);
			for (int id = FIRST_STOP_ID; id < FIRST_STOP_ID + MAP_ENTRIES; id++) {
				TimeStopState.removeClientInstance(id);
			}
		}
		helper.assertTrue(!reader.isAlive(), "the reader did not end");
		helper.assertTrue(thrown.get() == null,
				"reading the client's time stops failed while the client thread changed them: " + thrown.get());
		helper.succeed();
	}
}
