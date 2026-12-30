package rotp.core.gametest;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.history.HistoryCloseReason;
import rotp.core.api.history.HistorySession;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.time.event.RewindStartEvent;
import rotp.core.core.JojoMod;
import rotp.core.init.power.ModStands;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.subsystems.ServerDuplicateCounter.StandHolders;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SurvivingMarkGameTests {
	private static final String BATCH = "jojo_ripples_surviving_mark_";

	private SurvivingMarkGameTests() {}

	private static WholeWorldRequest square(WorldHistoryScene scene, ServerPlayer owner) {
		return WholeWorldRequest.of(JojoMod.resLoc("gametest_survivor"), owner.getUUID(),
				new WholeWorldRequest.Square(scene.level.dimension(), new ChunkPos(scene.at(2, 2, 2)), 1))
				.surviveRewinds().keepSavedData("gametest").withCloseOnOwnerLogout(false);
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "start")
	public static void theStartHoldsWhatTheWorldRewindTakesAway(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		ServerPlayer user = scene.player(1.5, 2, 1.5);
		ServerPlayer owner = scene.player(3.5, 2, 1.5);
		BlockPos chest = scene.at(1, 2, 3);
		BlockPos block = scene.at(2, 2, 3);
		scene.level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
		Pig first = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(3, 2, 3));
		List<String> prior = StandHolders.get(scene.server).discRecords();
		scene.afterTest(() -> StandHolders.get(scene.server).discRecords().stream().filter(id -> !prior.contains(id))
				.toList().forEach(StandHolders.get(scene.server)::removeDiscRecord));
		WholeWorldSession world = scene.open("before_blast");
		WholeWorldSession[] mark = new WholeWorldSession[1];
		UUID[] born = new UUID[1];
		UUID[] disc = new UUID[1];
		AABB region = new AABB(block).inflate(160);
		Consumer<RewindStartEvent> listener = event -> {
			if (event.getSource().equals(world.source())) {
				helper.assertTrue(event.getLevel() == scene.level && event.getRewinder() == user
						&& event.getRegion().equals(region) && user.position().equals(event.getOrigin()), "wrong start");
				helper.assertTrue(mark[0] == null, "two announcements");
				mark[0] = scene.open(square(scene, owner));
			}
		};
		NeoForge.EVENT_BUS.addListener(RewindStartEvent.class, listener);
		scene.afterTest(() -> NeoForge.EVENT_BUS.unregister(listener));
		helper.runAfterDelay(1, () -> {
			first.remove(Entity.RemovalReason.KILLED);
			born[0] = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(3, 2, 3)).getUUID();
			scene.level.setBlockAndUpdate(block, Blocks.GOLD_BLOCK.defaultBlockState());
			Container box = (Container) scene.level.getBlockEntity(chest);
			box.setItem(0, new ItemStack(Items.EMERALD, 7));
			ItemStack record = StandDiscItem.withStand(new StandInstance(ModStands.STAR_PLATINUM.get()));
			StandDiscItem.markPutOut(user, record);
			disc[0] = StandDiscItem.discId(record);
			box.setItem(1, record);
			PowerClass.STAND.attachGet(owner).setStand(ModStands.HIEROPHANT_GREEN.get());
			owner.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 3));
			owner.getEnderChestInventory().setItem(0, new ItemStack(Items.REDSTONE));
			owner.setHealth(11);
			WorldHistorySquareGameTests.send(owner, scene.at(4, 2, 1));
			RewindStartEvent.post(user, scene.level, region, world.source(), user.position());
			scene.rewind(world, RewindRequest.by(user.getUUID()));
		});
		helper.runAfterDelay(2, () -> {
			scene.rewound();
			helper.assertTrue(mark[0].state() == HistorySession.State.OPEN && mark[0].markGameTime() > world.markGameTime(),
					"the later mark must stand");
			helper.assertTrue(scene.level.getBlockState(block).isAir() && ((Container) scene.level.getBlockEntity(chest)).isEmpty()
					&& scene.level.getEntity(first.getUUID()) != null && scene.level.getEntity(born[0]) == null
					&& scene.online(owner.getUUID()).getInventory().getItem(0).isEmpty(), "the world did not go back");
			scene.rewind(mark[0], RewindRequest.by(owner.getUUID()));
		});
		helper.runAfterDelay(3, () -> {
			scene.rewound();
			Container box = (Container) scene.level.getBlockEntity(chest);
			ServerPlayer back = scene.online(owner.getUUID());
			helper.assertTrue(scene.level.getBlockState(block).is(Blocks.GOLD_BLOCK) && box.countItem(Items.EMERALD) == 7
					&& disc[0].equals(StandDiscItem.discId(box.getItem(1))) && StandHolders.get(scene.server).isOnRecord(disc[0]),
					"the block, its neighbour's contents and the disc record must return");
			helper.assertTrue(scene.level.getEntity(first.getUUID()) == null && scene.level.getEntity(born[0]) instanceof Pig,
					"only the pig alive at the announcement belongs here");
			helper.assertTrue(back.getInventory().countItem(Items.DIAMOND) == 3 && back.getEnderChestInventory().getItem(0).is(Items.REDSTONE)
					&& back.blockPosition().equals(scene.at(4, 2, 1)) && back.getHealth() == 11
					&& PowerClass.STAND.attachGet(back).getPowerType() == ModStands.HIEROPHANT_GREEN.get()
					&& ModStands.HIEROPHANT_GREEN.getId().equals(StandHolders.get(scene.server).getHeld(owner.getUUID())),
					"the holder must come back whole");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "square")
	public static void aSquareOnlySparesForeignOptedInMarks(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		ServerPlayer user = scene.player(1.5, 2, 1.5);
		ServerPlayer owner = scene.player(3.5, 2, 1.5);
		WholeWorldSession early = WorldHistorySquareGameTests.open(scene, "earlier");
		WholeWorldSession[] marks = new WholeWorldSession[3];
		helper.runAfterDelay(1, () -> {
			marks[0] = scene.open(square(scene, owner));
			marks[1] = scene.open(square(scene, user));
			marks[2] = scene.open(WholeWorldRequest.of(JojoMod.resLoc("ordinary"), owner.getUUID(), square(scene, owner).square()));
			scene.rewind(early, RewindRequest.by(user.getUUID()));
		});
		helper.runAfterDelay(2, () -> {
			scene.rewound();
			helper.assertTrue(marks[0].state() == HistorySession.State.OPEN
					&& marks[1].closeReason() == HistoryCloseReason.MARK_UNDONE
					&& marks[2].closeReason() == HistoryCloseReason.MARK_UNDONE, "only the foreign opt-in stands");
			helper.succeed();
		});
	}
}
