package rotp.core.gametest;

import java.util.List;

import rotp.core.api.history.RewindRequest;
import rotp.core.core.JojoMod;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BlastOriginsGameTests {
	private static final String BATCH = "jojo_ripples_blast_origins_";
	private final WorldHistoryScene scene;
	private final ServerPlayer user;
	private final BlockPos at;
	private final Item item;
	private final int count;

	@GameTest(template = "empty", timeoutTicks = 50, batch = BATCH + "ore")
	public static void aDiamondFromTntDoesNotComeBackAsOre(GameTestHelper helper) {
		new BlastOriginsGameTests(helper, false).blast(false);
	}

	@GameTest(template = "empty", timeoutTicks = 50, batch = BATCH + "lit")
	public static void theOreStillPaysWhenTheFuseWasLitAtTheMark(GameTestHelper helper) {
		new BlastOriginsGameTests(helper, false).blast(true);
	}

	@GameTest(template = "empty", timeoutTicks = 50, batch = BATCH + "chest")
	public static void theChestPaysForEverySwordTheBlastThrewOut(GameTestHelper helper) {
		new BlastOriginsGameTests(helper, true).blast(false);
	}

	private BlastOriginsGameTests(GameTestHelper helper, boolean chest) {
		scene = new WorldHistoryScene(helper);
		at = scene.at(2, 2, 2);
		user = scene.player(0.5, 2, 0.5);
		user.setGameMode(GameType.SURVIVAL);
		// Confine the blast and its drops to this scene.
		for (BlockPos pos : BlockPos.betweenClosed(at.offset(-1, -1, -1), at.offset(1, 2, 1))) {
			if (!pos.equals(at) && !pos.equals(at.above())) scene.level.setBlockAndUpdate(pos, Blocks.OBSIDIAN.defaultBlockState());
		}
		scene.level.setBlockAndUpdate(at, (chest ? Blocks.CHEST : Blocks.DIAMOND_ORE).defaultBlockState());
		item = chest ? Items.DIAMOND_SWORD : Items.DIAMOND;
		count = chest ? 27 : 1;
		if (chest) {
			Container stored = (Container) scene.level.getBlockEntity(at);
			for (int i = 0; i < count; i++) stored.setItem(i, new ItemStack(item));
			stored.setChanged();
		}
	}

	private void light(int fuse) {
		Vec3 here = at.above().getBottomCenter();
		PrimedTnt tnt = new PrimedTnt(scene.level, here.x, here.y, here.z, user);
		tnt.setDeltaMovement(Vec3.ZERO);
		tnt.setFuse(fuse);
		scene.helper.assertTrue(scene.level.addFreshEntity(tnt), "TNT must enter the level");
	}

	private void blast(boolean alreadyLit) {
		check(count, 0, 0);
		if (alreadyLit) light(4);
		var mark = WorldHistorySquareGameTests.open(scene, "tnt");
		if (!alreadyLit) scene.helper.runAfterDelay(2, () -> light(2));
		scene.helper.runAfterDelay(17, () -> {
			check(0, count, 0);
			user.moveTo(at.getBottomCenter());
			drops().forEach(drop -> drop.playerTouch(user));
			check(0, 0, count);
			scene.rewind(mark, RewindRequest.EVERYTHING.leaving(user.getUUID()).withoutWhatOthersGot());
			scene.helper.runAfterDelay(1, () -> {
				scene.rewound();
				check(0, 0, count);
				scene.helper.assertTrue(item == Items.DIAMOND ? scene.level.isEmptyBlock(at)
						: scene.level.getBlockEntity(at) instanceof Container chest && chest.isEmpty(),
						"only the empty chest should return");
				if (alreadyLit) scene.helper.runAfterDelay(2, () -> {
					check(0, 0, count);
					scene.helper.succeed();
				});
				else scene.helper.succeed();
			});
		});
	}

	private List<ItemEntity> drops() {
		return scene.level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(3),
				drop -> drop.isAlive() && drop.getItem().is(item));
	}

	private void check(int source, int ground, int bag) {
		int held = scene.level.getBlockState(at).is(Blocks.DIAMOND_ORE) ? 1
				: scene.level.getBlockEntity(at) instanceof Container chest ? chest.countItem(item) : 0;
		var actual = List.of(held, drops().stream().mapToInt(drop -> drop.getItem().getCount()).sum(),
				user.getInventory().countItem(item));
		scene.helper.assertTrue(actual.equals(List.of(source, ground, bag)), "source, ground, bag " + actual);
	}
}
