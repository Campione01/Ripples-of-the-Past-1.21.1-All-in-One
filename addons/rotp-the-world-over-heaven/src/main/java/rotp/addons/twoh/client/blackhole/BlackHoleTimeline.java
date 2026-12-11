package rotp.addons.twoh.client.blackhole;

/**
 * The black hole's timeline and physical scales (BLACKHOLE-FX.md 2, 4, 5, 9), in ticks and blocks. Pure: every effect
 * reads its shape here, the shader takes the same numbers, and the contract tests them. The formulas are those of the
 * prototype realm/tools/blackhole_fx.py (form, collapse, fizzle, zeroed, dot), generalised so that an ending starts from
 * whatever shape the hole has at that moment.
 */
public final class BlackHoleTimeline {
    // ---- the charge, the release, the forming ----
    public static final int CHARGE_TICKS = 40;
    /** The palms come together over the first quarter second; the dot shows from here. */
    public static final int DOT_START = 5;
    /** A charge let go early: the dot's mass runs out in this many ticks. */
    public static final int CANCEL_TICKS = 5;
    /** The full dot's photon ring brightens for half of every such period. */
    public static final int FULL_PULSE_TICKS = 10;
    /** The release: the dot reaches the target and the hole forms on this tick (the push's end). */
    public static final int BEAM_TICKS = 4;
    public static final int FORM_TICKS = 8;
    public static final int FORM_FLASH_TICKS = 2;
    public static final int DISC_SPINUP_TICKS = 20;
    // ---- the endings ----
    /** The fist closes on this tick after the end command: the burst, with its damage. */
    public static final int COLLAPSE_TICKS = 4;
    public static final int BURST_FLASH_TICKS = 3;
    public static final int BURST_RING_TICKS = 10;
    public static final int FIZZLE_TICKS = 14;
    public static final int ZERO_REWIND_TICKS = 8;
    public static final int ZERO_DOT_TICKS = 4;
    // ---- swallowing, the aim marker ----
    public static final int SWALLOW_FLASH_TICKS = 4;
    public static final int SWALLOW_RING_TICKS = 6;
    public static final int AIM_RIPPLE_TICKS = 10;
    public static final int AIM_BREATH_TICKS = 20;
    // ---- the two loops the client plays ----
    public static final int CHARGE_LOOP_FADE_TICKS = 2;
    public static final int LOOP_COLLAPSE_FADE_TICKS = 4;
    public static final int LOOP_ZERO_FADE_TICKS = 2;
    public static final int LOOP_FIZZLE_FADE_TICKS = 4;
    public static final int LOOP_FROZEN_FADE_TICKS = 4;

    // ---- physics (blocks unless a name says rs, the Schwarzschild radius) ----
    /** The apparent shadow radius: the server's swallow radius. */
    public static final float SHADOW = 1.0F;
    /** The critical impact parameter in rs: the shadow's edge. */
    public static final double B_CRIT = 1.5 * Math.sqrt(3.0);
    public static final float RS = (float) (SHADOW / B_CRIT);
    /** The disc's inner edge is the 2.5-block damage core; its density fades out over 3.3 to 4.4. */
    public static final float DISC_IN = 2.5F;
    public static final float DISC_FADE = 3.3F;
    public static final float DISC_OUT = 4.4F;
    public static final float TILT_DEG = 22.0F;
    public static final float BURST_RADIUS = 5.0F;
    public static final float PULL_RADIUS = 16.0F;
    /** Pixels whose ray passes inside this sphere (rs) are traced; outside it the bending comes from a table. */
    public static final float MARCH_RS = 13.0F;
    /** Traced paths leave at this radius (rs); the bending left outside is under 1e-4 rad. */
    public static final float OUT_RS = 60.0F;
    /** The image behind is read off a screen this many shadow radii behind the centre. */
    public static final float SCREEN_DIST = 2.5F;
    /** The weak field fades out over this span, times the mass (the charge's dot: its own, fainter span). */
    public static final float TAPER_START = 8.0F;
    public static final float TAPER_END = 16.0F;
    public static final float DOT_TAPER_START = 3.0F;
    public static final float DOT_TAPER_END = 6.0F;
    public static final float T_IN = 6200.0F;
    /** The hot band at the inner edge: +32 %, 0.22 blocks wide. */
    public static final float RIM_HEAT = 0.32F;
    public static final float RIM_WIDTH = 0.22F;
    public static final float EXPOSURE = 1.9F;
    public static final float EMIT_SATURATION = 1.35F;
    /** Ticks per turn at the inner edge; Kepler outside it. */
    public static final float DISC_PERIOD = 28.0F;
    /** The orbital-angle step of the march: 0.07 near the photon sphere, 0.2 far out. */
    public static final float STEP_MIN = 0.07F;
    public static final float STEP_MAX = 0.2F;
    public static final int MAX_STEPS = 160;
    /** The charge's dot: a shadow 3/16 across, the gap the palms leave at full charge. */
    public static final float DOT_RADIUS = 1.5F / 16.0F;
    public static final float DOT_MASS = DOT_RADIUS / SHADOW;
    /** The release's wake: three lenses with no shadow behind the flying dot. */
    public static final float WAKE_MASS = 0.12F;
    public static final float[] WAKE_BACK = {0.08F, 0.18F, 0.30F};
    public static final float[] WAKE_GAIN = {0.5F, 0.3F, 0.15F};
    /** The target is clamped to 24 blocks; a block hit puts the centre 1.5 back along the ray. */
    public static final float AIM_RANGE = 24.0F;
    public static final float AIM_BLOCK_BACK = 1.5F;
    public static final float MAX_DRAW_DISTANCE = 64.0F;
    /** At most this many holes in one pass (the nearest). */
    public static final int MAX_HOLES = 4;
    public static final float SHOCK_START = 0.4F;
    public static final float SHOCK_PUSH = 0.42F;
    public static final float SHOCK_THICKNESS = 0.38F;
    public static final float FLASH_TEMPERATURE = 14000.0F;
    public static final float SWALLOW_TEMPERATURE = 11000.0F;
    public static final float DOT_RING_TEMPERATURE = 9000.0F;

