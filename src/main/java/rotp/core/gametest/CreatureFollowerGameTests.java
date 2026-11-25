package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import rotp.core.api.creature.ControlBand;
import rotp.core.api.creature.ControlSlot;
import rotp.core.api.creature.CoreOrders;
import rotp.core.api.creature.CreatureBackpacks;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.CreatureOrderEvent;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.CreaturePanels;
import rotp.core.api.creature.Directive;
import rotp.core.api.creature.FollowerMode;
import rotp.core.api.creature.FollowerRow;
import rotp.core.api.creature.FollowerSettings;
import rotp.core.api.creature.MobControl;
import rotp.core.api.creature.MoveDirective;
import rotp.core.api.creature.OrderEndReason;
import rotp.core.api.creature.OrderParam;
import rotp.core.api.creature.OrderResult;
import rotp.core.api.creature.TargetDirective;
import rotp.core.core.JojoMod;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.creature.FollowerMenu;
import rotp.core.subsystems.creature.orders.HuntOrder;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The follower panel's server side (the owner: 獨立的生物面板, 總的指令面板; SCARY's items 2-4): standing settings checked
 * by the profile and kept with the creature, acting under every order by the profile's numbers (follow, fight, pick up
 * into the backpack), the profile's order list per creature, the backpack, the owner's click, the overall panel's rows,
 * and the Hunt order under the lightweight rules. The follower profile (CreatureScene) takes creatures with the follower
 * tag: follow 2-4 blocks, fight within 10, pick up within 6; a cat takes Stay only.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CreatureFollowerGameTests {
	private static final String BATCH = "jojo_ripples_creature_follower";

	private CreatureFollowerGameTests() {}

	@GameTest(template = "empty", batch = BATCH)
	public static void aFollowersSettingsAreCheckedByItsProfileAndKeptThroughASave(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 171);
		CreatureScene.TestPlayer owner = scene.player("SettingsOwner", scene.at(0, 0));
		CreatureScene.TestPlayer stranger = scene.player("SettingsStranger", scene.at(0, -4));
		Wolf wolf = scene.follower(EntityType.WOLF, owner, scene.at(3, 0), false, false);
		OrderResult strangers = CreaturePanels.setSettings(stranger, List.of(wolf), true, FollowerMode.FIGHT);
		helper.assertTrue(refused(strangers, CreatureOrders.REFUSED_NOT_OWNER) && FollowerSettings.existing(wolf) == null,
				"CREATURE: a stranger set another's follower: " + strangers);
		OrderResult pickup = CreaturePanels.setSettings(owner, List.of(wolf), null, FollowerMode.PICKUP);
		helper.assertTrue(refused(pickup, CreaturePanels.REFUSED_NO_BACKPACK) && FollowerSettings.existing(wolf) == null,
				"CREATURE: a follower without a backpack was set to pick up: " + pickup);
		OrderResult set = CreaturePanels.setSettings(owner, List.of(wolf), true, FollowerMode.FIGHT);
		FollowerSettings settings = FollowerSettings.existing(wolf);
		helper.assertTrue(set.isOrdered() && settings != null && settings.follow() && settings.mode() == FollowerMode.FIGHT
				&& owner.getUUID().equals(settings.owner()) && CreatureScene.FOLLOWER_PROFILE.equals(settings.profile()),
				"CREATURE: the owner could not set his follower's settings: " + set);
		helper.assertTrue(settings.rules().equals(CreatureScene.FOLLOWER_RULES),
				"CREATURE: the settings do not act by their profile's numbers: " + settings.rules());
		// null leaves one as it is
		CreaturePanels.setSettings(owner, List.of(wolf), false, null);
		helper.assertTrue(!settings.follow() && settings.mode() == FollowerMode.FIGHT,
				"CREATURE: setting follow alone changed the mode");
		Wolf loaded = reload(scene, wolf);
		FollowerSettings read = FollowerSettings.existing(loaded);
		helper.assertTrue(read != null && !read.follow() && read.mode() == FollowerMode.FIGHT
				&& owner.getUUID().equals(read.owner()) && CreatureScene.FOLLOWER_PROFILE.equals(read.profile()),
				"CREATURE: a follower's settings did not survive a save");
		loaded.discard();
		// Gold Experience gives its lifeforms no settings: every order of its has a time
		StandPower power = scene.goldExperience(owner, false);
		Pig lifeform = scene.mob(EntityType.PIG, scene.at(-3, 2), false);
		scene.lifeform(power, lifeform);
		OrderResult ge = CreaturePanels.setSettings(owner, List.of(lifeform), true, null);
		helper.assertTrue(refused(ge, CreatureOrders.REFUSED_NOT_IN_PROFILE) && FollowerSettings.existing(lifeform) == null,
				"CREATURE: a Gold Experience lifeform was set to follow: " + ge);
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 300)
	public static void aFollowerFollowsItsOwnerUnderEveryOrderByItsProfilesNumbers(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 172);
		CreatureScene.TestPlayer owner = scene.player("FollowOwner", scene.at(-6, 0));
		CreatureScene.TestPlayer stranger = scene.player("FollowStranger", scene.at(-6, 8));
		// 9 blocks off: a tamed wolf's own following starts past 10, the profile's past 4
		Wolf wolf = scene.follower(EntityType.WOLF, owner, scene.at(3, 0), true, false);
		helper.assertTrue(CreaturePanels.setSettings(owner, List.of(wolf), true, null).isOrdered(),
				"CREATURE premise: could not set the wolf to follow");
		helper.runAfterDelay(160, () -> {
			helper.assertTrue(MobControl.currentBand(wolf, ControlSlot.MOVE) == ControlBand.ROUTINE,
					"CREATURE: a following follower's move is not its routine's: " + MobControl.currentBand(wolf, ControlSlot.MOVE));
			double far = CreatureScene.FOLLOWER_RULES.followFar() + 1.0D;
			helper.assertTrue(wolf.distanceToSqr(owner) <= far * far,
					"CREATURE: the follower did not come within its profile's distance: " + wolf.distanceTo(owner));
			// an order goes over it, and it comes back after
			helper.assertTrue(CreatureOrders.issue(owner, wolf, CoreOrders.STAY.get(), OrderParam.NONE).isOrdered()
					&& MobControl.currentBand(wolf, ControlSlot.MOVE) == ControlBand.ORDER,
					"CREATURE: an order did not go over the follower's routine");
			CreatureOrders.cancel(owner, wolf, CoreOrders.STAY.getId());
			helper.assertTrue(MobControl.currentBand(wolf, ControlSlot.MOVE) == ControlBand.ROUTINE,
					"CREATURE: the follower's routine did not come back after the order");
			// another's now: what its old owner set no longer acts
			wolf.setOwnerUUID(stranger.getUUID());
			CreatureBonds.invalidate(wolf);
		});
		helper.runAfterDelay(185, () -> {
			helper.assertTrue(MobControl.currentBand(wolf, ControlSlot.MOVE) != ControlBand.ROUTINE,
					"CREATURE: a follower handed to another still follows by its old owner's settings");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 400)
	public static void aPickupFollowerGathersTheDropsNearItIntoItsBackpack(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 173);
		CreatureScene.TestPlayer owner = scene.player("PickupOwner", scene.at(-3, -3));
		Wolf wolf = scene.follower(EntityType.WOLF, owner, scene.at(0, 0), true, true);
		helper.assertTrue(CreatureBackpacks.slots(wolf) == CreatureScene.BACKPACK_SLOTS,
				"CREATURE premise: the wolf has no backpack of " + CreatureScene.BACKPACK_SLOTS);
		ItemEntity near = drop(scene, scene.at(1, 0), new ItemStack(Items.BONE, 3));
		ItemEntity off = drop(scene, scene.at(4, 2), new ItemStack(Items.ARROW, 5));
		ItemEntity beyond = drop(scene, scene.at(0, 11), new ItemStack(Items.FEATHER, 2));
		// following its owner between drops, it stays far from the one beyond its reach
		helper.assertTrue(CreaturePanels.setSettings(owner, List.of(wolf), true, FollowerMode.PICKUP).isOrdered(),
				"CREATURE premise: could not set the wolf to pick up");
		helper.runAfterDelay(200, () -> {
			Container backpack = CreatureBackpacks.items(wolf);
			helper.assertTrue(near.isRemoved() && off.isRemoved(),
					"CREATURE: the follower did not gather the drops within its profile's reach");
			helper.assertTrue(count(backpack, Items.BONE) == 3 && count(backpack, Items.ARROW) == 5,
					"CREATURE: the drops gathered are not in the follower's backpack");
		});
		helper.runAfterDelay(280, () -> {
			helper.assertTrue(!beyond.isRemoved() && count(CreatureBackpacks.items(wolf), Items.FEATHER) == 0,
					"CREATURE: the follower gathered a drop beyond its profile's reach");
			helper.succeed();
		});
	}

	/** First a monster that has the owner as its target, then whoever hurt him, which comes first. */
	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void aFightFollowerTakesOnItsOwnersFoes(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 174);
		CreatureScene.TestPlayer owner = scene.player("FightOwner", scene.at(0, 0));
		Wolf idle = scene.follower(EntityType.WOLF, owner, scene.at(2, 0), false, false);
		Wolf fighter = scene.follower(EntityType.WOLF, owner, scene.at(-2, 0), false, false);
		Zombie stalker = scene.mob(EntityType.ZOMBIE, scene.at(5, -3), false);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, scene.at(0, 6), false);
		helper.assertTrue(CreaturePanels.setSettings(owner, List.of(fighter), false, FollowerMode.FIGHT).isOrdered()
				&& CreaturePanels.setSettings(owner, List.of(idle), true, FollowerMode.IDLE).isOrdered(),
				"CREATURE premise: could not set the wolves");
		stalker.setTarget(owner);
		helper.runAfterDelay(25, () -> {
			helper.assertTrue(heldTarget(fighter) == stalker
					&& MobControl.currentBand(fighter, ControlSlot.TARGET) == ControlBand.ROUTINE,
					"CREATURE: a follower in FIGHT did not take on a monster after its owner");
			helper.assertTrue(MobControl.current(idle, ControlSlot.TARGET) == null
					&& MobControl.currentBand(idle, ControlSlot.MOVE) == ControlBand.ROUTINE,
					"CREATURE: a follower that is not in FIGHT took on its owner's foe");
			owner.hurt(scene.mobAttack(zombie), 1.0F);
		});
		helper.runAfterDelay(50, () -> {
			helper.assertTrue(heldTarget(fighter) == zombie,
					"CREATURE: a follower in FIGHT did not turn on whoever hurt its owner");
			helper.succeed();
		});
	}

	private static net.minecraft.world.entity.LivingEntity heldTarget(Mob creature) {
		return MobControl.current(creature, ControlSlot.TARGET) instanceof TargetDirective held ? held.target() : null;
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void aProfilesOrderListGivesEachCreatureItsOwnOrders(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 175);
		CreatureScene.TestPlayer owner = scene.player("ListOwner", scene.at(0, 0));
		Cat cat = scene.follower(EntityType.CAT, owner, scene.at(2, 0), false, false);
		Wolf wolf = scene.follower(EntityType.WOLF, owner, scene.at(-2, 0), false, false);
		List<?> catOrders = CreatureOrders.profileFor(owner, cat).ordersFor(owner, cat);
		helper.assertTrue(catOrders.equals(List.of(CoreOrders.STAY.getId())),
				"CREATURE: the profile's list for a cat is not Stay alone: " + catOrders);
		OrderResult follow = CreatureOrders.issue(owner, cat, CoreOrders.FOLLOW.get(), OrderParam.NONE);
		helper.assertTrue(refused(follow, CreatureOrders.REFUSED_NOT_FOR_KIND),
				"CREATURE: a cat took an order its profile does not list for it: " + follow);
		helper.assertTrue(CreatureOrders.issue(owner, cat, CoreOrders.STAY.get(), OrderParam.NONE).isOrdered()
				&& CreatureOrders.issue(owner, wolf, CoreOrders.FOLLOW.get(), OrderParam.NONE).isOrdered(),
				"CREATURE premise: the listed orders were refused");
		helper.assertTrue(CreaturePanels.rowOf(owner, cat).offered().equals(List.of(CoreOrders.STAY.getId())),
				"CREATURE: the cat's panel offers orders its profile does not list for it");
		helper.assertTrue(CreaturePanels.rowOf(owner, wolf).offered().contains(CoreOrders.FOLLOW.getId()),
				"CREATURE: the wolf's panel does not offer Follow");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void aBackpackKeepsItsItemsAndDropsThemWhenItShrinksOrItsCreatureDies(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 176);
		CreatureScene.TestPlayer owner = scene.player("BackpackOwner", scene.at(-6, 0));
		Wolf wolf = scene.follower(EntityType.WOLF, owner, scene.at(0, 0), false, true);
		Container backpack = CreatureBackpacks.items(wolf);
		backpack.setItem(0, new ItemStack(Items.BONE, 4));
		backpack.setItem(CreatureScene.BACKPACK_SLOTS - 1, new ItemStack(Items.ARROW, 7));
		Wolf loaded = reload(scene, wolf);
		Container read = CreatureBackpacks.items(loaded);
		helper.assertTrue(read.getContainerSize() == CreatureScene.BACKPACK_SLOTS && count(read, Items.BONE) == 4
				&& count(read, Items.ARROW) == 7, "CREATURE: a follower's backpack did not survive a save");
		loaded.discard();
		// a smaller backpack keeps what still fits
		wolf.removeTag(CreatureScene.BACKPACK_TAG);
		wolf.addTag(CreatureScene.SMALL_BACKPACK_TAG);
		Container smaller = CreatureBackpacks.items(wolf);
		helper.assertTrue(smaller.getContainerSize() == CreatureScene.SMALL_BACKPACK_SLOTS
				&& count(smaller, Items.BONE) == 4 && count(smaller, Items.ARROW) == 7,
				"CREATURE: a smaller backpack lost what still fits it");
		for (int i = 2; i < CreatureScene.SMALL_BACKPACK_SLOTS; i++) {
			smaller.setItem(i, new ItemStack(Items.STICK));
		}
		// what a backpack no longer holds falls where the creature stands
		wolf.removeTag(CreatureScene.SMALL_BACKPACK_TAG);
		helper.assertTrue(CreatureBackpacks.items(wolf).getContainerSize() == 0
				&& drops(scene, wolf, Items.STICK) == CreatureScene.SMALL_BACKPACK_SLOTS - 2,
				"CREATURE: a backpack gone did not drop what it held");
		wolf.addTag(CreatureScene.BACKPACK_TAG);
		CreatureBackpacks.items(wolf).setItem(3, new ItemStack(Items.FEATHER, 6));
		wolf.kill();
		helper.assertTrue(drops(scene, wolf, Items.FEATHER) == 6, "CREATURE: a dead follower's backpack did not drop");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void theOwnersClickOpensAFollowersPanelAndNobodyElses(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 177);
		CreatureScene.TestPlayer owner = scene.player("ClickOwner", scene.at(0, 0));
		CreatureScene.TestPlayer stranger = scene.player("ClickStranger", scene.at(0, 2));
		Wolf wolf = scene.follower(EntityType.WOLF, owner, scene.at(2, 0), false, true);
		wolf.addTag(CreatureScene.SNEAK_OPENER_TAG);
		Wolf plainClick = scene.follower(EntityType.WOLF, owner, scene.at(-2, 0), false, false);
		plainClick.addTag(CreatureScene.OPENER_TAG);
		Wolf noOpener = scene.follower(EntityType.WOLF, owner, scene.at(0, -2), false, true);
		// the owner: no click opens a creature no opener takes, not even sneaking
		helper.assertTrue(!click(owner, noOpener, true) && !(owner.containerMenu instanceof FollowerMenu),
				"CREATURE: a sneak click opened the panel of a creature no opener takes");
		helper.assertTrue(!click(owner, wolf, false) && !(owner.containerMenu instanceof FollowerMenu),
				"CREATURE: a plain click opened the panel of a creature whose opener wants sneak");
		helper.assertTrue(!click(stranger, wolf, true) && !(stranger.containerMenu instanceof FollowerMenu),
				"CREATURE: a stranger opened another's follower's panel");
		helper.assertTrue(click(owner, wolf, true) && owner.containerMenu instanceof FollowerMenu menu
				&& menu.creatureId() == wolf.getId() && menu.backpackSlots() == CreatureScene.BACKPACK_SLOTS,
				"CREATURE: the owner's sneak click did not open his follower's panel with its backpack");
		helper.assertTrue(owner.clientMenu instanceof FollowerMenu copy && copy.creatureId() == wolf.getId()
				&& copy.creatureUuid().equals(wolf.getUUID())
				&& copy.backpackSlots() == CreatureScene.BACKPACK_SLOTS && copy.slots.size() == owner.containerMenu.slots.size(),
				"CREATURE: the panel's client copy does not match the server's");
		// its backpack resized while the panel is open: the panel closes at its next check
		wolf.removeTag(CreatureScene.BACKPACK_TAG);
		wolf.addTag(CreatureScene.SMALL_BACKPACK_TAG);
		CreatureBackpacks.items(wolf);
		helper.assertTrue(!owner.containerMenu.stillValid(owner), "CREATURE: a panel stayed open on a resized backpack");
		wolf.removeTag(CreatureScene.SMALL_BACKPACK_TAG);
		wolf.addTag(CreatureScene.BACKPACK_TAG);
		owner.closeContainer();
		helper.assertTrue(click(owner, plainClick, false) && owner.containerMenu instanceof FollowerMenu,
				"CREATURE: a registered opener's plain click did not open the panel");
		owner.closeContainer();
		// from afar its panel opens without the backpack
		Vec3 far = scene.at(12, 0);
		owner.setPos(far.x, far.y, far.z);
		helper.assertTrue(CreaturePanels.open(owner, wolf) && owner.containerMenu instanceof FollowerMenu remote
				&& remote.backpackSlots() == 0, "CREATURE: a panel opened from afar shows the backpack");
		owner.closeContainer();
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void aHuntGoesAfterAFarPlayerOnlyWhereTheWayRuns(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 178);
		CreatureScene.TestPlayer owner = scene.player("HuntOwner", scene.at(0, 6));
		// the wolf at the scene's edge: a leg of 24 blocks ends past the chunks the scene holds
		Wolf wolf = scene.follower(EntityType.WOLF, owner, scene.at(0, 12), false, false);
		Vec3 preyAt = scene.at(0, 100);
		new GameTestChunkTickets(helper).holdChunk(new ChunkPos(net.minecraft.core.BlockPos.containing(preyAt)));
		CreatureScene.TestPlayer prey = scene.player("HuntPrey", preyAt);
		CreatureScene.TestPlayer creative = scene.player("HuntCreative", scene.at(4, 4));
		creative.setGameMode(GameType.CREATIVE);
		helper.assertTrue(refused(CreatureOrders.issue(owner, wolf, CoreOrders.HUNT.get(), OrderParam.entity(creative)),
				CreatureOrders.REFUSED_BAD_PARAM), "CREATURE: a creative player was hunted");
		owner.pvp = false;
		helper.assertTrue(refused(CreatureOrders.issue(owner, wolf, CoreOrders.HUNT.get(), OrderParam.entity(prey)),
				CreatureOrders.REFUSED_CANNOT_HARM_PLAYER), "CREATURE: a player the owner may not harm was hunted");
		owner.pvp = true;
		OrderResult hunt = CreatureOrders.issue(owner, wolf, CoreOrders.HUNT.get(), OrderParam.entity(prey));
		helper.assertTrue(hunt.isOrdered(), "CREATURE: a hunt of a player beyond the orders' reach was refused: " + hunt);
		Vec3 start = wolf.position();
		Directive hold = MobControl.current(wolf, ControlSlot.MOVE);
		helper.assertTrue(hold instanceof MoveDirective move && move.kind() == MoveDirective.Kind.TO
				&& move.anchor().distanceTo(start) < 0.5D, "CREATURE: a hunter set off toward chunks that do not run");
		// the way runs: it walks one leg toward him
		new GameTestChunkTickets(helper).hold(scene.at(0, 12), scene.at(0, 12 + HuntOrder.LEG + 4));
		prey.setPos(prey.getX(), prey.getY(), prey.getZ() + HuntOrder.MOVED + 1.0D);
		helper.succeedWhen(() -> {
			Directive leg = MobControl.current(wolf, ControlSlot.MOVE);
			helper.assertTrue(leg instanceof MoveDirective move && move.kind() == MoveDirective.Kind.TO
					&& Math.abs(move.anchor().distanceTo(start) - HuntOrder.LEG) < 1.0D,
					"CREATURE: a hunter did not walk a leg toward its prey where the way runs");
		});
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = HuntOrder.HOLD_LIMIT + 100)
	public static void aHuntGivesUpAfterHoldingItsGroundTooLong(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 181);
		CreatureScene.TestPlayer owner = scene.player("GiveUpOwner", scene.at(0, 6));
		Wolf wolf = scene.follower(EntityType.WOLF, owner, scene.at(0, 12), false, false);
		Vec3 preyAt = scene.at(0, 100);
		new GameTestChunkTickets(helper).holdChunk(new ChunkPos(net.minecraft.core.BlockPos.containing(preyAt)));
		CreatureScene.TestPlayer prey = scene.player("GiveUpPrey", preyAt);
		List<OrderEndReason> ends = ends(scene, wolf);
		helper.assertTrue(CreatureOrders.issue(owner, wolf, CoreOrders.HUNT.get(), OrderParam.entity(prey)).isOrdered(),
				"CREATURE premise: the hunt was refused");
		helper.runAfterDelay(HuntOrder.HOLD_LIMIT - 20, () -> helper.assertTrue(CreatureOrders.has(wolf, CoreOrders.HUNT.getId()),
				"CREATURE: a hunter gave up before holding its ground " + HuntOrder.HOLD_LIMIT + " ticks"));
		helper.runAfterDelay(HuntOrder.HOLD_LIMIT + 20, () -> {
			helper.assertTrue(!CreatureOrders.has(wolf, CoreOrders.HUNT.getId()) && ends.contains(OrderEndReason.UNREACHABLE),
					"CREATURE: a hunter that could not go on did not give up: " + ends);
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
	public static void aHuntStrikesItsPreyNearAndEndsWhenHeIsGone(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 179);
		CreatureScene.TestPlayer owner = scene.player("StrikeOwner", scene.at(0, -6));
		CreatureScene.TestPlayer prey = scene.player("StrikePrey", scene.at(0, 8));
		Wolf wolf = scene.follower(EntityType.WOLF, owner, scene.at(0, 0), false, false);
		List<OrderEndReason> ends = ends(scene, wolf);
		helper.assertTrue(CreatureOrders.issue(owner, wolf, CoreOrders.HUNT.get(), OrderParam.entity(prey)).isOrdered(),
				"CREATURE premise: the hunt was refused");
		Directive target = MobControl.current(wolf, ControlSlot.TARGET);
		helper.assertTrue(target instanceof TargetDirective held && held.target() == prey
				&& MobControl.current(wolf, ControlSlot.MOVE) == null,
				"CREATURE: a hunter did not go for its prey within " + HuntOrder.STRIKE_DISTANCE + " blocks");
		prey.discard();
		helper.succeedWhen(() -> helper.assertTrue(!CreatureOrders.has(wolf, CoreOrders.HUNT.getId())
				&& ends.contains(OrderEndReason.TARGET_LOST), "CREATURE: a hunt went on with its prey gone: " + ends));
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void theOverallPanelListsTheOwnersFollowersNearestFirst(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 180);
		CreatureScene.TestPlayer owner = scene.player("RowsOwner", scene.at(0, 0));
		owner.addTag(CreatureScene.ROSTER_SOURCE_TAG);
		CreatureScene.TestPlayer stranger = scene.player("RowsStranger", scene.at(0, 6));
		Wolf near = scene.follower(EntityType.WOLF, owner, scene.at(2, 0), false, true);
		Cat far = scene.follower(EntityType.CAT, owner, scene.at(-9, 0), false, false);
		Wolf strangers = scene.follower(EntityType.WOLF, stranger, scene.at(0, 4), false, false);
		helper.assertTrue(CreaturePanels.setSettings(owner, List.of(near), true, FollowerMode.PICKUP).isOrdered(),
				"CREATURE premise: could not set the near wolf");
		List<FollowerRow> rows = CreaturePanels.rowsOf(owner);
		List<UUID> ids = rows.stream().map(FollowerRow::id).toList();
		helper.assertTrue(ids.indexOf(near.getUUID()) == 0 && ids.indexOf(far.getUUID()) == 1,
				"CREATURE: the owner's followers are not listed nearest first: " + ids);
		helper.assertTrue(!ids.contains(strangers.getUUID()), "CREATURE: another's follower is on the owner's panel");
		helper.assertTrue(ids.contains(CreatureScene.STORED_FOLLOWER),
				"CREATURE: an add-on's stored follower is not on the owner's panel");
		FollowerRow row = rows.get(0);
		helper.assertTrue(row.follow() && row.mode() == FollowerMode.PICKUP && row.backpack() == CreatureScene.BACKPACK_SLOTS
				&& row.entityId() == near.getId() && row.loaded() && CreatureScene.FOLLOWER_RULES.equals(row.rules())
				&& row.page(), "CREATURE: a follower's row does not show its settings, backpack, rules and page: " + row);
		helper.assertTrue(row.age() == -1L && row.bondLeft() == -1L,
				"CREATURE: a tamed wolf's row shows an age or an end of its bond: " + row);
		helper.succeed();
	}

	private static boolean refused(OrderResult result, String reason) {
		return !result.isOrdered() && (OrderResult.REFUSAL_PREFIX + reason).equals(result.refusalKey());
	}

	private static List<OrderEndReason> ends(CreatureScene scene, Mob creature) {
		List<OrderEndReason> ends = new ArrayList<>();
		scene.listen(CreatureOrderEvent.Stopped.class, event -> {
			if (event.getCreature() == creature) {
				ends.add(event.getReason());
			}
		});
		return ends;
	}

	// the creature as a save would bring it back (its attachments with it)
	private static Wolf reload(CreatureScene scene, Wolf wolf) {
		CompoundTag saved = wolf.saveWithoutId(new CompoundTag());
		Wolf loaded = EntityType.WOLF.create(scene.level);
		scene.helper.assertTrue(loaded != null, "CREATURE premise: could not create a wolf");
		loaded.load(saved);
		return loaded;
	}

	private static ItemEntity drop(CreatureScene scene, Vec3 at, ItemStack stack) {
		ItemEntity item = scene.entity(EntityType.ITEM, at);
		item.setItem(stack);
		item.setNoPickUpDelay();
		item.setDeltaMovement(Vec3.ZERO);
		return item;
	}

	private static int count(Container container, Item item) {
		int count = 0;
		for (int i = 0; i < container.getContainerSize(); i++) {
			if (container.getItem(i).is(item)) {
				count += container.getItem(i).getCount();
			}
		}
		return count;
	}

	private static int drops(CreatureScene scene, Wolf around, Item item) {
		return scene.level.getEntitiesOfClass(ItemEntity.class, around.getBoundingBox().inflate(3.0D),
				drop -> drop.getItem().is(item)).stream().mapToInt(drop -> drop.getItem().getCount()).sum();
	}

	static boolean click(CreatureScene.TestPlayer player, Mob creature, boolean sneaking) {
		player.setShiftKeyDown(sneaking);
		try {
			return CommonHooks.onInteractEntity(player, creature, InteractionHand.MAIN_HAND) != null;
		}
		finally {
			player.setShiftKeyDown(false);
		}
	}
}
