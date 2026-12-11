package rotp.addons.madeinheaven.state;

/** Where the universe reset stands; saved from the climb's decision on. */
public enum UniverseStage {
    /** No reset has happened, or none is under way. */
    NONE,
    /** The cinematic before the cut: the old universe is ending. */
    CINEMATIC,
    /** After the cut: the new universe catches up with T0, running or stopped early. */
    CATCH_UP,
    /** The new universe reached T0: fate is fixed for everyone. */
    COMPLETE,
    /** Its user died before T0: the date stays where it was, there is no further new universe. */
    SECOND_RESET;

    public static UniverseStage byId(int id) {
        UniverseStage[] stages = values();
        return id >= 0 && id < stages.length ? stages[id] : NONE;
    }

    /** Whether a reset is under way: no climb may start, only the owner's catch-up. */
    public boolean underWay() {
        return this == CINEMATIC || this == CATCH_UP;
    }
}
