package rotp.addons.twoh.client.realm;

/**
 * The realm's clock for its effects, in ticks, as REALM-FX.md section 4 and 5 set it. Pure: every effect reads its
 * progress here, so the timings the backend matches live in one place.
 */
public final class HeavenRealmTimeline {
    /** Heaven Summon's lead-in: the server moves everyone on this tick. */
    public static final int LEAD_IN_TICKS = 26;
    /** The sweep reaches the cast's pull radius here, and the pulled players' screens start to whiten. */
    public static final int SWEEP_TICKS = 20;
    /** Both announced endings: gather, release on tick 28, move on tick 42. */
    public static final int END_TICKS = 42;
    public static final int RELEASE_TICK = 28;
    /** The early ending's dome reaches this far past the arena's edge 12 ticks after the release (50 for 45). */
    public static final float DOME_MARGIN = 5.0F;
    public static final int DOME_TICKS = 12;
    /** A viewer turns white this many ticks after the dome passed him. */
    public static final int DOME_WHITE_TICKS = 5;
    public static final int ARRIVAL_FADE_TICKS = 20;
    public static final int RETURN_FADE_TICKS = 15;
    public static final int RETURN_FADE_TICKS_SHADERS = 24;
    public static final int OVERTIME_FADE_TICKS = 40;
    public static final int DRAIN_PERIOD_TICKS = 20;
    public static final int CANCEL_TICKS = 5;

    private HeavenRealmTimeline() {}

    public static float clamp01(float x) {
        return x < 0.0F ? 0.0F : Math.min(x, 1.0F);
    }

    public static float smooth(float x) {
        float t = clamp01(x);
        return t * t * (3.0F - 2.0F * t);
    }

    private static float easeOutCubic(float x) {
        float t = 1.0F - clamp01(x);
        return 1.0F - t * t * t;
    }

    /** The share of the 45 s still left, 1 at the arrival and 0 when the overtime starts. */
    public static float clockRemaining(float elapsedTicks, int nominalTicks) {
        return nominalTicks <= 0 ? 0.0F : clamp01(1.0F - elapsedTicks / nominalTicks);
    }

    /**
     * The crimson warning, from the server's OVERTIME phase only (a realm that ends at 45 s never turns crimson): 0 before
     * it, easing to 1 over two seconds after. {@code ticksSinceOvertime} is negative while there is none.
     */
    public static float overtime(float ticksSinceOvertime) {
        return ticksSinceOvertime < 0.0F ? 0.0F : smooth(ticksSinceOvertime / OVERTIME_FADE_TICKS);
    }

    /** A soft beat at every overtime drain (one each 20 ticks from the OVERTIME phase): 1 on it, gone in half a second. */
    public static float drainPulse(float ticksSinceOvertime) {
        if (ticksSinceOvertime < 0.0F) return 0.0F;
        float phase = ticksSinceOvertime % DRAIN_PERIOD_TICKS;
        return (float) Math.exp(-phase / 3.0);
    }

    /** Where the drain stands within its second, 0 to 1: the white run on the crimson throne ring. */
    public static float drainPhase(float ticksSinceOvertime) {
        if (ticksSinceOvertime < 0.0F) return 0.0F;
        return (ticksSinceOvertime % DRAIN_PERIOD_TICKS) / DRAIN_PERIOD_TICKS;
    }

    /** The cast sweep's radius in blocks: out to the cast's pull radius in SWEEP_TICKS, whatever the realm's size. */
    public static float sweepRadius(float castTicks, float pullRadius) {
        return pullRadius * clamp01(castTicks / SWEEP_TICKS);
    }

    /** The cast sigil's radius under the caster: three blocks after one second, easing out. */
    public static float sigilRadius(float castTicks) {
        return 3.0F * easeOutCubic(castTicks / 20.0F);
    }

    /** White over a pulled player's screen at the end of the lead-in. */
    public static float castWhite(float castTicks) {
        return smooth((castTicks - SWEEP_TICKS) / (LEAD_IN_TICKS - SWEEP_TICKS));
    }

    /** The lead-in undone after a cancel: everything fades in five ticks. */
    public static float cancelFade(float ticksSinceCancel) {
        return 1.0F - clamp01(ticksSinceCancel / CANCEL_TICKS);
    }

    /** White over the screen after arriving, 1 on the first frame of the realm and 0 one second later. */
    public static float arrivalWhite(float ticksSinceFirstFrame) {
        return 1.0F - smooth(ticksSinceFirstFrame / ARRIVAL_FADE_TICKS);
    }

    public static float returnWhite(float ticksSinceFirstFrame, boolean shaderPack) {
        return 1.0F - smooth(ticksSinceFirstFrame / (shaderPack ? RETURN_FADE_TICKS_SHADERS : RETURN_FADE_TICKS));
    }

    /** How far the early ending's dome grows in a realm of this arena radius: over the whole arena. */
    public static float domeFull(float arenaRadius) {
        return arenaRadius + DOME_MARGIN;
    }

    /** The early ending's dome around the caster: nothing before the release, then domeFull twelve ticks later. */
    public static float domeRadius(float endTicks, float arenaRadius) {
        if (endTicks < RELEASE_TICK) return 0.0F;
        return domeFull(arenaRadius) * easeOutCubic((endTicks - RELEASE_TICK) / DOME_TICKS);
    }

    /** When the dome reaches a viewer that far from the caster, in ticks after the ending began. */
    public static float domeReaches(float distance, float arenaRadius) {
        float x = clamp01(distance / domeFull(arenaRadius));
        // inverse of easeOutCubic: 1 - (1 - t)^3 = x
        float t = 1.0F - (float) Math.cbrt(1.0F - x);
        return RELEASE_TICK + DOME_TICKS * t;
    }

    /** White over a viewer's screen in the early ending: five ticks after the dome passed him, all white by tick 42. */
    public static float earlyWhite(float endTicks, float viewerDistance, float arenaRadius) {
        float own = clamp01((endTicks - domeReaches(viewerDistance, arenaRadius)) / DOME_WHITE_TICKS);
        float floor = clamp01((endTicks - (END_TICKS - DOME_WHITE_TICKS)) / DOME_WHITE_TICKS);
        return Math.max(own, floor);
    }

    /** How the gathering before the early release goes: the throne ring shrinks toward the caster. */
    public static float earlyGather(float endTicks) {
        return smooth(endTicks / RELEASE_TICK);
    }

    /** The collapse's light rising from the horizon: 0 at the start, 1 when it swallows the zenith on the release. */
    public static float collapseLight(float endTicks) {
        return clamp01(endTicks / RELEASE_TICK);
    }

    /** White over every screen in the last eight ticks of the collapse. */
    public static float collapseWhite(float endTicks) {
        return smooth((endTicks - 34.0F) / (END_TICKS - 34.0F));
    }
}
