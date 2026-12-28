package rotp.addons.twoh.selfoverwrite;

/**
 * Everything the picture needs at one instant of an act, a pure function of time ({@link SelfOverwriteRun#at}).
 *
 * @param ticks      since the start, with the partial tick
 * @param clipTicks  the time to read the clips at: the running time, held (the hand) or led back to 0 (the Stand) once
 *                   the act was broken off
 * @param pose       0 to 1: how much of the user's clip lies over Minecraft's own pose
 * @param light      0 to 1: the light's strength
 * @param fade       0 to 1: what is left of an act that was broken off, 1 while it runs
 * @param sinceWrite ticks since the write; negative before it, and for good in an act that was broken off
 * @param over       nothing is left to draw
 */
public record SelfOverwriteMoment(float ticks, float clipTicks, float pose, float light, float fade, float sinceWrite,
                                  boolean over) {
    /** The dust thrown out at the write lives this long at most: the last thing to go. */
    public static final int DUST_TICKS = 18;
    /** Hand, Stand and light of an act that was broken off let go within this time. */
    public static final int BREAK_TICKS = 5;

    private static final float RAISE_BLEND_TICKS = 4.0F;
    private static final float RELEASE_HOLD_TICKS = 3.0F;
    private static final float RELEASE_BLEND_TICKS = 5.0F;
    private static final float LIGHT_START_TICK = 2.0F;
    private static final float LIGHT_SWELL_TICKS = 5.0F;
    private static final float LIGHT_END_TICKS = 3.0F;
    private static final float FLARE_RISE_TICKS = 0.5F;

    static SelfOverwriteMoment running(SelfOverwriteAct act, SelfOverwriteKind kind, float ticks) {
        return new SelfOverwriteMoment(ticks, Math.min(Math.max(ticks, 0.0F), act.lengthTicks()),
                kind == SelfOverwriteKind.CHEST ? poseAt(act, ticks) : 0.0F, lightAt(act, ticks), 1.0F,
                ticks - act.chargeTicks(), ticks >= act.chargeTicks() + DUST_TICKS);
    }

    static SelfOverwriteMoment brokenOff(SelfOverwriteAct act, SelfOverwriteKind kind, float ticks, float brokenAt) {
        float fade = 1.0F - smooth((ticks - brokenAt) / BREAK_TICKS);
        float held = Math.min(brokenAt, act.lengthTicks());
        return new SelfOverwriteMoment(ticks, kind == SelfOverwriteKind.BLOW ? held * fade : held,
                kind == SelfOverwriteKind.CHEST ? poseAt(act, brokenAt) * fade : 0.0F, lightAt(act, brokenAt) * fade, fade,
                Math.min(brokenAt - act.chargeTicks(), -1.0F), ticks - brokenAt >= BREAK_TICKS);
    }

    static float poseAt(SelfOverwriteAct act, float ticks) {
        if (ticks < 0.0F || ticks >= act.lengthTicks()) {
            return 0.0F;
        }
        return Math.min(smooth(ticks / RAISE_BLEND_TICKS),
                1.0F - smooth((ticks - act.chargeTicks() - RELEASE_HOLD_TICKS) / RELEASE_BLEND_TICKS));
    }

    /** Wells up over the charge, swells once more just before the write and is gone soon after it. */
    static float lightAt(SelfOverwriteAct act, float ticks) {
        int write = act.chargeTicks();
        if (ticks < LIGHT_START_TICK || ticks >= write + LIGHT_END_TICKS) {
            return 0.0F;
        }
        if (ticks > write) {
            return 1.0F - smooth((ticks - write) / LIGHT_END_TICKS);
        }
        float x = (ticks - LIGHT_START_TICK) / (write - LIGHT_START_TICK);
        return 0.14F * smooth(x * 4.0F) + 0.56F * (float) Math.pow(x, 1.4)
                + 0.30F * smooth((ticks - write + LIGHT_SWELL_TICKS) / LIGHT_SWELL_TICKS);
    }

    /** 0 to 1: the light brightens this once, at the write, and falls again before it is gone. */
    public float flare() {
        return Math.min(smooth(sinceWrite / FLARE_RISE_TICKS),
                1.0F - smooth((sinceWrite - FLARE_RISE_TICKS) / (LIGHT_END_TICKS - FLARE_RISE_TICKS)));
    }

    /** 0 below 0, 1 above 1, a smoothstep between. */
    public static float smooth(float x) {
        float k = Math.min(Math.max(x, 0.0F), 1.0F);
        return k * k * (3.0F - 2.0F * k);
    }
}
