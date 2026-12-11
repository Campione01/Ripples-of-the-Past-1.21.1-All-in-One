package rotp.addons.twoh.worldrules;

/** Keeps dimension sky state separate from the primary level data. */
public interface WorldRuleDimensionSky {
    void twoh$setLocalDayTime(long dayTime);

    void twoh$pinLocalDayTime(long dayTime);

    void twoh$enableLocalWeather();
}