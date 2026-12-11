package rotp.addons.tusk.ability;

public final class Act1Nails {
    public static final int MAX_NAILS = 20;
    public static final int FULL_CHARGE_TICKS = 70;

    private Act1Nails() {}

    public static int count(int ticks) {
        return Math.clamp((long) ticks * MAX_NAILS / FULL_CHARGE_TICKS, 1, MAX_NAILS);
    }
}
