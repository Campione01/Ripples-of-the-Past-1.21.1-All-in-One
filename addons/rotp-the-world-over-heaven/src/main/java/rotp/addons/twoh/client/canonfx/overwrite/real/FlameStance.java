package rotp.addons.twoh.client.canonfx.overwrite.real;

/**
 * How a lasting effect lets the Stand's aura stand on a body in this frame ({@link AuraFlames#stand}). Begin with
 * {@link #of} and change what is to be different; 1 is the aura as everybody knows it. Let the strength come and go: a write
 * takes the flame over as it does, in one movement.
 *
 * @param strength 0 to 1: how much of the flame there is where the aura itself is not up; where it is, it keeps its own
 * @param longer   its tongues' length, as a multiple
 * @param fuller   their width, as a multiple
 * @param breath   0 to 1: how much violet mist lies over the body besides
 * @param clock    the clock the tongues move by, in ticks, or NaN for the aura's. Held still they are frozen, run slower or
 *                 faster they are lazy or quick. Let it start at the frame's {@code now()}, or the flame jumps
 * @param pale     0 to 1: how far its light goes from the aura's violet towards a pale lavender; of several the most
 */
public record FlameStance(float strength, float longer, float fuller, float breath, double clock, float pale) {
    public static FlameStance of(float strength) {
        return new FlameStance(strength, 1.0F, 1.0F, strength, Double.NaN, 0.0F);
    }

    public FlameStance withLength(float multiple) {
        return new FlameStance(strength, multiple, fuller, breath, clock, pale);
    }

    public FlameStance withWidth(float multiple) {
        return new FlameStance(strength, longer, multiple, breath, clock, pale);
    }

    public FlameStance withBreath(float amount) {
        return new FlameStance(strength, longer, fuller, amount, clock, pale);
    }

    public FlameStance atClock(double ticks) {
        return new FlameStance(strength, longer, fuller, breath, ticks, pale);
    }

    public FlameStance withPale(float amount) {
        return new FlameStance(strength, longer, fuller, breath, clock, amount);
    }
}
