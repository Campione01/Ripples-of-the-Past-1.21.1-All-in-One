package rotp.addons.ger.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Actor;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.ObservedCow;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Sequence;
import rotp.addons.ger.state.GerRtzRewindService;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.ability.condition.AvailableAbilities.AbilityConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.subsystems.timestop.TimeStopState;

/** The mark a holder of Requiem gets by itself as somebody near stops time. */
@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerRtzAutomaticMarkGameTests {
    private static final short TIME_STOP_KEY = 8771;
    private static final int CHUNK = 16;
    /** The charge of The World's stop, its summon and some air. */
    private static final int PATIENCE_TICKS = 120;

    private GerRtzAutomaticMarkGameTests() {}

    private abstract static class Stopped extends Sequence {
        Actor holder;
        Actor stopper;
        private int pressedAt;
        private boolean stopped;

        Stopped(GameTestHelper helper, String id) {
            super(helper, "rtz/automatic-" + id, 400);
        }

        abstract void prepare();

        /** Called at every tick from the one after time has stopped. */
        abstract boolean stopped(int ticks);

        TimeStopState stops() {
            return scene.level.getData(ModDataAttachmentTypes.TIME_STOP.get());
        }

        boolean stopRuns() {
            return stops().getInstance(stopper.user().getId()).isPresent();
        }

        Actor theWorld(Vec3 at) {
            Actor user = scene.standUser(at, 0, ModStands.THE_WORLD.get(), true);
            scene.onClose(() -> {
                AbilityInput.keyRelease(TIME_STOP_KEY, user.user());
                stops().removeInstance(user.user().getId());
            });
            return user;
        }

        void requireMark(Actor of, boolean stands, String why) {
            helper.assertTrue(GerRtzRewindService.isRunning(of.user()) == stands
                            && (GoldExperienceRequiemAddon.playerState(of.user()).returnToZeroSetAt() > 0L) == stands,
                    scene.id + ": " + why + "; a mark stands: " + GerRtzRewindService.isRunning(of.user()));
        }

        private int stoppedAt;

        @Override
        final boolean step() {
            if (stopper == null) {
                prepare();
                return false;
            }
            if (!stopped) {
                if (pressedAt == 0) {
                    requireMark(holder, false, "before the stop there must be none");
                    AbilityConditionCheck key = scene.resolve(stopper, "time_stop");
                    scene.premise(key != null && AbilityInput.withConditionCheck(key, stopper.user(), InputMethod.HOLD),
                            "the stopper's key is taken: " + (key == null ? null : key.conditionCheck));
                    AbilityInput.keyPress(TIME_STOP_KEY, key.ability, stopper.user(), null, InputMethod.HOLD, 0,
                            BufferingState.clickCanBuffer(), key.ability.getAbilityId());
                    pressedAt = tick;
                }
                helper.assertTrue(tick - pressedAt < PATIENCE_TICKS, scene.id + ": time did not stop");
                stopped = stopRuns();
                stoppedAt = tick;
                return false;
            }
            return stopped(tick - stoppedAt);
        }
    }

    /**
     * The World's user stops time with their key; the holder beside them, whose Requiem is away, is frozen and has a mark
     * of that moment. Their press goes back to it and ends the stop, though that ran already as the core took its sample.
     */
    @GameTest(template = "empty", timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 450, batch = "ger_rtz_automatic_other")
    public static void aHolderFrozenByAnotherGoesBackToTheMomentOfTheStop(GameTestHelper helper) {
        new Stopped(helper, "other") {
            private ObservedCow cow;
            private Vec3 markedCow;
            private boolean pressed;
            private float stamina;

            @Override
            void prepare() {
                holder = scene.listedActor();
                holder.type().forceUnsummon(holder.user(), holder.power());
                stopper = theWorld(scene.origin.add(3, 0, 0));
                cow = scene.cow(scene.origin.add(0, 0, 4));
                markedCow = cow.position();
                stamina = holder.power().getStamina();
            }

            @Override
            boolean stopped(int ticks) {
                if (ticks == 1) {
                    scene.premise(stops().shouldFreeze(holder.user()), "the stop holds the holder");
                    requireMark(holder, true, "as time is stopped beside them the holder has a mark");
                    helper.assertTrue(holder.power().getStamina() >= stamina,
                            scene.id + ": the automatic mark took " + (stamina - holder.power().getStamina()) + " stamina");
                    cow.teleportTo(markedCow.x + 2, markedCow.y, markedCow.z);
                    // after the holder, so that it is their enemy at the press
                    cow.setTarget(holder.user());
                    return false;
                }
                if (ticks < 12) {
                    return false;
                }
                if (!pressed) {
                    pressed = true;
                    helper.assertTrue(GerRtzTimeStatesGameTests.pressReturnToZero(scene, holder),
                            scene.id + ": the frozen holder's press is refused");
                    return false;
                }
                if (GerRtzRewindService.isRunning(holder.user())) {
                    helper.assertTrue(ticks < 60, scene.id + ": the zero does not come: "
                            + GerRtzRewindService.lastRefusalForTests());
                    return false;
                }
                helper.assertTrue(GerRtzRewindService.hasActivePresentation(holder.user()) && !stopRuns(),
                        scene.id + ": the zero did not happen or left the stop running: " + stopRuns() + ", "
                                + GerRtzRewindService.lastRefusalForTests());
                return true;
            }
        }.start();
    }

    /** Not whoever is farther than eight chunks; and a mark one has set stays the one it is. */
    @GameTest(template = "empty", timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 450, batch = "ger_rtz_automatic_whom")
    public static void anAutomaticMarkIsForHoldersNearWithoutOne(GameTestHelper helper) {
        new Stopped(helper, "whom") {
            private final Vec3 atTheEdge = scene.origin.add(8 * CHUNK, 0, 0);
            private final Vec3 beyond = scene.origin.add(9 * CHUNK, 0, 0);
            private Actor marked;
            private Actor far;
            private long setAt;
            {
                scene.force(atTheEdge);
                scene.force(beyond);
            }

            @Override
            void prepare() {
                stopper = theWorld(scene.origin);
                holder = scene.listedActor(atTheEdge);
                far = scene.listedActor(beyond);
                marked = scene.listedActor(scene.origin.add(3, 0, 0));
                scene.premise(GerRtzTimeStatesGameTests.pressMark(scene, marked), "one holder sets a mark");
            }

            @Override
            boolean stopped(int ticks) {
                requireMark(holder, true, "a holder eight chunks from the stopper has a mark");
                requireMark(far, false, "a holder nine chunks from the stopper has none");
                requireMark(marked, true, "the mark set before stands");
                long stoodSince = GoldExperienceRequiemAddon.playerState(marked.user()).returnToZeroSetAt();
                long automatic = GoldExperienceRequiemAddon.playerState(holder.user()).returnToZeroSetAt();
                helper.assertTrue(stoodSince < automatic,
                        scene.id + ": the mark set before is of " + stoodSince + ", the automatic one of " + automatic);
                return true;
            }
        }.start();
    }

    /** The owner, 2026-12-29: as upstream, without an exception. Whoever stops time themselves gets one, and Over Heaven's absolute stop gives one. */
    @GameTest(template = "empty", timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 100, batch = "ger_rtz_automatic_all")
    public static void oneselfAndAnAbsoluteStopGiveAMarkToo(GameTestHelper helper) {
        new Sequence(helper, "rtz/automatic-all", 60) {
            private Actor holder;
            private Actor other;

            @Override
            boolean step() {
                if (holder == null) {
                    holder = scene.listedActor();
                    other = scene.standUser(scene.origin.add(3, 0, 0), 0, ModStands.THE_WORLD.get(), true);
                    return false;
                }
                TimeStopState stops = scene.level.getData(ModDataAttachmentTypes.TIME_STOP.get());
                scene.onClose(() -> {
                    stops.removeInstance(holder.user().getId());
                    stops.endAbsoluteStopForDepartingOwner(other.user());
                });
                int own = holder.user().getId();
                scene.premise(stops.tryPutInstance(new TimeStopState.Instance(own, 100, 100, holder.user().chunkPosition(),
                        2, own, "ger_rtz_automatic")), "the holder stops time");
                helper.assertTrue(GerRtzRewindService.isRunning(holder.user()),
                        scene.id + ": whoever stops time themselves got no mark for it");
                stops.removeInstance(own);
                GerRtzRewindService.dropMarksMeeting(scene.level, holder.user().getBoundingBox(), id -> false);
                scene.premise(!GerRtzRewindService.isRunning(holder.user()), "the first mark is gone");
                int id = other.user().getId();
                scene.premise(stops.tryPutInstance(new TimeStopState.Instance(id, 100, 100, holder.user().chunkPosition(),
                        2, id, "ger_rtz_automatic").withAbsolute(true)), "an absolute stop begins");
                helper.assertTrue(GerRtzRewindService.isRunning(holder.user()),
                        scene.id + ": an absolute stop beside the holder gave no mark");
                return true;
            }
        }.start();
    }
}
