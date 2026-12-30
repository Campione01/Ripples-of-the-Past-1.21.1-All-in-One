package rotp.core.gametest;

import java.util.List;

import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.core.JojoMod;
import rotp.core.customobjects.entity_projectile.BladeHatEntity;
import rotp.core.init.ModItems;
import rotp.core.subsystems.history.image.LooseStacks;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BladeHatOriginsGameTests {
	private final GameTestHelper helper;
	private final WorldHistoryScene scene;
	private final AABB square;
	private final ServerPlayer thrower;
	private final ServerPlayer collector;
	private final Item hat = ModItems.BLADE_HAT.get();

	private BladeHatOriginsGameTests(GameTestHelper helper) {
		this.helper = helper;
		scene = new WorldHistoryScene(helper);
		scene.floor(2);
		ChunkPos center = new ChunkPos(scene.at(2, 2, 2));
		square = new AABB(center.getMinBlockX() - 16, scene.level.getMinBuildHeight(), center.getMinBlockZ() - 16,
				center.getMaxBlockX() + 17, scene.level.getMaxBuildHeight(), center.getMaxBlockZ() + 17);
		thrower = scene.player(2.5, 2, 0.5);
		collector = scene.player(0.5, 2, 4.5);
		thrower.setGameMode(GameType.SURVIVAL);
		collector.setGameMode(GameType.SURVIVAL);
		thrower.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(hat));
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = "jojo_ripples_blade_hat_origins")
	public static void theWornHatStaysOnlyWithWhoPickedItUp(GameTestHelper helper) {
		new BladeHatOriginsGameTests(helper).throwAndRecover();
	}

	private void throwAndRecover() {
		count("at the mark", 1, 0, 0);
		Vec3 start = thrower.position();
		WholeWorldSession session = WorldHistorySquareGameTests.open(scene, "blade_hat_origins");
		helper.runAfterDelay(1, () -> {
			thrower.setXRot(30);
			helper.assertTrue(thrower.gameMode.useItem(thrower, scene.level, thrower.getMainHandItem(),
					InteractionHand.MAIN_HAND).consumesAction(), "the thrower could not use the blade hat");
			count("after throwing", 0, 0, 1);
			BladeHatEntity shot = shots().getFirst();
			helper.assertTrue(shot.getOwner() == thrower && shot.getPickupItemStackOrigin().is(hat)
					&& shot.getPickupItemStackOrigin().getDamageValue() == 0, "the throw must launch a fresh blade hat");
			WorldHistorySquareGameTests.send(thrower, scene.at(4, 2, 0));
			scene.when(() -> shot.isAlive() && shot.isInGround(), 20, "the blade hat hits the floor", () -> {
				helper.assertTrue(shot.getPickupItemStackOrigin().getDamageValue() == 1,
						"the floor hit must wear the blade hat once");
				count("after the hit", 0, 0, 1);
				WorldHistorySquareGameTests.send(collector, shot.blockPosition());
				collector.doTick();
				helper.assertTrue(shot.isRemoved(), "the collector did not pick up the grounded blade hat");
				count("before the rewind", 0, 1, 0);
				scene.rewind(session, RewindRequest.EVERYTHING.leaving(collector.getUUID()).withoutWhatOthersGot());
				helper.runAfterDelay(1, () -> {
					helper.assertTrue(scene.rewound().playersRestored() == 1
							&& scene.online(thrower.getUUID()).position().distanceToSqr(start) < 1.0E-6
							&& scene.online(collector.getUUID()) == collector, "only the thrower must go back");
					count("after the rewind", 0, 1, 0);
					helper.succeed();
				});
			});
		});
	}

	private List<BladeHatEntity> shots() {
		return scene.level.getEntitiesOfClass(BladeHatEntity.class, square, Entity::isAlive);
	}

	private int elsewhere(ServerPlayer player) {
		return player.getEnderChestInventory().countItem(hat) + LooseStacks.of(player).stream()
				.filter(stack -> stack.is(hat)).mapToInt(ItemStack::getCount).sum();
	}

	private void count(String when, int expectedThrower, int expectedCollector, int expectedOut) {
		ServerPlayer current = scene.online(thrower.getUUID());
		int held = current.getInventory().countItem(hat);
		int pickedUp = collector.getInventory().countItem(hat);
		int worn = collector.getInventory().items.stream().filter(stack -> stack.is(hat) && stack.getDamageValue() == 1)
				.mapToInt(ItemStack::getCount).sum();
		int other = elsewhere(current) + elsewhere(collector);
		int dropped = scene.level.getEntitiesOfClass(ItemEntity.class, square, Entity::isAlive).stream()
				.map(ItemEntity::getItem).filter(stack -> stack.is(hat)).mapToInt(ItemStack::getCount).sum();
		int out = shots().size();
		helper.assertTrue(held == expectedThrower && pickedUp == expectedCollector && worn == expectedCollector
				&& other == 0 && dropped == 0 && out == expectedOut,
				"blade hats " + when + ": thrower " + held + ", collector " + pickedUp + " (" + worn + " worn), elsewhere "
						+ other + ", dropped " + dropped + ", projectiles " + out + ", expected thrower " + expectedThrower
						+ ", collector " + expectedCollector + " worn, projectiles " + expectedOut);
	}
}
