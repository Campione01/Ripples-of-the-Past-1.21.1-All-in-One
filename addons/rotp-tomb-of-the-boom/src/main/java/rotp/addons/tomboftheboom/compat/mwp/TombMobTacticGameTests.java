package rotp.addons.tomboftheboom.compat.mwp;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.stand_bearing_creatures.api.MobStandTactics;
import rotp.addons.stand_bearing_creatures.entity.goal.StandPowerMobGoal;
import rotp.addons.stand_bearing_creatures.util.MobPowerUtil;
import rotp.addons.tomboftheboom.Blademail;
import rotp.addons.tomboftheboom.Magnetism;
import rotp.addons.tomboftheboom.TombOfTheBoomAddon;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.creature.Relation;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(TombOfTheBoomAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TombMobTacticGameTests {
    private static final String MOD = TombOfTheBoomAddon.MOD_ID;
    private static final ResourceLocation ORDER = TombOfTheBoomAddon.id("test_target");

    private TombMobTacticGameTests() {}

    // Keep the real MWP goal and remove native attacks, wandering and random Stand rolls from these scenes.
    private static final class Hunter extends Husk {
        Hunter(ServerLevel level) { super(EntityType.HUSK, level); }
        @Override protected void registerGoals() {}
    }

    private static final class Companion extends Wolf {
        Companion(ServerLevel level, LivingEntity owner) {
            super(EntityType.WOLF, level);
            setOwnerUUID(owner.getUUID());
            setTame(true, false);
            setHealth(getMaxHealth());
        }
        @Override protected void registerGoals() {}
    }

    private static <T extends Mob> T spawn(GameTestHelper h, T mob, double x, double z, boolean ai) {
        mob.setNoAi(!ai);
        mob.setNoGravity(true);
        mob.setPos(h.absoluteVec(new Vec3(x, 3, z)));
        mob.getPersistentData().putBoolean(MobPowerUtil.PROCESSED_TAG, true);
        h.assertTrue(h.getLevel().addFreshEntity(mob), "Could not spawn the tactic fixture");
        return mob;
    }

    private static StandPower grant(GameTestHelper h, Mob user) {
        h.assertTrue(MobPowerUtil.grantStand(user, TombOfTheBoomAddon.STAND.get(), true), "Stand grant failed");
        StandPower power = StandPower.get(user);
        power.setStamina(power.getMaxStamina());
        h.assertTrue(MobStandTactics.has(power) && user.goalSelector.getAvailableGoals().stream()
                .anyMatch(goal -> goal.getGoal() instanceof StandPowerMobGoal), "Missing registered tactic or goal");
        MobStandAI.setCombat(user, ORDER, MobStandAI.Combat.STAND_ONLY);
        return power;
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 85)
    public static void hostileMobMarksThenFiresAtItsEnemy(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Hunter hunter = spawn(h, new Hunter(level), 6, 12, true);
        Mob enemy = spawn(h, EntityType.PILLAGER.create(level), 16, 12, false);
        StandPower power = grant(h, hunter);
        MobStandAI.setTargetOverride(hunter, ORDER, mob -> enemy);
        float health = enemy.getHealth();
        h.runAfterDelay(33, () -> h.assertTrue(power.isSummoned() && Magnetism.isMarked(hunter, enemy)
                && enemy.getHealth() == health, "First MWP think must magnetize before the volley"));
        h.runAfterDelay(56, () -> {
            h.assertTrue(power.isAbilityOnCooldown("sand_projectiles") && enemy.getHealth() < health,
                    "Second MWP think did not land a real volley on the supplied enemy");
            h.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 105)
    public static void bondedMobSparesOwnerAndCompanion(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Cow owner = spawn(h, new Cow(EntityType.COW, level), 9, 12, false);
        Companion friend = spawn(h, new Companion(level, owner), 12, 12, false);
        Companion user = spawn(h, new Companion(level, owner), 6, 12, false);
        Hunter enemy = spawn(h, new Hunter(level), 16, 12, false);
        StandPower power = grant(h, user);
        float ownerHealth = owner.getHealth();
        float friendHealth = friend.getHealth();
        float enemyHealth = enemy.getHealth();
        h.assertTrue(CreatureBonds.relation(user, owner) == Relation.OWNER
                && CreatureBonds.relation(user, friend) == Relation.FRIEND, "Missing shared owner");
        for (LivingEntity ally : new LivingEntity[] {owner, friend}) {
            MobStandAI.setTargetOverride(user, ORDER, mob -> ally);
            h.assertTrue(MobStandTactics.think(user, ally, power, true) && !power.isSummoned(),
                    "A friendly target fell through to an attack or a random pick");
        }
        // Both allies stand directly between the companion and its real target.
        MobStandAI.setTargetOverride(user, ORDER, mob -> enemy);
        MobStandTactics.think(user, enemy, power, true);
        h.runAfterDelay(20, () -> MobStandTactics.think(user, enemy, power, true));
        h.runAfterDelay(37, () -> {
            h.assertTrue(!Magnetism.isMarked(user, owner) && !Magnetism.isMarked(user, friend)
                    && owner.getHealth() == ownerHealth && friend.getHealth() == friendHealth,
                    "The field or the fan hit the owner or its companion");
            h.assertTrue(Magnetism.isMarked(user, enemy) && enemy.getHealth() < enemyHealth,
                    "Protecting allies prevented the enemy behind them from being hit");
            h.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 65)
    public static void bladesProtectThreatenedOwnerWithoutFriendlyDamage(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Cow owner = spawn(h, new Cow(EntityType.COW, level), 10, 12, false);
        Companion friend = spawn(h, new Companion(level, owner), 10, 13, false);
        Companion user = spawn(h, new Companion(level, owner), 6, 12, true);
        Hunter attacker = spawn(h, new Hunter(level), 15, 12, false);
        attacker.setTarget(owner);
        grant(h, user);
        MobStandAI.setTargetOverride(user, ORDER, mob -> attacker);
        float ownerHealth = owner.getHealth();
        float friendHealth = friend.getHealth();
        h.runAfterDelay(35, () -> {
            h.assertTrue(owner.hasEffect(Blademail.EFFECT) && !attacker.hasEffect(Blademail.EFFECT),
                    "The threatened owner did not receive the defensive blades");
            h.assertTrue(owner.getHealth() == ownerHealth && friend.getHealth() == friendHealth
                    && !Magnetism.isMarked(user, owner) && !Magnetism.isMarked(user, friend),
                    "A defensive cast caused a burst, friendly thorns or a mark");
            h.succeed();
        });
    }
}
