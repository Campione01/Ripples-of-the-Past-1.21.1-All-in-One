package rotp.addons.tusk.util;

/**
 * When the client makes the drill's exit rings from the Stand's synced stage and ticks: one ring per drill tick, each
 * once. The ticks arrive every other tick or later, and the same snapshot is seen for several client ticks.
 */
public final class ExitRingSchedule {
    /** Ticks a late snapshot may still make up. */
    public static final int CATCH_UP = 8;

    private ExitRingSchedule() {}

    /**
     * The first drill tick whose ring is due now, the last being {@code age}; above {@code age} nothing is due.
     * {@code seen}: this Stand was seen in this level before, at {@code lastStage} and {@code lastAge}.
     */
    public static int firstDue(boolean seen, int lastStage, int lastAge, int stage, int age) {
        if (!seen) {
            return age;
        }
        if (stage != lastStage) {
            return Math.max(0, age - CATCH_UP);
        }
        if (age == lastAge) {
            return age + 1;
        }
        if (age < lastAge) {
            return age;
        }
        return Math.max(lastAge + 1, age - CATCH_UP);
    }
}
