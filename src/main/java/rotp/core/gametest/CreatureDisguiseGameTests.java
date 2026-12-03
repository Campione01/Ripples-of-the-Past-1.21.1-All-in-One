package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;

import rotp.core.api.creature.CoreOrders;
import rotp.core.api.creature.CreatureDisguise;
import rotp.core.api.creature.CreatureHideEvent;
import rotp.core.api.creature.CreatureOrderEvent;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.OrderEndReason;
import rotp.core.api.creature.OrderParam;
import rotp.core.api.creature.OrderResult;
import rotp.core.api.entity.MobAiPause;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.creature.CreatureMark;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The Disguise order (owner: 「偽裝不固定方塊種類，目前建議只能針對中小體型生物/恐龍（比中型小）使用，直接藏到指定的方塊/非生物實體內，
 * 檢測到敵方生物/玩家接近到一格範圍內時自動觸發，或者由玩家主動解除偽裝使其現身並按規則行動」): a creature smaller than medium hides inside a
 * block of any kind or a non-living entity, unseen, unhurt and untargeted; a foe within a block springs it, a friend
 * does not; its owner reveals it; its time ends it; a hiding place gone ends it; its owner sees where it hides.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CreatureDisguiseGameTests {
	static final String BATCH = "jojo_ripples_creature_disguise";

	private CreatureDisguiseGameTests() {}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 60)
	public static void aHiddenCreatureIsUnseenUnhurtUntargetedAndAFoeSpringsIt(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 134);
		CreatureScene.TestPlayer owner = scene.player("HideOwner", scene.at(0, 0));
		Wolf wolf = scene.tamed(EntityType.WOLF, owner, scene.at(2, 2), false);
		BlockPos hay = scene.blockAt(3, 2);
		scene.block(hay, Blocks.HAY_BLOCK.defaultBlockState());
		Husk husk = scene.mob(EntityType.HUSK, scene.at(-6, 6), false);
		List<OrderEndReason> ends = ends(scene, wolf);
		OrderResult hidden = CreatureOrders.issue(owner, wolf, CoreOrders.DISGUISE.get(),
				OrderParam.block(scene.level.dimension(), hay));
		helper.assertTrue(hidden.isOrdered(), "CREATURE: a wolf may not hide in a hay block: " + hidden);
		helper.assertTrue(CreatureDisguise.isDisguised(wolf) && wolf.isInvisible()
				&& wolf.position().distanceTo(Vec3.atBottomCenterOf(hay)) < 0.01D,
				"CREATURE: a wolf next to its hiding block is not hidden inside it: " + wolf.position());
		helper.assertTrue(!wolf.hurt(scene.mobAttack(husk), 4.0F), "CREATURE: a hidden wolf was hurt");
		helper.assertTrue(!TargetingConditions.forCombat().ignoreLineOfSight().test(husk, wolf),
				"CREATURE: a hidden wolf may be picked as a target");
		helper.runAfterDelay(5, () -> {
			helper.assertTrue(CreatureDisguise.isDisguised(wolf) && ends.isEmpty(), "CREATURE: the disguise ended by itself");
			helper.assertTrue(MobAiPause.remainingTicks(wolf) > 0, "CREATURE: a hidden wolf thinks");
			Vec3 beside = Vec3.atBottomCenterOf(hay.west());
			husk.moveTo(beside.x, beside.y, beside.z, 0.0F, 0.0F);
		});
		helper.runAfterDelay(10, () -> {
			helper.assertTrue(ends.equals(List.of(OrderEndReason.TRIGGERED)),
					"CREATURE: a husk beside the hiding block did not spring the disguise: " + ends);
			helper.assertTrue(!CreatureDisguise.isDisguised(wolf) && !wolf.isInvisible() && !wolf.noPhysics
					&& !wolf.getBoundingBox().intersects(new AABB(hay)) && MobAiPause.remainingTicks(wolf) == 0,
					"CREATURE: the sprung wolf did not come out of its block: " + wolf.position());
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 60)
	public static void friendsPassAHiddenCreatureAndItsOwnerRevealsIt(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 135);
		CreatureScene.TestPlayer owner = scene.player("RevealOwner", scene.at(0, 0));
		Wolf wolf = scene.tamed(EntityType.WOLF, owner, scene.at(2, 2), false);
		Cat cat = scene.tamed(EntityType.CAT, owner, scene.at(5, 5), false);
		BlockPos stone = scene.blockAt(3, 2);
		scene.block(stone, Blocks.STONE.defaultBlockState());
		List<OrderEndReason> ends = ends(scene, wolf);
		helper.assertTrue(CreatureOrders.issue(owner, wolf, CoreOrders.DISGUISE.get(),
				OrderParam.block(scene.level.dimension(), stone)).isOrdered(), "CREATURE premise: the disguise was refused");
		Vec3 beside = Vec3.atBottomCenterOf(stone.north());
		owner.moveTo(beside.x, beside.y, beside.z);
		cat.moveTo(beside.x + 1.0D, beside.y, beside.z);
		helper.runAfterDelay(10, () -> {
			helper.assertTrue(CreatureDisguise.isDisguised(wolf) && ends.isEmpty(),
					"CREATURE: the owner or his cat beside the hiding block sprang the disguise: " + ends);
			helper.assertTrue(CreatureDisguise.reveal(wolf), "CREATURE: the owner could not reveal his wolf");
			helper.assertTrue(!CreatureDisguise.isDisguised(wolf) && !wolf.isInvisible()
					&& ends.equals(List.of(OrderEndReason.CANCELLED)), "CREATURE: the revealed wolf did not come out: " + ends);
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 80)
	public static void aDisguiseEndsAtItsTimeAndWithItsHidingPlace(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 136);
		CreatureScene.TestPlayer owner = scene.player("LimitOwner", scene.at(0, 0));
		Wolf timed = scene.tamed(EntityType.WOLF, owner, scene.at(2, 2), false);
		Wolf placed = scene.tamed(EntityType.WOLF, owner, scene.at(2, 6), false);
		BlockPos first = scene.blockAt(3, 2);
		BlockPos second = scene.blockAt(3, 6);
		scene.block(first, Blocks.OAK_LOG.defaultBlockState());
		scene.block(second, Blocks.OAK_LOG.defaultBlockState());
		List<OrderEndReason> timedEnds = ends(scene, timed);
		List<OrderEndReason> placedEnds = ends(scene, placed);
		scene.imposed(timed, CoreOrders.DISGUISE.get(), OrderParam.block(scene.level.dimension(), first), owner, 30);
		scene.imposed(placed, CoreOrders.DISGUISE.get(), OrderParam.block(scene.level.dimension(), second), owner, 600);
		helper.assertTrue(CreatureDisguise.isDisguised(timed) && CreatureDisguise.isDisguised(placed),
				"CREATURE premise: the wolves did not hide");
		scene.level.setBlockAndUpdate(second, Blocks.AIR.defaultBlockState());
		helper.runAfterDelay(3, () -> helper.assertTrue(placedEnds.equals(List.of(OrderEndReason.PLACE_LOST))
				&& !placed.isInvisible(), "CREATURE: a wolf whose hiding block was broken stayed hidden: " + placedEnds));
		helper.runAfterDelay(35, () -> {
			helper.assertTrue(timedEnds.equals(List.of(OrderEndReason.EXPIRED)) && !timed.isInvisible(),
					"CREATURE: a 30-tick disguise did not end at its time: " + timedEnds);
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 40)
	public static void aCreatureHidesInAnArmourStandAndMovesWithIt(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 137);
		CreatureScene.TestPlayer owner = scene.player("StandOwner", scene.at(0, 0));
		Wolf wolf = scene.tamed(EntityType.WOLF, owner, scene.at(2, 2), false);
		ArmorStand stand = scene.entity(EntityType.ARMOR_STAND, scene.at(3, 2));
		stand.setNoGravity(true);
		helper.assertTrue(CreatureOrders.issue(owner, wolf, CoreOrders.DISGUISE.get(), OrderParam.entity(stand)).isOrdered(),
				"CREATURE: a wolf may not hide in an armour stand");
		helper.assertTrue(CreatureDisguise.isDisguised(wolf) && wolf.position().distanceTo(stand.position()) < 0.01D,
				"CREATURE: the wolf is not hidden in the armour stand: " + wolf.position());
		Vec3 moved = scene.at(5, 4);
		stand.moveTo(moved.x, moved.y, moved.z, 0.0F, 0.0F);
		helper.runAfterDelay(2, () -> {
			helper.assertTrue(CreatureDisguise.isDisguised(wolf) && wolf.position().distanceTo(stand.position()) < 0.01D,
					"CREATURE: the hidden wolf did not move with its armour stand: " + wolf.position());
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void onlyACreatureSmallerThanMediumHidesAndOnlyInAPlace(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 138);
		CreatureScene.TestPlayer owner = scene.player("SizeOwner", scene.at(0, 0));
		StandPower power = scene.goldExperience(owner, false);
		Spider spider = scene.mob(EntityType.SPIDER, scene.at(2, 2), false);
		scene.lifeform(power, spider);
		Wolf wolf = scene.tamed(EntityType.WOLF, owner, scene.at(2, 5), false);
		Cow cow = scene.mob(EntityType.COW, scene.at(4, 5), false);
		BlockPos stone = scene.blockAt(3, 2);
		scene.block(stone, Blocks.STONE.defaultBlockState());
		OrderResult tooBig = CreatureOrders.issue(owner, spider, CoreOrders.DISGUISE.get(),
				OrderParam.block(scene.level.dimension(), stone));
		helper.assertTrue((OrderResult.REFUSAL_PREFIX + CreatureOrders.REFUSED_NOT_FOR_KIND).equals(tooBig.refusalKey()),
				"CREATURE: a spider (medium) was let hide: " + tooBig);
		OrderResult inAir = CreatureOrders.issue(owner, wolf, CoreOrders.DISGUISE.get(),
				OrderParam.block(scene.level.dimension(), scene.blockAt(4, 8)));
		helper.assertTrue((OrderResult.REFUSAL_PREFIX + CreatureOrders.REFUSED_HIDING_PLACE).equals(inAir.refusalKey()),
				"CREATURE: a wolf was let hide in the air: " + inAir);
		OrderResult inCow = CreatureOrders.issue(owner, wolf, CoreOrders.DISGUISE.get(), OrderParam.entity(cow));
		helper.assertTrue((OrderResult.REFUSAL_PREFIX + CreatureOrders.REFUSED_HIDING_PLACE).equals(inCow.refusalKey()),
				"CREATURE: a wolf was let hide in a cow: " + inCow);
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 40)
	public static void theOwnerIsToldWhereHisLifeformHides(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 139);
		CreatureScene.TestPlayer owner = scene.player("MarkOwner", scene.at(0, 0));
		StandPower power = scene.goldExperience(owner, false);
		Wolf wolf = scene.mob(EntityType.WOLF, scene.at(2, 2), false);
		scene.lifeform(power, wolf);
		BlockPos stone = scene.blockAt(3, 2);
		scene.block(stone, Blocks.STONE.defaultBlockState());
		helper.runAfterDelay(2, () -> {
			CreatureMark seen = wolf.getExistingDataOrNull(ModDataAttachmentTypes.CREATURE_MARK);
			helper.assertTrue(seen != null && seen.owner().equals(owner.getUUID()) && !seen.disguised(),
					"CREATURE: a lifeform's creator is not told of it: " + seen);
			helper.assertTrue(CreatureOrders.issue(owner, wolf, CoreOrders.DISGUISE.get(),
					OrderParam.block(scene.level.dimension(), stone)).isOrdered(), "CREATURE premise: the disguise was refused");
		});
		helper.runAfterDelay(4, () -> {
			CreatureMark hidden = wolf.getExistingDataOrNull(ModDataAttachmentTypes.CREATURE_MARK);
			helper.assertTrue(hidden != null && hidden.disguised() && stone.equals(hidden.hidingBlock()),
					"CREATURE: a hidden lifeform's creator is not told where it hides: " + hidden);
			helper.succeed();
		});
	}

	/**
	 * The hold an add-on's own order uses (SCARY's "disguise as itself"): no size rule in the core, never a target, never
	 * hurt, shown to its owner, kept through a save, let out beside its place.
	 */
	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 40)
	public static void aHeldCreatureOfAnySizeStaysHiddenThroughASaveAndComesOut(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 146);
		CreatureScene.TestPlayer owner = scene.player("HoldOwner", scene.at(0, 0));
		Spider spider = scene.mob(EntityType.SPIDER, scene.at(2, 2), false);
		helper.assertTrue(spider.isPickable(), "CREATURE premise: a visible spider cannot be picked");
		Husk husk = scene.mob(EntityType.HUSK, scene.at(-6, 6), false);
		BlockPos stone = scene.blockAt(3, 2);
		scene.block(stone, Blocks.STONE.defaultBlockState());
		helper.assertTrue(!CreatureDisguise.fits(spider), "CREATURE premise: a spider fits the core's Disguise order");
		helper.assertTrue(CreatureDisguise.hold(spider, stone) && CreatureDisguise.isHeld(spider) && CreatureDisguise.isDisguised(spider)
				&& spider.isInvisible() && !spider.isPickable() && spider.position().distanceTo(Vec3.atBottomCenterOf(stone)) < 0.01D,
				"CREATURE: a spider (medium) was not held hidden in the stone: " + spider.position());
		helper.assertTrue(!spider.hurt(scene.mobAttack(husk), 4.0F), "CREATURE: a held spider was hurt");
		helper.assertTrue(!TargetingConditions.forCombat().ignoreLineOfSight().test(husk, spider),
				"CREATURE: a held spider may be picked as a target");
		CreatureDisguise.HidingPlace place = CreatureDisguise.hidingPlace(spider);
		helper.assertTrue(place != null && stone.equals(place.block()), "CREATURE: a held spider's hiding place is not its stone: " + place);
		CompoundTag saved = new CompoundTag();
		spider.saveWithoutId(saved);
		Spider copy = EntityType.SPIDER.create(scene.level);
		copy.load(saved);
		helper.assertTrue(CreatureDisguise.isHeld(copy) && !copy.isPickable() && stone.equals(CreatureDisguise.hidingPlace(copy).block()),
				"CREATURE: a held spider came back from a save not held");
		copy.discard();
		helper.runAfterDelay(5, () -> {
			helper.assertTrue(CreatureDisguise.isHeld(spider) && MobAiPause.remainingTicks(spider) > 0,
					"CREATURE: a held spider let go by itself, or thinks");
			helper.assertTrue(CreatureDisguise.release(spider) && !CreatureDisguise.isHeld(spider) && !spider.isInvisible()
					&& spider.isPickable() && !spider.noPhysics && !spider.getBoundingBox().intersects(new AABB(stone)),
					"CREATURE: a released spider did not come out beside its stone: " + spider.position());
			helper.assertTrue(!CreatureDisguise.release(spider), "CREATURE: a spider not held was released again");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 60)
	public static void aHeldCreatureComesOutWhenItsPlaceIsGone(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 147);
		Spider spider = scene.mob(EntityType.SPIDER, scene.at(2, 2), false);
		BlockPos stone = scene.blockAt(3, 2);
		scene.block(stone, Blocks.STONE.defaultBlockState());
		List<CreatureHideEvent.Reason> released = new ArrayList<>();
		scene.listen(CreatureHideEvent.Released.class, event -> {
			if (event.getCreature() == spider) {
				released.add(event.getReason());
			}
		});
		helper.assertTrue(CreatureDisguise.hold(spider, stone), "CREATURE premise: the spider was not held");
		scene.level.setBlockAndUpdate(stone, Blocks.AIR.defaultBlockState());
		helper.runAfterDelay(25, () -> {
			helper.assertTrue(!CreatureDisguise.isHeld(spider) && !spider.isInvisible()
					&& released.equals(List.of(CreatureHideEvent.Reason.PLACE_LOST)),
					"CREATURE: a held spider stayed hidden in a broken block: " + released);
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = "jojo_ripples_creature_disguise_travel", timeoutTicks = 260)
	public static void aCreatureWalksToAFarHidingPlaceFirst(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 140);
		CreatureScene.TestPlayer owner = scene.player("TravelOwner", scene.at(-3, 0));
		Wolf wolf = scene.tamed(EntityType.WOLF, owner, scene.at(0, 0), true);
		BlockPos stone = scene.blockAt(7, 0);
		scene.block(stone, Blocks.STONE.defaultBlockState());
		helper.assertTrue(CreatureOrders.issue(owner, wolf, CoreOrders.DISGUISE.get(),
				OrderParam.block(scene.level.dimension(), stone)).isOrdered(), "CREATURE premise: the disguise was refused");
		helper.assertTrue(!CreatureDisguise.isDisguised(wolf), "CREATURE: a wolf 7 blocks away hid at once");
		helper.runAfterDelay(240, () -> {
			helper.assertTrue(CreatureDisguise.isDisguised(wolf),
					"CREATURE: a wolf sent to hide 7 blocks away did not get there and hide: " + wolf.position());
			helper.succeed();
		});
	}

	private static List<OrderEndReason> ends(CreatureScene scene, Wolf wolf) {
		List<OrderEndReason> ends = new ArrayList<>();
		scene.listen(CreatureOrderEvent.Stopped.class, event -> {
			if (event.getCreature() == wolf && event.getOrder().id().equals(CoreOrders.DISGUISE.getId())) {
				ends.add(event.getReason());
			}
		});
		return ends;
	}
}
