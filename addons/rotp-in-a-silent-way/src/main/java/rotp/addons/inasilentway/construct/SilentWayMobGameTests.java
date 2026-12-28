package rotp.addons.inasilentway.construct;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.inasilentway.InASilentWayAddon;
import rotp.addons.inasilentway.SoundBank;
import rotp.addons.inasilentway.SoundKind;
import rotp.addons.inasilentway.WorldSoundGameTests;
import rotp.addons.stand_bearing_creatures.api.MobStandTactics;
import rotp.addons.stand_bearing_creatures.entity.goal.StandPowerMobGoal;
import rotp.addons.stand_bearing_creatures.util.MobPowerUtil;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.creature.Relation;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(InASilentWayAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SilentWayMobGameTests {
    private SilentWayMobGameTests() {}

    @GameTest(template = "empty", setupTicks = 1, timeoutTicks = 60)
    public static void hostileMobLaunchesHomunculusAtEnemy(GameTestHelper helper) {
        Mob caster = mob(helper, EntityType.HUSK, 6, 3);
        Mob enemy = mob(helper, EntityType.PILLAGER, 6, 11);
        StandPower power = give(helper, caster);
        helper.assertTrue(!SoundBank.get(caster).has(SoundKind.WHOOSH), "A new mob must harvest first");
        caster.setTarget(enemy);
        float before = enemy.getHealth();
        think(caster, power);
        SoundHomunculus sound = chaser(helper, caster);
        helper.assertTrue(sound.sound() == SoundKind.WHOOSH && SoundBank.get(caster).has(SoundKind.WHOOSH)
                && power.isAbilityOnCooldown(ConstructAbilities.HOMUNCULUS),
                "The mob must release the real chaser through the Stand action");
        helper.runAfterDelay(32, () -> {
            var hit = enemy.getLastDamageSource();
            helper.assertTrue(sound.isRemoved() && enemy.getHealth() < before && hit != null
                            && hit.getDirectEntity() == sound && hit.getEntity() == caster,
                    "The hostile user's homunculus must hit its enemy with caster attribution");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", setupTicks = 1, timeoutTicks = 60)
    public static void bondedMobProtectsOwnerAndSparesCompanion(GameTestHelper helper) {
        Cow owner = mob(helper, EntityType.COW, 7, 8);
        Wolf caster = follower(helper, owner, 7, 3);
        Wolf friend = follower(helper, owner, 8, 9);
        Mob enemy = mob(helper, EntityType.HUSK, 7, 10);
        StandPower power = give(helper, caster);
        enemy.setTarget(owner);
        helper.assertTrue(CreatureBonds.relation(caster, owner) == Relation.OWNER
                        && CreatureBonds.relation(caster, friend) == Relation.FRIEND
                        && CreatureBonds.relation(caster, enemy) == Relation.HOSTILE, "Expected real creature bonds");
        var key = InASilentWayAddon.id("test_target");
        MobStandAI.setTargetOverride(caster, key, ignored -> owner);
        SoundBank bank = SoundBank.get(caster);
        bank.harvest(SoundKind.BOOM);
        bank.select(SoundKind.BOOM);
        float ownerHealth = owner.getHealth(), friendHealth = friend.getHealth(), enemyHealth = enemy.getHealth();
        think(caster, power);
        SoundHomunculus sound = chaser(helper, caster);
        helper.assertTrue(sound.sound() == SoundKind.BOOM && bank.has(SoundKind.BOOM),
                "The caster must retain the blast after targeting the owner's attacker");
        MobStandAI.setTargetOverride(caster, key, ignored -> friend);
        helper.runAfterDelay(32, () -> {
            MobStandAI.clear(caster, key);
            helper.assertTrue(sound.isRemoved() && enemy.getHealth() < enemyHealth
                            && owner.getHealth() == ownerHealth && friend.getHealth() == friendHealth,
                    "Both friendly bodies inside the blast must be unharmed, including the commanded target");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", setupTicks = 1)
    public static void idleFollowerShieldsCompanionFromIncomingArrow(GameTestHelper helper) {
        Cow owner = mob(helper, EntityType.COW, 4, 3);
        Wolf caster = follower(helper, owner, 6, 3);
        WorldSoundGameTests.giveAPlayersBody(helper, caster);
        Wolf friend = follower(helper, owner, 9, 3);
        Mob shooter = mob(helper, EntityType.PILLAGER, 9, 13);
        StandPower power = give(helper, caster);
        Arrow arrow = EntityType.ARROW.create(helper.getLevel());
        Vec3 center = friend.getBoundingBox().getCenter();
        arrow.setOwner(shooter);
        arrow.setNoGravity(true);
        arrow.setPos(center.add(0, 0, 6));
        arrow.setDeltaMovement(0, 0, -1);
        helper.getLevel().addFreshEntity(arrow);
        think(caster, power);
        var shields = helper.getLevel().getEntities(ConstructAbilities.KANA.get(),
                letter -> letter.getOwner() == caster && !letter.isPlatform());
        helper.assertTrue(shields.size() == 1 && shields.getFirst().position().distanceTo(center.add(0, 0, 1.5)) < 0.01,
                "The shield must cover the threatened companion, not the caster or shooter");
        arrow.setPos(center.add(0, 0, 2));
        NeoForge.EVENT_BUS.post(new EntityTickEvent.Pre(arrow));
        helper.assertTrue(arrow.getDeltaMovement().z > 0, "The companion's shield did not reflect the incoming arrow");
        arrow.setOwner(owner);
        arrow.setDeltaMovement(0, 0, -1);
        NeoForge.EVENT_BUS.post(new EntityTickEvent.Pre(arrow));
        helper.assertTrue(arrow.getDeltaMovement().z < 0, "A bonded shield must leave the owner's projectile alone");
        arrow.discard();
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "silent_way_chaser_lifetime", setupTicks = 1)
    public static void aFollowerSavesItsShieldForADeflectableShot(GameTestHelper helper) {
        Cow owner = mob(helper, EntityType.COW, 7, 3);
        Wolf caster = follower(helper, owner, 5, 3);
        Cow shooter = mob(helper, EntityType.COW, 7, 12);
        give(helper, shooter);
        StandPower power = give(helper, caster);
        Vec3 start = owner.getBoundingBox().getCenter().add(0, 0, 4);
        SoundHomunculus sound = new SoundHomunculus(ConstructAbilities.CHASER.get(), helper.getLevel());
        sound.setOwner(shooter);
        sound.setPos(start);
        sound.setDeltaMovement(0, 0, -0.35);
        helper.getLevel().addFreshEntity(sound);
        helper.assertTrue(!SpinPiercing.pierces(sound) && !sound.canBeDeflected(null),
                "Expected a non-Spin homunculus that ignores the shield");
        MobStandTactics.think(caster, null, power, false);
        if (power.isSummoned()) {
            power.getSummonedStandEntity().summonLockTicks = 0;
            LivingComponentAction.getComponent(power.getSummonedStandEntity()).tick();
        }
        helper.assertTrue(!power.isAbilityOnCooldown(ConstructAbilities.DEFLECT)
                && !SoundBank.get(caster).has(SoundKind.WHOOSH),
                "An undeflectable homunculus made the follower gather or spend a shield");
        sound.discard();
        Arrow arrow = new Arrow(EntityType.ARROW, helper.getLevel());
        arrow.setOwner(shooter);
        arrow.setPos(start);
        arrow.setDeltaMovement(0, 0, -0.35);
        helper.getLevel().addFreshEntity(arrow);
        think(caster, power);
        helper.assertTrue(power.isAbilityOnCooldown(ConstructAbilities.DEFLECT),
                "The same flight path must warrant a shield for an ordinary arrow");
        arrow.discard();
        helper.succeed();
    }

    private static <T extends Mob> T mob(GameTestHelper helper, EntityType<T> type, int x, int z) {
        T mob = type.create(helper.getLevel());
        mob.setNoAi(true);
        // Keep both the companion and the approaching arrow above the structure floor at y=1.
        mob.setPos(helper.absoluteVec(new Vec3(x + 0.5, 2, z + 0.5)));
        mob.getPersistentData().putBoolean(MobPowerUtil.PROCESSED_TAG, true);
        helper.getLevel().addFreshEntity(mob);
        return mob;
    }

    private static Wolf follower(GameTestHelper helper, Cow owner, int x, int z) {
        Wolf wolf = mob(helper, EntityType.WOLF, x, z);
        wolf.setOwnerUUID(owner.getUUID());
        wolf.setTame(true, false);
        wolf.setHealth(wolf.getMaxHealth());
        CreatureBonds.invalidate(wolf);
        return wolf;
    }

    private static StandPower give(GameTestHelper helper, Mob mob) {
        helper.assertTrue(MobPowerUtil.grantStand(mob, InASilentWayAddon.STAND.get(), true), "Stand grant failed");
        StandPower power = StandPower.get(mob);
        helper.assertTrue(MobStandTactics.has(power), "The optional mob tactic was not registered");
        power.setStamina(power.getMaxStamina());
        return power;
    }

    // No native wandering. Drive one complete think of the production goal, then one release tick.
    private static void think(Mob mob, StandPower power) {
        StandPowerMobGoal goal = new StandPowerMobGoal(mob);
        for (int tick = 0; tick < 20; tick++) goal.tick();
        if (!power.isSummoned()) throw new AssertionError("The mob goal did not summon its Stand");
        power.getSummonedStandEntity().summonLockTicks = 0;
        LivingComponentAction.getComponent(power.getSummonedStandEntity()).tick();
    }

    private static SoundHomunculus chaser(GameTestHelper helper, Mob caster) {
        var active = helper.getLevel().getEntities(ConstructAbilities.CHASER.get(), sound -> sound.ownedBy(caster));
        helper.assertTrue(active.size() == 1, "Expected exactly one homunculus from the registered tactic");
        return active.getFirst();
    }
}
