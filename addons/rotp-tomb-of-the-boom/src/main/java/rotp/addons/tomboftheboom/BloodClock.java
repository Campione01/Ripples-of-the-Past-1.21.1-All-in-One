package rotp.addons.tomboftheboom;

/** Each tick consumes an exact fraction of the same lifetime, including after a change of weather. */
public final class BloodClock {
    private final long dryStep;
    private final long rainStep;
    private final long waterStep;
    private long remaining;

    public BloodClock() {
        long dry = BloodConfig.dryTicks.getAsInt();
        long rain = BloodConfig.rainTicks.getAsInt();
        long water = BloodConfig.waterTicks.getAsInt();
        dryStep = rain * water;
        rainStep = dry * water;
        waterStep = dry * rain;
        remaining = dry * rain * water;
    }

    /** Returns true on the tick that washes away the last of the blood. */
    public boolean tick(boolean submerged, boolean raining) {
        remaining -= submerged ? waterStep : raining ? rainStep : dryStep;
        return remaining <= 0;
    }
}
