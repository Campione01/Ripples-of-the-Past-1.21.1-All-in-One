package rotp.addons.twentiethcenturyboy.compat.mwp;

import static rotp.addons.twentiethcenturyboy.TwentiethCenturyBoyAddon.*;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.stand_bearing_creatures.api.MobStandRollAdjusters;
import rotp.addons.stand_bearing_creatures.api.MobStandTactics;
import rotp.addons.stand_bearing_creatures.entity.goal.StandPowerMobGoal;
import rotp.addons.stand_bearing_creatures.util.MobPowerUtil;
import rotp.addons.twentiethcenturyboy.DefenseGameTests.Scene;
import rotp.addons.twentiethcenturyboy.OverwriteGameTests;
import rotp.core.api.creature.ControlSlot;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.MobControl;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.creature.MoveDirective;
import rotp.core.api.creature.Relation;
import rotp.core.api.stand.StandUniquenessApi.MobStandSource;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(MOD_ID)
@PrefixGameTestTemplate(false)
public final class MobDefenseGameTests {
    private static <T extends Mob> T place(Scene scene, EntityType<T> type, int x, int z) {
        T mob = type.create(scene.level);
        scene.check(mob != null, "Missing mob fixture");
        mob.getPersistentData().putBoolean(MobPowerUtil.PROCESSED_TAG, true);
        mob.setNoAi(true);
        mob.setNoGravity(true);
        mob.moveTo(Vec3.atBottomCenterOf(scene.feet.offset(x, 0, z)));
        scene.place(scene.feet.offset(x, -1, z), Blocks.OBSIDIAN);
        scene.spawn(mob);
        return mob;
    }

    private static void equip(Scene scene, Mob mob) {
        var rolled = MobStandRollAdjusters.adjust(mob, STAND.get(), MobStandSource.RANDOM_COMMAND);
        scene.check(rolled == STAND.get() && MobStandTactics.suits(rolled.getId(), mob)
                && MobPowerUtil.grantStand(mob, rolled, true) && MobStandTactics.has(StandPower.get(mob)),
                "The mob could not receive the suit and its registered tactic");
    }

