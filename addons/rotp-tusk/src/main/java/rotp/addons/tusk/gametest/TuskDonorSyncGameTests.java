package rotp.addons.tusk.gametest;

import java.lang.reflect.Method;
import java.util.Set;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.scores.PlayerTeam;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.compat.HorseRearing;
import rotp.addons.tusk.effect.InfiniteSpinEffect;
import rotp.addons.tusk.entity.NailEntity;

/** The fixes of Tusk 0.8.1 to 0.8.2fix as our port carries them. */
@GameTestHolder(TuskAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TuskDonorSyncGameTests {
    private TuskDonorSyncGameTests() {}

    // 0.8.1: with friendly fire off a nail passes a teammate and reaches the enemy behind him.
    @GameTest(template = "empty", batch = "tusk_d1", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void nailFliesPastATeammateWithFriendlyFireOff(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var shooter = TuskNailGameTests.summon(helper, "TuskAllyShooter", TuskAddon.ACT_1, 0);
            var mate = new TuskFixture(helper, "TuskAllyMate");
            team(helper, shooter, mate);
            mate.owner.moveTo(shooter.feet.x, shooter.feet.y, shooter.feet.z + 3, 180.0F, 0.0F);
            var enemy = shooter.spawnStillZombie(shooter.feet.add(0, 0, 7));
            float mateHealth = mate.owner.getHealth();
            float enemyHealth = enemy.getHealth();
            var nail = new NailEntity(shooter.owner, shooter.level);
            nail.setPos(shooter.feet.add(0, 1.0, 1.0));
            nail.shoot(0, 0, 1, 1.5F, 0);
            helper.assertTrue(nail.getAct() == TuskAddon.ACT_1 && !nail.piercesEntities() && shooter.level.addFreshEntity(nail),
                    "Setup: no ACT1 nail that stops at the first entity it hits");
            TuskAct4NailGameTests.onFinish(helper, nail::discard);
            long deadline = helper.getTick() + 40;
            helper.succeedWhen(() -> {
                helper.assertTrue(helper.getTick() <= deadline, "The nail did not reach the enemy within 40 ticks");
                helper.assertTrue(mate.owner.getHealth() == mateHealth, "The nail hurt the teammate");
                helper.assertTrue(enemy.getHealth() < enemyHealth, "The nail has not reached the enemy behind the teammate");
            });
        });
    }

    // 0.8.1: a teammate's Stand is no nail target either while friendly fire is off; a stranger's Stand still is.
    @GameTest(template = "empty", batch = "tusk_d2", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void nailIgnoresATeammatesStandButNotAStrangers(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var shooter = TuskNailGameTests.summon(helper, "TuskAllyStandShooter", TuskAddon.ACT_1, 0);
            var mate = TuskNailGameTests.summon(helper, "TuskAllyStandMate", TuskAddon.ACT_1, 0);
            var stranger = TuskNailGameTests.summon(helper, "TuskAllyStranger", TuskAddon.ACT_1, 0);
            PlayerTeam team = team(helper, shooter, mate);
            var nail = new NailEntity(shooter.owner, shooter.level);
            helper.assertTrue(!canHit(nail, mate.stand()) && !canHit(nail, mate.owner),
                    "A nail may hit a teammate or his Stand with friendly fire off");
            helper.assertTrue(canHit(nail, stranger.stand()) && canHit(nail, stranger.owner),
                    "A nail may no longer hit a stranger or his Stand");
            team.setAllowFriendlyFire(true);
            helper.assertTrue(canHit(nail, mate.stand()), "A teammate's Stand stayed out of reach with friendly fire on");
            helper.succeed();
        });
    }

    private static boolean canHit(NailEntity nail, Entity target) {
        try {
            Method canHit = NailEntity.class.getDeclaredMethod("canHitEntity", Entity.class);
            canHit.setAccessible(true);
            return (boolean) canHit.invoke(nail, target);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not ask the nail about " + target, e);
        }
    }

    // 0.8.1: a rotation put on a Stand runs on its user; the Stand mirrors it, and a second application ends both.
    @GameTest(template = "empty", batch = "tusk_d3", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void spinOnAStandRunsOnItsUser(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var caster = new TuskFixture(helper, "TuskSpinStandCaster");
            var victim = TuskNailGameTests.summon(helper, "TuskSpinStandUser", TuskAddon.ACT_1, 0);
            var user = victim.owner;
            var stand = victim.stand();
            var server = victim.level.getServer();
            boolean pvp = server.isPvpAllowed();
            server.setPvpAllowed(true);
            TuskAct4NailGameTests.onFinish(helper, () -> server.setPvpAllowed(pvp));
            TuskAct4NailGameTests.onFinish(helper, () -> InfiniteSpinEffect.clear(user));
            victim.clearSpawnProtection();
            user.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1024);
            user.setHealth(1024);

            InfiniteSpinEffect.apply(stand, caster.owner, false);
            helper.assertTrue(InfiniteSpinEffect.active(user) && user.hasEffect(TuskAddon.INFINITE_SPIN)
                            && InfiniteSpinEffect.appliedBy(user, caster.owner.getUUID()),
                    "The rotation put on the Stand is not its user's");
            helper.assertTrue(InfiniteSpinEffect.hasSavedState(server, user.getUUID())
                            && !InfiniteSpinEffect.hasSavedState(server, stand.getUUID()),
                    "The record was not kept under the user's UUID alone");
            assertMirror(helper, stand, true);
            int step = InfiniteSpinEffect.step(user);
            float health = user.getHealth();
            helper.startSequence().thenWaitUntil(() -> {
                victim.tickPlayer();
                helper.assertTrue(InfiniteSpinEffect.step(user) >= step + 2 && user.getHealth() < health,
                        "The user has not taken the rotation's pulses");
            }).thenExecute(() -> {
                assertMirror(helper, stand, true);
                InfiniteSpinEffect.apply(user, caster.owner, false);
                helper.assertTrue(!InfiniteSpinEffect.active(user) && !user.hasEffect(TuskAddon.INFINITE_SPIN),
                        "A second application did not reverse the user's rotation");
                assertMirror(helper, stand, false);
            }).thenSucceed();
        });
    }

    // 0.8.1: a Stand summoned during its user's rotation takes it up; unsummoned, it leaves no record behind.
    @GameTest(template = "empty", batch = "tusk_d4", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void aStandSummonedDuringTheSpinMirrorsItAndLeavesNoRecord(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var victim = new TuskFixture(helper, "TuskSpinLateStand");
            victim.giveTusk(0);
            var user = victim.owner;
            var server = victim.level.getServer();
            TuskAct4NailGameTests.onFinish(helper, () -> InfiniteSpinEffect.clear(user));
            InfiniteSpinEffect.apply(user, null, false);
            helper.assertTrue(InfiniteSpinEffect.active(user), "Setup: the user does not spin");
            var stand = victim.summon();
            NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(user));
            assertMirror(helper, stand, true);
            helper.assertTrue(InfiniteSpinEffect.step(stand) == InfiniteSpinEffect.step(user)
                            && InfiniteSpinEffect.startedAt(stand) == InfiniteSpinEffect.startedAt(user),
                    "The Stand does not read its user's rotation");
            var power = victim.power();
            power.getPowerType().forceUnsummon(user, power);
            helper.assertTrue(InfiniteSpinEffect.active(user) && user.hasEffect(TuskAddon.INFINITE_SPIN),
                    "Unsummoning the Stand ended its user's rotation");
            helper.assertTrue(!InfiniteSpinEffect.hasSavedState(server, stand.getUUID()),
                    "The unsummoned Stand left a record under its UUID");
            helper.succeed();
        });
    }

    // 0.8.1 clearAfterDeath: a Stand that dies on its own (not health-linked, as a decoy's) ends only its mirror; its
    // user keeps the rotation, through the death and the Stand's removal from the world.
    @GameTest(template = "empty", batch = "tusk_d7", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void aDyingStandLeavesItsUsersSpin(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var victim = TuskNailGameTests.summon(helper, "TuskSpinDyingStand", TuskAddon.ACT_1, 0);
            var user = victim.owner;
            var stand = victim.stand();
            var server = victim.level.getServer();
            TuskAct4NailGameTests.onFinish(helper, () -> InfiniteSpinEffect.clear(user));
            InfiniteSpinEffect.apply(user, null, false);
            NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(user));
            assertMirror(helper, stand, true);
            long startedAt = InfiniteSpinEffect.startedAt(user);
            float health = user.getHealth();
            stand.healthLinkedWithUser = false;
            stand.kill();
            helper.assertTrue(stand.isDeadOrDying() && user.isAlive() && user.getHealth() == health,
                    "Setup: the Stand did not die on its own");
            helper.startSequence().thenWaitUntil(() -> {
                helper.assertTrue(stand.isRemoved(), "Waiting for the dead Stand to leave the world");
            }).thenExecute(() -> {
                helper.assertTrue(stand.getRemovalReason() == Entity.RemovalReason.KILLED,
                        "Setup: the Stand left the world for " + stand.getRemovalReason());
                helper.assertTrue(InfiniteSpinEffect.active(user) && user.hasEffect(TuskAddon.INFINITE_SPIN)
                                && InfiniteSpinEffect.hasSavedState(server, user.getUUID())
                                && InfiniteSpinEffect.startedAt(user) == startedAt,
                        "The Stand's death ended its user's rotation");
                helper.assertTrue(!InfiniteSpinEffect.mirrors(stand) && !stand.hasEffect(TuskAddon.INFINITE_SPIN),
                        "The dead Stand kept its mirror");
            }).thenSucceed();
        });
    }

    // 0.8.2 (stale capability handles in 1.20.1): Tusk summons with its state after a respawn and a change of world.
    @GameTest(template = "empty", batch = "tusk_d5", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void tuskSummonsAfterRespawnAndAWorldChange(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = new TuskFixture(helper, "TuskSummonAgain");
            fixture.giveTusk(3);
            var before = TuskAddon.state(fixture.owner);
            helper.assertTrue(before.selectAct(TuskAddon.ACT_4), "Setup: could not select ACT4");
            var first = fixture.summon();
            helper.assertTrue(first.getAct() == TuskAddon.ACT_4, "Setup: the first summon is not ACT4");
            unsummon(fixture);
            var original = fixture.owner;
            fixture.respawn();
            helper.runAfterDelay(1, () -> {
                helper.assertTrue(fixture.owner != original, "Setup: the respawn kept the old player");
                var state = TuskAddon.state(fixture.owner);
                helper.assertTrue(state != before && state == fixture.owner.getData(TuskAddon.TUSK_STATE),
                        "The respawned player reads a Tusk state that is not his own");
                var stand = fixture.summon();
                helper.assertTrue(stand.getUser() == fixture.owner && stand.getAct() == TuskAddon.ACT_4,
                        "Tusk did not summon as ACT4 for the respawned player");
                unsummon(fixture);
                var nether = fixture.level.getServer().getLevel(Level.NETHER);
                helper.assertTrue(nether != null && fixture.owner.teleportTo(nether, fixture.owner.getX(), 160.0D,
                                fixture.owner.getZ(), Set.of(), 0, 0) && fixture.owner.level() == nether,
                        "Setup: the player could not cross into the Nether");
                fixture.owner.hasChangedDimension();
                helper.assertTrue(state.selectAct(TuskAddon.ACT_2), "The moved player could not choose ACT2");
                var moved = fixture.summon();
                helper.assertTrue(moved.level() == nether && moved.getUser() == fixture.owner
                                && moved.getAct() == TuskAddon.ACT_2,
                        "Tusk did not summon with the chosen ACT in the new world");
                unsummon(fixture);
                helper.succeed();
            });
        });
    }

    // 0.8.2 HorseRearing: Tusk's rearings share the horse; the last to end gives back the stance it had before.
    @GameTest(template = "empty", batch = "tusk_d6", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void horseRearingIsSharedAndRestoresTheStance(GameTestHelper helper) {
        var level = helper.getLevel();
        var horse = EntityType.HORSE.create(level);
        helper.assertTrue(horse != null, "Setup: no horse");
        horse.setNoAi(true);
        horse.setNoGravity(true);
        var at = helper.absoluteVec(new net.minecraft.world.phys.Vec3(1.5, 2, 1.5));
        horse.moveTo(at.x, at.y, at.z, 0, 0);
        helper.assertTrue(level.addFreshEntity(horse), "Setup: could not add the horse");
        TuskAct4NailGameTests.onFinish(helper, horse::discard);
        helper.assertTrue(!horse.isStanding(), "Setup: the horse already rears");

        var execution = HorseRearing.begin(horse);
        var assault = HorseRearing.begin(horse);
        helper.assertTrue(execution != null && assault != null && horse.isStanding(), "The horse does not rear");
        execution.close();
        execution.close();
        helper.assertTrue(horse.isStanding() && HorseRearing.rearing(horse),
                "One finished rearing let the horse down while another still holds it");
        assault.close();
        helper.assertTrue(!horse.isStanding() && !HorseRearing.rearing(horse), "The last rearing left the horse up");

        horse.setStanding(true);
        var lease = HorseRearing.begin(horse);
        lease.close();
        helper.assertTrue(horse.isStanding(), "A rearing put down a horse that stood before it");
        horse.setStanding(false);
        helper.assertTrue(HorseRearing.begin(null) == null, "A rearing began without a horse");
        helper.succeed();
    }

    private static PlayerTeam team(GameTestHelper helper, TuskFixture shooter, TuskFixture mate) {
        var scoreboard = shooter.level.getScoreboard();
        PlayerTeam team = scoreboard.addPlayerTeam("tusk_ally_" + shooter.owner.getUUID().toString().substring(0, 8));
        team.setAllowFriendlyFire(false);
        scoreboard.addPlayerToTeam(shooter.owner.getScoreboardName(), team);
        scoreboard.addPlayerToTeam(mate.owner.getScoreboardName(), team);
        TuskAct4NailGameTests.onFinish(helper, () -> scoreboard.removePlayerTeam(team));
        return team;
    }

    private static void assertMirror(GameTestHelper helper, net.minecraft.world.entity.LivingEntity stand, boolean on) {
        var slow = stand.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
        boolean mirrored = InfiniteSpinEffect.mirrors(stand) && stand.hasEffect(TuskAddon.INFINITE_SPIN)
                && InfiniteSpinEffect.active(stand) && slow != null && slow.getAmplifier() == 9;
        boolean clear = !InfiniteSpinEffect.mirrors(stand) && !stand.hasEffect(TuskAddon.INFINITE_SPIN)
                && (slow == null || slow.getAmplifier() != 9);
        helper.assertTrue(on ? mirrored : clear, on
                ? "The Stand does not mirror its user's rotation and Slowness X"
                : "The Stand kept the rotation or its Slowness X after it ended");
    }

    private static void unsummon(TuskFixture fixture) {
        var power = fixture.power();
        if (power.isSummoned()) {
            power.getPowerType().forceUnsummon(fixture.owner, power);
        }
    }
}
