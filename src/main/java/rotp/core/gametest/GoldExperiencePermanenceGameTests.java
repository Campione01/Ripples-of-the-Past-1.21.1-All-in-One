package rotp.core.gametest;

import java.util.List;

import rotp.core.api.creature.CoreOrders;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.LifeformReflection;
import rotp.core.api.creature.OrderParam;
import rotp.core.api.creature.Relation;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.goldexperience.GECreatedLifeformEffect;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformRoster;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformRoster.Answer;
import rotp.core.impl.stands.goldexperience.GoldExperienceRevertLifeformAbility;
import rotp.core.powersystem.standpower.StandAwakening;
import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * A Gold Experience lifeform past its counting time is reality (the owner: 「超出同時召喚的時限變為永久存在後，徹底交還給原生物ai控制，
 * 同時玩家無法再將其取消轉化，儘可在已轉換生物面板處查看相應信息等，生物面板處可將已永久存在的生物移出面板不再監視」): it can no longer be
 * turned back, only taken off its creator's panel, and it no longer turns hits back; while it counts it turns back
 * everyone's hits, its creator's and his friends' too, but under Requiem (LifeformReflection). The world first runs past
 * the counting time, so that a record can be older.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GoldExperiencePermanenceGameTests {
	private static final String BATCH = "jojo_ripples_ge_permanence";
	private static final int OLD_WORLD = GECreatedLifeformEffect.COUNTED_TICKS + 20;
	private static final int OLD_WORLD_TIMEOUT = OLD_WORLD + GameTestWorldAge.SPARE_TICKS;

	private GoldExperiencePermanenceGameTests() {}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = OLD_WORLD_TIMEOUT)
	public static void aPermanentLifeformIsNotRevertedOnlyTakenOffThePanel(GameTestHelper helper) {
		GameTestWorldAge.whenOlderThan(helper, OLD_WORLD, () -> {
			CreatureScene scene = CreatureScene.open(helper, 154);
			CreatureScene.TestPlayer owner = scene.player("PermOwner", scene.at(0, 0));
			StandPower power = scene.goldExperience(owner, true);
			Pig counting = scene.mob(EntityType.PIG, scene.at(2, 1), false);
			Pig permanent = scene.mob(EntityType.PIG, scene.at(-2, 1), false);
			GECreatedLifeformEffect countingRecord = scene.lifeform(power, counting);
			GECreatedLifeformEffect permanentRecord = scene.lifeformCreatedAt(power, permanent,
					scene.level.getGameTime() - GECreatedLifeformEffect.COUNTED_TICKS - 1);
			owner.lookAt(EntityAnchorArgument.Anchor.EYES, permanent.getBoundingBox().getCenter());
			helper.assertTrue(GoldExperienceRevertLifeformAbility.findAimedLifeform(power, owner).isEmpty(),
					"CREATURE: Revert aims at a lifeform past its counting time (the owner: it is reality)");
			owner.lookAt(EntityAnchorArgument.Anchor.EYES, counting.getBoundingBox().getCenter());
			helper.assertTrue(GoldExperienceRevertLifeformAbility.findAimedLifeform(power, owner)
					.filter(aimed -> aimed == countingRecord).isPresent(),
					"CREATURE premise: Revert does not aim at a lifeform that counts");
			helper.assertTrue(GoldExperienceLifeformRoster.revert(owner, permanent.getUUID()) == Answer.PERMANENT
					&& !permanentRecord.isStopped() && permanent.isAlive(),
					"CREATURE: the menu turned back a lifeform past its counting time (the owner: it is reality)");
			helper.assertTrue(!CreatureOrders.issue(owner, permanent, CoreOrders.STAY.get(), OrderParam.NONE).isOrdered()
					&& CreatureOrders.issue(owner, counting, CoreOrders.STAY.get(), OrderParam.NONE).isOrdered(),
					"CREATURE: a lifeform past its counting time still takes its creator's orders (the owner: native AI)");
			helper.assertTrue(GoldExperienceLifeformRoster.forget(owner, counting.getUUID()) == Answer.REFUSED
					&& !countingRecord.isStopped(), "CREATURE: a lifeform that still counts was taken off the panel");
			helper.assertTrue(GoldExperienceLifeformRoster.forget(owner, permanent.getUUID()) == Answer.FORGOTTEN,
					"CREATURE: a permanent lifeform could not be taken off the panel");
			// the user's effects end what was removed (the record's stop, where a revert turns the creature back)
			power.userStandEffects.tick();
			helper.assertTrue(permanentRecord.isStopped() && power.userStandEffects.getById(permanentRecord.getId()) == null
					&& permanent.isAlive() && !permanent.isRemoved(),
					"CREATURE: a permanent lifeform taken off the panel did not stay as it is");
			helper.assertTrue(GoldExperienceLifeformRoster.rows(owner).stream().noneMatch(row -> row.id().equals(permanent.getUUID())),
					"CREATURE: a lifeform taken off the panel is still on it");
			helper.assertTrue(scene.level.getEntitiesOfClass(ItemEntity.class, permanent.getBoundingBox().inflate(3.0D)).isEmpty(),
					"CREATURE: a lifeform taken off the panel turned back into its source");
			helper.assertTrue(GoldExperienceLifeformRoster.revert(owner, counting.getUUID()) == Answer.REVERTED
					&& countingRecord.isStopped(), "CREATURE premise: the menu cannot turn back a lifeform that counts");
			helper.succeed();
		});
	}

	/**
	 * The owner (「也會反彈，黃鎮除外」): under Gold Experience a counting lifeform turns everyone's hit back, its creator's and
	 * his friends' too, as in 1.16, and those two earn him no Resolve; a permanent one turns nothing back. The lifeform is
	 * a spider, whose hits earn Resolve (a monster), so that a Resolve earned would show.
	 */
	@GameTest(template = "empty", batch = BATCH, timeoutTicks = OLD_WORLD_TIMEOUT)
	public static void aCountingLifeformTurnsBackItsCreatorsAndFriendsHitsForNoResolve(GameTestHelper helper) {
		GameTestWorldAge.whenOlderThan(helper, OLD_WORLD, () -> {
			CreatureScene scene = CreatureScene.open(helper, 155);
			CreatureScene.TestPlayer owner = scene.player("ReflectOwner", scene.at(0, 0));
			CreatureScene.TestPlayer friend = scene.player("ReflectFriend", scene.at(0, -3));
			// a team that lets its members hurt each other: a friend of the owner's who can be hurt by his own hit
			scene.team("reflect", true, owner, friend);
			StandPower power = scene.goldExperience(owner, false);
			power.userStandAwakeningState.setStage(owner, StandAwakening.AwakeningStage.FULL_CONTROL);
			power.setResolveLevel(0);
			helper.assertTrue(power.usesResolve(), "CREATURE premise: Gold Experience does not use Resolve");
			Spider counting = scene.mob(EntityType.SPIDER, scene.at(3, 1), false);
			Cow permanent = scene.mob(EntityType.COW, scene.at(-3, 1), false);
			Zombie zombie = scene.mob(EntityType.ZOMBIE, scene.at(0, 4), false);
			scene.lifeform(power, counting);
			scene.lifeformCreatedAt(power, permanent, scene.level.getGameTime() - GECreatedLifeformEffect.COUNTED_TICKS - 1);
			helper.assertTrue(CreatureBonds.relation(counting, friend) == Relation.FRIEND,
					"CREATURE premise: the owner's team mate is no friend of his lifeform");
			float countingHealth = counting.getHealth();
			float resolve = power.getResolveCounter().getResolveValue();
			float zombieHealth = zombie.getHealth();
			counting.hurt(scene.mobAttack(zombie), 2.0F);
			helper.assertTrue(counting.getHealth() == countingHealth && zombie.getHealth() < zombieHealth
					&& power.getResolveCounter().getResolveValue() > resolve,
					"CREATURE premise: a counting lifeform did not turn a zombie's hit back for its creator's Resolve");
			zombie.invulnerableTime = 0;
			zombieHealth = zombie.getHealth();
			float permanentHealth = permanent.getHealth();
			permanent.hurt(scene.mobAttack(zombie), 2.0F);
			helper.assertTrue(permanent.getHealth() < permanentHealth && zombie.getHealth() == zombieHealth,
					"CREATURE: a lifeform past its counting time still turns hits back (it is free of its creator)");
			resolve = power.getResolveCounter().getResolveValue();
			float ownerHealth = owner.getHealth();
			counting.invulnerableTime = 0;
			counting.hurt(scene.level.damageSources().playerAttack(owner), 2.0F);
			helper.assertTrue(counting.getHealth() == countingHealth && owner.getHealth() < ownerHealth,
					"CREATURE: its creator's hit on his counting lifeform was not turned back on him (Gold Experience): "
							+ "lifeform " + counting.getHealth() + "/" + countingHealth + ", owner " + owner.getHealth() + "/"
							+ ownerHealth);
			helper.assertTrue(power.getResolveCounter().getResolveValue() == resolve,
					"CREATURE: its creator's own hit turned back earned him Resolve (farmable)");
			float friendHealth = friend.getHealth();
			counting.invulnerableTime = 0;
			counting.hurt(scene.level.damageSources().playerAttack(friend), 2.0F);
			helper.assertTrue(counting.getHealth() == countingHealth && friend.getHealth() < friendHealth,
					"CREATURE: a friend's hit on a counting lifeform was not turned back on him (Gold Experience): "
							+ "lifeform " + counting.getHealth() + "/" + countingHealth + ", friend " + friend.getHealth() + "/"
							+ friendHealth);
			helper.assertTrue(power.getResolveCounter().getResolveValue() == resolve,
					"CREATURE: a friend's hit turned back earned the creator Resolve (farmable)");
			helper.succeed();
		});
	}

	/**
	 * Requiem (「黃鎮除外」), by its creator's Stand at the moment of the hit: his and his friends' hits on his counting
	 * lifeform are cancelled, not turned back; a foe's is still turned back. Requiem is an add-on: a core Stand stands in
	 * for it, registered the way Requiem registers.
	 */
	@GameTest(template = "empty", batch = BATCH)
	public static void underRequiemACountingLifeformSparesItsCreatorAndFriendsNotFoes(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 170);
		CreatureScene.TestPlayer owner = scene.player("SpareOwner", scene.at(0, 0));
		CreatureScene.TestPlayer friend = scene.player("SpareFriend", scene.at(0, -3));
		scene.team("spare", true, owner, friend);
		ResourceLocation standIn = JojoMod.resLoc("silver_chariot");
		StandPower power = scene.stand(owner, standIn, false);
		LifeformReflection.spareCreatorAndFriends(standIn);
		scene.onClose(() -> LifeformReflection.forget(standIn));
		Spider counting = scene.mob(EntityType.SPIDER, scene.at(3, 1), false);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, scene.at(0, 4), false);
		scene.lifeform(power, counting);
		float countingHealth = counting.getHealth();
		float ownerHealth = owner.getHealth();
		counting.hurt(scene.level.damageSources().playerAttack(owner), 2.0F);
		helper.assertTrue(counting.getHealth() == countingHealth && owner.getHealth() == ownerHealth,
				"CREATURE: under Requiem its creator's hit on his counting lifeform was not cancelled: lifeform "
						+ counting.getHealth() + "/" + countingHealth + ", owner " + owner.getHealth() + "/" + ownerHealth);
		float friendHealth = friend.getHealth();
		counting.invulnerableTime = 0;
		counting.hurt(scene.level.damageSources().playerAttack(friend), 2.0F);
		helper.assertTrue(counting.getHealth() == countingHealth && friend.getHealth() == friendHealth,
				"CREATURE: under Requiem a friend's hit on a counting lifeform was not cancelled: lifeform "
						+ counting.getHealth() + "/" + countingHealth + ", friend " + friend.getHealth() + "/" + friendHealth);
		float zombieHealth = zombie.getHealth();
		counting.invulnerableTime = 0;
		counting.hurt(scene.mobAttack(zombie), 2.0F);
		helper.assertTrue(counting.getHealth() == countingHealth && zombie.getHealth() < zombieHealth,
				"CREATURE: under Requiem a counting lifeform did not turn a foe's hit back");
		// his Stand no longer spares: the next hit of his is turned back
		LifeformReflection.forget(standIn);
		counting.invulnerableTime = 0;
		counting.hurt(scene.level.damageSources().playerAttack(owner), 2.0F);
		helper.assertTrue(counting.getHealth() == countingHealth && owner.getHealth() < ownerHealth,
				"CREATURE: the creator's Stand was not read at the moment of the hit (his hit was not turned back)");
		helper.succeed();
	}

	/**
	 * The coordinator's answer (06:0x): a permanent lifeform is handed back to its native AI, so its hits no longer earn
	 * its creator Resolve; it still drops no experience, so "make, wait 7 minutes, kill" farms nothing.
	 */
	@GameTest(template = "empty", batch = BATCH, timeoutTicks = OLD_WORLD_TIMEOUT)
	public static void aPermanentLifeformsHitEarnsItsCreatorNoResolve(GameTestHelper helper) {
		GameTestWorldAge.whenOlderThan(helper, OLD_WORLD, () -> {
			CreatureScene scene = CreatureScene.open(helper, 168);
			CreatureScene.TestPlayer owner = scene.player("PermResolveOwner", scene.at(0, 0));
			StandPower power = scene.goldExperience(owner, false);
			power.userStandAwakeningState.setStage(owner, StandAwakening.AwakeningStage.FULL_CONTROL);
			power.setResolveLevel(0);
			helper.assertTrue(power.usesResolve(), "CREATURE premise: Gold Experience does not use Resolve");
			long old = scene.level.getGameTime() - GECreatedLifeformEffect.COUNTED_TICKS - 1;
			Wolf counting = scene.mob(EntityType.WOLF, scene.at(2, 1), false);
			Wolf permanent = scene.mob(EntityType.WOLF, scene.at(-2, 1), false);
			Spider target = scene.mob(EntityType.SPIDER, scene.at(0, 4), false);
			scene.lifeform(power, counting);
			scene.lifeformCreatedAt(power, permanent, old);
			float before = power.getResolveCounter().getResolveValue();
			target.hurt(scene.mobAttack(permanent), 2.0F);
			helper.assertTrue(power.getResolveCounter().getResolveValue() == before,
					"CREATURE: a permanent lifeform's hit still earned its creator Resolve (it is native again)");
			target.invulnerableTime = 0;
			target.hurt(scene.mobAttack(counting), 2.0F);
			helper.assertTrue(power.getResolveCounter().getResolveValue() > before,
					"CREATURE premise: a counting lifeform's hit earned its creator no Resolve");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = OLD_WORLD_TIMEOUT)
	public static void aPermanentLifeformStillDropsNoExperience(GameTestHelper helper) {
		GameTestWorldAge.whenOlderThan(helper, OLD_WORLD, () -> {
			CreatureScene scene = CreatureScene.open(helper, 169);
			CreatureScene.TestPlayer owner = scene.player("PermXpOwner", scene.at(0, 0));
			CreatureScene.TestPlayer hunter = scene.player("PermXpHunter", scene.at(0, -6));
			StandPower power = scene.goldExperience(owner, false);
			long old = scene.level.getGameTime() - GECreatedLifeformEffect.COUNTED_TICKS - 1;
			Cow lifeform = scene.mob(EntityType.COW, scene.at(5, 2), false);
			Cow plain = scene.mob(EntityType.COW, scene.at(-5, 2), false);
			scene.lifeformCreatedAt(power, lifeform, old);
			for (Cow cow : List.of(lifeform, plain)) {
				// a player's kill counts for its last 100 ticks: a cow made this tick has lived none
				cow.tickCount = 20;
				cow.setLastHurtByPlayer(hunter);
				cow.kill();
			}
			List<ExperienceOrb> plainOrbs = orbs(scene, plain);
			List<ExperienceOrb> lifeformOrbs = orbs(scene, lifeform);
			scene.onClose(() -> {
				plainOrbs.forEach(Entity::discard);
				lifeformOrbs.forEach(Entity::discard);
			});
			helper.assertTrue(!plainOrbs.isEmpty(), "CREATURE premise: a plain cow killed by a player dropped no experience");
			helper.assertTrue(lifeformOrbs.isEmpty(), "CREATURE: a permanent lifeform dropped experience (farmable)");
			helper.succeed();
		});
	}

	private static List<ExperienceOrb> orbs(CreatureScene scene, Entity around) {
		return scene.level.getEntitiesOfClass(ExperienceOrb.class, new AABB(around.blockPosition()).inflate(3.0D));
	}
}