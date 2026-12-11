package rotp.addons.scarymonsters.client;

import javax.annotation.Nullable;

import rotp.core.client.entityanim.RotpAnimDefinition;

/**
 * One dinosaur's clip controller on a client (CONTROLLER-SPEC, R774 ANIM pilot): its speed and climb over the last
 * ticks, walk or run, the walk and run clip time from the distance it travels, the swing whose strike it shows and the
 * clip it fades out of. Plain numbers fed once a client tick, so the art contract drives it without a game.
 */
final class DinosaurMotion {
    static final int SMOOTHING_TICKS = 4;
    /** Ticks it may go unseen and be caught up tick by tick; after a longer gap its speed starts afresh. */
    static final int CATCH_UP_TICKS = 20;

    /** Where it is for its clips: on the ground (wading too), floating in water, or in the air going up or down. */
    enum Place { GROUND, FLOATING, CLIMBING, DESCENDING }

    /** The clip fading out this frame (null: none), its time, and the weight of the clip fading in. */
    record Fade(@Nullable RotpAnimDefinition anim, float seconds, float weight) {
        static final Fade NONE = new Fade(null, 0.0F, 1.0F);
    }

    private final float[] steps = new float[SMOOTHING_TICKS];
    private final float[] rises = new float[SMOOTHING_TICKS];
    private int samples;
    private float speed;
    private float climb;
    private boolean running;
    /** The walk or run clip time where the latest tick started; the tick's increment takes it to where it ended. */
    private float gaitSeconds;
    private float increment;
    private long tick = Long.MIN_VALUE;
    private double x;
    private double y;
    private double z;
    private long swing = -1L;
    @Nullable private RotpAnimDefinition shown;
    private long shownKey;
    private float shownSeconds;
    private float shownRate;
    private float shownAge;
    private boolean shownLoop;
    private boolean shownBlends;
    @Nullable private RotpAnimDefinition outgoing;
    private float outgoingSeconds;
    private float outgoingRate;
    private float outgoingAge;
    private float changedAge;
    private boolean outgoingLoop;

    static Place place(boolean inLevel, boolean onGround, boolean inWater, float climb) {
        if (!inLevel || onGround) return Place.GROUND;
        if (inWater) return Place.FLOATING;
        return climb >= DinosaurPresentation.FLY_DESCENT ? Place.CLIMBING : Place.DESCENDING;
    }

    /**
     * Catches up with the entity's client ticks since it was last seen, from where it got to (blocks); the model is
     * drawn this many model units a block (16 over its scale).
     */
    void follow(long tickCount, double x, double y, double z, float unitsPerBlock, @Nullable DinosaurGaits.Gaits gaits,
            boolean canRun) {
        if (tickCount == tick) return;
        long elapsed = tickCount - tick;
        if (tick != Long.MIN_VALUE && elapsed > 0L && elapsed <= CATCH_UP_TICKS) {
            float step = (float) (Math.hypot(x - this.x, z - this.z) * unitsPerBlock / elapsed);
            float rise = (float) ((y - this.y) / elapsed);
            for (long index = 0; index < elapsed; index++) tick(gaits, canRun, step, rise);
        } else {
            if (gaits != null) gaitSeconds = DinosaurPresentation.wrap(gaitSeconds + increment, loop(gaits).length());
            samples = 0;
            increment = 0.0F;
        }
        tick = tickCount;
        this.x = x;
        this.y = y;
        this.z = z;
    }

    /** One client tick: how far it went sideways (model units) and up (blocks). */
    void tick(@Nullable DinosaurGaits.Gaits gaits, boolean canRun, float step, float rise) {
        steps[samples % SMOOTHING_TICKS] = step;
        rises[samples % SMOOTHING_TICKS] = rise;
        samples++;
        int count = Math.min(samples, SMOOTHING_TICKS);
        float distance = 0.0F;
        float up = 0.0F;
        for (int index = 0; index < count; index++) {
            distance += steps[index];
            up += rises[index];
        }
        speed = distance / count / DinosaurPresentation.TICK_SECONDS;
        climb = up / count;
        if (gaits == null) {
            running = false;
            gaitSeconds = 0.0F;
            increment = 0.0F;
            return;
        }
        DinosaurGaits.Loop from = loop(gaits);
        gaitSeconds = DinosaurPresentation.wrap(gaitSeconds + increment, from.length());
        boolean run = canRun && gaits.run() != null && DinosaurPresentation.runs(running, speed, gaits.runAbove());
        if (run != running) {
            running = run;
            gaitSeconds = DinosaurPresentation.carryPhase(gaitSeconds, from.length(), loop(gaits).length());
        }
        increment = DinosaurPresentation.gaitIncrement(step, loop(gaits));
    }

    private DinosaurGaits.Loop loop(DinosaurGaits.Gaits gaits) {
        return running && gaits.run() != null ? gaits.run() : gaits.walk();
    }

    /** Model units a second, over the last ticks. */
    float speed() {
        return speed;
    }

    /** Blocks a tick, over the last ticks. */
    float climb() {
        return climb;
    }

    boolean running() {
        return running;
    }

    boolean moving(DinosaurGaits.Gaits gaits) {
        return DinosaurPresentation.moving(speed, gaits.walk());
    }

    /** The walk or run clip time this partial tick. */
    float gaitSeconds(DinosaurGaits.Gaits gaits, float partialTick) {
        return DinosaurPresentation.wrap(gaitSeconds + increment * partialTick, loop(gaits).length());
    }

    float gaitLength(DinosaurGaits.Gaits gaits) {
        return loop(gaits).length();
    }

    /** Clip seconds its walk or run plays a second now. */
    float gaitRate() {
        return increment / DinosaurPresentation.TICK_SECONDS;
    }

    long swing() {
        return swing;
    }

    /** The swing it shows now, given the latest one and the length of the shown one's clip. */
    long showSwing(long latest, float shownSeconds) {
        swing = DinosaurPresentation.shownSwing(swing, latest, shownSeconds);
        return swing;
    }

    /**
     * Shows a clip at this age (ticks): on a change from a clip that may fade to one that may (not emerge, not crumble),
     * the old one goes on at its own pace under the new one for 0.15 s.
     */
    Fade show(ScaryDinosaurModel.Shown next, float age) {
        if (shown == null || next.anim() != shown || next.key() != shownKey) {
            outgoing = null;
            if (shown != null && shownBlends && next.blends() && age >= shownAge) {
                outgoing = shown;
                outgoingSeconds = shownSeconds;
                outgoingRate = shownRate;
                outgoingLoop = shownLoop;
                outgoingAge = shownAge;
                changedAge = age;
            }
        }
        shown = next.anim();
        shownKey = next.key();
        shownSeconds = next.seconds();
        shownRate = next.rate();
        shownLoop = next.loop();
        shownBlends = next.blends();
        shownAge = age;
        if (outgoing == null) return Fade.NONE;
        float weight = DinosaurPresentation.fadeWeight(age - changedAge);
        if (weight >= 1.0F) {
            outgoing = null;
            return Fade.NONE;
        }
        float seconds = outgoingSeconds + outgoingRate * (age - outgoingAge) * DinosaurPresentation.TICK_SECONDS;
        float length = outgoing.lengthInSeconds;
        return new Fade(outgoing, outgoingLoop ? DinosaurPresentation.wrap(seconds, length) : Math.min(seconds, length),
                weight);
    }
}
