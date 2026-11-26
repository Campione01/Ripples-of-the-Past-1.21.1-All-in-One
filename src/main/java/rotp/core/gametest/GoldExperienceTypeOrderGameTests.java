package rotp.core.gametest;

import java.util.List;

import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.CreatureOutlines;
import rotp.core.api.creature.OrderEndReason;
import rotp.core.api.creature.OrderParam;
import rotp.core.api.creature.OrderResult;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.goldexperience.GECreatedLifeformEffect;
import rotp.core.impl.stands.goldexperience.GoldExperienceCreateLifeformAbility;
import rotp.core.api.creature.LifeformBudgets;
import rotp.core.impl.stands.goldexperience.GoldExperienceOrders;
import rotp.core.impl.stands.goldexperience.orders.LifeformModifiers;
import rotp.core.impl.stands.goldexperience.orders.ScoutOrder;
import rotp.core.network.s2c.TrTargetMarksPacket;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandSpecials;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Parrot;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.entity.monster.Zombie;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Gold Experience's own orders (GoldExperienceOrders): Grow, Frenzy, Venom, Timed return, Scout, Ride and Stand
 * assault each do what their names say, on the kinds they are for only.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GoldExperienceTypeOrderGameTests {
	private static final String BATCH = "jojo_ripples_ge_type_orders";

	private GoldExperienceTypeOrderGameTests() {}

	@GameTest(template = "empty", batch = BATCH)
	public static void growFrenzyAndVenomChangeTheCreatureItself(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 163);
		CreatureScene.TestPlayer owner = scene.player("ModifierOwner", scene.at(0, 0));
		StandPower power = scene.goldExperience(owner, false);
		Pig piglet = scene.mob(EntityType.PIG, scene.at(2, 1), false);
		piglet.setBaby(true);
		Cow cow = scene.mob(EntityType.COW, scene.at(-2, 1), false);
		Wolf wolf = scene.mob(EntityType.WOLF, scene.at(0, 4), false);
		Cow victim = scene.mob(EntityType.COW, scene.at(3, 4), false);
		scene.lifeform(power, piglet);
		scene.lifeform(power, cow);
		scene.lifeform(power, wolf);

		helper.assertTrue(CreatureOrders.issue(owner, piglet, GoldExperienceOrders.GROW.get(), OrderParam.NONE).isOrdered()
				&& !piglet.isBaby(), "CREATURE: Grow did not make the piglet an adult");
		refused(helper, CreatureOrders.issue(owner, cow, GoldExperienceOrders.GROW.get(), OrderParam.NONE),
				CreatureOrders.REFUSED_NOT_FOR_KIND, "Grow on a grown cow");

		helper.assertTrue(CreatureOrders.issue(owner, wolf, GoldExperienceOrders.FRENZY.get(), OrderParam.NONE).isOrdered()
				&& wolf.hasEffect(MobEffects.DAMAGE_BOOST) && wolf.hasEffect(MobEffects.MOVEMENT_SPEED),
				"CREATURE: Frenzy gave the wolf no Strength and Speed");
		helper.assertTrue(CreatureOrders.active(wolf).get(0).ticksTotal() == StandSpecials.GE_ORDER_FRENZY_SECONDS.ticks(power),
				"CREATURE: Frenzy does not last Gold Experience's time: " + CreatureOrders.active(wolf));
		CreatureOrders.end(wolf, GoldExperienceOrders.FRENZY.getId(), OrderEndReason.CANCELLED);
		helper.assertTrue(!wolf.hasEffect(MobEffects.DAMAGE_BOOST) && !wolf.hasEffect(MobEffects.MOVEMENT_SPEED),
				"CREATURE: the end of Frenzy left the wolf its Strength or Speed");
		refused(helper, CreatureOrders.issue(owner, cow, GoldExperienceOrders.FRENZY.get(), OrderParam.NONE),
				CreatureOrders.REFUSED_NOT_FOR_KIND, "Frenzy on a cow, which cannot fight");

		refused(helper, CreatureOrders.issue(owner, wolf, GoldExperienceOrders.VENOM.get(), OrderParam.NONE),
				CreatureOrders.REFUSED_BIRTH_ONLY, "Venom given after birth");
		helper.assertTrue(CreatureOrders.impose(wolf, GoldExperienceOrders.VENOM.get(), OrderParam.NONE, owner.getUUID(),
				GoldExperienceOrders.PROFILE, 200, true, false) != null, "CREATURE premise: the wolf was not born venomous");
		victim.hurt(scene.mobAttack(wolf), 1.0F);
		helper.assertTrue(victim.getEffect(MobEffects.POISON) != null
				&& victim.getEffect(MobEffects.POISON).getDuration() == LifeformModifiers.Venom.POISON_TICKS,
				"CREATURE: a venomous lifeform's hit did not poison: " + victim.getEffect(MobEffects.POISON));
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 60)
	public static void aTimedReturnTurnsItBackAndFreesItsPlace(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 164);
		CreatureScene.TestPlayer owner = scene.player("ReturnOwner", scene.at(0, 0));
		StandPower power = scene.goldExperience(owner, false);
		Pig pig = scene.mob(EntityType.PIG, scene.at(2, 1), false);
		GECreatedLifeformEffect record = scene.lifeform(power, pig);
		record.setLifeformPoints("minecraft:pig", 2);
		helper.assertTrue(LifeformBudgets.of(power).used() == 2, "The pig did not reserve two points");
		helper.assertTrue(CreatureOrders.impose(pig, GoldExperienceOrders.TIMED_RETURN.get(), OrderParam.ticks(20), owner.getUUID(),
				GoldExperienceOrders.PROFILE, 20, true, false) != null, "CREATURE premise: the Timed return did not begin");
		helper.runAfterDelay(25, () -> {
			power.userStandEffects.tick();
			helper.assertTrue(record.isStopped() && LifeformBudgets.of(power).used() == 0,
					"CREATURE: a Timed return's end did not turn the pig back and free its place");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 60)
	public static void aScoutShowsTheFoesNearItsPoint(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 165);
		CreatureScene.TestPlayer owner = scene.player("ScoutOwner", scene.at(0, 0));
		CreatureScene.TestPlayer bystander = scene.player("ScoutBystander", scene.at(4, 5));
		owner.recordPackets();
		bystander.recordPackets();
		StandPower power = scene.goldExperience(owner, false);
		Parrot parrot = scene.mob(EntityType.PARROT, scene.at(2, 1), false);
		Cow cow = scene.mob(EntityType.COW, scene.at(-2, 1), false);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, scene.at(6, 6), false);
		scene.lifeform(power, parrot);
		scene.lifeform(power, cow);
		helper.assertTrue(CreatureOrders.issue(owner, parrot, GoldExperienceOrders.SCOUT.get(),
				OrderParam.position(scene.level.dimension(), zombie.position())).isOrdered(), "CREATURE: a parrot could not scout");
		refused(helper, CreatureOrders.issue(owner, cow, GoldExperienceOrders.SCOUT.get(),
				OrderParam.position(scene.level.dimension(), zombie.position())), CreatureOrders.REFUSED_NOT_FOR_KIND,
				"Scout by a cow, which does not fly");
		helper.runAfterDelay(25, () -> {
			// the owner: marked for him alone, through the outline of his creatures, not glowing for all
			List<TrTargetMarksPacket> marks = owner.sent(TrTargetMarksPacket.class);
			helper.assertTrue(marks.stream().anyMatch(mark -> mark.marks(zombie.getId()) && mark.rgb() == CreatureOutlines.FOE_RGB
					&& mark.ticks() == ScoutOrder.MARK_TICKS) && marks.stream().noneMatch(mark -> mark.marks(owner.getId())),
					"CREATURE: a scout did not mark the zombie near it for its owner (or marked its owner)");
			helper.assertTrue(bystander.sent(TrTargetMarksPacket.class).isEmpty() && !zombie.hasEffect(MobEffects.GLOWING),
					"CREATURE: a scout's marks were shown to another player, or its foe glows for all");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void aRideLendsTheHorseToItsOwnerAndTakesTheSaddleBack(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 166);
		CreatureScene.TestPlayer owner = scene.player("RideOwner", scene.at(0, 0));
		StandPower power = scene.goldExperience(owner, false);
		Horse horse = scene.mob(EntityType.HORSE, scene.at(2, 1), false);
		Cow cow = scene.mob(EntityType.COW, scene.at(-2, 1), false);
		scene.lifeform(power, horse);
		scene.lifeform(power, cow);
		helper.assertTrue(!horse.isTamed() && !horse.isSaddled(), "CREATURE premise: the horse is tame or saddled");
		helper.assertTrue(CreatureOrders.issue(owner, horse, GoldExperienceOrders.RIDE.get(), OrderParam.NONE).isOrdered()
				&& horse.isTamed() && horse.isSaddled(), "CREATURE: Ride did not make the horse tame and saddled");
		CreatureOrders.end(horse, GoldExperienceOrders.RIDE.getId(), OrderEndReason.EXPIRED);
		helper.assertTrue(!horse.isTamed() && !horse.isSaddled(), "CREATURE: the end of Ride left the horse tame or saddled");
		refused(helper, CreatureOrders.issue(owner, cow, GoldExperienceOrders.RIDE.get(), OrderParam.NONE),
				CreatureOrders.REFUSED_NOT_FOR_KIND, "Ride on a cow");
		refused(helper, CreatureOrders.issue(owner, cow, GoldExperienceOrders.STAND_ASSAULT.get(), OrderParam.entity(horse)),
				CreatureOrders.REFUSED_NOT_FOR_KIND, "a Stand assault by a cow without a Stand");
		helper.succeed();
	}

	private static void refused(GameTestHelper helper, OrderResult result, String reason, String what) {
		helper.assertTrue(!result.isOrdered() && (OrderResult.REFUSAL_PREFIX + reason).equals(result.refusalKey()),
				"CREATURE: " + what + " was not refused with " + reason + " but " + result);
	}
}
