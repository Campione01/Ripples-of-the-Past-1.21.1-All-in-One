package rotp.addons.tusk.ability;

public final class Act2Nails {
    public static final int FULL_CHARGE = 35;
    public static final int FIRE_DELAY = 2;
    public static final float SPEED_MULTIPLIER = 1.5F;

    private Act2Nails() {}

    public static float chargeScale(int ticks) {
        return (float) Math.clamp(ticks, 5, FULL_CHARGE) / FULL_CHARGE;
    }

    public static float speed(int ticks) {
        return (1.2F + 0.8F * chargeScale(ticks)) * SPEED_MULTIPLIER * (ticks >= FULL_CHARGE ? 1.1F : 1.0F);
    }
}