    @GameTest(template = "empty", batch = "twenty_mob_combat", timeoutTicks = 110)
    public static void hostileBracesBeforeHeavyBlowsAndBlasts(GameTestHelper helper) {
        Scene s = new Scene(helper, false);
        var guard = place(s, EntityType.HUSK, -3, 0);
        var enemy = place(s, EntityType.VINDICATOR, -5, 0);
        var charge = new PrimedTnt(s.level, guard.getX(), guard.getY(), guard.getZ() + 2, enemy);
        s.at(0, () -> {
            equip(s, guard);
            guard.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
            MobStandAI.setTargetOverride(guard, id("test_target"), mob -> enemy);
            new StandPowerMobGoal(guard).tick();
            s.check(!worn(guard), "Having an enemy alone forced a kneel");
            enemy.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(12);
            enemy.setTarget(guard);
            enemy.setAggressive(true);
            guard.setNoAi(false);
        });
        s.at(4, () -> {
            s.check(defending(guard), "The hostile user did not anticipate a heavy blow");
            float before = guard.getHealth();
            guard.hurt(enemy.damageSources().mobAttack(enemy), 12);
            s.check(guard.getHealth() == before && impactTicks(guard) > 0, "The blow was not redirected");
            enemy.setAggressive(false);
            enemy.setTarget(null);
        });
        s.at(7, () -> s.check(!worn(guard) && releaseTicks(guard) > 0, "Danger ended without recovery"));
        s.at(12, () -> {
            charge.setDeltaMovement(Vec3.ZERO);
            charge.setNoGravity(true);
            charge.setFuse(8);
            s.spawn(charge);
        });
        s.at(16, () -> {
            s.check(charge.getFuse() > 0 && defending(guard), "The mob missed the fuse between normal AI picks");
            float before = guard.getHealth();
            guard.hurt(guard.damageSources().explosion(charge, enemy), 16);
            s.check(guard.getHealth() == before, "The blast penetrated the suit");
            charge.discard();
        });
        s.at(21, () -> {
            s.check(!worn(guard), "The mob stayed locked after the blast");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twenty_mob_written", timeoutTicks = 100)
    public static void aBraceHeldByAWriteEndsAfterIt(GameTestHelper helper) {
        Scene s = new Scene(helper, false);
        var guard = place(s, EntityType.HUSK, -3, 0);
        var enemy = place(s, EntityType.VINDICATOR, -5, 0);
        Runnable[] undo = new Runnable[1];
        s.at(0, () -> {
            equip(s, guard);
            enemy.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(12);
            enemy.setTarget(guard);
            enemy.setAggressive(true);
            s.check(MobStandTactics.think(guard, null, StandPower.get(guard), false) && worn(guard),
                    "The guard did not brace against the heavy blow");
        });
        s.at(1, () -> {
            undo[0] = OverwriteGameTests.stasis(s, guard);
            enemy.setTarget(null);
            enemy.setAggressive(false);
            MobStandTactics.think(guard, null, StandPower.get(guard), false);
            s.check(StandPower.get(guard).isSummoned(), "The guard put the suit away inside a stasis");
        });
        s.at(2, () -> {
            undo[0].run();
            MobStandTactics.think(guard, null, StandPower.get(guard), false);
        });
        s.at(3, () -> {
            s.check(!StandPower.get(guard).isSummoned() && !worn(guard),
                    "The guard stayed braced after the stasis ended and the danger had passed");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twenty_mob_support", timeoutTicks = 110)
    public static void bondedGuardCoversOwnerAndFriend(GameTestHelper helper) {
        Scene s = new Scene(helper, false);
        Wolf guard = place(s, EntityType.WOLF, 1, 0);
        Wolf friend = place(s, EntityType.WOLF, 0, 3);
        var enemy = place(s, EntityType.VINDICATOR, 2, 0);
        for (Wolf wolf : new Wolf[] {guard, friend}) {
            wolf.setTame(true, true);
            wolf.setOwnerUUID(s.user.getUUID());
            CreatureBonds.invalidate(wolf);
        }
        s.at(0, () -> {
            equip(s, guard);
            s.check(CreatureBonds.relation(guard, s.user) == Relation.OWNER
                    && CreatureBonds.relation(guard, friend) == Relation.FRIEND, "Incorrect fixture bonds");
            enemy.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(12);
            enemy.setTarget(s.user);
            enemy.setAggressive(true);
            s.check(MobStandTactics.think(guard, null, StandPower.get(guard), false) && worn(guard),
                    "A guard already in the attack line did not cover its owner");
        });
        s.at(3, () -> {
            s.check(defending(guard) && !defending(s.user), "Only the interposing body should be armored");
            Arrow shot = new Arrow(EntityType.ARROW, s.level);
            shot.setOwner(enemy);
            shot.setPos(guard.position().add(0.7, 0.45, 0));
            shot.setDeltaMovement(-0.8, 0, 0);
            s.spawn(shot);
        });
        s.at(5, () -> {
            s.check(impactTicks(guard) > 0 && s.user.getHealth() == s.user.getMaxHealth(),
                    "The guard did not intercept the incoming arrow");
            enemy.moveTo(friend.position().add(2, 0, 0));
            enemy.setTarget(friend);
            MobStandTactics.think(guard, null, StandPower.get(guard), false);
            s.check(MobControl.current(guard, ControlSlot.MOVE) instanceof MoveDirective step
                    && step.anchor().distanceToSqr(friend.position()) < 2 && step.anchor().x > friend.getX(),
                    "The guard did not choose a post between the ally and the attacker");
        });
        s.at(12, () -> {
            enemy.setTarget(null);
            enemy.setAggressive(false);
            MobStandTactics.think(guard, friend, StandPower.get(guard), true);
            s.check(!worn(guard) && MobControl.current(guard, ControlSlot.MOVE) == null
                    && friend.getHealth() == friend.getMaxHealth() && s.user.getHealth() == s.user.getMaxHealth()
                    && guard.getLastHurtMob() == null, "Support harmed a friend or failed to relinquish movement");
            helper.succeed();
        });
    }
}
