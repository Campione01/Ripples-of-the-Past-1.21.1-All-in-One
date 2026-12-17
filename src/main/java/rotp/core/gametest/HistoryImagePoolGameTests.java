package rotp.core.gametest;

import java.util.Arrays;

import rotp.core.api.history.ChainRequest;
import rotp.core.api.history.HistoryParticipant;
import rotp.core.api.history.HistoryParticipants;
import rotp.core.api.history.HistorySession;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WorldHistory;
import rotp.core.core.JojoMod;
import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.history.image.HistoryImagePool;
import rotp.core.subsystems.history.image.TagBytes;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HistoryImagePoolGameTests {
	private HistoryImagePoolGameTests() {}

	private static TagBytes saved(String value) {
		CompoundTag data = new CompoundTag();
		data.putString("name", value);
		return TagBytes.of(data);
	}

	@GameTest(template = "empty", batch = "history_pool_collision")
	public static void equalHashesDoNotMergeDifferentImages(GameTestHelper helper) {
		HistoryImagePool pool = new HistoryImagePool();
		try (var refs = pool.new SessionImageRefs(null)) {
			TagBytes a = refs.retain(saved("Aa"));
			TagBytes b = refs.retain(saved("BB"));
			helper.assertTrue(Arrays.hashCode(a.raw()) == Arrays.hashCode(b.raw())
					&& a != b && !a.sameData(b) && pool.uniqueBytes() == a.size() + b.size(),
					"same length and hash must not merge different NBT");
			helper.assertTrue(refs.retain(saved("BB")) == b, "a collision must not prevent reuse");
		}
		pool.checkEmpty();
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "history_pool_holders")
	public static void repeatedReferencesInsideOneMarkReleaseOnlyOnce(GameTestHelper helper) {
		HistoryImagePool pool = new HistoryImagePool();
		var chain = new HistoryImagePool.ChainImages();
		var mark = pool.new SessionImageRefs(null);
		var point = pool.new SessionImageRefs(chain);
		TagBytes image = point.retain(saved("shared"));
		long size = image.size();
		helper.assertTrue(point.retain(saved("shared")) == image && mark.retain(saved("shared")) == image,
				"the two budgets share the same content");
		point.release(image);
		helper.assertTrue(point.bytes() == size && chain.bytes() == size && pool.uniqueBytes() == size
				&& pool.ownBytes() == size && pool.chainBytes() == size && point.additionalOwnBytes() == 0,
				"removing one slot must keep the other slot");
		point.transferToOwn();
		mark.close();
		helper.assertTrue(pool.chainBytes() == 0 && chain.bytes() == 0 && pool.ownBytes() == size
				&& image.decode().getString("name").equals("shared"), "the landing owns the remaining reference");
		point.release(image);
		point.close();
		point.close();
		pool.checkEmpty();
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "history_pool_pin", timeoutTicks = 40)
	public static void aCloseInsideAnOuterJournalWaitsForRecovery(GameTestHelper helper) {
		var scene = new WorldHistoryScene(helper);
		var session = scene.open("pinned");
		var runtime = HistoryRuntime.of(scene.server);
		boolean[] protectedUntilUndo = { false };
		helper.runAfterDelay(1, () -> WorldHistory.runAtSafePoint(scene.server, () -> {
			var rewind = session.prepareRewind(RewindRequest.EVERYTHING);
			var entry = rewind.asJournalEntry("pinned_rewind");
			entry.apply().run();
			session.close();
			protectedUntilUndo[0] = session.state() == HistorySession.State.OPEN;
			entry.inverse().run();
			protectedUntilUndo[0] &= !rewind.applied();
		}));
		helper.runAfterDelay(2, () -> {
			helper.assertTrue(protectedUntilUndo[0] && session.state() == HistorySession.State.CLOSED,
					"the outer journal must finish using the mark before its deferred close");
			runtime.images.checkEmpty();
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = "history_pool_abort", timeoutTicks = 30)
	public static void anInterruptedMarkCannotReopenOrKeepImages(GameTestHelper helper) {
		var scene = new WorldHistoryScene(helper);
		var runtime = HistoryRuntime.of(scene.server);
		var session = scene.open("abort_mid_capture");
		var participant = new HistoryParticipant() {
			@Override
			public ResourceLocation id() {
				return JojoMod.resLoc("gametest_abort_mid_capture");
			}

			@Override
			public CompoundTag captureAtMark(MinecraftServer server, HistorySession capturing) {
				if (session == capturing) capturing.close();
				return new CompoundTag();
			}
		};
		HistoryParticipants.register(participant);
		scene.afterTest(() -> HistoryParticipants.unregister(participant.id()));
		helper.runAfterDelay(1, () -> {
			helper.assertTrue(session.state() == HistorySession.State.CLOSED && session.usage().bytes() == 0
					&& !HistoryRuntime.anySession, "a callback closed the mark before publication");
			runtime.images.checkEmpty();
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = "history_pool_unclaimed", timeoutTicks = 35)
	public static void anUntakenLandingReleasesItsImages(GameTestHelper helper) {
		var scene = new WorldHistoryScene(helper);
		var runtime = HistoryRuntime.of(scene.server);
		var chain = WorldHistory.openChain(scene.server, ChainRequest.of(JojoMod.resLoc("unclaimed"), 4, 2)).session();
		scene.track(chain);
		boolean[] committed = { false };
		helper.runAfterDelay(6, () -> WorldHistory.runAtSafePoint(scene.server, () -> {
			committed[0] = chain.prepareRewind(RewindRequest.EVERYTHING).run() && runtime.ownSessionCount() == 1;
		}));
		helper.runAfterDelay(9, () -> {
			helper.assertTrue(committed[0] && chain.takeLanding() == null && runtime.ownSessionCount() == 0
					&& runtime.wholeWorldBytes() == 0, "a landing nobody claimed still owns history");
			chain.close();
			runtime.images.checkEmpty();
			helper.succeed();
		});
	}
}
