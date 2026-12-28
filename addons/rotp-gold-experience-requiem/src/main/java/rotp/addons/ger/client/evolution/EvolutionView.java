package rotp.addons.ger.client.evolution;

import javax.annotation.Nullable;

import rotp.addons.ger.evolution.GerEvolutionTimeline;
import rotp.addons.ger.evolution.GerEvolutionTimeline.Outcome;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * One user's evolution as this client sees it (DESIGN-ger-evo.md 7.3): the server's tick count at its last sync plus
 * the client ticks since, never more than {@link #MAX_AHEAD} ahead of what the server said, and not counting the ticks
 * the user spends in stopped time. A preview view (the client command) has no server and runs at its own speed.
 */
final class EvolutionView {
    static final int MAX_AHEAD = 12;
    static final int FADE_TICKS = 10;
    /** So long after an evolution Requiem is on her way to her usual place, and the clip of who was in the air goes on. */
    static final int AFTER_TICKS = GerEvolutionTimeline.REQUIEM_STAYS_TICKS + GerEvolutionTimeline.REQUIEM_GOES_OVER_TICKS;
    private static final float SOLID_FROM = 35.0F;
    private static final float SOLID_AT = 40.0F;
    private static final float AURA_GONE = 60.0F;
    /**
     * Moments of Requiem's own clip, in its ticks: she gets up out of her crouch, stands upright before the user, has turned to
     * the side for the air, lets go of the pose there, and is in her idle.
     */
    private static final float EMERGE_GETS_UP = 74.0F;
    private static final float EMERGE_STANDS = 90.0F;
    private static final float EMERGE_TURNED = 120.0F;
    private static final float EMERGE_LETS_GO = 186.0F;
    private static final float EMERGE_ENDS = 210.0F;
    private static final float TURNS_TICKS = 13.0F;
    private static final float SKIPS_SHARE = 0.35F;
    /** In a repeat the light goes out over its last ticks, before she is summoned. */
    private static final float REPEAT_GOES_OUT_TICKS = 4.0F;
    private static final int REPEAT_BREAKS = repeatTick(GerEvolutionTimeline.SHATTER);

    final int userId;
    final int sequence;
    final boolean preview;
    /** The user has been through it before: it is short, and nobody leaves the ground. */
    final boolean repeat;
    private final float previewSpeed;
    private int lastSync;
    /** In a repeat its own ticks, 0 to REPEAT_TOTAL, not the ones it shows. */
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

    /** What the last drawn frame left: GE's entity id and the wound. */
    int standId = -1;
    @Nullable Vec3 woundWorld;
    boolean shattered;
    int ticksSinceShatterDue;
    /** The user has been taken up: their clip and their body's turn go by it, also a little past the end. */
    boolean risen;
    /** Whom this view has begun with. */
    @Nullable private LivingEntity user;

    EvolutionView(int userId, int sequence, int elapsed, boolean preview, float previewSpeed) {
        this(userId, sequence, elapsed, preview, false, previewSpeed);
    }

    EvolutionView(int userId, int sequence, int elapsed, boolean preview, boolean repeat, float previewSpeed) {
        this.userId = userId;
        this.sequence = sequence;
        this.preview = preview;
        this.repeat = repeat;
        this.previewSpeed = previewSpeed;
        this.lastSync = elapsed;
        this.syncedElapsed = repeat ? repeatTick(elapsed) : elapsed;
        this.prevTime = beat();
    }

    /**
     * The user, null when they are not in that level. A player who comes back from death or another dimension has the entity id
     * of before and is still somebody else: what was left of the picture does not follow them.
     */
    @Nullable
    LivingEntity userIn(Level level) {
        Entity now = level.getEntity(userId);
        if (user == null && now instanceof LivingEntity first) {
            user = first;
        }
        return user == now ? user : null;
    }

    /** A sync from the server: the clock restarts from its count when the count changed. */
    void sync(int elapsed) {
        if (elapsed != lastSync) {
            lastSync = elapsed;
            syncedElapsed = repeat ? repeatTick(elapsed) : elapsed;
            sinceSync = 0.0F;
        }
    }

    private float ticks(float partialTick) {
        float ahead = preview ? sinceSync : Math.min(sinceSync, MAX_AHEAD);
        float step = frozen ? 0.0F : preview ? partialTick * previewSpeed : partialTick;
        return Math.min(syncedElapsed + ahead + step, repeat ? GerEvolutionTimeline.REPEAT_TOTAL : GerEvolutionTimeline.TOTAL);
    }

    /** The tick of the whole evolution that is shown at the end of the last client tick. */
    float time() {
        return time(0.0F);
    }

    float time(float partialTick) {
        if (ended()) {
            return endedAt;
        }
        return repeat ? shownInRepeat(ticks(partialTick)) : ticks(partialTick);
    }

    /** The stab and the cracks of a repeat run through the server's frames; once the shell is off it goes at its own pace. */
    private static float shownInRepeat(float tick) {
        if (tick >= REPEAT_BREAKS) {
            return GerEvolutionTimeline.SHATTER + tick - REPEAT_BREAKS;
        }
        int before = (int) tick;
        float from = GerEvolutionTimeline.repeatFrame(before);
        return from + (GerEvolutionTimeline.repeatFrame(before + 1) - from) * (tick - before);
    }

    /** The tick of a repeat in which the server shows this one of the whole. */
    private static int repeatTick(int frame) {
        int tick = 0;
        while (tick < GerEvolutionTimeline.REPEAT_TOTAL && GerEvolutionTimeline.repeatFrame(tick) < frame) {
            tick++;
        }
        return tick;
    }

    /** The light's share: 1, and in the last ticks of a repeat down to 0. */
    float goesOut(float partialTick) {
        return repeat ? Math.clamp((GerEvolutionTimeline.REPEAT_TOTAL - ticks(partialTick)) / REPEAT_GOES_OUT_TICKS, 0.0F, 1.0F) : 1.0F;
    }

    /** Ticks since a whole evolution came to its end, -1 while it runs, after any other end, and after a repeat. */
    float after(float partialTick) {
        return repeat ? -1.0F : settles(partialTick);
    }

    /** Ticks since Requiem has come out of it, whole or repeated, -1 before and when she has not. */
    private float settles(float partialTick) {
        return outcome == Outcome.COMPLETED ? endAge + (frozen ? 0.0F : partialTick) : -1.0F;
    }

    /**
     * Where Requiem's own clip is at this tick of the picture, in its ticks. A repeat has no time for her to crouch in it: she
     * gets up out of the shell.
     */
    static float emergeTime(float tick, boolean repeat) {
        float since = tick - GerEvolutionTimeline.SHATTER;
        float picture = GerEvolutionTimeline.REPEAT_TOTAL - REPEAT_BREAKS;
        return !repeat ? since : EMERGE_GETS_UP + (EMERGE_STANDS - EMERGE_GETS_UP) * Math.clamp(since / picture, 0.0F, 1.0F);
    }

    /**
     * The same for her who has just been summoned out of a repeat: she stands before the user, turned to them as in the picture,
     * and turns away and into her usual bearing by the time she is at her place. -1 when that is not so.
     */
    float turnsAwayTime(float partialTick) {
        float since = repeat ? settles(partialTick) : -1.0F;
        if (since < 0.0F || since > AFTER_TICKS) {
            return -1.0F;
        }
        if (since < TURNS_TICKS) {
            return EMERGE_STANDS + (EMERGE_TURNED - EMERGE_STANDS) * soft(since / TURNS_TICKS);
        }
        // what lies between, she only sways: past it to the last part, which ends in her idle
        float x = (since - TURNS_TICKS) / (AFTER_TICKS - TURNS_TICKS);
        return x < SKIPS_SHARE ? EMERGE_TURNED + (EMERGE_LETS_GO - EMERGE_TURNED) * soft(x / SKIPS_SHARE)
                : EMERGE_LETS_GO + (EMERGE_ENDS - EMERGE_LETS_GO) * (x - SKIPS_SHARE) / (1.0F - SKIPS_SHARE);
    }

    /**
     * How far the Stand is past its viewer's transparency, 0 to 1: solid from before the first cracks to the end, and back
     * while Requiem goes to her usual place.
     */
    float solid(float partialTick) {
        float after = settles(partialTick);
        return after >= 0.0F ? 1.0F - soft(after / AFTER_TICKS)
                : soft((time(partialTick) - SOLID_FROM) / (SOLID_AT - SOLID_FROM)) * fade(partialTick);
    }

    /** How much of the Stand's own aura there is, 1 to 0: it makes room for the cracks and the mist, and comes back at the end. */
    float aura(float partialTick) {
        float after = settles(partialTick);
        return after >= 0.0F ? soft(after / AFTER_TICKS)
                : 1.0F - soft((time(partialTick) - SOLID_FROM) / (AURA_GONE - SOLID_FROM)) * fade(partialTick);
    }

    private static float soft(float x) {
        float t = Math.clamp(x, 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }

    /** The clock of the sounds: in a repeat the server's own frames. */
    private float beat() {
        return repeat && !ended() ? GerEvolutionTimeline.repeatFrame((int) ticks(0.0F)) : time();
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
        prevTime = beat();
        if (ended()) {
            boolean goesOn = settles(0.0F) >= 0.0F;
            frozen = frozenNow && goesOn;
            if (!frozen) {
                endAge++;
            }
            return endAge <= (goesOn ? AFTER_TICKS : FADE_TICKS);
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

    /** Whether the clock passed {@code tick} during the last client tick, recently enough to still show it. */
    boolean crossed(int tick) {
        float now = beat();
        return prevTime < tick && now >= tick && now - tick < 4.0F;
    }
}
