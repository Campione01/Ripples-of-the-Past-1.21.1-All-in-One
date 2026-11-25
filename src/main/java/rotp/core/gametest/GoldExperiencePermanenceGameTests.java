package rotp.core.gametest;

import rotp.core.api.creature.CoreOrders;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.OrderParam;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.goldexperience.GECreatedLifeformEffect;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformRoster;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformRoster.Answer;
import rotp.core.impl.stands.goldexperience.GoldExperienceRevertLifeformAbility;
import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * A Gold Experience lifeform past its counting time is reality (the owner: 「超出同時召喚的時限變為永久存在後，徹底交還給原生物ai控制，
 * 同時玩家無法再將其取消轉化，儘可在已轉換生物面板處查看相應信息等，生物面板處可將已永久存在的生物移出面板不再監視」): it can no longer be
 * turned back, only taken off its creator's panel, and it no longer turns hits back; while it counts, its creator's own
 * hit on it is cancelled, not turned back. The world first runs past the counting time, so that a record can be older.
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

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = OLD_WORLD_TIMEOUT)
	public static void onlyACountingLifeformTurnsHitsBackAndNeverItsCreators(GameTestHelper helper) {
		GameTestWorldAge.whenOlderThan(helper, OLD_WORLD, () -> {
			CreatureScene scene = CreatureScene.open(helper, 155);
			CreatureScene.TestPlayer owner = scene.player("ReflectOwner", scene.at(0, 0));
			StandPower power = scene.goldExperience(owner, false);
			Cow counting = scene.mob(EntityType.COW, scene.at(2, 1), false);
			Cow permanent = scene.mob(EntityType.COW, scene.at(-2, 1), false);
			Zombie zombie = scene.mob(EntityType.ZOMBIE, scene.at(0, 4), false);
			scene.lifeform(power, counting);
			scene.lifeformCreatedAt(power, permanent, scene.level.getGameTime() - GECreatedLifeformEffect.COUNTED_TICKS - 1);
			float zombieHealth = zombie.getHealth();
			float countingHealth = counting.getHealth();
			counting.hurt(scene.mobAttack(zombie), 2.0F);
			helper.assertTrue(counting.getHealth() == countingHealth && zombie.getHealth() < zombieHealth,
					"CREATURE premise: a counting lifeform did not turn a zombie's hit back");
			zombie.invulnerableTime = 0;
			zombieHealth = zombie.getHealth();
			float permanentHealth = permanent.getHealth();
			permanent.hurt(scene.mobAttack(zombie), 2.0F);
			helper.assertTrue(permanent.getHealth() < permanentHealth && zombie.getHealth() == zombieHealth,
					"CREATURE: a lifeform past its counting time still turns hits back (it is free of its creator)");
			float ownerHealth = owner.getHealth();
			counting.invulnerableTime = 0;
			counting.hurt(scene.level.damageSources().playerAttack(owner), 2.0F);
			helper.assertTrue(counting.getHealth() == countingHealth && owner.getHealth() == ownerHealth,
					"CREATURE: its creator's hit on his counting lifeform was not cancelled (it hurt or was turned back): cow "
							+ counting.getHealth() + "/" + countingHealth + ", owner " + owner.getHealth() + "/" + ownerHealth);
			helper.succeed();
		});
	}
}