    private BlackHoleTimeline() {}

    /** What the shader is given of one hole (or dot, or lens) in one frame. */
    public static final class Shape {
        public float mass = 1.0F;          // shadow radius / SHADOW; the bending scales with it
        public float discScale = 1.0F;
        public float discAlpha = 1.0F;
        public float heat = 1.0F;
        public float spin = 1.0F;          // negative: turning back (the rewind)
        public float plunge = 1.0F;        // the thin gas falling from the inner edge to the horizon
        public float flash;                // 0..1
        public float shockRadius;
        public float shockGain;
        public float ring;                 // the dot's photon ring
        public float lensGain = 1.0F;
        public boolean dot;
        public boolean capture = true;     // false: a lens with no shadow (the wake)

        public Shape copy() {
            Shape s = new Shape();
            s.set(this);
            return s;
        }

        public void set(Shape o) {
            mass = o.mass;
            discScale = o.discScale;
            discAlpha = o.discAlpha;
            heat = o.heat;
            spin = o.spin;
            plunge = o.plunge;
            flash = o.flash;
            shockRadius = o.shockRadius;
            shockGain = o.shockGain;
            ring = o.ring;
            lensGain = o.lensGain;
            dot = o.dot;
            capture = o.capture;
        }

        void reset() {
            set(ACTIVE);
        }
    }

    private static final Shape ACTIVE = new Shape();

    /** The hole as it stands while active. */
    public static Shape active() {
        return ACTIVE.copy();
    }

    // ---- easing ----
    public static float clamp01(float x) {
        return x < 0.0F ? 0.0F : Math.min(x, 1.0F);
    }

    public static float easeOut(float x) {
        float t = 1.0F - clamp01(x);
        return 1.0F - t * t * t;
    }

    public static float easeIn(float x) {
        float t = clamp01(x);
        return t * t * t;
    }

    public static float smoothstep(float e0, float e1, float x) {
        float t = clamp01((x - e0) / (e1 - e0));
        return t * t * (3.0F - 2.0F * t);
    }

    // ---- the charge's dot ----

    /** The dot between the palms, {@code age} ticks into the charge: it grows from tick 5 to 40, then pulses. */
    public static void dot(Shape s, float age) {
        s.reset();
        s.dot = true;
        float k = clamp01((age - DOT_START) / (CHARGE_TICKS - DOT_START));
        s.mass = DOT_MASS * easeOut(k);
        s.discAlpha = 0.0F;
        s.plunge = 0.0F;
        s.ring = age >= CHARGE_TICKS ? (((int) age) % FULL_PULSE_TICKS < FULL_PULSE_TICKS / 2 ? 1.6F : 1.0F) : 0.75F;
    }

