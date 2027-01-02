package rotp.addons.ger.gametest;

import rotp.addons.ger.gametest.GerMeleeGameTestScene.Actor;
import rotp.addons.ger.state.GerRtzRewindService;
import rotp.core.api.history.HistorySession;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.stand.ZeroingEvent;
import rotp.core.api.stand.ZeroingStartEvent;

/**
 * The mark and the zero of Return to Zero, pressed as its user presses them, for a sequence that asks at every tick. The
 * chunks are noted at the end of the tick the mark is set in, and the zero happens at the end of the tick of its press.
 */
final class GerRtzUses {
    /** What a test gives the world to change before the zero. */
    static final int GUARD_TICKS = 10;
    /** The lockdown lasts as long as what was undone, 200 ticks at most: after this long there is some to watch. */
    static final int TICKS_TO_A_LASTING_LOCKDOWN = 40;
    /** The press waits for the Stand, and that for its summon. */
    private static final int PATIENCE_TICKS = 40;
    private static final long NOT_YET = -1L;

    private final GerMeleeGameTestScene scene;
    private final Actor actor;
    private long pressedAt = NOT_YET;
    private long litAt = NOT_YET;
    private boolean zeroPressed;
    private boolean over;

    GerRtzUses(GerMeleeGameTestScene scene, Actor actor) {
        this.scene = scene;
        this.actor = actor;
        scene.onClose(() -> GerRtzTimeStatesGameTests.releaseReturnToZero(actor));
    }

    /** Runs at the zero, when it is over and nothing has ticked since. */
    void whenZeroed(Runnable look) {
        scene.listen(ZeroingEvent.class, event -> {
            if (event.getUser() == actor.user() && !event.isAutomatic()) {
                look.run();
            }
        });
    }

    /** Runs at the zero before it changes anything. */
    void beforeZeroed(Runnable look) {
        scene.listen(ZeroingStartEvent.class, event -> {
            if (event.getUser() == actor.user()) {
                look.run();
            }
        });
    }

    /**
     * Sets the mark, if a stop of time has not given one already. True from the tick after its chunks were noted: what
     * happens from then on is since.
     */
    boolean begun() {
        long now = scene.level.getGameTime();
        if (litAt == NOT_YET) {
            if (pressedAt != NOT_YET || !GerRtzRewindService.isRunning(actor.user())) {
                pressOnce(now, true);
            }
            litAt = WorldHistory.sessions(scene.level.getServer()).stream()
                    .filter(session -> session.source().equals(GerRtzRewindService.RETURN_TO_ZERO_SOURCE)
                            && actor.user().getUUID().equals(session.owner()))
                    .mapToLong(HistorySession::markGameTime).findFirst().orElse(NOT_YET);
        }
        return litAt != NOT_YET && now > litAt;
    }

    /** Whether the zero may be pressed by now. */
    boolean mayZero() {
        return hasRunFor(GUARD_TICKS);
    }

    boolean hasRunFor(int ticks) {
        return litAt != NOT_YET && scene.level.getGameTime() - litAt >= ticks;
    }

    /** The zero, as soon as it may be. True from the tick after it, and it must have happened. */
    boolean zeroed() {
        if (!over()) {
            return false;
        }
        scene.helper.assertTrue(GerRtzRewindService.lastRefusalForTests().isEmpty(),
                scene.id + ": Return to Zero did not run: " + GerRtzRewindService.lastRefusalForTests());
        return true;
    }

    /** After a zero that did not happen: the next one is pressed for the same mark. */
    void tryAgain() {
        zeroPressed = false;
        over = false;
    }

    /** As {@link #zeroed()}, whatever came of the press. */
    boolean over() {
        if (over) {
            return true;
        }
        long now = scene.level.getGameTime();
        if (!zeroPressed) {
            if (!begun() || !mayZero()) {
                return false;
            }
            GerRtzTimeStatesGameTests.releaseReturnToZero(actor);
            pressedAt = NOT_YET;
            zeroPressed = true;
        }
        pressOnce(now, false);
        // a zero that did not happen leaves its mark and says why
        over = now > pressedAt && (!GerRtzRewindService.isRunning(actor.user())
                || !GerRtzRewindService.lastRefusalForTests().isEmpty());
        return over;
    }

    private void pressOnce(long now, boolean mark) {
        String use = mark ? "the mark" : "the zero";
        if (pressedAt == NOT_YET) {
            scene.helper.assertTrue(mark ? GerRtzTimeStatesGameTests.pressMark(scene, actor)
                            : GerRtzTimeStatesGameTests.pressReturnToZero(scene, actor),
                    scene.id + ": Return to Zero does not take the press of " + use);
            pressedAt = now;
        }
        scene.helper.assertTrue(now - pressedAt <= PATIENCE_TICKS,
                scene.id + ": nothing came of the press of " + use + ": " + GerRtzRewindService.lastRefusalForTests());
    }
}
