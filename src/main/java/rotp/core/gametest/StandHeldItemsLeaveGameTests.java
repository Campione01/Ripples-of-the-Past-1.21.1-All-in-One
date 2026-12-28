package rotp.core.gametest;

import rotp.core.core.JojoMod;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * What a Stand holds stays its user's when they go where the Stand does not follow. Real players on the game's own ways;
 * the respawn is the client's request. Each test has a batch of its own: the scene clears a place wider than its cell.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandHeldItemsLeaveGameTests {
	private static final int DIAMONDS = 5;
	private static final int EMERALDS = 7;

	private StandHeldItemsLeaveGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 40, batch = "stand_held_items_end_exit")
	public static void theyComeThroughTheEndsExit(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		Holder holder = new Holder(scene, 0.5D, 0.5D);
		// room for the diamonds alone
		for (int slot = 1; slot < Inventory.INVENTORY_SIZE; slot++) {
			holder.player.getInventory().setItem(slot, new ItemStack(Items.DIRT, 64));
		}
		// what the portal does the first time: the player is in no level until the client asks for the respawn
		holder.player.showEndCredits();
		scene.when(holder.stand::isRemoved, 5, "the Stand goes while the credits roll", () -> {
			holder.respawns();
			helper.runAfterDelay(2, () -> {
				holder.hasThemOnce("the End's exit", EMERALDS);
				helper.succeed();
			});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = "stand_held_items_kept_in_death")
	public static void aDeathThatLeavesTheInventoryLeavesThemToo(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		GameRules.BooleanValue keepInventory = scene.level.getGameRules().getRule(GameRules.RULE_KEEPINVENTORY);
		boolean before = keepInventory.get();
		scene.afterTest(() -> keepInventory.set(before, scene.server));
		keepInventory.set(true, scene.server);
		Holder atOnce = new Holder(scene, 0.5D, 0.5D);
		Holder later = new Holder(scene, 0.5D, 3.5D);
		helper.runAfterDelay(1, () -> {
			atOnce.player.kill();
			helper.assertTrue(!atOnce.stand.isRemoved(), "Fixture: the Stand went before its user's respawn");
			atOnce.respawns();
			later.player.kill();
			later.player.deathTime = 19;
			scene.when(later.stand::isRemoved, 5, "the Stand dies with its user", () -> {
				later.respawns();
				helper.runAfterDelay(2, () -> {
					atOnce.hasThemOnce("a respawn in the tick of the death", 0);
					later.hasThemOnce("a respawn after the Stand's death", 0);
					helper.succeed();
				});
			});
		});
	}

	@GameTest(template = "empty", batch = "stand_held_items_portal")
	public static void theyGoAlongToAnotherDimension(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		Holder holder = new Holder(scene, 0.5D, 0.5D);
		holder.player.teleportTo(scene.server.getLevel(Level.NETHER), 0.5D, 100.0D, 0.5D, 0.0F, 0.0F);
		helper.assertTrue(holder.player.level().dimension() == Level.NETHER && !holder.stand.isRemoved(),
				"Fixture: the user did not leave their Stand behind");
		StandPower.get(holder.player).tick();
		helper.assertTrue(holder.stand.isRemoved(), "The Stand left behind stayed summoned");
		holder.hasThemOnce("a journey to the Nether", 0);
		helper.succeed();
	}

	/** A player whose Stand holds five diamonds and seven emeralds. They come back at the far end of the scene. */
	private static final class Holder {
		final WorldHistoryScene scene;
		final StandEntity stand;
		ServerPlayer player;

		Holder(WorldHistoryScene scene, double x, double z) {
			this.scene = scene;
			player = scene.player(x, 2.0D, z);
			player.setGameMode(GameType.SURVIVAL);
			player.setRespawnPosition(scene.level.dimension(), scene.at(4, 2, 4), 0.0F, true, false);
			StandPower power = PowerClass.STAND.attachGet(player);
			power.setStand(ModStands.STAR_PLATINUM.get());
			scene.helper.assertTrue(power.getPowerType().summon(player, power), "Fixture: the Stand did not come out");
			stand = power.getSummonedStandEntity();
			stand.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND, DIAMONDS));
			stand.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.EMERALD, EMERALDS));
		}

		void respawns() {
			ServerPlayer before = player;
			before.connection.handleClientCommand(
					new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
			player = scene.online(before.getUUID());
			scene.helper.assertTrue(player != before && player.isAlive(), "Fixture: the player did not come back");
		}

		void hasThemOnce(String after, int emeraldsAtTheirFeet) {
			Inventory bag = player.getInventory();
			AABB feet = player.getBoundingBox().inflate(2.5D);
			AABB everywhere = new AABB(scene.at(-2, -2, -2).getCenter(), scene.at(7, 7, 7).getCenter());
			scene.helper.assertTrue(bag.countItem(Items.DIAMOND) == DIAMONDS && lying(Items.DIAMOND, everywhere) == 0
					&& bag.countItem(Items.EMERALD) == EMERALDS - emeraldsAtTheirFeet
					&& lying(Items.EMERALD, everywhere) == emeraldsAtTheirFeet
					&& (emeraldsAtTheirFeet == 0 || lying(Items.EMERALD, feet) == emeraldsAtTheirFeet)
					&& stand.getMainHandItem().isEmpty() && stand.getOffhandItem().isEmpty(),
					"After " + after + " the user has " + bag.countItem(Items.DIAMOND) + " diamonds and "
							+ bag.countItem(Items.EMERALD) + " emeralds, on the ground lie " + lying(Items.DIAMOND, everywhere)
							+ " and " + lying(Items.EMERALD, everywhere) + ", their old Stand holds " + stand.getMainHandItem()
							+ " and " + stand.getOffhandItem());
		}

		private int lying(Item item, AABB where) {
			return scene.level.getEntitiesOfClass(ItemEntity.class, where, drop -> drop.isAlive() && drop.getItem().is(item))
					.stream().mapToInt(drop -> drop.getItem().getCount()).sum();
		}
	}
}
