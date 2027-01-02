package rotp.core.gametest;

import java.util.Arrays;

import rotp.core.api.entity.EntityWeaknesses;
import rotp.core.api.history.ChainRequest;
import rotp.core.api.history.HistoryParticipant;
import rotp.core.api.history.HistoryParticipants;
import rotp.core.api.history.HistorySession;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WorldHistory;
import rotp.core.core.JojoMod;
import rotp.core.mechanics.CoreWeaknesses;
import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.history.image.HistoryImagePool;
import rotp.core.subsystems.history.image.TagBytes;
import rotp.core.subsystems.history.session.EntityLedger;
import rotp.core.subsystems.history.session.WholeWorldSessionImpl;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EntityType;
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

	@GameTest(template = "empty", batch = "history_pool_kept", timeoutTicks = 30)
	public static void replacingAndRemovingKeptAttachmentsReleasesTheirImages(GameTestHelper helper) {
		var scene = new WorldHistoryScene(helper);
		var horse = helper.spawn(EntityType.SKELETON_HORSE, 2, 2, 2);
		var session = (WholeWorldSessionImpl) scene.open("kept_attachments");
		var runtime = HistoryRuntime.of(scene.server);
		helper.runAfterDelay(1, () -> {
			var pool = runtime.images;
			long unique = pool.uniqueBytes();
			long owned = pool.ownBytes();
			long used = session.usage().bytes();
			// The mark also notes where the horse went out of memory, once however often it leaves.
			long noted = EntityLedger.BYTES_PER_CREATED + EntityLedger.BYTES_PER_PLACE;
			// Deliver two leave notifications without a join in between: a join would clear the first image.
			helper.assertTrue(EntityWeaknesses.setSuppression(horse, CoreWeaknesses.HAMON, CoreWeaknesses.HALF),
					"the horse must have a kept weakness grade");
			runtime.entityLeft(horse);
			TagBytes first = session.ledger.keptAttachments.get(horse.getUUID());
			helper.assertTrue(first != null && pool.uniqueBytes() == unique + first.size()
					&& pool.ownBytes() == owned + first.size()
					&& session.usage().bytes() == used + noted + first.size(),
					"the mark must own one kept image and its ledger entry");

			helper.assertTrue(EntityWeaknesses.setSuppression(horse, CoreWeaknesses.HAMON, CoreWeaknesses.FULL),
					"the kept weakness grade must change");
			runtime.entityLeft(horse);
			TagBytes second = session.ledger.keptAttachments.get(horse.getUUID());
			helper.assertTrue(second != null && !first.sameData(second) && pool.uniqueBytes() == unique + second.size()
					&& pool.ownBytes() == owned + second.size()
					&& session.usage().bytes() == used + noted + second.size(),
					"replacing the grade must release its old image and reuse the ledger entry");

			runtime.entityJoined(horse, true);
			helper.assertTrue(!session.ledger.keptAttachments.containsKey(horse.getUUID())
					&& pool.uniqueBytes() == unique && pool.ownBytes() == owned && session.usage().bytes() == used,
					"rejoining must release the last kept image and its ledger entry before the mark closes");
			helper.succeed();
		});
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

	@GameTest(template = "empty", batch = "history_pool_shutdown")
	public static void productionShutdownReportsAndClearsOutstandingImages(GameTestHelper helper) {
		var errors = new java.util.ArrayList<String>();
		var pool = new HistoryImagePool();
		TagBytes image = pool.new SessionImageRefs(null).retain(saved("lost"));
		pool.new SessionImageRefs(new HistoryImagePool.ChainImages()).retain(image);
		pool.finish(false, errors::add);
		pool.checkEmpty();
		pool.finish(false, errors::add);
		helper.assertTrue(errors.size() == 1 && errors.getFirst().contains("unique=" + image.size())
				&& errors.getFirst().contains("own=" + image.size()) && errors.getFirst().contains("chain=" + image.size()),
				"production shutdown must report the imbalance once and clear the pool: " + errors);

		var strict = new HistoryImagePool();
		strict.new SessionImageRefs(null).retain(image);
		try {
			strict.finish(true, errors::add);
			helper.fail("development shutdown missed an unowned image");
		}
		catch (IllegalStateException expected) {
			strict.checkEmpty();
		}
		helper.succeed();
	}
}
