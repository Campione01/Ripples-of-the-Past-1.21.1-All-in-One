package rotp.addons.maidinheaven.compat.mwp;

import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.*;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.BiConsumer;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.task.TaskManager;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import rotp.addons.maidinheaven.MaidInHeavenAddon;
import rotp.addons.maidinheaven.backpack.DiscBackpack;
import rotp.addons.maidinheaven.compat.tlm.MihTask;
import rotp.addons.maidinheaven.config.MihConfig;
import rotp.addons.maidinheaven.ops.MihDiscStands;
import rotp.addons.maidinheaven.ops.MihOperations;
import rotp.addons.stand_bearing_creatures.api.MobStandTactic;
import rotp.addons.stand_bearing_creatures.api.MobStandTactics;
import rotp.addons.whitesnake.api.WhitesnakeDiscShows;
import rotp.addons.whitesnake.standdisc.StandDiscService;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.OwnerCombatMemory;
import rotp.core.api.creature.Relation;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.entity.StandEntity;

@GameTestHolder(MaidInHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MihCombatTakeGameTests {
    private static final String BATCH = "mih_combat_take";
    private static final String MOD = MaidInHeavenAddon.MOD_ID;
    private static final ResourceLocation CRAZY_DIAMOND =
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "crazy_diamond");
    private static final Vec3 NEAR = MAID_AT.add(3, 0, 0);
    private static final String MEMORY_DISC = "removing_the_memory_disk";

    private MihCombatTakeGameTests() {}

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH)
    public static void aHostileStandUserLosesItsStandToHerBackpackEnd(GameTestHelper helper) {
        delayed(helper, scene -> {
            Mob target = scene.enemy(EntityType.ZOMBIE);
            DiscBackpack.add(scene.maid, StandDiscItem.withStand(new StandInstance(stand(STAR_PLATINUM))), null);
            DiscBackpack.add(scene.maid, StandDiscItem.withStand(new StandInstance(stand(MAGICIANS_RED))), null);
            var first = DiscBackpack.get(scene.maid, 0).orElseThrow();
            var second = DiscBackpack.get(scene.maid, 1).orElseThrow();
            scene.start(target, "A hostile Stand user did not start Whitesnake's TAKE");
            scene.finish(AFTER_SHOW, () -> {
                helper.assertTrue(target.isAlive() && instance(target) == null, "The living target did not lose its Stand");
                helper.assertTrue(DiscBackpack.size(scene.maid) == 3, "The extracted disc was not appended");
                var appended = DiscBackpack.get(scene.maid, 2).orElseThrow();
                helper.assertTrue(first.id().equals(DiscBackpack.get(scene.maid, 0).orElseThrow().id())
                        && second.id().equals(DiscBackpack.get(scene.maid, 1).orElseThrow().id()),
                        "The existing entries changed order");
                helper.assertTrue(CRAZY_DIAMOND.equals(DiscBackpack.standOf(appended.disc()).getStandId())
                        && appended.from() == null && !StandDiscService.isAuthoritative(appended.disc())
                        && !StandDiscItem.isPutOut(appended.disc()), "The appended disc was not a plain Crazy Diamond disc");
                helper.assertTrue(scene.power().isAbilityOnCooldown(WhitesnakeDiscShows.ABILITY)
                        && scene.power().isAbilityOnCooldown(MEMORY_DISC), "Whitesnake's disc timers were not set");
            });
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH)
    public static void onlyAHostileTargetIsAttempted(GameTestHelper helper) {
        immediate(helper, scene -> {
            Mob target = scene.mob(EntityType.ZOMBIE, NEAR);
            target.setTarget(scene.owner);
            scene.refuse(target, "A hostile target without a Stand was attempted");
            target.setTarget(null);
            give(target, CRAZY_DIAMOND);
            helper.assertTrue(CreatureBonds.relation(scene.maid, target) == Relation.NEUTRAL, "Fixture is not neutral");
            scene.refuse(target, "A neutral Stand user was attempted");
            target.setTarget(scene.owner);
            scene.start(target, "A monster after the owner was not attempted");
            putAway(scene.maid);
            EntityMaid other = scene.newMaid(scene.owner);
            target.setTarget(null);
            scene.mark(target);
            helper.assertTrue(think(other, target), "The owner's marked fight was not attempted");
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = "mih_ct_player")
    public static void neverAPlayer(GameTestHelper helper) {
        immediate(helper, scene -> {
            var server = helper.getLevel().getServer();
            boolean pvp = server.isPvpAllowed();
            server.setPvpAllowed(true);
            try {
                ServerPlayer target = scene.player("ct-player", NEAR);
                give(target, STAR_PLATINUM);
                scene.attackedBy(target);
                helper.assertTrue(CreatureBonds.relation(scene.maid, target) == Relation.HOSTILE, "Player fixture is not hostile");
                scene.refuse(target, "A hostile player was attempted");
                scene.start(scene.enemy(EntityType.ZOMBIE), "The player veto also blocked a hostile mob");
            }
            finally {
                server.setPvpAllowed(pvp);
            }
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH)
    public static void neverHerOwnersCreaturesOrFollowers(GameTestHelper helper) {
        immediate(helper, scene -> {
            Wolf wolf = scene.mob(EntityType.WOLF, NEAR);
            tame(wolf, scene.owner);
            give(wolf, CRAZY_DIAMOND);
            EntityMaid follower = scene.newMaid(scene.owner);
            follower.setPos(helper.absoluteVec(NEAR));
            give(follower, CRAZY_DIAMOND);
            scene.mark(wolf);
            scene.mark(follower);
            give(scene.owner, STAR_PLATINUM);
            scene.refuse(wolf, "The owner's wolf was attempted");
            scene.refuse(follower, "The owner's other maid was attempted");
            scene.refuse(scene.owner, "The maid attempted her own owner");
            scene.start(scene.enemy(EntityType.ZOMBIE), "The friend veto also blocked a hostile mob");
        });
    }

    // with PvP off a creature of a player her owner may not harm is taken only once its blow hurt her side (the owner's
    // self-defence decision); one whose bite her hurt cooldown turned away, or that is only her owner's fight, never is.
    // With PvP on it is one like any other.
    @GameTest(template = "empty", templateNamespace = MOD, batch = "mih_ct_pvp")
    public static void neverACreatureOfAPlayerHerOwnerCannotHarm(GameTestHelper helper) {
        immediate(helper, scene -> {
            var server = helper.getLevel().getServer();
            boolean pvp = server.isPvpAllowed();
            try {
                ServerPlayer stranger = scene.player("ct-protected", OWNER_AT.add(0, 0, 3));
                Wolf fought = scene.mob(EntityType.WOLF, NEAR);
                tame(fought, stranger);
                give(fought, CRAZY_DIAMOND);
                scene.mark(fought);
                Wolf biter = scene.mob(EntityType.WOLF, NEAR);
                tame(biter, stranger);
                give(biter, CRAZY_DIAMOND);
                Wolf turnedAway = scene.mob(EntityType.WOLF, NEAR);
                tame(turnedAway, stranger);
                give(turnedAway, CRAZY_DIAMOND);
                var damage = helper.getLevel().damageSources();
                helper.assertTrue(scene.maid.hurt(damage.mobAttack(biter), 1)
                        && !scene.maid.hurt(damage.mobAttack(turnedAway), 1),
                        "Fixture: the wolf's bite on her did not land, or her hurt cooldown let the next one through");
                server.setPvpAllowed(true);
                helper.assertTrue(!CreatureBonds.isProtectedCreature(scene.maid, biter)
                        && !CreatureBonds.isProtectedCreature(scene.maid, fought),
                        "With PvP on a hostile creature of a player her owner may harm is protected");
                server.setPvpAllowed(false);
                helper.assertTrue(!scene.owner.canHarmPlayer(stranger)
                        && CreatureBonds.relation(scene.maid, fought) == Relation.HOSTILE
                        && CreatureBonds.relation(scene.maid, biter) == Relation.HOSTILE
                        && CreatureBonds.relation(scene.maid, turnedAway) == Relation.HOSTILE,
                        "PvP-off fixture is not protected and hostile");
                scene.refuse(fought, "A PvP-protected player's creature that is only her owner's fight was attempted");
                scene.refuse(turnedAway,
                        "With PvP off a PvP-protected player's creature whose bite her hurt cooldown turned away was attempted");
                scene.start(biter, "With PvP off a PvP-protected player's creature that hurt her was not attempted");
            }
            finally {
                server.setPvpAllowed(pvp);
            }
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH)
    public static void neverABossLikeOrANonMob(GameTestHelper helper) {
        immediate(helper, scene -> {
            Mob boss = scene.enemy(EntityType.ELDER_GUARDIAN);
            var armorStand = scene.spawn(EntityType.ARMOR_STAND, NEAR);
            give(armorStand, CRAZY_DIAMOND);
            scene.mark(armorStand);
            scene.refuse(boss, "A boss-like Stand user was attempted");
            scene.refuse(armorStand, "An armor stand was attempted");
            scene.start(scene.enemy(EntityType.ZOMBIE), "A hostile ordinary mob was not attempted");
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH)
    public static void aStandEntityTargetMeansItsUser(GameTestHelper helper) {
        delayed(helper, scene -> {
            Mob target = scene.enemy(EntityType.ZOMBIE);
            StandEntity stand = summon(target);
            helper.assertTrue(stand != null, "Fixture did not summon the target's Stand");
            scene.start(stand, "The Stand entity was not resolved to its hostile user");
            scene.finish(AFTER_SHOW, () -> helper.assertTrue(instance(target) == null && DiscBackpack.size(scene.maid) == 1,
                    "Taking from the Stand entity did not extract the user's Stand"));
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH)
    public static void onlyInWhitesnakesRange(GameTestHelper helper) {
        immediate(helper, scene -> {
            Mob target = scene.enemy(EntityType.ZOMBIE);
            target.setPos(helper.absoluteVec(MAID_AT.add(12, 0, 0)));
            scene.refuse(target, "An out-of-reach hostile Stand user was attempted");
            helper.assertTrue(!scene.power().isSummoned() && !scene.power().isAbilityOnCooldown(WhitesnakeDiscShows.ABILITY),
                    "An out-of-range think summoned Whitesnake or set a timer");
            target.setPos(helper.absoluteVec(NEAR));
            scene.start(target, "The range refusal reserved the target or started a cooldown");
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = "mih_ct_setting")
    public static void theSwitchTheSettingThePageAndAShowOfHersEachStopIt(GameTestHelper helper) {
        immediate(helper, scene -> {
            Mob target = scene.enemy(EntityType.ZOMBIE);
            DiscBackpack.setFight(scene.maid, false);
            scene.refuse(target, "The tactic ignored the off fight switch");
            DiscBackpack.setFight(scene.maid, true);

            boolean original = MihConfig.COMBAT_DISC_THEFT.get();
            try {
                MihConfig.COMBAT_DISC_THEFT.set(false);
                scene.refuse(target, "The tactic ignored the disabled server setting");
            }
            finally {
                MihConfig.COMBAT_DISC_THEFT.set(original);
            }

            MihDiscStands.pageOpened(scene.maid);
            try {
                scene.refuse(target, "The tactic ignored the open disc page");
            }
            finally {
                MihDiscStands.pageClosed(scene.maid);
            }

            helper.assertFalse(MobStandTactics.think(scene.maid, target, scene.power(), false),
                    "The tactic started a show outside combat");
            StandEntity stand = summon(scene.maid);
            helper.assertTrue(WhitesnakeDiscShows.play(stand, scene.maid, WhitesnakeDiscShows.Kind.GIVE, 30, outcome -> {}),
                    "Fixture could not start a separate Whitesnake show");
            helper.assertFalse(think(scene.maid, target), "The tactic claimed another Whitesnake show");
            WhitesnakeDiscShows.cancel(stand);
            putAway(scene.maid);
            scene.start(target, "The enabled gates did not let Whitesnake attempt the target");
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH)
    public static void anyOtherWhitesnakeMobIsLeftAlone(GameTestHelper helper) {
        immediate(helper, scene -> {
            Mob target = scene.enemy(EntityType.ZOMBIE);
            Wolf other = scene.mob(EntityType.WOLF, MAID_AT);
            tame(other, scene.owner);
            StandPower otherPower = give(other, WHITESNAKE);
            DiscBackpack.setFight(other, true);
            helper.assertFalse(think(other, target), "The tactic claimed a non-maid Whitesnake mob");
            helper.assertTrue(!otherPower.isSummoned(), "The tactic summoned a non-maid's Whitesnake");

            scene.maid.setTask(TaskManager.getIdleTask());
            scene.refuse(target, "The tactic claimed a maid outside the Maid in Heaven job");
            scene.maid.setTask(MihTask.INSTANCE);
            scene.start(target, "The registered Whitesnake tactic did not claim the Maid in Heaven maid");

            MobStandTactic first = MobStandTactics.forStand(WHITESNAKE);
            helper.assertTrue(first == MihMwpCompat.TACTIC, "MiH does not own the registered Whitesnake tactic");
            MobStandTactic otherTactic = context -> true;
            try {
                helper.assertTrue(!MobStandTactics.register(WHITESNAKE, otherTactic)
                        && MobStandTactics.forStand(WHITESNAKE) == first, "The first Whitesnake registration did not win");
            }
            finally {
                MobStandTactics.unregister(WHITESNAKE, otherTactic);
            }
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH)
    public static void anAttemptEndsWhenTheTargetDies(GameTestHelper helper) {
        cancelled(helper, "the target died", (scene, target) -> target.kill(), false);
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH)
    public static void anAttemptEndsWhenTheTargetIsRemoved(GameTestHelper helper) {
        cancelled(helper, "the target was discarded", (scene, target) -> target.discard(), false);
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH)
    public static void anAttemptEndsWhenTheTargetMovesAway(GameTestHelper helper) {
        cancelled(helper, "the target moved away", (scene, target) -> target.setPos(helper.absoluteVec(NEAR.add(12, 0, 0))), true);
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH)
    public static void anAttemptEndsWhenTheMaidMovesAway(GameTestHelper helper) {
        cancelled(helper, "the maid moved away", (scene, target) -> scene.maid.setPos(helper.absoluteVec(MAID_AT.add(-25, 0, 0))), true);
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH)
    public static void anAttemptEndsWhenTheMaidIsHurt(GameTestHelper helper) {
        cancelled(helper, "the maid was hurt", (scene, target) -> scene.maid.hurt(helper.getLevel().damageSources().mobAttack(target), 1), true);
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH)
    public static void anAttemptEndsWhenWhitesnakeIsPutAway(GameTestHelper helper) {
        cancelled(helper, "Whitesnake was put away", (scene, target) -> putAway(scene.maid), true);
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH)
    public static void anAttemptEndsWhenFightIsTurnedOff(GameTestHelper helper) {
        cancelled(helper, "fight was turned off", (scene, target) -> MihOperations.toggleFight(scene.owner, scene.maid), true);
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH)
    public static void anAttemptEndsWhenThePageOpens(GameTestHelper helper) {
        cancelled(helper, "the disc page opened", (scene, target) -> MihDiscStands.pageOpened(scene.maid), true);
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH)
    public static void thePerformChecksTheSameStandInstanceAgain(GameTestHelper helper) {
        delayed(helper, scene -> {
            Mob target = scene.enemy(EntityType.ZOMBIE);
            StandInstance initial = instance(target);
            scene.start(target, "Whitesnake did not start the attempt before the Stand swap");
            scene.at(15, () -> {
                clearStand(target);
                give(target, CRAZY_DIAMOND);
            });
            scene.finish(AFTER_SHOW, () -> {
                helper.assertTrue(instance(target) != null && instance(target) != initial,
                        "The replacement with the same Stand id was taken");
                helper.assertTrue(DiscBackpack.size(scene.maid) == 0, "The replacement disc entered the backpack");
            });
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH)
    public static void thePerformChecksTheRelationAgain(GameTestHelper helper) {
        delayed(helper, scene -> {
            Wolf target = scene.enemy(EntityType.WOLF);
            StandInstance initial = instance(target);
            scene.start(target, "Whitesnake did not start the attempt before the ownership change");
            scene.at(15, () -> tame(target, scene.owner));
            scene.finish(AFTER_SHOW, () -> {
                helper.assertTrue(instance(target) == initial, "The maid took a target that became her owner's creature");
                helper.assertTrue(DiscBackpack.size(scene.maid) == 0, "The new friend's disc entered the backpack");
            });
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = "mih_ct_cooldown", timeoutTicks = 175)
    public static void herCooldownAndWhitesnakesTimerSpaceTheAttempts(GameTestHelper helper) {
        delayed(helper, scene -> {
            var setting = MihConfig.COMBAT_DISC_THEFT_COOLDOWN_SECONDS;
            int previous = setting.get();
            boolean discStands = MihConfig.ALLOW_DISC_STANDS_FOR_MAID.get();
            scene.restore = () -> {
                setting.set(previous);
                MihConfig.ALLOW_DISC_STANDS_FOR_MAID.set(discStands);
            };
            MihConfig.ALLOW_DISC_STANDS_FOR_MAID.set(false);
            setting.set(2);
            Mob first = scene.enemy(EntityType.ZOMBIE);
            Mob second = scene.enemy(EntityType.ZOMBIE);
            Mob third = scene.enemy(EntityType.ZOMBIE);
            scene.start(first, "The first cooldown test attempt did not start");
            scene.at(65, () -> {
                helper.assertTrue(instance(first) == null, "The first attempt did not perform");
                helper.assertFalse(scene.power().isAbilityOnCooldown(WhitesnakeDiscShows.ABILITY), "Fixture must isolate the MiH timer");
                helper.assertFalse(think(scene.maid, second), "The MiH cooldown did not block the second target");
            });
            scene.at(78, () -> {
                helper.assertFalse(scene.power().isAbilityOnCooldown(WhitesnakeDiscShows.ABILITY),
                        "Fixture did not wait for the Whitesnake timer");
                scene.start(second, "The expired MiH cooldown still blocked the second target");
                setting.set(0);
            });
            scene.at(121, () -> {
                helper.assertTrue(instance(second) == null, "The second attempt did not perform");
                putAway(scene.maid);
                helper.assertTrue(scene.power().isAbilityOnCooldown(WhitesnakeDiscShows.ABILITY),
                        "Fixture must isolate Whitesnake's timer after clearing the retract action");
                helper.assertFalse(think(scene.maid, third), "Whitesnake's own timer was ignored with MiH cooldown disabled");
            });
            scene.at(148, () -> {
                scene.start(third, "The expired Whitesnake timer still blocked a new attempt");
                putAway(scene.maid);
            });
            scene.finish(150, () -> scene.start(third, "Cancellation with cooldown disabled blocked another attempt"));
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = BATCH)
    public static void oneMaidPerTarget(GameTestHelper helper) {
        delayed(helper, scene -> {
            Mob target = scene.enemy(EntityType.ZOMBIE);
            EntityMaid other = scene.newMaid(scene.owner);
            scene.start(target, "The first maid did not start the attempt");
            helper.assertTrue(think(scene.maid, target), "An ongoing attempt failed to claim the next think");
            helper.assertFalse(think(other, target), "A second maid also attempted the reserved target");
            putAway(scene.maid);
            scene.finish(3, () -> helper.assertTrue(think(other, target), "The cancelled attempt left the target reserved"));
        });
    }

    private static void cancelled(GameTestHelper helper, String interruption, BiConsumer<Scene, Mob> act, boolean targetSurvives) {
        delayed(helper, scene -> {
            Mob target = scene.enemy(EntityType.ZOMBIE);
            StandInstance initial = instance(target);
            scene.start(target, "Whitesnake did not start the attempt before " + interruption);
            scene.at(15, () -> act.accept(scene, target));
            scene.at(20, () -> {
                helper.assertFalse(WhitesnakeDiscShows.isPlaying(scene.power().getSummonedStandEntity()),
                        "The interruption did not end Whitesnake's show");
                helper.assertFalse(scene.power().isAbilityOnCooldown(WhitesnakeDiscShows.ABILITY),
                        "A cancelled attempt set Whitesnake's perform timer");
            });
            scene.finish(AFTER_SHOW, () -> {
                helper.assertTrue(instance(target) == initial && DiscBackpack.size(scene.maid) == 0,
                        "The interrupted attempt moved a Stand or disc");
                target.setPos(helper.absoluteVec(NEAR));
                scene.maid.setPos(helper.absoluteVec(MAID_AT));
                DiscBackpack.setFight(scene.maid, true);
                if (MihDiscStands.isPageOpen(scene.maid)) {
                    MihDiscStands.pageClosed(scene.maid);
                }
                putAway(scene.maid);
                Mob next = targetSurvives ? target : scene.enemy(EntityType.ZOMBIE);
                scene.refuse(next, "A cancelled attempt failed to set the MiH cooldown");
                EntityMaid other = scene.newMaid(scene.owner);
                helper.assertTrue(think(other, next), "Another maid could not attempt the target after cancellation");
            });
        });
    }

    private static void immediate(GameTestHelper helper, Consumer<Scene> check) {
        try (Scene scene = new Scene(helper)) {
            check.accept(scene);
        }
        helper.succeed();
    }

    private static void delayed(GameTestHelper helper, Consumer<Scene> setup) {
        Scene scene = new Scene(helper);
        boolean ready = false;
        try {
            setup.accept(scene);
            ready = true;
        }
        finally {
            if (!ready) {
                scene.close();
            }
        }
    }

    private static void tame(Wolf wolf, ServerPlayer owner) {
        wolf.setTame(true, false);
        wolf.setOwnerUUID(owner.getUUID());
        CreatureBonds.invalidate(wolf);
    }

    private static boolean think(Mob maid, LivingEntity target) {
        return MobStandTactics.think(maid, target, StandPower.get(maid), true);
    }

    private static StandInstance instance(LivingEntity entity) {
        StandPower power = StandPower.get(entity);
        return power != null ? power.getStandInstance().orElse(null) : null;
    }

    private static StandEntity summon(LivingEntity user) {
        StandPower power = StandPower.get(user);
        ((EntityStandType) power.getPowerType()).summon(user, power);
        return power.getSummonedStandEntity();
    }

    private static void putAway(LivingEntity user) {
        StandPower power = StandPower.get(user);
        if (power != null && power.isSummoned()) {
            power.getPowerType().forceUnsummon(user, power);
        }
    }

    private static final class Scene implements AutoCloseable {
        final GameTestHelper helper;
        final List<LivingEntity> entities = new ArrayList<>();
        final List<ServerPlayer> players = new ArrayList<>();
        final ServerPlayer owner;
        final EntityMaid maid;
        Runnable restore = () -> {};
        RuntimeException failure;

        Scene(GameTestHelper helper) {
            this.helper = helper;
            owner = player("ct-owner", OWNER_AT);
            maid = newMaid(owner);
        }

        ServerPlayer player(String name, Vec3 pos) {
            ServerPlayer player = recorder(helper, name, pos);
            players.add(player);
            return player;
        }

        EntityMaid newMaid(ServerPlayer owner) {
            EntityMaid maid = maid(helper, owner, MAID_AT, true);
            entities.add(maid);
            give(maid, WHITESNAKE);
            maid.setTask(MihTask.INSTANCE);
            DiscBackpack.setFight(maid, true);
            return maid;
        }

        <T extends LivingEntity> T spawn(EntityType<T> type, Vec3 pos) {
            T mob = helper.spawn(type, pos);
            mob.setNoGravity(true);
            entities.add(mob);
            return mob;
        }

        <T extends Mob> T mob(EntityType<T> type, Vec3 pos) {
            T mob = spawn(type, pos);
            mob.setNoAi(true);
            return mob;
        }

        <T extends Mob> T enemy(EntityType<T> type) {
            T mob = mob(type, NEAR);
            give(mob, CRAZY_DIAMOND);
            mark(mob);
            return mob;
        }

        void mark(LivingEntity target) {
            OwnerCombatMemory.markFight(owner.getUUID(), target.getUUID(), helper.getLevel().getGameTime());
        }

        void attackedBy(LivingEntity target) {
            OwnerCombatMemory.recordAttack(owner.getUUID(), target.getUUID(), maid.getUUID(), helper.getLevel().getGameTime());
        }

        StandPower power() {
            return StandPower.get(maid);
        }

        void start(LivingEntity target, String message) {
            helper.assertTrue(think(maid, target), message);
            helper.assertTrue(WhitesnakeDiscShows.isPlaying(power().getSummonedStandEntity()), "A claimed think did not start TAKE");
        }

        void refuse(LivingEntity target, String message) {
            helper.assertFalse(think(maid, target), message);
            helper.assertFalse(WhitesnakeDiscShows.isPlaying(power().getSummonedStandEntity()), "A refused think started a show");
        }

        void at(int tick, Runnable action) {
            helper.runAtTickTime(tick, () -> {
                if (failure == null) {
                    try {
                        action.run();
                    }
                    catch (RuntimeException exception) {
                        failure = exception;
                    }
                }
            });
        }

        void finish(int tick, Runnable check) {
            checkFrom(helper, tick, () -> {
                if (failure != null) {
                    throw failure;
                }
                try {
                    check.run();
                }
                catch (RuntimeException exception) {
                    failure = exception;
                    throw exception;
                }
                finally {
                    close();
                }
            }, () -> {});
            helper.runAtTickTime(tick, () -> {
                if (failure != null) {
                    close();
                }
            });
        }

        @Override
        public void close() {
            try {
                restore.run();
            }
            finally {
                for (LivingEntity entity : entities) {
                    putAway(entity);
                    entity.discard();
                }
                entities.clear();
                for (ServerPlayer player : players) {
                    clearStand(player);
                    disconnect(player);
                }
                players.clear();
            }
        }
    }
}
