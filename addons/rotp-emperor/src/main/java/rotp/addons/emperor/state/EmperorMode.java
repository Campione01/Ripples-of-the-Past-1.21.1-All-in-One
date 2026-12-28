package rotp.addons.emperor.state;

public enum EmperorMode {
    NONE,
    HOSTILE,
    PLAYERS_AND_STANDS,
    ANY_LIVING,
    GUN;

    // Keep the saved ordinals, including ANY_LIVING = 3.
    private static final EmperorMode[] ORDER = { NONE, HOSTILE, PLAYERS_AND_STANDS, GUN, ANY_LIVING };

    public EmperorMode cycle(boolean backwards) {
        int index = java.util.Arrays.asList(ORDER).indexOf(this);
        return ORDER[Math.floorMod(index + (backwards ? -1 : 1), ORDER.length)];
    }

    public static EmperorMode byOrdinal(int ordinal) {
        EmperorMode[] values = values();
        return ordinal >= 0 && ordinal < values.length
                ? values[ordinal]
                : NONE;
    }
}
