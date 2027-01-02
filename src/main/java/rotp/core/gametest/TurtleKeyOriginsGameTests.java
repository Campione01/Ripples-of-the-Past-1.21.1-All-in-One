package rotp.core.gametest;

import java.util.List;
import java.util.UUID;

import rotp.core.api.history.RewindRequest;
import rotp.core.core.JojoMod;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.ModItems;
import rotp.core.init.power.ModStands;
import rotp.core.mrpresident.CocoJumboTurtleEntity;
import rotp.core.mrpresident.MrPresidentKeyItem;
import rotp.core.mrpresident.MrPresidentRoomStateOwner;
import rotp.core.powersystem.PowerClass;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TurtleKeyOriginsGameTests {
	private final WorldHistoryScene scene;
	private final ServerPlayer taker;
	private final ServerPlayer user;
	private final CocoJumboTurtleEntity turtle;
	private final UUID roomId;
	private final AABB square;

	private TurtleKeyOriginsGameTests(GameTestHelper helper) {
		scene = new WorldHistoryScene(helper);
		scene.floor(2);
		taker = scene.player(0.5, 2, 2.5);
		user = scene.player(4.5, 2, 2.5);
		taker.setGameMode(GameType.SURVIVAL);
		user.setGameMode(GameType.SURVIVAL);
		turtle = helper.spawnWithNoFreeWill(ModEntityTypes.COCO_JUMBO_TURTLE.get(), 2, 2, 2);
		var room = MrPresidentRoomFixture.reserved(helper, turtle.getUUID(), UUID.randomUUID(), 16);
		scene.afterTest(room::close);
		roomId = room.rooms.getForTurtle(turtle.getUUID()).roomId();
		PowerClass.STAND.attachGet(turtle).setStand(ModStands.MR_PRESIDENT.get());
		ChunkPos center = new ChunkPos(scene.at(2, 2, 2));
		square = new AABB(center.getMinBlockX() - 16, scene.level.getMinBuildHeight(), center.getMinBlockZ() - 16,
				center.getMaxBlockX() + 17, scene.level.getMaxBuildHeight(), center.getMaxBlockZ() + 17);
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = "jojo_ripples_turtle_key_origins")
	public static void theKeyTakenFromAStayingTurtleCanOpenItsRoomAgain(GameTestHelper helper) {
		new TurtleKeyOriginsGameTests(helper).takeKey();
	}

	private void takeKey() {
		user.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.MR_PRESIDENT_KEY.get()));
		interact(user);
		expect("at the mark", new Keys(0, 0, 1, 0));
		var mark = WorldHistorySquareGameTests.open(scene, "turtle_key");
		scene.helper.runAfterDelay(2, () -> {
			interact(taker);
			expect("after taking the key", new Keys(1, 0, 0, 0));
			ItemStack key = taker.getMainHandItem().copy();
			scene.helper.assertTrue(key.getItem() instanceof MrPresidentKeyItem item
					&& turtle.getUUID().equals(item.getAssignedTurtleUuid(key)), "the key must belong to this turtle");
			scene.rewind(mark, RewindRequest.EVERYTHING.leaving(user.getUUID(), turtle.getUUID()).withoutWhatOthersGot());
			scene.helper.runAfterDelay(1, () -> {
				scene.rewound();
				expect("after the rewind", new Keys(0, 0, 0, 1));
				ItemEntity returned = drops().getFirst();
				scene.helper.assertTrue(ItemStack.isSameItemSameComponents(key, returned.getItem()),
						"the returned key lost its binding");
				user.moveTo(returned.position());
				returned.setNoPickUpDelay();
				returned.playerTouch(user);
				expect("after pickup", new Keys(0, 1, 0, 0));
				interact(user);
				expect("after opening the room", new Keys(0, 0, 1, 0));
				interact(user);
				expect("after locking it again", new Keys(0, 1, 0, 0));
				interact(user);
				expect("after reopening it", new Keys(0, 0, 1, 0));
				scene.helper.succeed();
			});
		});
	}

	private void interact(ServerPlayer player) {
		player.setShiftKeyDown(true);
		scene.helper.assertTrue(player.interactOn(turtle, InteractionHand.MAIN_HAND).consumesAction(),
				"the turtle refused the interaction with " + player.getMainHandItem());
		player.setShiftKeyDown(false);
	}

	private record Keys(int taker, int user, int turtle, int ground) {}

	private void expect(String when, Keys expected) {
		ServerPlayer back = scene.online(taker.getUUID());
		scene.helper.assertTrue(back != null && scene.online(user.getUUID()) == user
				&& scene.level.getEntity(turtle.getUUID()) == turtle && turtle.hasAssignedKey(),
				"the players, turtle or key assignment are missing " + when);
		var room = MrPresidentRoomStateOwner.get(scene.server).getForTurtle(turtle.getUUID());
		scene.helper.assertTrue(room != null && roomId.equals(room.roomId()), "the turtle lost its room " + when);
		for (ItemStack stack : turtle.getAllSlots()) {
			scene.helper.assertTrue(keys(stack) == 0, "a key went into a turtle equipment slot " + when);
		}
		int ground = drops().stream().mapToInt(drop -> keys(drop.getItem())).sum();
		Keys actual = new Keys(keys(back), keys(user), turtle.hasKey() ? 1 : 0, ground);
		scene.helper.assertTrue(actual.equals(expected), when + ": found " + actual + ", expected " + expected);
	}

	private static int keys(ServerPlayer player) {
		var key = ModItems.MR_PRESIDENT_KEY.get();
		return player.getInventory().countItem(key) + player.getEnderChestInventory().countItem(key)
				+ player.inventoryMenu.getCraftSlots().countItem(key) + keys(player.containerMenu.getCarried());
	}

	private static int keys(ItemStack stack) {
		return stack.is(ModItems.MR_PRESIDENT_KEY.get()) ? stack.getCount() : 0;
	}

	private List<ItemEntity> drops() {
		return scene.level.getEntitiesOfClass(ItemEntity.class, square, drop -> drop.isAlive() && keys(drop.getItem()) > 0);
	}
}
