package rotp.addons.chocolatedisco.compat.mwp;

import static rotp.addons.chocolatedisco.ChocolateDiscoAddon.CHOCOLATE_DISCO;
import static rotp.addons.chocolatedisco.ChocolateDiscoAddon.MOD_ID;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.chocolatedisco.DiscoView;
import rotp.addons.stand_bearing_creatures.api.MobStandRollAdjusters;
import rotp.addons.stand_bearing_creatures.api.MobStandTactics;
import rotp.addons.stand_bearing_creatures.entity.goal.StandPowerMobGoal;
import rotp.addons.stand_bearing_creatures.util.MobPowerUtil;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.creature.Relation;
import rotp.core.api.stand.StandUniquenessApi.MobStandSource;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(MOD_ID)
@PrefixGameTestTemplate(false)
public final class ChocolateDiscoMobGameTests {
    private static final ResourceLocation ORDER = ResourceLocation.fromNamespaceAndPath(MOD_ID, "mob_test");

    private ChocolateDiscoMobGameTests() {}

    private static void grant(GameTestHelper test, Mob mob) {
        var stand = CHOCOLATE_DISCO.get();
        test.assertTrue(MobStandRollAdjusters.adjust(mob, stand, MobStandSource.SPAWN) == stand
                && MobStandTactics.forStand(stand.getId()) instanceof ChocolateDiscoMobTactic,
                "Chocolate Disco roll or tactic missing");
        test.assertTrue(MobPowerUtil.grantStand(mob, stand, true), "Stand grant failed");
        StandPower power = StandPower.get(mob);
        power.setStamina(power.getMaxStamina());
    }

    private static Wolf pet(GameTestHelper test, LivingEntity owner, int x, int z) {
        Wolf wolf = test.spawnWithNoFreeWill(EntityType.WOLF, x, 2, z);
        wolf.setTame(true, true);
        wolf.setOwnerUUID(owner.getUUID());
        CreatureBonds.invalidate(wolf);
        wolf.setHealth(wolf.getMaxHealth());
        return wolf;
    }

    // Use the real MWP dispatch, including its immediate idle recall. No native pathfinding in the fixture.
    private static void think(Mob mob) {
        StandPowerMobGoal goal = new StandPowerMobGoal(mob);
        for (int tick = 0; tick < 20; tick++) goal.tick();
    }

