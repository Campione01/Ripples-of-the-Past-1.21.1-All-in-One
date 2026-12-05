package rotp.core.gametest;

import java.util.List;
import java.util.Optional;

import com.google.gson.JsonObject;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.server.level.DistanceManager;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.Ticket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.ServerLevelData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.crazydiamond.CrazyDRestoreTerrainAbility;
import rotp.core.impl.stands.crazydiamond.CrazyDRestoreTerrainAbility.TerrainRestoration;
import rotp.core.impl.stands.crazydiamond.brokenblocks.BrokenBlocksChunkData;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.standpower.StandSpecials;
import rotp.core.powersystem.standpower.StandTuning;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CrazyDiamondTerrainChunksGameTests {
	private CrazyDiamondTerrainChunksGameTests() {}

	@GameTest(template = "empty", batch = "crazy_diamond_cold_preview")
	public static void terrainPreviewLeavesColdChunksUnloaded(GameTestHelper helper) {
		EmptyStaminaBarScene scene = new EmptyStaminaBarScene(helper);
		ServerLevel level = helper.getLevel();
		ChunkPos cold = new ChunkPos(GameTestChunkTickets.offGridCell(helper, 62));
		BlockPos center = cold.getBlockAt(8, helper.absolutePos(BlockPos.ZERO).getY() + 12, 8);
		try {
			scene.start("crazy_diamond", 0, 2, "restore_terrain");
			CrazyDRestoreTerrainAbility ability = (CrazyDRestoreTerrainAbility) scene.power.getAbility("restore_terrain");
			helper.assertTrue(!loaded(level, cold), "Fixture: the preview chunk is already loaded");
			var candidates = ability.getFixableBlocksInRange(level, scene.user, center, 1, center::equals);
			helper.assertTrue(!loaded(level, cold), "Restore Terrain preview synchronously loaded a cold chunk");
			helper.assertTrue(candidates.isEmpty(), "The cold chunk contributed a preview candidate");
		}
		finally {
			scene.close();
		}
		helper.succeed();
	}

	@NoGameTestChunkMargin
	@GameTest(template = "empty", timeoutTicks = 400, batch = "crazy_diamond_cold_commit")
	public static void heldTerrainRestoreWaitsForFullChunksBeforeCommit(GameTestHelper helper) {
		EmptyStaminaBarScene scene = new EmptyStaminaBarScene(helper);
		ServerLevel level = helper.getLevel();
		ChunkPos body = new ChunkPos(GameTestChunkTickets.offGridCell(helper, 64));
		ChunkPos cold = new ChunkPos(body.x + 3, body.z);
		int y = helper.absolutePos(BlockPos.ZERO).getY() + 12;
		BlockPos broken = cold.getBlockAt(1, y + 2, 8);
		GameTestChunkTickets bodyTicket = new GameTestChunkTickets(helper);
		GameTestChunkTickets targetTicket = new GameTestChunkTickets(helper);
		StandTuning[] tuned = { null };
		onFinish(helper, () -> {
			scene.close();
			if (tuned[0] != null) {
				tuned[0].restoreDefaults();
			}
			var loaded = level.getChunkSource().getChunkNow(cold.x, cold.z);
			if (loaded != null) {
				CrazyDRestoreTerrainAbility.forgetBrokenBlocks(level, List.of(broken));
				level.removeBlock(broken, false);
			}
		});

		scene.start("crazy_diamond", 0, 2, "restore_terrain");
		tuned[0] = extendRestoreReach(scene);

		bodyTicket.holdChunk(body);
		targetTicket.holdChunk(cold);
		helper.assertTrue(level.getBlockState(broken).isAir(), "Fixture: the recorded block's place is occupied");
		var remembered = CrazyDRestoreTerrainAbility.rememberBrokenBlock(level, broken, Blocks.DIRT.defaultBlockState(),
				Optional.empty(), List.of(new ItemStack(Items.DIRT)));
		helper.assertTrue(remembered != null, "Fixture: could not seed the broken-block record");
		remembered.alwaysKeepNBT = true;
		level.getChunkSource().getChunkNow(cold.x, cold.z).setUnsaved(true);
		targetTicket.release();

		helper.startSequence()
				.thenWaitUntil(() -> helper.assertTrue(!loaded(level, cold), "Waiting for the seeded chunk to unload"))
				.thenExecute(() -> {
					float stamina = scene.power.getMaxStamina();
					scene.user.getInventory().add(new ItemStack(Items.DIRT));
					// Admit the normal hold by the test cell first so the baseline also reaches the commit path.
					helper.assertTrue(scene.pressOnBar("restore_terrain", InputMethod.HOLD, stamina), "Restore Terrain did not start");
					var action = scene.stand.getCurStandAction();
					helper.assertTrue(action instanceof TerrainRestoration, "Fixture: expected the actual terrain action");
					Vec3 camera = Vec3.atBottomCenterOf(body.getBlockAt(14, y, 7));
					scene.user.moveTo(camera.x, camera.y, camera.z, -90, 0);
					scene.stand.moveTo(camera.x, camera.y, camera.z, -90, 0);
					scene.stand.setDeltaMovement(Vec3.ZERO);
					action.setPhaseStart(ActionPhase.PERFORM);
					helper.assertTrue(!loaded(level, cold), "Fixture: moving into range loaded the target before the test tick");
					action.actionTick();
					helper.assertTrue(!loaded(level, cold), "Restore Terrain synchronously loaded a cold chunk on its first perform tick");
					helper.assertTrue(restoreTicket(level, cold) != null, "The held restoration did not request its cold target");
					helper.assertTrue(scene.user.getInventory().countItem(Items.DIRT) == 1 && scene.power.getStamina() == stamina,
							"Restore Terrain paid before its target chunk was FULL");
				})
				.thenWaitUntil(() -> {
					var chunk = level.getChunkSource().getChunkNow(cold.x, cold.z);
					helper.assertTrue(chunk != null && chunk.getBlockState(broken).is(Blocks.DIRT),
							"Waiting for the held action to restore the recorded block");
				})
				.thenExecute(() -> {
					var data = BrokenBlocksChunkData.getExistingData(level.getChunkSource().getChunkNow(cold.x, cold.z));
					helper.assertTrue(data != null && !data.wasBlockBroken(broken), "Successful restoration left the old record active");
					helper.assertTrue(scene.user.getInventory().countItem(Items.DIRT) == 0, "Restoration did not consume its item");
					helper.assertTrue(restoreTicket(level, cold) == null, "Successful restoration left a preparation ticket behind");
				})
				.thenSucceed();
	}

	@GameTest(template = "empty", batch = "crazy_diamond_cold_cancel")
	public static void releaseAndTimeoutRemovePendingRestoreTickets(GameTestHelper helper) {
		assertPendingRestoreReleased(helper, 70, false);
		assertPendingRestoreReleased(helper, 74, true);
		helper.succeed();
	}

	private static void assertPendingRestoreReleased(GameTestHelper helper, int lane, boolean timeOut) {
		EmptyStaminaBarScene scene = new EmptyStaminaBarScene(helper);
		ServerLevel level = scene.level;
		ChunkPos body = new ChunkPos(GameTestChunkTickets.offGridCell(helper, lane));
		ChunkPos cold = new ChunkPos(body.x + 3, body.z);
		GameTestChunkTickets bodyTicket = new GameTestChunkTickets(helper);
		StandTuning tuning = null;
		try {
			scene.start("crazy_diamond", 0, 2, "restore_terrain");
			tuning = extendRestoreReach(scene);
			bodyTicket.holdChunk(body);
			helper.assertTrue(scene.pressOnBar("restore_terrain", InputMethod.HOLD, scene.power.getMaxStamina()),
					"Restore Terrain did not start");
			var action = scene.stand.getCurStandAction();
			helper.assertTrue(action instanceof TerrainRestoration, "Fixture: expected the actual terrain action");
			Vec3 camera = Vec3.atBottomCenterOf(body.getBlockAt(14, scene.user.blockPosition().getY(), 7));
			scene.user.moveTo(camera.x, camera.y, camera.z, -90, 0);
			scene.stand.moveTo(camera.x, camera.y, camera.z, -90, 0);
			action.setPhaseStart(ActionPhase.PERFORM);
			helper.assertTrue(!loaded(level, cold), "Fixture: the preparation chunk is already loaded");
			action.actionTick();
			helper.assertTrue(!loaded(level, cold), "Restore Terrain synchronously loaded a cold chunk instead of preparing it");
			Ticket<?> pending = restoreTicket(level, cold);
			helper.assertTrue(pending != null, "No pending terrain ticket to test");
			if (timeOut) {
				// Advance only the deadline clock while the real chunk task is still pending.
				ServerLevelData clock = level.getServer().getWorldData().overworldData();
				long now = clock.getGameTime();
				try {
					clock.setGameTime(now + pending.getType().timeout());
					action.actionTick();
				}
				finally {
					clock.setGameTime(now);
				}
			}
			else {
				AbilityInput.keyRelease(EmptyStaminaBarScene.KEY, scene.user);
			}
			helper.assertTrue(action.getPhase() != ActionPhase.PERFORM && restoreTicket(level, cold) == null,
					(timeOut ? "Timeout" : "Key release") + " left the restoration pending or retained its ticket");
		}
		finally {
			scene.close();
			if (tuning != null) {
				tuning.restoreDefaults();
			}
			bodyTicket.release();
		}
	}

	private static StandTuning extendRestoreReach(EmptyStaminaBarScene scene) {
		StandTuning tuning = scene.type.getTuning();
		scene.helper.assertTrue(tuning.isDefault(), "Fixture: Crazy Diamond tuning must start at its defaults");
		JsonObject settings = new JsonObject();
		JsonObject special = new JsonObject();
		special.addProperty(StandSpecials.CD_RESTORE_REACH.key(), 36);
		settings.add(StandTuning.SPECIAL, special);
		tuning.applyConfig(settings);
		return tuning;
	}

	private static boolean loaded(ServerLevel level, ChunkPos chunk) {
		return level.getChunkSource().getChunkNow(chunk.x, chunk.z) != null;
	}

	private static Ticket<?> restoreTicket(ServerLevel level, ChunkPos chunk) {
		try {
			var manager = ServerChunkCache.class.getDeclaredField("distanceManager");
			manager.setAccessible(true);
			var tickets = DistanceManager.class.getDeclaredField("tickets");
			tickets.setAccessible(true);
			Object entries = ((Long2ObjectMap<?>) tickets.get(manager.get(level.getChunkSource()))).get(chunk.toLong());
			if (entries instanceof Iterable<?> active) {
				for (Object entry : active) {
					if (entry instanceof Ticket<?> ticket && ticket.getType().toString().equals("rotp_crazy_diamond_terrain")) {
						return ticket;
					}
				}
			}
			return null;
		}
		catch (ReflectiveOperationException error) {
			throw new AssertionError("Could not read Restore Terrain's chunk tickets", error);
		}
	}

	private static void onFinish(GameTestHelper helper, Runnable cleanup) {
		helper.testInfo.addListener(new GameTestListener() {
			@Override public void testStructureLoaded(GameTestInfo test) {}
			@Override public void testPassed(GameTestInfo test, GameTestRunner runner) { cleanup.run(); }
			@Override public void testFailed(GameTestInfo test, GameTestRunner runner) { cleanup.run(); }
			@Override public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) { cleanup.run(); }
		});
	}
}
