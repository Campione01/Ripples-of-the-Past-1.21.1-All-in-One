package rotp.core.gametest;

import java.util.concurrent.atomic.AtomicBoolean;

import rotp.core.api.creature.CoreOrders;
import rotp.core.api.creature.OrderParam;
import rotp.core.core.JojoMod;
import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.Husk;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Friend and foe where creatures pick their targets: a bonded creature never even tries to take its owner or a player he
 * may not harm as a target, keeps its species' instincts toward others (owner: 「保留物種本能」), leaves the neutral
 * alone in the Defensive stance and goes for its owner's attacker there, defends nobody without an order (owner: no
 * protection past an order's time), and the last guard takes no friend as a target when some code sets one directly.
 * Each scene with live AI runs alone.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BondedTargetingGameTests {
	private static final int WATCH_TICKS = 160;

	private BondedTargetingGameTests() {}

	@GameTest(template = "empty", batch = "jojo_ripples_creature_targeting_owner", timeoutTicks = WATCH_TICKS + 40)
	public static void aBondedHuskNeverPicksItsOwnerButKeepsItsInstincts(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 107);
		CreatureScene.TestPlayer owner = scene.player("HuskOwner", scene.at(0, 0));
		CreatureScene.TestPlayer stranger = scene.player("HuskStranger", scene.at(6, 0));
		StandPower power = scene.goldExperience(owner, false);
		Husk husk = scene.mob(EntityType.HUSK, scene.at(2, 0), true);
		husk.getAttribute(Attributes.FOLLOW_RANGE).setBaseValue(12.0D);
		scene.lifeform(power, husk);
		AtomicBoolean triedOwner = new AtomicBoolean();
		AtomicBoolean tookStranger = new AtomicBoolean();
		scene.listen(LivingChangeTargetEvent.class, event -> {
			if (event.getEntity() == husk && event.getOriginalAboutToBeSetTarget() == owner) {
				triedOwner.set(true);
			}
		});
		helper.onEachTick(() -> {
			if (husk.getTarget() == stranger) {
				tookStranger.set(true);
			}
		});
		helper.runAfterDelay(WATCH_TICKS, () -> {
			helper.assertTrue(!triedOwner.get(), "CREATURE: a bonded husk tried to take its creator as its target");
			helper.assertTrue(tookStranger.get(),
					"CREATURE: a bonded husk in the Natural stance never went for a player it may harm (its instincts)");
			helper.succeed();
		});
	}

	// a player the owner may not harm is a FRIEND but not an ally (Entity#isAlliedTo): only the targeting hook keeps him out
	@GameTest(template = "empty", batch = "jojo_ripples_creature_targeting_friend", timeoutTicks = 2 * WATCH_TICKS + 40)
	public static void aBondedHuskLeavesAPlayerItsOwnerMayNotHarmAlone(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 142);
		CreatureScene.TestPlayer owner = scene.player("FriendOwner", scene.at(0, 0));
		CreatureScene.TestPlayer friend = scene.player("FriendPlayer", scene.at(6, 0));
		owner.pvp = false;
		StandPower power = scene.goldExperience(owner, false);
		Husk husk = scene.mob(EntityType.HUSK, scene.at(2, 0), true);
		husk.getAttribute(Attributes.FOLLOW_RANGE).setBaseValue(12.0D);
		scene.lifeform(power, husk);
		AtomicBoolean harmAllowed = new AtomicBoolean();
		AtomicBoolean triedFriend = new AtomicBoolean();
		AtomicBoolean tookHimAfter = new AtomicBoolean();
		scene.listen(LivingChangeTargetEvent.class, event -> {
			if (event.getEntity() == husk && event.getOriginalAboutToBeSetTarget() == friend && !harmAllowed.get()) {
				triedFriend.set(true);
			}
		});
		helper.onEachTick(() -> {
			if (harmAllowed.get() && husk.getTarget() == friend) {
				tookHimAfter.set(true);
			}
		});
		helper.runAfterDelay(WATCH_TICKS, () -> {
			helper.assertTrue(!triedFriend.get(),
					"CREATURE: a bonded husk tried to take a player its creator may not harm (a FRIEND) as its target");
			owner.pvp = true;
			harmAllowed.set(true);
		});
		helper.runAfterDelay(2 * WATCH_TICKS, () -> {
			helper.assertTrue(tookHimAfter.get(),
					"CREATURE premise: once its creator may harm that player, the husk never went for him (its instincts)");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = "jojo_ripples_creature_targeting_defensive", timeoutTicks = WATCH_TICKS + 40)
	public static void aDefensiveCreatureLeavesANeutralStrangerAlone(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 108);
		CreatureScene.TestPlayer owner = scene.player("DefOwner", scene.at(-6, 0));
		CreatureScene.TestPlayer stranger = scene.player("DefStranger", scene.at(4, 0));
		StandPower power = scene.goldExperience(owner, false);
		Husk husk = scene.mob(EntityType.HUSK, scene.at(1, 0), true);
		husk.getAttribute(Attributes.FOLLOW_RANGE).setBaseValue(12.0D);
		scene.lifeform(power, husk);
		scene.imposed(husk, CoreOrders.STANCE.get(), OrderParam.mode("defensive"), owner, 1200);
		AtomicBoolean triedSomeone = new AtomicBoolean();
		scene.listen(LivingChangeTargetEvent.class, event -> {
			if (event.getEntity() == husk && event.getOriginalAboutToBeSetTarget() != null) {
				triedSomeone.set(true);
			}
		});
		helper.runAfterDelay(WATCH_TICKS, () -> {
			helper.assertTrue(!triedSomeone.get() && husk.getTarget() == null,
					"CREATURE: a husk in the Defensive stance went for a player that did nothing");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = "jojo_ripples_creature_targeting_guard", timeoutTicks = 100)
	public static void aDefensiveCreatureGoesForItsOwnersAttacker(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 109);
		CreatureScene.TestPlayer owner = scene.player("GuardOwner", scene.at(0, 0));
		StandPower power = scene.goldExperience(owner, false);
		Wolf wolf = scene.mob(EntityType.WOLF, scene.at(1, 1), true);
		scene.lifeform(power, wolf);
		Husk attacker = scene.mob(EntityType.HUSK, scene.at(4, 3), false);
		scene.imposed(wolf, CoreOrders.STANCE.get(), OrderParam.mode("defensive"), owner, 1200);
		helper.assertTrue(owner.hurt(scene.mobAttack(attacker), 1.0F), "CREATURE premise: the owner was not hurt");
		helper.runAfterDelay(40, () -> {
			helper.assertTrue(wolf.getTarget() == attacker,
					"CREATURE: a lifeform in the Defensive stance did not go for its creator's attacker within 2 seconds: "
							+ wolf.getTarget());
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = "jojo_ripples_creature_targeting_natural", timeoutTicks = 100)
	public static void aNaturalCreatureDefendsNobodyWithoutAnOrder(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 110);
		CreatureScene.TestPlayer owner = scene.player("NaturalOwner", scene.at(0, 0));
		StandPower power = scene.goldExperience(owner, false);
		Wolf wolf = scene.mob(EntityType.WOLF, scene.at(1, 1), true);
		scene.lifeform(power, wolf);
		Husk attacker = scene.mob(EntityType.HUSK, scene.at(4, 3), false);
		helper.assertTrue(owner.hurt(scene.mobAttack(attacker), 1.0F), "CREATURE premise: the owner was not hurt");
		AtomicBoolean defended = new AtomicBoolean();
		helper.onEachTick(() -> {
			if (wolf.getTarget() == attacker) {
				defended.set(true);
			}
		});
		helper.runAfterDelay(60, () -> {
			helper.assertTrue(!defended.get(),
					"CREATURE: a lifeform with no order went for its creator's attacker (the owner: protection only by order)");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = CreatureBondRelationGameTests.BATCH)
	public static void theLastGuardTakesNoFriendAsATarget(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 111);
		CreatureScene.TestPlayer owner = scene.player("NetOwner", scene.at(0, 0));
		CreatureScene.TestPlayer stranger = scene.player("NetStranger", scene.at(4, 0));
		StandPower power = scene.goldExperience(owner, false);
		Husk husk = scene.mob(EntityType.HUSK, scene.at(2, 2), false);
		scene.lifeform(power, husk);
		husk.setTarget(owner);
		helper.assertTrue(husk.getTarget() == null, "CREATURE: a bonded husk was given its creator as its target");
		husk.setTarget(stranger);
		helper.assertTrue(husk.getTarget() == stranger, "CREATURE premise: the husk takes a stranger");
		husk.setTarget(owner);
		helper.assertTrue(husk.getTarget() == stranger,
				"CREATURE: a bonded husk asked to switch to its creator did not keep the target it had: " + husk.getTarget());
		helper.succeed();
	}
}
