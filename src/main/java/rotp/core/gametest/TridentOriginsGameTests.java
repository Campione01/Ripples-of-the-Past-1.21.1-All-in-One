package rotp.core.gametest;

import java.util.List;

import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.core.JojoMod;
import rotp.core.subsystems.history.image.LooseStacks;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TridentOriginsGameTests {
	private static final String BATCH = "jojo_ripples_trident_origins_";
	private final GameTestHelper helper;
	private final WorldHistoryScene scene;
	private final AABB square;
	private final ServerPlayer holder;
	private final ServerPlayer other;
	private final ItemStack named = new ItemStack(Items.TRIDENT);
	private final ItemStack plain = new ItemStack(Items.TRIDENT);
	private final boolean own;
	private WholeWorldSession mark;

	@GameTest(template = "empty", timeoutTicks = 65, batch = BATCH + "out")
	public static void aTridentOutAtZeroComesBackWithItsEarlierWear(GameTestHelper helper) {
		new TridentOriginsGameTests(helper, true, false).play();
	}

	@GameTest(template = "empty", timeoutTicks = 65, batch = BATCH + "picked_up")
	public static void anotherThrowersTridentDoesNotReturnFromTheHoldersBag(GameTestHelper helper) {
		new TridentOriginsGameTests(helper, false, true).play();
	}

	@GameTest(template = "empty", timeoutTicks = 65, batch = BATCH + "both")
	public static void twoTridentsThrownTogetherKeepTheirNamesAndWear(GameTestHelper helper) {
		new TridentOriginsGameTests(helper, true, true).play();
	}

	private TridentOriginsGameTests(GameTestHelper helper, boolean own, boolean second) {
		this.helper = helper;
		this.own = own;
		scene = new WorldHistoryScene(helper);
		scene.floor(2);
		square = AABB.encapsulatingFullBlocks(scene.at(-1, 0, -1), scene.at(5, 5, 5)).inflate(3);
		holder = scene.player(0.5, 2, 0.5);
		holder.setGameMode(GameType.SURVIVAL);
		named.setDamageValue(14);
		named.set(DataComponents.CUSTOM_NAME, Component.literal("North"));
		named.enchant(scene.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
				.getOrThrow(Enchantments.IMPALING), 3);
		if (own) holder.setItemInHand(InteractionHand.MAIN_HAND, named.copy());
		other = second ? scene.player(4.5, 2, 0.5) : null;
		if (second) {
			other.setGameMode(GameType.SURVIVAL);
			other.setItemInHand(InteractionHand.MAIN_HAND, plain.copy());
		}
	}

	private void play() {
		count(own ? 1 : 0, other != null ? 1 : 0, 0);
		mark = WorldHistorySquareGameTests.open(scene, "trident");
		List<ServerPlayer> throwers = other == null ? List.of(holder) : own ? List.of(holder, other) : List.of(other);
		helper.runAfterDelay(2, () -> {
			for (ServerPlayer player : throwers) {
				player.setXRot(35);
				helper.assertTrue(player.gameMode.useItem(player, scene.level, player.getMainHandItem(), InteractionHand.MAIN_HAND)
						.consumesAction() && player.isUsingItem(), "start charging the trident");
			}
		});
		for (int tick = 3; tick <= 14; tick++) helper.runAfterDelay(tick, () -> throwers.forEach(ServerPlayer::doTick));
		helper.runAfterDelay(15, () -> {
			throwers.forEach(ServerPlayer::releaseUsingItem);
			count(0, 0, throwers.size());
			for (ThrownTrident shot : shots()) {
				ItemStack original = shot.getOwner() == holder ? named : plain;
				helper.assertTrue(ItemStack.matches(shot.getPickupItemStackOrigin(), worn(original)), "the throw wears the trident once");
			}
			if (other == null) {
				helper.runAfterDelay(2, this::zero);
				return;
			}
			ThrownTrident target = shots().stream().filter(shot -> shot.getOwner() == other).findFirst().orElseThrow();
			// For the two throws the other person's trident is nearer at the watcher's next comparison.
			if (own) {
				WorldHistorySquareGameTests.send(holder, scene.at(4, 2, 0));
				WorldHistorySquareGameTests.send(other, scene.at(0, 2, 0));
			}
			scene.when(() -> target.inGround && target.shakeTime == 0, 24, "the trident settles", () -> pickUp(target));
		});
	}

	private void pickUp(ThrownTrident target) {
		// Vanilla lets somebody else take it only while its owner is away.
		scene.server.getPlayerList().remove(other);
		helper.runAfterDelay(1, () -> {
			helper.assertTrue(target.getOwner() == null, "the thrower left");
			WorldHistorySquareGameTests.send(holder, target.blockPosition());
			holder.doTick();
			helper.assertTrue(target.isRemoved() && has(worn(plain)), "the holder picked up the worn plain trident");
			scene.login(other.getGameProfile());
			helper.runAfterDelay(2, this::zero);
		});
	}

	private void zero() {
		count(other != null ? 1 : 0, 0, own ? 1 : 0);
		scene.rewind(mark, RewindRequest.EVERYTHING.leaving(holder.getUUID()).withoutWhatOthersGot());
		helper.runAfterDelay(1, () -> {
			scene.rewound();
			count((own ? 1 : 0) + (other != null ? 1 : 0), 0, 0);
			helper.assertTrue((!own || has(named)) && (other == null || has(worn(plain))),
					"only the holder's own trident should regain its old wear and keep its name and enchantment");
			helper.succeed();
		});
	}

	private static ItemStack worn(ItemStack original) {
		ItemStack copy = original.copy();
		copy.setDamageValue(copy.getDamageValue() + 1);
		return copy;
	}

	private boolean has(ItemStack stack) {
		return holder.getInventory().items.stream().anyMatch(item -> ItemStack.matches(stack, item));
	}

	private List<ThrownTrident> shots() {
		return scene.level.getEntitiesOfClass(ThrownTrident.class, square, Entity::isAlive);
	}

	private int bag(ServerPlayer player) {
		return player.getInventory().countItem(Items.TRIDENT) + player.getEnderChestInventory().countItem(Items.TRIDENT)
				+ LooseStacks.of(player).stream().filter(stack -> stack.is(Items.TRIDENT)).mapToInt(ItemStack::getCount).sum();
	}

	private void count(int kept, int back, int out) {
		int dropped = scene.level.getEntitiesOfClass(ItemEntity.class, square, Entity::isAlive).stream()
				.map(ItemEntity::getItem).filter(stack -> stack.is(Items.TRIDENT)).mapToInt(ItemStack::getCount).sum();
		var found = List.of(bag(holder), other == null ? 0 : bag(scene.online(other.getUUID())), shots().size(), dropped);
		helper.assertTrue(found.equals(List.of(kept, back, out, 0)), "holder, thrower, shots and drops " + found);
	}
}