    /** A charge let go early: the dot's mass runs out over five ticks from what it had. */
    public static void cancelled(Shape s, float massAtCancel, float ringAtCancel, float age) {
        s.reset();
        s.dot = true;
        s.mass = massAtCancel * (1.0F - clamp01(age / CANCEL_TICKS));
        s.discAlpha = 0.0F;
        s.plunge = 0.0F;
        s.ring = ringAtCancel;
    }

    /** The full dot on its way to the target after the release. */
    public static void flyingDot(Shape s) {
        s.reset();
        s.dot = true;
        s.mass = DOT_MASS;
        s.discAlpha = 0.0F;
        s.plunge = 0.0F;
        s.ring = 1.4F;
    }

    /** One of the three lenses of the wake behind the flying dot. */
    public static void wake(Shape s, int index) {
        s.reset();
        s.mass = WAKE_MASS;
        s.capture = false;
        s.lensGain = WAKE_GAIN[index];
        s.discAlpha = 0.0F;
        s.plunge = 0.0F;
    }

    /** Where wake lens {@code index} sits along the flight, 0 at the palms and 1 at the head, {@code k} of the way. */
    public static float wakePosition(int index, float k) {
        return k <= 0.0F ? 0.0F : Math.max(0.0F, 1.0F - WAKE_BACK[index] / k) * k;
    }

    // ---- the hole ----

    /** ACTIVE, {@code age} ticks after it formed: the dot's mass grows to the full shadow, the disc spins up and heats. */
    public static void form(Shape s, float age) {
        s.reset();
        s.mass = DOT_MASS + (1.0F - DOT_MASS) * easeOut(age / FORM_TICKS);
        float k = clamp01(age / DISC_SPINUP_TICKS);
        s.discScale = 0.3F + 0.7F * easeOut(k);
        s.discAlpha = (float) Math.pow(k, 0.7);
        s.heat = 0.55F + 0.45F * easeOut(k);
        s.spin = 0.4F + 0.6F * k;
        s.flash = Math.max(0.0F, 1.0F - age / FORM_FLASH_TICKS);
    }

    /**
     * A hole that formed in stopped time and has not moved yet (BLACKHOLE-FX.md 5.2): the still dot at the target, the
     * forming's start without its flash; the forming, flash and all, begins when time resumes.
     */
    public static void formWaiting(Shape s) {
        form(s, 0.0F);
        s.flash = 0.0F;
    }

    /**
     * COLLAPSING, {@code age} ticks after the end command, from the shape {@code from} it had then: ticks 0-4 the disc
     * spirals in, hotter and faster, the shadow shrinks; on tick 4 the burst: a short flash and a lensing shock that runs
     * out to 5 blocks and stops.
     */
    public static void collapse(Shape s, Shape from, float age) {
        s.set(from);
        s.flash = 0.0F;
        float k = clamp01(age / COLLAPSE_TICKS);
        if (age < COLLAPSE_TICKS) {
            s.spin = from.spin * (1.0F + 2.0F * k);
            s.mass = from.mass * (1.0F - 0.45F * easeIn(k));
            s.discScale = from.discScale * (1.0F - 0.72F * easeIn(k));
            s.heat = from.heat * (1.0F + 0.6F * k);
            s.plunge = from.plunge * (1.0F + 3.0F * k);
            return;
        }
        burst(s, age - COLLAPSE_TICKS);
    }

    /** The burst, {@code b} ticks after it. */
    public static void burst(Shape s, float b) {
        s.mass = 0.0F;
        s.discAlpha = 0.0F;
        s.plunge = 0.0F;
        s.ring = 0.0F;
        s.flash = Math.max(0.0F, 1.0F - b / BURST_FLASH_TICKS);
        s.shockRadius = SHOCK_START + (BURST_RADIUS - SHOCK_START) * easeOut(b / BURST_RING_TICKS);
        s.shockGain = (float) Math.pow(Math.max(0.0F, 1.0F - b / BURST_RING_TICKS), 0.6);
    }

    /** DISSIPATED with no burst: the disc cools, darkens and spreads out; the shadow and the lens let go. */
    public static void fizzle(Shape s, Shape from, float age) {
        s.set(from);
        s.flash = 0.0F;
        float k = clamp01(age / FIZZLE_TICKS);
        s.mass = from.mass * (float) Math.pow(1.0F - k, 1.5);
        s.discScale = from.discScale * (1.0F + 0.3F * k);
        s.discAlpha = from.discAlpha * (1.0F - k);
        s.heat = from.heat * (1.0F - 0.55F * k);
        s.spin = from.spin * (1.0F - 0.6F * k);
        s.plunge = from.plunge * (1.0F - k);
    }

