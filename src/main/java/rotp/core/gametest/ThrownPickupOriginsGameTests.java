package rotp.core.gametest;

import java.util.List;
import java.util.function.Consumer;

import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.core.JojoMod;
import rotp.core.customobjects.entity_projectile.ClackersEntity;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.hamon.ModHamonSkills;
import rotp.core.init.ModItems;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.subsystems.history.image.LooseStacks;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ThrownPickupOriginsGameTests {
	private static final String BATCH = "jojo_ripples_thrown_pickup_origins_";
	private final GameTestHelper helper;
	private final WorldHistoryScene scene;
	private final ServerPlayer holder;
	private final Item item;
	private final AABB square;

	private ThrownPickupOriginsGameTests(GameTestHelper helper, Item item) {
		this.helper = helper;
		this.item = item;
		scene = new WorldHistoryScene(helper);
		scene.floor(2);
		ChunkPos center = new ChunkPos(scene.at(2, 2, 2));
		square = new AABB(center.getMinBlockX() - 16, scene.level.getMinBuildHeight(), center.getMinBlockZ() - 16,
				center.getMaxBlockX() + 17, scene.level.getMaxBuildHeight(), center.getMaxBlockZ() + 17);
		holder = scene.player(2.5, 2, 0.5);
		holder.setGameMode(GameType.SURVIVAL);
		holder.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
		if (item == ModItems.CLACKERS.get()) {
			PlayerPower power = PowerClass.PLAYER_POWER.attachGet(holder);
			power.setPowerType(ModPlayerPowers.HAMON.get());
			scene.afterTest(() -> power.setPowerType(null));
			HamonData hamon = PlayerPower.getPowerData(holder, ModPlayerPowers.HAMON).orElseThrow();
			hamon.learnSkill(ModHamonSkills.CLACKER_VOLLEY.get());
			hamon.setBreathStability(hamon.getMaxBreathStability());
			hamon.setEnergy(hamon.getMaxEnergy());
		}
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "trident")
	public static void theTridentPickedUpSinceTheMarkStaysOnlyInTheBag(GameTestHelper helper) {
		new ThrownPickupOriginsGameTests(helper, Items.TRIDENT).pickUp("trident_pickup");
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "clackers_pickup")
	public static void theClackersPickedUpSinceTheMarkStayOnlyInTheBag(GameTestHelper helper) {
		new ThrownPickupOriginsGameTests(helper, ModItems.CLACKERS.get()).pickUp("clackers_pickup");
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "clackers_flying")
	public static void clackersStillFlyingAtTheRewindReturnToTheThrower(GameTestHelper helper) {
		new ThrownPickupOriginsGameTests(helper, ModItems.CLACKERS.get()).inFlight();
	}

	private void inFlight() {
		count("at the mark", 1, 0);
		WholeWorldSession session = WorldHistorySquareGameTests.open(scene, "clackers_flying");
		helper.runAfterDelay(1, () -> launch(shot -> helper.runAfterDelay(1, () -> {
			helper.assertTrue(shot.isAlive() && shot.tickCount > 0 && !((ClackersEntity) shot).isInGround(),
					"the Clackers must still be flying");
			count("before rewinding the throw", 0, 1);
			rewind(session);
		})));
	}

	private void pickUp(String name) {
		launch(shot -> scene.when(() -> ready(shot), 20, "the projectile settles on the floor", () -> {
			count("at the mark", 0, 1);
			WholeWorldSession session = WorldHistorySquareGameTests.open(scene, name);
			helper.runAfterDelay(1, () -> {
				helper.assertTrue(ready(shot), "the projectile must still be on the floor");
				WorldHistorySquareGameTests.send(holder, shot.blockPosition());
				holder.doTick();
				helper.assertTrue(shot.isRemoved(), "the player did not pick up " + item);
				count("before rewinding the pickup", 1, 0);
				rewind(session);
			});
		}));
	}

	private static boolean ready(Projectile shot) {
		return shot.isAlive() && (shot instanceof ThrownTrident trident ? trident.inGround && trident.shakeTime == 0
				: ((ClackersEntity) shot).isInGround());
	}

	private void launch(Consumer<Projectile> afterThrow) {
		count("before throwing", 1, 0);
		holder.setXRot(30);
		helper.assertTrue(holder.gameMode.useItem(holder, scene.level, holder.getMainHandItem(), InteractionHand.MAIN_HAND)
				.consumesAction() && holder.isUsingItem(), "could not start using " + item);
		// The scene's silent connection does not tick the player. Twelve use ticks launch either item.
		for (int tick = 1; tick <= 12; tick++) {
			helper.runAfterDelay(tick, holder::doTick);
		}
		helper.runAfterDelay(13, () -> {
			helper.assertTrue(holder.getTicksUsingItem() == 12, "the charge lasted " + holder.getTicksUsingItem() + " ticks");
			holder.releaseUsingItem();
			count("after throwing", 0, 1);
			Projectile shot = shots().getFirst();
			helper.assertTrue(shot.getOwner() == holder, "the thrower must own the projectile");
			afterThrow.accept(shot);
		});
	}

	private void rewind(WholeWorldSession session) {
		scene.rewind(session, RewindRequest.EVERYTHING.leaving(holder.getUUID()).withoutWhatOthersGot());
		helper.runAfterDelay(1, () -> {
			scene.rewound();
			helper.assertTrue(scene.online(holder.getUUID()) == holder, "the thrower must stay");
			count("after the rewind", 1, 0);
			helper.succeed();
		});
	}

	private List<Projectile> shots() {
		return scene.level.getEntitiesOfClass(Projectile.class, square, shot -> shot.isAlive()
				&& (item == Items.TRIDENT ? shot instanceof ThrownTrident : shot instanceof ClackersEntity));
	}

	private void count(String when, int expectedHeld, int expectedOut) {
		int held = holder.getInventory().countItem(item);
		int elsewhere = holder.getEnderChestInventory().countItem(item) + LooseStacks.of(holder).stream()
				.filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum();
		int dropped = scene.level.getEntitiesOfClass(ItemEntity.class, square, Entity::isAlive).stream()
				.map(ItemEntity::getItem).filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum();
		int out = shots().size();
		helper.assertTrue(held == expectedHeld && out == expectedOut && elsewhere == 0 && dropped == 0,
				item + " " + when + ": inventory " + held + ", elsewhere on player " + elsewhere + ", dropped " + dropped
						+ ", projectiles " + out + ", expected inventory " + expectedHeld + " and projectiles " + expectedOut);
	}
}
