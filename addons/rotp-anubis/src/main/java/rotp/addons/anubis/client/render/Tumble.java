package rotp.addons.anubis.client.render;

import net.minecraft.util.Mth;

/**
 * How a sword turns over while it is in the air, so that it comes down just as it will stand or lie there, and how it quivers once it
 * has stuck in the ground. Goes on by one step in each tick of the thing it is in the world. Everything in degrees, as
 * {@link SwordAlone.Attitude} counts them.
 */
final class Tumble {
    /** For a landing: nobody can say when. */
    static final int NEVER = Integer.MAX_VALUE;

    /** Two turns in a second. */
    private static final float TURNS_PER_TICK = 36;
    private static final float TURNS_UNDER_WATER_PER_TICK = 8;
    /** Its middle comes from where it is in the air to where it is on the ground in its last moments. */
    private static final float SETTLES_IN_TICKS = 3;

    private static final float QUIVERS = 5;
    private static final float QUIVER_FADES_TICKS = 3;
    private static final float QUIVER_TO_AND_FRO_TICKS = 2.2F;
    private static final float QUIVER_ENDS_AFTER_TICKS = 10;
    private static final int IN_THE_AIR = -1;

    private float turn;
    private float turnBefore;
    private float perTick = TURNS_PER_TICK;
    private float settled;
    private float settledBefore;
    private int restsForTicks;

    private Tumble(float turn, float settled, int restsForTicks) {
        this.turn = turn;
        this.settled = settled;
        this.restsForTicks = restsForTicks;
        turnBefore = turn;
        settledBefore = settled;
    }

    /** @param quivers whether it has only just stuck in the ground */
    static Tumble atRest(float restsAt, boolean quivers) {
        return new Tumble(restsAt, 1, quivers ? 1 : 1 + (int) QUIVER_ENDS_AFTER_TICKS);
    }

    /** One that has just been let go. */
    static Tumble inTheAir(int landsInTicks, float restsAt) {
        return new Tumble(landsInTicks == NEVER ? 0 : restsAt - TURNS_PER_TICK * landsInTicks, settles(landsInTicks), IN_THE_AIR);
    }

    static Tumble pointFirst(float turn) {
        return new Tumble(turn, 0, IN_THE_AIR);
    }

    boolean isAtRest() {
        return restsForTicks != IN_THE_AIR;
    }

    /** It goes on through the air. @param landsInTicks after this one, or {@link #NEVER} */
    void falls(int landsInTicks, float restsAt) {
        step();
        if (isAtRest()) {
            restsForTicks = IN_THE_AIR;
            // What only sinks by a block does not turn over.
            perTick = landsInTicks == NEVER ? TURNS_PER_TICK : Mth.floor(TURNS_PER_TICK * landsInTicks / 360) * 360F / landsInTicks;
        } else {
            turn += perTick;
        }
        if (landsInTicks != NEVER) {
            float left = Mth.wrapDegrees(restsAt - turn);
            perTick = (left + 360 * Math.round((perTick * landsInTicks - left) / 360)) / landsInTicks;
        }
        settled = settles(landsInTicks);
    }

    /** It flies as somebody has thrown it. */
    void flies(float turnNow) {
        step();
        turn = turnNow;
        settled = 0;
        restsForTicks = IN_THE_AIR;
    }

    /** It sinks or drifts, and rights itself. */
    void sinks(int landsInTicks, float restsAt) {
        step();
        turn += Mth.clamp(Mth.wrapDegrees(restsAt - turn), -TURNS_UNDER_WATER_PER_TICK, TURNS_UNDER_WATER_PER_TICK);
        settled = settles(landsInTicks);
        restsForTicks = IN_THE_AIR;
    }

    void rests(float restsAt) {
        step();
        turn += Mth.wrapDegrees(restsAt - turn);
        settled = 1;
        restsForTicks++;
    }

    private void step() {
        turnBefore = turn;
        settledBefore = settled;
    }

    private static float settles(int landsInTicks) {
        return Math.max(0, 1 - landsInTicks / SETTLES_IN_TICKS);
    }

    float turn(float partialTick) {
        return Mth.lerp(partialTick, turnBefore, turn);
    }

    /** 0 in the air, 1 where it stays. */
    float settled(float partialTick) {
        return Mth.lerp(partialTick, settledBefore, settled);
    }

    /** How far it stands from where it will stand still. */
    float quivers(float partialTick) {
        float since = restsForTicks - 1 + partialTick;
        return since < 0 || since >= QUIVER_ENDS_AFTER_TICKS ? 0
                : QUIVERS * (float) Math.exp(-since / QUIVER_FADES_TICKS) * Mth.sin(Mth.TWO_PI * since / QUIVER_TO_AND_FRO_TICKS);
    }
}
