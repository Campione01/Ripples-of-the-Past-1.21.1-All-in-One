package rotp.addons.ger.client.evolution;

import java.util.HashMap;
import java.util.Map;

import javax.annotation.Nullable;

import org.joml.Matrix4f;

import rotp.addons.ger.evolution.GerEvolutionTimeline;
import rotp.addons.ger.evolution.GerEvolutionTimeline.Outcome;
import net.minecraft.world.phys.Vec3;

/**
 * One user's evolution as this client sees it (DESIGN-ger-evo.md 7.3): the server's tick count at its last sync plus
 * the client ticks since, never more than {@link #MAX_AHEAD} ahead of what the server said, and not counting the ticks
 * the user spends in stopped time. A preview view (the client command) has no server and runs at its own speed.
 */
final class EvolutionView {
    static final int MAX_AHEAD = 12;
    static final int FADE_TICKS = 10;

    final int userId;
    final int sequence;
    final boolean preview;
    private final float previewSpeed;
    private int lastSync;
    private float syncedElapsed;
    private float sinceSync;
    private float prevTime;
    private boolean frozen;
    @Nullable private Outcome outcome;
    private float endedAt = -1.0F;
    private int endAge;

    /** The clip's last frame before the burst, where it holds until the burst (a preview from a later tick included). */
    static final float LAST_POSE_BEFORE_SHATTER = 0.05F;

    /** A preview's own GE entity, bound at its start; a real evolution follows whichever GE the user has out. */
    int boundStandId = -1;

    /** What the last drawn frame left: GE's entity id, the wound and bone poses (camera-relative) and the shell. */
    int standId = -1;
    @Nullable Vec3 cameraAtCapture;
    final Map<String, Matrix4f> bonePoses = new HashMap<>();
    @Nullable Vec3 woundWorld;
    @Nullable ShellSnapshot shell;
    boolean shattered;
    int ticksSinceShatterDue;

    EvolutionView(int userId, int sequence, int elapsed, boolean preview, float previewSpeed) {
        this.userId = userId;
        this.sequence = sequence;
        this.preview = preview;
        this.previewSpeed = previewSpeed;
        this.lastSync = elapsed;
        this.syncedElapsed = elapsed;
        this.prevTime = elapsed;
    }

    /** A sync from the server: the clock restarts from its count when the count changed. */
    void sync(int elapsed) {
        if (elapsed != lastSync) {
            lastSync = elapsed;
            syncedElapsed = elapsed;
            sinceSync = 0.0F;
        }
    }

    /** Ticks since the start at the end of the last client tick. */
    float time() {
        if (ended()) {
            return endedAt;
        }
        float ahead = preview ? sinceSync : Math.min(sinceSync, MAX_AHEAD);
        return Math.min(syncedElapsed + ahead, GerEvolutionTimeline.TOTAL);
    }

    float time(float partialTick) {
        if (ended() || frozen) {
            return time();
        }
        float step = preview ? partialTick * previewSpeed : partialTick;
        return Math.min(time() + step, GerEvolutionTimeline.TOTAL);
    }

    float prevTime() {
        return prevTime;
    }

    /**
     * Whether this view's effects belong on that Stand entity: the user's own GE out now and not being recalled (a
     * replaced or outgoing one never), for a preview only the GE it started on, and only until the burst. An ended view
     * still draws its fade on it.
     */
    boolean shows(int standEntityId, boolean usersCurrentStand) {
        return !shattered && usersCurrentStand && (!preview || standEntityId == boundStandId);
    }

    /** Whether the clip plays on that Stand entity: as {@link #shows}, while the evolution runs. */
    boolean drives(int standEntityId, boolean usersCurrentStand) {
        return !ended() && shows(standEntityId, usersCurrentStand);
    }

    /** The clip's time, never past its last frame before the burst. */
    float clipTime(float partialTick) {
        return Math.min(time(partialTick), GerEvolutionTimeline.SHATTER - LAST_POSE_BEFORE_SHATTER);
    }

    boolean frozen() {
        return frozen;
    }

    /** One client tick; false once nothing is left to show. */
    boolean advance(boolean frozenNow) {
        prevTime = time();
        if (ended()) {
            endAge++;
            return endAge <= FADE_TICKS;
        }
        frozen = frozenNow || preview && previewSpeed == 0.0F;
        if (!frozenNow) {
            sinceSync += preview ? previewSpeed : 1.0F;
        }
        return !preview || time() < GerEvolutionTimeline.TOTAL;
    }

    void end(Outcome outcome) {
        if (!ended()) {
            this.endedAt = time();
            this.outcome = outcome;
        }
    }

    boolean ended() {
        return outcome != null;
    }

    @Nullable
    Outcome outcome() {
        return outcome;
    }

    /** 1 while running; after a failure past the impact the light dies away over {@link #FADE_TICKS}. */
    float fade(float partialTick) {
        if (!ended()) {
            return 1.0F;
        }
        if (outcome == Outcome.COMPLETED || endedAt < GerEvolutionTimeline.IMPACT) {
            return 0.0F;
        }
        return Math.max(0.0F, 1.0F - (endAge + partialTick) / FADE_TICKS);
    }

    /** One of the flash's screen pulses: 1 tick rising, 2 at the peak, 6 dying away. */
    static float flashPulse(float t, int start, float peak) {
        float u = t - start;
        if (u < 0.0F || u >= 9.0F) {
            return 0.0F;
        }
        if (u < 1.0F) {
            return peak * u;
        }
        if (u < 3.0F) {
            return peak;
        }
        return peak * (1.0F - (u - 3.0F) / 6.0F);
    }

    /** Whether the clock passed {@code tick} during the last client tick, recently enough to still show it. */
    boolean crossed(int tick) {
        float now = time();
        return prevTime < tick && now >= tick && now - tick < 4.0F;
    }
}