    /**
     * ZEROED (Gold Experience Requiem's return to zero): the forming played backwards from the shape {@code from}: the disc
     * turns back (its bright side swaps), shrinks and cools, the lens loosens with the mass, the shadow draws back to the
     * charge's dot (tick 8), which then shrinks to nothing (tick 12). No flash, no shock, no burst.
     */
    public static void zeroed(Shape s, Shape from, float age) {
        s.set(from);
        s.flash = 0.0F;
        s.shockGain = 0.0F;
        if (age < ZERO_REWIND_TICKS) {
            float k = age / ZERO_REWIND_TICKS;
            float back = easeOut(1.0F - k);
            s.mass = DOT_MASS + (from.mass - DOT_MASS) * back;
            s.discScale = 0.3F + (from.discScale - 0.3F) * back;
            s.discAlpha = from.discAlpha * (float) Math.pow(1.0F - k, 0.7);
            s.heat = 0.55F + (from.heat - 0.55F) * back;
            float turn = Math.min(1.0F, age);
            s.spin = (1.0F - turn) * from.spin - turn * 2.5F * (0.4F + 0.6F * (1.0F - k));
            s.plunge = from.plunge * (1.0F - k);
            return;
        }
        float d = age - ZERO_REWIND_TICKS;
        s.dot = true;
        s.mass = DOT_MASS * Math.max(0.0F, 1.0F - d / ZERO_DOT_TICKS);
        s.discAlpha = 0.0F;
        s.plunge = 0.0F;
        s.ring = 0.8F;
    }

    /** How long each ending is drawn, from its start, in the hole's own ticks. */
    public static int burstEndTicks() {
        return COLLAPSE_TICKS + BURST_RING_TICKS;
    }

    public static int zeroedEndTicks() {
        return ZERO_REWIND_TICKS + ZERO_DOT_TICKS;
    }

    // ---- what the contract and the infall read ----

    /** The march's step over the orbital angle at u = rs / r. */
    public static float stepSize(float u) {
        return STEP_MIN + (STEP_MAX - STEP_MIN) * (1.0F - smoothstep(0.08F, 0.35F, u));
    }

    /** The disc's emitted temperature at radius {@code rho} with the turbulence at its mean. */
    public static float discTemperature(float rho, float heat, float discScale) {
        float rin = DISC_IN * discScale;
        float rim = 1.0F + RIM_HEAT * (float) Math.exp(-Math.pow((rho - rin) / (RIM_WIDTH * discScale), 2.0));
        return T_IN * heat * rim * (float) Math.pow(Math.max(rho, rin) / rin, -0.75);
    }

    /** Ticks per turn at radius {@code rho}: 28 at the inner edge, Kepler outside. */
    public static float orbitTicks(float rho) {
        return DISC_PERIOD * (float) Math.pow(Math.max(rho, DISC_IN) / DISC_IN, 1.5);
    }

    /** The aim marker's ripple radius, {@code t} ticks into the charge, while the aim is clamped. */
    public static float aimRippleRadius(float t) {
        float ph = (t % AIM_RIPPLE_TICKS) / AIM_RIPPLE_TICKS;
        return 2.3F - 1.3F * ph;
    }

    /** How far out the motes and the debris scatter (0..) and how much of them is left (1..0), by the ending. */
    public static float[] scatterBurst(float age) {
        float b = Math.max(0.0F, age - COLLAPSE_TICKS);
        return age >= COLLAPSE_TICKS ? new float[] {Math.min(1.0F, b / 8.0F), Math.max(0.0F, 1.0F - b / 8.0F)}
                : new float[] {0.0F, 1.0F};
    }

    public static float[] scatterFizzle(float age) {
        return new float[] {0.15F * clamp01(age / FIZZLE_TICKS), Math.max(0.0F, 1.0F - age / FIZZLE_TICKS)};
    }

    public static float[] scatterZeroed(float age) {
        return new float[] {0.12F * clamp01(age / ZERO_REWIND_TICKS), Math.max(0.0F, 1.0F - age / ZERO_REWIND_TICKS)};
    }

    /** The share of a loop's volume left {@code ticks} into a fade of {@code fadeTicks}. */
    public static float fadeOut(float ticks, int fadeTicks) {
        return 1.0F - clamp01(ticks / fadeTicks);
    }
}
