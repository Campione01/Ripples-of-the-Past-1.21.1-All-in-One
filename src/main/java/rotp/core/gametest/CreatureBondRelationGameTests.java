package rotp.core.gametest;

import java.util.List;

import rotp.core.api.creature.CoreOrders;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.OrderEndReason;
import rotp.core.api.creature.OrderParam;
import rotp.core.api.creature.OwnerCombatMemory;
import rotp.core.api.creature.Relation;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.goldexperience.GECreatedLifeformEffect;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.mechanics.HypnosisEffect;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.entity.monster.Zombie;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Friend and foe of creatures that belong to someone (CreatureBonds, rules 1 to 11 of the creature design): the owner,
 * his Stand and his other creatures; the players he may not harm and his team; who fought his side lately and his own
 * fights, for the memory's window; monsters after his side; the Aggressive stance; a Gold Experience lifeform's bond
 * ending with its counting time (the owner's permanence).
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CreatureBondRelationGameTests {
	static final String BATCH = "jojo_ripples_creature_relations";
	// a fixed tick past the memory's window: a delay read from WINDOW_TICKS would shrink with it
	private static final int PAST_THE_WINDOW = 230;
	private static final int OLD_WORLD = GECreatedLifeformEffect.COUNTED_TICKS + 20;

	private CreatureBondRelationGameTests() {}

	@GameTest(template = "empty", batch = BATCH)
	public static void aTamedWolfsOwnerAndHisOtherPetsAreItsOwnerAndFriends(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 100);
		CreatureScene.TestPlayer owner = scene.player("RelOwner", scene.at(0, 0));
		CreatureScene.TestPlayer stranger = scene.player("RelStranger", scene.at(4, 0));
		Wolf wolf = scene.tamed(EntityType.WOLF, owner, scene.at(1, 1), false);
		Cat cat = scene.tamed(EntityType.CAT, owner, scene.at(2, 1), false);
		Cow cow = scene.mob(EntityType.COW, scene.at(3, 1), false);
		helper.assertTrue(CreatureBonds.relation(wolf, wolf) == Relation.SELF, "CREATURE: a creature is not itself");
		helper.assertTrue(CreatureBonds.relation(wolf, owner) == Relation.OWNER,
				"CREATURE: a tamed wolf's owner is not its OWNER but " + CreatureBonds.relation(wolf, owner));
		helper.assertTrue(CreatureBonds.relation(wolf, cat) == Relation.FRIEND,
				"CREATURE: the owner's cat is not his wolf's FRIEND but " + CreatureBonds.relation(wolf, cat));
		helper.assertTrue(CreatureBonds.relation(wolf, stranger) == Relation.NEUTRAL,
				"CREATURE: a player the owner may harm is not NEUTRAL but " + CreatureBonds.relation(wolf, stranger));
		helper.assertTrue(CreatureBonds.relation(cow, owner) == Relation.NEUTRAL,
				"CREATURE: an unbonded cow has a relation to a player: " + CreatureBonds.relation(cow, owner));
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void directOwnershipChangesRefreshCreatureBondsInTheSameTick(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 364);
		CreatureScene.TestPlayer owner = scene.player("BondOwner", scene.at(0, 0));
		CreatureScene.TestPlayer hypnotizer = scene.player("BondHypnotist", scene.at(4, 0));
		Wolf wolf = scene.tamed(EntityType.WOLF, owner, scene.at(1, 1), false);
		Horse horse = scene.mob(EntityType.HORSE, scene.at(2, 1), false);
		horse.tameWithName(owner);
		CreatureBonds.invalidate(horse);

		for (Mob animal : List.of(wolf, horse)) {
			helper.assertTrue(animal.isAddedToLevel() && CreatureBonds.isBondedTo(animal, owner.getUUID()),
					"CREATURE premise: the loaded animal lacks its original bond: " + animal.getType());
			HypnosisEffect.hypnotizeEntity(animal, hypnotizer, 80);
			helper.assertTrue(animal.hasEffect(ModStatusEffects.HYPNOSIS),
					"CREATURE premise: hypnosis did not take effect: " + animal.getType());
			helper.assertTrue(CreatureBonds.isBondedTo(animal, hypnotizer.getUUID()),
					"CREATURE: hypnosis kept the old bond in the same tick: " + animal.getType());
			helper.assertTrue(animal.removeEffect(ModStatusEffects.HYPNOSIS),
					"CREATURE premise: could not remove hypnosis: " + animal.getType());
			helper.assertTrue(CreatureBonds.isBondedTo(animal, owner.getUUID()),
					"CREATURE: ending hypnosis kept the hypnotizer's bond: " + animal.getType());
		}

		var zombie = scene.mob(ModEntityTypes.HUNGRY_ZOMBIE.get(), scene.at(3, 1), false);
		helper.assertTrue(!CreatureBonds.isBonded(zombie), "CREATURE premise: a fresh Hungry Zombie already has a bond");
		zombie.setOwner(owner);
		helper.assertTrue(CreatureBonds.isBondedTo(zombie, owner.getUUID()),
				"CREATURE: the Hungry Zombie's new bond was not visible in the same tick");
		zombie.setOwner(null);
		helper.assertTrue(!CreatureBonds.isBonded(zombie),
				"CREATURE: the Hungry Zombie kept its bond after it lost its owner");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void aPlayerTheOwnerMayNotHarmIsAFriend(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 101);
		CreatureScene.TestPlayer owner = scene.player("PvpOwner", scene.at(0, 0));
		CreatureScene.TestPlayer stranger = scene.player("PvpStranger", scene.at(4, 0));
		Wolf wolf = scene.tamed(EntityType.WOLF, owner, scene.at(1, 1), false);
		helper.assertTrue(CreatureBonds.relation(wolf, stranger) == Relation.NEUTRAL,
				"CREATURE: with PvP on, another player is not NEUTRAL but " + CreatureBonds.relation(wolf, stranger));
		owner.pvp = false;
		helper.assertTrue(CreatureBonds.relation(wolf, stranger) == Relation.FRIEND,
				"CREATURE: a player the owner may not harm (PvP off) is not a FRIEND but "
						+ CreatureBonds.relation(wolf, stranger));
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void theOwnersTeamIsAFriend(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 102);
		CreatureScene.TestPlayer owner = scene.player("TeamOwner", scene.at(0, 0));
		CreatureScene.TestPlayer mate = scene.player("TeamMate", scene.at(4, 0));
		Wolf wolf = scene.tamed(EntityType.WOLF, owner, scene.at(1, 1), false);
		scene.team("creature_rel", true, owner, mate);
		helper.assertTrue(owner.canHarmPlayer(mate), "CREATURE premise: friendly fire is on in the team");
		helper.assertTrue(CreatureBonds.relation(wolf, mate) == Relation.FRIEND,
				"CREATURE: a team mate of the owner is not a FRIEND but " + CreatureBonds.relation(wolf, mate));
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 300)
	public static void whoHurtTheOwnersSideIsHostileForTheMemorysWindow(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 103);
		CreatureScene.TestPlayer owner = scene.player("MemOwner", scene.at(0, 0));
		Wolf wolf = scene.tamed(EntityType.WOLF, owner, scene.at(1, 1), false);
		Cat cat = scene.tamed(EntityType.CAT, owner, scene.at(2, 1), false);
		Zombie ownersAttacker = scene.mob(EntityType.ZOMBIE, scene.at(0, 3), false);
		Zombie catsAttacker = scene.mob(EntityType.ZOMBIE, scene.at(2, 3), false);
		Zombie idle = scene.mob(EntityType.ZOMBIE, scene.at(4, 3), false);
		helper.assertTrue(OwnerCombatMemory.WINDOW_TICKS + 20 <= PAST_THE_WINDOW,
				"CREATURE premise: the last check is not past the memory's window");
		helper.assertTrue(owner.hurt(scene.mobAttack(ownersAttacker), 1.0F), "CREATURE premise: the owner was not hurt");
		helper.assertTrue(cat.hurt(scene.mobAttack(catsAttacker), 1.0F), "CREATURE premise: the cat was not hurt");
		helper.runAfterDelay(20, () -> {
			helper.assertTrue(CreatureBonds.relation(wolf, ownersAttacker) == Relation.HOSTILE,
					"CREATURE: who hurt the owner a second ago is not HOSTILE but " + CreatureBonds.relation(wolf, ownersAttacker));
			helper.assertTrue(CreatureBonds.relation(wolf, catsAttacker) == Relation.HOSTILE,
					"CREATURE: who hurt the owner's cat a second ago is not HOSTILE but "
							+ CreatureBonds.relation(wolf, catsAttacker));
			helper.assertTrue(CreatureBonds.relation(wolf, idle) == Relation.NEUTRAL,
					"CREATURE: an idle zombie is not NEUTRAL but " + CreatureBonds.relation(wolf, idle));
		});
		helper.runAfterDelay(PAST_THE_WINDOW, () -> {
			helper.assertTrue(CreatureBonds.relation(wolf, ownersAttacker) == Relation.NEUTRAL,
					"CREATURE: the owner's attacker is still HOSTILE past the memory's window");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void aMonsterAfterTheOwnerIsHostile(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 104);
		CreatureScene.TestPlayer owner = scene.player("PreyOwner", scene.at(0, 0));
		Wolf wolf = scene.tamed(EntityType.WOLF, owner, scene.at(1, 1), false);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, scene.at(0, 3), false);
		helper.assertTrue(CreatureBonds.relation(wolf, zombie) == Relation.NEUTRAL, "CREATURE premise: an idle zombie");
		zombie.setTarget(owner);
		helper.assertTrue(CreatureBonds.relation(wolf, zombie) == Relation.HOSTILE,
				"CREATURE: a zombie after the owner is not HOSTILE but " + CreatureBonds.relation(wolf, zombie));
		zombie.setTarget(null);
		helper.assertTrue(CreatureBonds.relation(wolf, zombie) == Relation.NEUTRAL,
				"CREATURE: a zombie that let the owner be is still " + CreatureBonds.relation(wolf, zombie));
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void theAggressiveStanceMakesAnIdleMonsterHostile(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 105);
		CreatureScene.TestPlayer owner = scene.player("StanceOwner", scene.at(0, 0));
		Wolf wolf = scene.tamed(EntityType.WOLF, owner, scene.at(1, 1), false);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, scene.at(0, 3), false);
		scene.imposed(wolf, CoreOrders.STANCE.get(), OrderParam.mode("aggressive"), owner, 200);
		helper.assertTrue(CreatureBonds.relation(wolf, zombie) == Relation.HOSTILE,
				"CREATURE: under the Aggressive stance an idle zombie is not HOSTILE but " + CreatureBonds.relation(wolf, zombie));
		CreatureOrders.end(wolf, CoreOrders.STANCE.getId(), OrderEndReason.CANCELLED);
		helper.assertTrue(CreatureBonds.relation(wolf, zombie) == Relation.NEUTRAL,
				"CREATURE: back in the Natural stance an idle zombie is still " + CreatureBonds.relation(wolf, zombie));
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void aLifeformsCreatorAndHisStandAreItsOwnerAndAllies(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 106);
		CreatureScene.TestPlayer owner = scene.player("GeOwner", scene.at(0, 0));
		CreatureScene.TestPlayer stranger = scene.player("GeStranger", scene.at(5, 0));
		StandPower power = scene.goldExperience(owner, true);
		StandEntity stand = power.getSummonedStandEntity();
		helper.assertTrue(stand != null, "CREATURE premise: Gold Experience is not out");
		Cow lifeform = scene.mob(EntityType.COW, scene.at(1, 2), false);
		scene.lifeform(power, lifeform);
		helper.assertTrue(CreatureBonds.relation(lifeform, owner) == Relation.OWNER,
				"CREATURE: a lifeform's creator is not its OWNER but " + CreatureBonds.relation(lifeform, owner));
		helper.assertTrue(CreatureBonds.relation(lifeform, stand) == Relation.OWNER,
				"CREATURE: its creator's Stand is not its OWNER but " + CreatureBonds.relation(lifeform, stand));
		helper.assertTrue(lifeform.isAlliedTo(owner) && owner.isAlliedTo(lifeform) && !lifeform.isAlliedTo(stranger),
				"CREATURE: a lifeform and its creator are not allies both ways, or it is allied to a stranger");
		helper.succeed();
	}

	/**
	 * The owner's permanence: past its counting time a lifeform is free of its creator, on that very tick, though its
	 * bond is cached (CreatureBonds.CACHE_TICKS). A record cannot be older than the world (GameTestWorldAge), so a young
	 * test world is first let run past the counting time, alone in a batch of its own.
	 */
	@GameTest(template = "empty", batch = "jojo_ripples_creature_permanence",
			timeoutTicks = OLD_WORLD + GameTestWorldAge.SPARE_TICKS)
	public static void aLifeformTurnsPermanentOnTheTickItsCountingEnds(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 143);
		CreatureScene.TestPlayer owner = scene.player("TurnOwner", scene.at(0, 0));
		StandPower power = scene.goldExperience(owner, false);
		Cow turning = scene.mob(EntityType.COW, scene.at(2, 1), false);
		Cow permanent = scene.mob(EntityType.COW, scene.at(4, 1), false);
		int worldOldEnough = (int) Math.max(1L, OLD_WORLD - scene.level.getGameTime());
		GECreatedLifeformEffect[] turningRecord = new GECreatedLifeformEffect[1];
		helper.runAfterDelay(worldOldEnough, () -> {
			long now = scene.level.getGameTime();
			turningRecord[0] = scene.lifeformCreatedAt(power, turning, now - GECreatedLifeformEffect.COUNTED_TICKS + 10);
			GECreatedLifeformEffect permanentRecord = scene.lifeformCreatedAt(power, permanent,
					now - GECreatedLifeformEffect.COUNTED_TICKS - 1);
			helper.assertTrue(CreatureBonds.isBondedTo(turning, owner.getUUID()),
					"CREATURE premise: a lifeform 10 ticks short of its counting time is not bound to its creator: "
							+ CreatureBonds.bondOf(turning));
			helper.assertTrue(CreatureBonds.bondOf(permanent) == null
					&& CreatureBonds.relation(permanent, owner) == Relation.NEUTRAL,
					"CREATURE: a lifeform past its counting time is still bound to its creator (the owner: it is permanent): "
							+ CreatureBonds.bondOf(permanent) + ", made at " + permanentRecord.getCreatedGameTime()
							+ ", now " + now);
		});
		helper.runAfterDelay(worldOldEnough + 15, () -> {
			helper.assertTrue(CreatureBonds.bondOf(turning) == null,
					"CREATURE: a lifeform whose counting time ended 5 ticks ago is still bound to its creator: "
							+ CreatureBonds.bondOf(turning) + ", made at " + turningRecord[0].getCreatedGameTime() + ", now "
							+ scene.level.getGameTime());
			helper.succeed();
		});
	}
}