    @GameTest(template = "empty", templateNamespace = MOD_ID)
    public static void hostileMobDropsNailsOnItsCombatTarget(GameTestHelper test) {
        Mob user = test.spawnWithNoFreeWill(EntityType.HUSK, 6, 2, 2);
        Mob target = test.spawnWithNoFreeWill(EntityType.VINDICATOR, 6, 2, 7);
        grant(test, user);
        user.setTarget(target);
        user.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_NUGGET, 2));
        float before = target.getHealth();
        think(user);
        var grid = DiscoView.grid(user);
        test.assertTrue(grid != null && grid.trackedId() == target.getId()
                && user.getMainHandItem().getCount() == 1, "Mob did not select and spend one nugget");
        test.runAfterDelay(5, () -> {
            test.assertTrue(target.getHealth() < before && target.getLastHurtByMob() == user,
                    "No attributed nail damage from the mob's Stand");
            test.succeed();
        });
    }

    private static PlayerTeam team(GameTestHelper test, Entity... members) {
        var scoreboard = test.getLevel().getScoreboard();
        var team = scoreboard.addPlayerTeam("cd" + members[0].getUUID().toString().substring(0, 8));
        for (Entity member : members) scoreboard.addPlayerToTeam(member.getScoreboardName(), team);
        return team;
    }

    @GameTest(template = "empty", templateNamespace = MOD_ID)
    public static void aMobsOwnNailPassesOverItsTeamMate(GameTestHelper test) {
        Mob user = test.spawnWithNoFreeWill(EntityType.HUSK, 6, 2, 2);
        Mob target = test.spawnWithNoFreeWill(EntityType.VINDICATOR, 6, 2, 7);
        Mob mate = test.spawnWithNoFreeWill(EntityType.HUSK, 2, 2, 9);
        grant(test, user);
        var team = team(test, user, mate);
        try {
            user.setTarget(target);
            user.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_NUGGET, 2));
            think(user);
            var nails = test.getLevel().getEntitiesOfClass(Projectile.class, target.getBoundingBox().inflate(1, 6, 1),
                    shot -> shot.getOwner() == user);
            test.assertTrue(nails.size() == 3, "The mob did not drop its nails");
            ProjectileImpactEvent crossing = new ProjectileImpactEvent(nails.getFirst(), new EntityHitResult(mate));
            NeoForge.EVENT_BUS.post(crossing);
            test.assertTrue(crossing.isCanceled(), "The mob's own nail struck its team mate");
        } finally {
            test.getLevel().getScoreboard().removePlayerTeam(team);
        }
        test.succeed();
    }

    @GameTest(template = "empty", templateNamespace = MOD_ID)
    public static void aHealingSplashSparesAnUndeadFriend(GameTestHelper test) {
        LivingEntity owner = test.spawnWithNoFreeWill(EntityType.VILLAGER, 4, 2, 2);
        Wolf user = pet(test, owner, 6, 2);
        Wolf ally = pet(test, owner, 6, 7);
        Mob undead = test.spawnWithNoFreeWill(EntityType.HUSK, 7, 2, 8);
        Mob enemy = test.spawnWithNoFreeWill(EntityType.VINDICATOR, 11, 2, 3);
        grant(test, user);
        var team = team(test, user, undead);
        try {
            MobStandAI.setTargetOverride(user, ORDER, ignored -> enemy);
            enemy.setTarget(owner);
            ally.setHealth(3);
            user.setItemInHand(InteractionHand.OFF_HAND, PotionContents.createItemStack(Items.SPLASH_POTION, Potions.HEALING));
            think(user);
            var shots = test.getLevel().getEntitiesOfClass(ThrownPotion.class, ally.getBoundingBox().inflate(4, 6, 4),
                    shot -> shot.getOwner() == user);
            test.assertTrue(shots.isEmpty() && user.getOffhandItem().is(Items.SPLASH_POTION),
                    "A healing splash went down beside an undead friend");
        } finally {
            MobStandAI.clear(user, ORDER);
            test.getLevel().getScoreboard().removePlayerTeam(team);
        }
        test.succeed();
    }

    @GameTest(template = "empty", templateNamespace = MOD_ID)
    public static void regenerationIsNoSupportForTheUndead(GameTestHelper test) {
        LivingEntity owner = test.spawnWithNoFreeWill(EntityType.VILLAGER, 4, 2, 2);
        Wolf user = pet(test, owner, 6, 2);
        Mob undead = test.spawnWithNoFreeWill(EntityType.HUSK, 6, 2, 7);
        Mob enemy = test.spawnWithNoFreeWill(EntityType.VINDICATOR, 11, 2, 3);
        grant(test, user);
        var team = team(test, user, undead);
        try {
            MobStandAI.setTargetOverride(user, ORDER, ignored -> enemy);
            enemy.setTarget(owner);
            undead.setHealth(5);
            user.setItemInHand(InteractionHand.OFF_HAND,
                    PotionContents.createItemStack(Items.SPLASH_POTION, Potions.REGENERATION));
            think(user);
            var shots = test.getLevel().getEntitiesOfClass(ThrownPotion.class, undead.getBoundingBox().inflate(4, 6, 4),
                    shot -> shot.getOwner() == user);
            test.assertTrue(shots.isEmpty() && user.getOffhandItem().is(Items.SPLASH_POTION),
                    "Regeneration was spent on an undead friend it cannot heal");
        } finally {
            MobStandAI.clear(user, ORDER);
            test.getLevel().getScoreboard().removePlayerTeam(team);
        }
        test.succeed();
    }

    @GameTest(template = "empty", templateNamespace = MOD_ID)
    public static void bondedMobDeflectsFromOwnerAndSparesFriends(GameTestHelper test) {
        LivingEntity owner = test.spawnWithNoFreeWill(EntityType.VILLAGER, 6, 2, 6);
        Wolf user = pet(test, owner, 6, 2);
        Wolf ally = pet(test, owner, 7, 6);
        Mob shooter = test.spawnWithNoFreeWill(EntityType.HUSK, 6, 2, 11);
        grant(test, user);
        test.assertTrue(CreatureBonds.relation(user, owner) == Relation.OWNER
                && CreatureBonds.relation(user, ally) == Relation.FRIEND, "Missing test bonds");
        user.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_NUGGET));
        float ownerHealth = owner.getHealth();
        float allyHealth = ally.getHealth();
        for (LivingEntity friend : new LivingEntity[] { owner, ally }) {
            MobStandAI.setTargetOverride(user, ORDER, ignored -> friend);
            think(user);
            test.assertTrue(user.getMainHandItem().is(Items.IRON_NUGGET)
                    && DiscoView.grid(user).trackedId() == -1, "An allied target triggered a nail drop or mark");
        }
        MobStandAI.clear(user, ORDER);
        Vec3 start = owner.getBoundingBox().getCenter().add(0, 0, 2);
        Arrow arrow = new Arrow(test.getLevel(), shooter, new ItemStack(Items.ARROW), null);
        arrow.setPos(start);
        arrow.setDeltaMovement(0, 0, -1);
        test.getLevel().addFreshEntity(arrow);
        think(user);
        test.assertTrue(arrow.getOwner() == shooter && arrow.getDeltaMovement().y < 0
                && arrow.distanceToSqr(owner) > 9 && arrow.distanceToSqr(ally) > 9,
                "Guard failed to send the incoming shot away from the owner and ally");
        ProjectileImpactEvent crossing = new ProjectileImpactEvent(arrow, new EntityHitResult(ally));
        NeoForge.EVENT_BUS.post(crossing);
        test.assertTrue(crossing.isCanceled(), "An ally crossing a redirected shot lost protection");
        test.runAfterDelay(5, () -> {
            test.assertTrue(owner.getHealth() == ownerHealth && ally.getHealth() == allyHealth,
                    "Friendly fire during a defensive transfer");
            test.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD_ID)
    public static void supportPotionReachesWoundedAllyDuringCombat(GameTestHelper test) {
        LivingEntity owner = test.spawnWithNoFreeWill(EntityType.VILLAGER, 4, 2, 2);
        Wolf user = pet(test, owner, 6, 2);
        Wolf ally = pet(test, owner, 6, 7);
        Mob enemy = test.spawnWithNoFreeWill(EntityType.VINDICATOR, 11, 2, 3);
        grant(test, user);
        MobStandAI.setTargetOverride(user, ORDER, ignored -> enemy);
        enemy.setTarget(owner);
        ally.setHealth(3);
        enemy.setHealth(3);
        user.setItemInHand(InteractionHand.OFF_HAND, PotionContents.createItemStack(Items.SPLASH_POTION, Potions.HEALING));
        think(user);
        var shots = test.getLevel().getEntitiesOfClass(ThrownPotion.class, ally.getBoundingBox().inflate(0.5, 4, 0.5),
                shot -> shot.getOwner() == user);
        test.assertTrue(shots.size() == 1 && user.getOffhandItem().isEmpty(),
                "Support did not send the held potion over the wounded ally");
        test.runAfterDelay(5, () -> {
            test.assertTrue(ally.getHealth() > 3 && enemy.getHealth() == 3, "Treatment missed the ally or healed the enemy");
            test.succeed();
        });
    }
}
