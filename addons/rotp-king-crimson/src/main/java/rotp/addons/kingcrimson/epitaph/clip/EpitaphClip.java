package rotp.addons.kingcrimson.epitaph.clip;

public record EpitaphClip(int start, int length, int peak) {
    public static final EpitaphClip NONE = new EpitaphClip(-1, 0, -1);
    public static final int HORIZON_TICKS = 200;
    public static final int MIN_TICKS = 20;
    public static final int MAX_TICKS = 60;
    public static final int GAP_TICKS = 10;
    public static final int DECIDE_DEADLINE_TICKS = 40;
    public static final int WIND_UP_TICKS = 10;
    public static final int CAUSE_LOOKBACK_TICKS = 50;
    public static final int CHAIN_GAP_TICKS = 10;
    public static final int AFTER_TICKS = 5;
    public static final int DEATH_AFTER_TICKS = 10;
    /** What a clip about a fate node leaves him between its last frame and the node, at the least: a second to answer. */
    public static final int REACTION_TICKS = 20;
}
