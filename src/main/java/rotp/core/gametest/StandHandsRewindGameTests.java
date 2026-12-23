package rotp.core.gametest;

import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import com.mojang.authlib.GameProfile;

import rotp.core.api.history.AreaHistory;
import rotp.core.api.history.AreaLabel;
import rotp.core.api.history.AreaMemory;
import rotp.core.api.history.AreaRules;
import rotp.core.api.history.AreaShape;
import rotp.core.api.history.AreaWritten;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.rollback.AtomicRollbackJournal;
import rotp.core.core.JojoMod;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.entity_externalcontainer._stand.input.StandItemInput;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * What a Stand holds goes back in time with its user and is there once afterwards, in the hand or the bag it was in. Things
 * change hands by the key a user has for it: a full hand gives, empty ones take.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandHandsRewindGameTests {
	private static final String BATCH = "jojo_ripples_stand_hands_rewind_";
	private static final int REMEMBERED_TICKS = 200;

	/** Around whom the recent past is kept; null for nobody. */
	@Nullable private static UUID remembered;

	static {
		AreaHistory.remember(JojoMod.resLoc("gametest_stand_hands"),
				player -> player.getUUID().equals(remembered) ? new AreaMemory(8, REMEMBERED_TICKS) : null);
	}

	private StandHandsRewindGameTests() {}

	// One takes the arrows their Stand holds and hands it diamonds, and it gets a thing proof against Stands into the other
	// hand; one calls their Stand out for an emerald; one logs out, and their Stand goes with them. A rewind that fails at
	// the step after it leaves all of that as it is. The next one gives everybody what they had, and the proof thing stays.
	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "world")
	public static void whatAStandHoldsGoesBackWithTheWorld(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.afterTest(StandProofGameTests.bindTestTag(StandProofGameTests.partItem()));
		scene.floor(2);
		User holder = new User(scene, 1.5, 1.5, new ItemStack(Items.DIAMOND, 5));
		holder.callOut().setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.ARROW, 3));
		User caller = new User(scene, 3.5, 1.5, new ItemStack(Items.EMERALD));
		User leaver = new User(scene, 1.5, 3.5, ItemStack.EMPTY);
		leaver.callOut().setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.GOLD_INGOT, 2));
		GameProfile leaversProfile = leaver.player().getGameProfile();
		WholeWorldSession session = scene.open("stand_hands");

		helper.runAfterDelay(1, () -> {
			holder.swap(1);
			holder.swap(0);
			holder.stand().setItemInHand(InteractionHand.OFF_HAND, StandProofGameTests.part("got since"));
			caller.callOut();
			caller.swap(0);
			leaver.player().getInventory().setItem(5, new ItemStack(Items.DIRT));
			scene.server.getPlayerList().remove(leaver.player());
			handedOver("before any rewind", holder, caller);
		});
		helper.runAfterDelay(2, () -> AreaHistoryGameTests.atSafePoint(scene, () -> {
			AtomicRollbackJournal.Outcome outcome = AtomicRollbackJournal.apply(List.of(
					session.prepareRewind(RewindRequest.EVERYTHING).asJournalEntry("rewind"),
					AtomicRollbackJournal.entry("fault", () -> {
						throw new IllegalStateException("test fault");
					}, () -> {})));
			helper.assertTrue(!outcome.applied() && outcome.fullyRestored(), "Fixture: the rewind is taken back: " + outcome);
			handedOver("after a rewind that was taken back", holder, caller);
		}, () -> scene.rewind(session, RewindRequest.EVERYTHING)));
		helper.runAfterDelay(4, () -> {
			scene.rewound();
			holder.has("after the rewind", Items.DIAMOND, 5, 0);
			holder.has("after the rewind", Items.ARROW, 0, 3);
			holder.has("after the rewind", StandProofGameTests.partItem(), 0, 1);
			caller.has("after the rewind", Items.EMERALD, 1, 0);
			helper.assertTrue(holder.stand().getMainHandItem().is(Items.ARROW) && caller.stand() == null,
					"the arrows are in the hand they were in, and a Stand called out since is away");
			scene.login(leaversProfile);
		});
		helper.runAfterDelay(5, () -> {
			leaver.has("after the login", Items.GOLD_INGOT, 2, 0);
			leaver.has("after the login", Items.DIRT, 0, 0);
			helper.assertTrue(scene.itemsAround() == 0, "nothing of it fell to the ground: " + scene.itemsAround());
			helper.succeed();
		});
	}

	private static void handedOver(String when, User holder, User caller) {
		holder.has(when, Items.DIAMOND, 0, 5);
		holder.has(when, Items.ARROW, 3, 0);
		holder.has(when, StandProofGameTests.partItem(), 0, 1);
		caller.has(when, Items.EMERALD, 0, 1);
	}

	// the same for a place that goes back to a moment: first it is taken back, then it stands
	@GameTest(template = "empty", timeoutTicks = 2 * AreaHistoryGameTests.WAIT_TICKS, batch = BATCH + "place")
	public static void whatAStandHoldsGoesBackWithAPlace(GameTestHelper helper) {
		WorldHistoryScene scene = AreaHistoryGameTests.scene(helper);
		AreaShape shape = new AreaShape(scene.at(2, 2, 2), 2, 2, 1);
		AreaHistoryGameTests.whenLoaded(scene, shape, () -> {
			scene.floor(2);
			User user = new User(scene, 2.5, 2.5, new ItemStack(Items.DIAMOND, 5));
			user.callOut().setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.ARROW, 3));
			remembered = user.id;
			scene.afterTest(() -> remembered = null);
			scene.when(() -> AreaHistory.rememberedTicks(scene.level, shape) > 0, AreaHistoryGameTests.WAIT_TICKS,
					"the place is remembered", () -> {
						user.swap(1);
						user.swap(0);
						helper.runAfterDelay(1, () -> goBack(scene, shape, user));
					});
		});
	}

	private static void goBack(WorldHistoryScene scene, AreaShape shape, User user) {
		AreaHistoryGameTests.atSafePoint(scene, () -> {
			int ago = AreaHistory.rememberedTicks(scene.level, shape);
			AreaLabel first = AreaHistoryGameTests.label();
			AreaWritten written = AreaHistory.planMoment(scene.level, shape, ago, AreaRules.NONE).write(first);
			scene.helper.assertTrue(written.written() && AreaHistory.takeBack(scene.server, first.id()),
					"the place goes back, and that is taken back: " + written);
			user.has("after that was taken back", Items.DIAMOND, 0, 5);
			user.has("after that was taken back", Items.ARROW, 3, 0);
			written = AreaHistory.planMoment(scene.level, shape, ago, AreaRules.NONE).write(AreaHistoryGameTests.label());
			scene.helper.assertTrue(written.written(), "and it can be written again: " + written);
		}, () -> {
			user.has("after the place went back", Items.DIAMOND, 5, 0);
			user.has("after the place went back", Items.ARROW, 0, 3);
			scene.helper.assertTrue(scene.itemsAround() == 0, "nothing of it fell to the ground: " + scene.itemsAround());
			scene.helper.succeed();
		});
	}

	private static final class User {
		private final WorldHistoryScene scene;
		final UUID id;

		User(WorldHistoryScene scene, double x, double z, ItemStack inHand) {
			this.scene = scene;
			ServerPlayer player = scene.player(x, 2.0, z);
			player.setGameMode(GameType.SURVIVAL);
			player.getInventory().setItem(0, inHand);
			PowerClass.STAND.attachGet(player).setStand(ModStands.STAR_PLATINUM.get());
			id = player.getUUID();
		}

		ServerPlayer player() {
			return scene.online(id);
		}

		@Nullable
		StandEntity stand() {
			return StandPower.get(player()).getSummonedStandEntity();
		}

		StandEntity callOut() {
			StandPower power = StandPower.get(player());
			scene.helper.assertTrue(power.getPowerType().summon(player(), power), "Fixture: the Stand did not come out");
			return power.getSummonedStandEntity();
		}

		/** With the hand on that slot of the bag. */
		void swap(int slot) {
			player().getInventory().selected = slot;
			StandItemInput.handlePacket(StandItemInput.Action.SWAP_USER_AND_STAND, stand(), player());
		}

		void has(String when, Item item, int inBag, int inHands) {
			int bag = player().getInventory().countItem(item);
			StandEntity stand = stand();
			int hands = 0;
			for (InteractionHand hand : InteractionHand.values()) {
				hands += stand != null && stand.getItemInHand(hand).is(item) ? stand.getItemInHand(hand).getCount() : 0;
			}
			scene.helper.assertTrue(bag == inBag && hands == inHands, when + " there should be " + inBag + " of " + item
					+ " in the bag and " + inHands + " in the Stand's hands, there are " + bag + " and " + hands);
		}
	}
}
