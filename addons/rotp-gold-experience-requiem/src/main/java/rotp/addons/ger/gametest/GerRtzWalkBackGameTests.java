package rotp.addons.ger.gametest;

import java.util.List;
import java.util.UUID;

import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Actor;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Client;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.ObservedCow;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Sequence;
import rotp.addons.ger.network.GerRtzPayloads.GhostPose;
import rotp.addons.ger.network.GerRtzPayloads.GhostTrail;
import rotp.addons.ger.network.GerRtzPayloads.StartPayload;
import rotp.addons.ger.state.GerLivingState;
import rotp.addons.ger.state.GerRtzRewindService;

/** How the opponents of a zero go back along the way they came. */
@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerRtzWalkBackGameTests {
    private static final double STEP_BLOCKS = 0.5D;

    private GerRtzWalkBackGameTests() {}

    private static Husk husk(GerMeleeGameTestScene scene, Vec3 position) {
        Husk husk = EntityType.HUSK.create(scene.level);
        husk.setNoAi(true);
        husk.setPersistenceRequired();
        return scene.add(husk, position);
    }

    private static StartPayload showSentTo(Actor viewer) {
        return viewer.received().stream()
                .filter(StartPayload.class::isInstance).map(StartPayload.class::cast)
                .reduce((earlier, later) -> later).orElse(null);
    }

    private static List<GhostPose> wayOf(StartPayload show, Entity being) {
        return show.trails().stream().filter(trail -> trail.entityId() == being.getId())
                .map(GhostTrail::poses).findFirst().orElse(List.of());
    }

    private static boolean near(Vec3 place, Vec3 other) {
        return place.distanceTo(other) < 0.01D;
    }

    /**
     * A husk and another player walk eight blocks away from where they stood at the mark, a friendly cow beside them. Then the
     * zero, and from the next tick on what the test looks at.
     */
    private abstract static class Led extends Sequence {
        static final double WAY_BLOCKS = 8.0D;
        /** Far from both ends of the way. */
        static final int MIDDLE_TICKS = 20;
        private static final int STEPS = 40;
        private static final float YAW_ON_THE_WAY = 90.0F;
        Actor owner;
        ObservedCow friend;
        Client other;
        Vec3 huskMark;
        Vec3 otherMark;
        private Husk husk;
        private GerRtzUses uses;
        private int steps;
        private int ticks;
        private double huskAtTheZero = Double.NaN;

        Led(GameTestHelper helper, String id) {
            super(helper, "rtz/led-" + id, 300);
        }

        /** @return true once every check has passed */
        abstract boolean led(int ticks);

        Husk huskNow() {
            return (Husk) scene.bodyOf(husk);
        }

        ServerPlayer otherNow() {
            return scene.bodyOf(other);
        }

        boolean showRuns() {
            return GerRtzRewindService.hasActivePresentation(owner.user());
        }

        void requireAtTheirGoalAndFree(LivingEntity body, Vec3 goal, String when) {
            helper.assertTrue(near(body.position(), goal) && !state(body).returnToZeroDisabled(),
                    scene.id + ": " + when + " " + body + " is " + body.position().distanceTo(goal)
                            + " blocks from where it stood at the mark, held " + state(body).returnToZeroDisabled());
        }

        @Override
        final boolean step() {
            if (owner == null) {
                owner = scene.listedActor();
                uses = new GerRtzUses(scene, owner);
                uses.whenZeroed(() -> huskAtTheZero = huskNow().position().distanceTo(huskMark));
                huskMark = scene.origin.add(-3, 0, 0);
                otherMark = scene.origin.add(3, 0, 0);
                husk = husk(scene, huskMark);
                friend = scene.cow(scene.origin.add(-2, 0, 0));
                other = scene.listedClient(otherMark);
                return false;
            }
            if (!uses.begun()) {
                return false;
            }
            if (steps < STEPS) {
                steps++;
                double gone = WAY_BLOCKS * steps / STEPS;
                husk.teleportTo(huskMark.x, huskMark.y, huskMark.z + gone);
                husk.setYRot(YAW_ON_THE_WAY);
                otherNow().teleportTo(otherMark.x, otherMark.y, otherMark.z + gone);
                return false;
            }
            if (!uses.zeroed()) {
                return false;
            }
            if (ticks == 0) {
                helper.assertTrue(huskAtTheZero < 0.01D,
                        scene.id + ": whoever hears of the zero finds the husk " + huskAtTheZero + " blocks from its goal");
            }
            return led(++ticks);
        }
    }

    private static GerLivingState state(LivingEntity body) {
        return GoldExperienceRequiemAddon.livingState(body);
    }

    /** The enemy and the player go back along their way, the friend beside them does as it likes. */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 350, batch = "ger_rtz_led_whole")
    public static void opponentsAreLedBackAndFriendsStayFree(GameTestHelper helper) {
        new Led(helper, "whole") {
            private double huskLeft = WAY_BLOCKS + 0.01D;
            private double otherLeft = WAY_BLOCKS + 0.01D;
            private Vec3 friendAt;

            @Override
            boolean led(int ticks) {
                Husk husk = huskNow();
                ServerPlayer player = otherNow();
                double huskNext = husk.position().distanceTo(huskMark);
                double otherNext = player.position().distanceTo(otherMark);
                helper.assertTrue(huskNext <= huskLeft + 0.001D && otherNext <= otherLeft + 0.001D
                                && huskLeft - huskNext < 1.0D && otherLeft - otherNext < 1.0D,
                        scene.id + ": " + ticks + " ticks after the zero the husk is " + huskNext + " blocks from its goal after "
                                + huskLeft + ", the player " + otherNext + " after " + otherLeft);
                huskLeft = huskNext;
                otherLeft = otherNext;
                if (!showRuns()) {
                    helper.assertTrue(ticks > 2 * MIDDLE_TICKS, scene.id + ": the show was over after " + ticks + " ticks");
                    requireAtTheirGoalAndFree(husk, huskMark, "after the show");
                    requireAtTheirGoalAndFree(player, otherMark, "after the show");
                    helper.assertTrue(Math.abs(husk.getYRot() - 180.0F) % 360.0F < 1.0F && !husk.noPhysics,
                            scene.id + ": the husk faces " + husk.getYRot() + " and goes through walls: " + husk.noPhysics);
                    return true;
                }
                helper.assertTrue(!state(friend).returnToZeroDisabled()
                                && (friendAt == null || near(friend.position(), friendAt)),
                        scene.id + ": the friendly cow went to " + friendAt + " and is at " + friend.position());
                friendAt = friend.position().add(0.05D, 0.0D, 0.0D);
                friend.teleportTo(friendAt.x, friendAt.y, friendAt.z);
                if (ticks == MIDDLE_TICKS) {
                    helper.assertTrue(huskNext > 2.0D && huskNext < WAY_BLOCKS - 2.0D
                                    && otherNext > 2.0D && otherNext < WAY_BLOCKS - 2.0D
                                    && Math.abs(husk.getYRot() - Led.YAW_ON_THE_WAY) < 2.0F
                                    && state(husk).returnToZeroDisabled() && state(player).returnToZeroDisabled(),
                            scene.id + ": in the middle the husk is " + huskNext + " blocks from its goal, facing "
                                    + husk.getYRot() + ", the player " + otherNext);
                    requireOnlyBlowsHurt(husk);
                }
                return false;
            }

            private void requireOnlyBlowsHurt(Husk husk) {
                float health = husk.getHealth();
                husk.invulnerableTime = 0;
                husk.hurt(scene.level.damageSources().inWall(), 1);
                husk.igniteForSeconds(15);
                husk.hurt(scene.level.damageSources().lava(), 4);
                helper.assertTrue(husk.getHealth() == health && !husk.isOnFire(),
                        scene.id + ": a wall and lava on the way took " + (health - husk.getHealth())
                                + " health, on fire " + husk.isOnFire());
                husk.invulnerableTime = 0;
                husk.hurt(scene.level.damageSources().playerAttack(owner.user()), 1);
                helper.assertTrue(husk.getHealth() < health, scene.id + ": a blow on whoever is led back does nothing");
            }
        }.start();
    }

    /**
     * Pressed again in the middle, the show ends and everybody is where they stood at the mark. Pressed twice in haste it goes
     * on, and nothing is taken.
     */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 350, batch = "ger_rtz_led_second_press")
    public static void aSecondPressInTheMiddlePutsEverybodyAtTheirGoal(GameTestHelper helper) {
        new Led(helper, "second-press") {
            private static final int HASTE_TICKS = 5;
            private float stamina;

            @Override
            boolean led(int ticks) {
                if (ticks == HASTE_TICKS) {
                    stamina = owner.power().getStamina();
                    GerRtzTimeStatesGameTests.releaseReturnToZero(owner);
                    helper.assertTrue(GerRtzTimeStatesGameTests.pressReturnToZero(scene, owner) && showRuns(),
                            scene.id + ": a second press in haste ends the show");
                }
                if (ticks == HASTE_TICKS + 2) {
                    helper.assertTrue(showRuns() && state(huskNow()).returnToZeroDisabled() && owner.power().getStamina() >= stamina
                                    && huskNow().position().distanceTo(huskMark) > 2.0D,
                            scene.id + ": after a second press in haste the show runs: " + showRuns() + ", the husk is "
                                    + huskNow().position().distanceTo(huskMark) + " blocks from its goal, stamina "
                                    + owner.power().getStamina() + " of " + stamina);
                }
                if (ticks < MIDDLE_TICKS) {
                    return false;
                }
                scene.premise(showRuns() && huskNow().position().distanceTo(huskMark) > 2.0D, "the husk is on its way");
                GerRtzTimeStatesGameTests.releaseReturnToZero(owner);
                helper.assertTrue(GerRtzTimeStatesGameTests.pressReturnToZero(scene, owner) && !showRuns(),
                        scene.id + ": the second press does not end the show");
                requireAtTheirGoalAndFree(huskNow(), huskMark, "after the second press");
                requireAtTheirGoalAndFree(otherNow(), otherMark, "after the second press");
                return true;
            }
        }.start();
    }

    /** Whoever logs out in the middle, and whatever is saved then (its chunk goes, the server falls), comes back at the goal. */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 350, batch = "ger_rtz_led_logout")
    public static void whoeverIsSavedInTheMiddleComesBackAtTheirGoal(GameTestHelper helper) {
        new Led(helper, "logout") {
            private Husk loaded;

            @Override
            boolean led(int ticks) {
                if (ticks < MIDDLE_TICKS) {
                    return false;
                }
                if (loaded == null) {
                    scene.premise(huskNow().position().distanceTo(huskMark) > 2.0D
                            && otherNow().position().distanceTo(otherMark) > 2.0D, "both are on their way");
                    Client leaving = new Client(otherNow(), other.received());
                    scene.clients.remove(other);
                    scene.logOut(leaving);
                    scene.returnToServer(leaving);
                    requireAtTheirGoalAndFree(otherNow(), otherMark, "back from a logout");
                    CompoundTag saved = huskNow().saveWithoutId(new CompoundTag());
                    loaded = EntityType.HUSK.create(scene.level);
                    loaded.load(saved);
                    loaded.setUUID(UUID.randomUUID());
                    scene.owned.add(loaded);
                    scene.premise(scene.level.addFreshEntity(loaded), "the saved husk is loaded");
                    return false;
                }
                requireAtTheirGoalAndFree(loaded, huskMark, "loaded again");
                return true;
            }
        }.start();
    }

    /** A mark of a few seconds: the whole way of each opponent, from where they stand to where they stood. */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 200, batch = "ger_rtz_walk_whole")
    public static void theWaysBackOfAYoungMarkAreWholeAndOnlyTheOpponents(GameTestHelper helper) {
        new Sequence(helper, "rtz/walk-whole", 150) {
            private static final int STEPS = 12;
            private Actor owner;
            private GerRtzUses uses;
            private Husk walker;
            private Husk stander;
            private ObservedCow friend;
            private Client other;
            private Vec3 walkerMark;
            private Vec3 otherMark;
            private Vec3 walkerPressed;
            private int steps;

            @Override
            boolean step() {
                if (owner == null) {
                    owner = scene.listedActor();
                    uses = new GerRtzUses(scene, owner);
                    uses.beforeZeroed(() -> walkerPressed = walker.position());
                    walkerMark = scene.origin.add(-3, 0, -3);
                    otherMark = scene.origin.add(4, 0, -3);
                    walker = husk(scene, walkerMark);
                    stander = husk(scene, scene.origin.add(-5, 0, 0));
                    friend = scene.cow(scene.origin.add(2, 0, 2));
                    other = scene.listedClient(otherMark);
                    return false;
                }
                if (!uses.begun()) {
                    return false;
                }
                if (steps < STEPS) {
                    steps++;
                    walker.teleportTo(walkerMark.x, walkerMark.y, walkerMark.z + steps * STEP_BLOCKS);
                    other.player().teleportTo(otherMark.x, otherMark.y, otherMark.z + steps * STEP_BLOCKS);
                    friend.teleportTo(friend.getX() + 0.1D, friend.getY(), friend.getZ());
                    return false;
                }
                if (!uses.zeroed()) {
                    return false;
                }
                StartPayload show = showSentTo(owner);
                helper.assertTrue(show != null, scene.id + ": the user was sent no show");
                Entity walkerNow = scene.bodyOf(walker);
                List<GhostPose> way = wayOf(show, walkerNow);
                scene.log("walkTicks=" + show.walkTicks() + " way=" + way.stream().map(pose -> pose.position().z).toList());
                helper.assertTrue(way.size() > STEPS / 2
                                && near(way.getFirst().position(), walkerPressed)
                                && near(way.getLast().position(), walkerMark),
                        scene.id + ": the way of the husk that walked is " + way + ", from " + walkerPressed + " to " + walkerMark);
                for (int index = 1; index < way.size(); index++) {
                    double step = way.get(index - 1).position().z - way.get(index).position().z;
                    helper.assertTrue(step > -0.01D && step <= 2 * STEP_BLOCKS + 0.01D,
                            scene.id + ": step " + index + " of the way back is " + step + " blocks long");
                }
                helper.assertTrue(wayOf(show, scene.bodyOf(other)).size() > STEPS / 2,
                        scene.id + ": the other player has no way back: " + wayOf(show, scene.bodyOf(other)));
                helper.assertTrue(wayOf(show, scene.bodyOf(stander)).size() == 1,
                        scene.id + ": the husk that stood still walks: " + wayOf(show, scene.bodyOf(stander)));
                helper.assertTrue(wayOf(show, friend).isEmpty(),
                        scene.id + ": the friendly cow is led back: " + wayOf(show, friend));
                helper.assertTrue(show.walkTicks() >= STEPS && show.walkTicks() <= 100,
                        scene.id + ": the way back lasts " + show.walkTicks() + " ticks");
                RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), scene.level.registryAccess());
                StartPayload.STREAM_CODEC.encode(buffer, show);
                List<GhostPose> received = wayOf(StartPayload.STREAM_CODEC.decode(buffer), walkerNow);
                helper.assertTrue(received.size() == way.size()
                                && near(received.getFirst().position(), way.getFirst().position())
                                && near(received.getLast().position(), way.getLast().position())
                                && Math.abs(received.getLast().yRot() - way.getLast().yRot()) % 360.0F <= 1.5F,
                        scene.id + ": a client reads another way than was sent: " + received);
                return true;
            }
        }.start();
    }

    /** Past 200 ticks what the way comes back to is left out, and all of it takes 200 ticks. */
    @GameTest(template = "empty",
            timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 400, batch = "ger_rtz_walk_loops")
    public static void theWayBackOfAnOlderMarkLeavesOutItsLoops(GameTestHelper helper) {
        new Sequence(helper, "rtz/walk-loops", 350) {
            private static final int LOOP_STEPS = 12;
            private static final int LAST_STEPS = 10;
            private Actor owner;
            private GerRtzUses uses;
            private Husk walker;
            private Vec3 mark;
            private int steps;

            @Override
            boolean step() {
                if (owner == null) {
                    owner = scene.listedActor();
                    uses = new GerRtzUses(scene, owner);
                    mark = scene.origin.add(-3, 0, 0);
                    walker = husk(scene, mark);
                    return false;
                }
                if (!uses.begun()) {
                    return false;
                }
                // six blocks out and back again, then five to the other side
                if (steps < 2 * LOOP_STEPS + LAST_STEPS) {
                    steps++;
                    int out = steps <= LOOP_STEPS ? steps : 2 * LOOP_STEPS - steps;
                    walker.teleportTo(mark.x, mark.y, mark.z + out * STEP_BLOCKS);
                    return false;
                }
                if (!uses.hasRunFor(210) || !uses.zeroed()) {
                    return false;
                }
                StartPayload show = showSentTo(owner);
                helper.assertTrue(show != null, scene.id + ": the user was sent no show");
                List<GhostPose> way = wayOf(show, scene.bodyOf(walker));
                scene.log("walkTicks=" + show.walkTicks() + " way=" + way.stream().map(pose -> pose.position().z - mark.z).toList());
                helper.assertTrue(show.walkTicks() == 200,
                        scene.id + ": an older way back lasts " + show.walkTicks() + " ticks, not 200");
                helper.assertTrue(way.size() > 1
                                && near(way.getFirst().position(), mark.add(0, 0, -LAST_STEPS * STEP_BLOCKS))
                                && near(way.getLast().position(), mark),
                        scene.id + ": the way back is " + way);
                helper.assertTrue(way.stream().allMatch(pose -> pose.position().z < mark.z + 0.01D),
                        scene.id + ": the way back still goes round the loop: " + way);
                helper.assertTrue(way.size() == LAST_STEPS + 1,
                        scene.id + ": five blocks of way are " + way.size() + " places, not one every half block: " + way);
                for (int index = 1; index < way.size(); index++) {
                    double step = way.get(index - 1).position().distanceTo(way.get(index).position());
                    helper.assertTrue(Math.abs(step - STEP_BLOCKS) < 0.02D,
                            scene.id + ": step " + index + " of the way back is " + step + " blocks long");
                }
                return true;
            }
        }.start();
    }
}
