package rotp.addons.twoh.selfoverwrite;

/**
 * The three lines a user says while overwriting themself, with every time that hangs on them: the only table of these
 * numbers. All times are game ticks after the start. The charge lasts two thirds of the line;
 * SelfOverwriteTableGameTests measures the module's voice files and the clips against it.
 */
public enum SelfOverwriteAct {
    LONG("long", "04_shinjitsu_inomamani", 38, 9, 5),
    MIDDLE("middle", "06_koregashinjitsu", 27, 8, 4),
    SHORT("short", "22_daga", 17, 6, 3);

    /** From the write until the user and the Stand have let go. */
    public static final int RELEASE_TICKS = 8;

    private final String clipSuffix;
    private final String voiceFile;
    private final int chargeTicks;
    private final int laidTick;
    private final int swellTicks;

    SelfOverwriteAct(String clipSuffix, String voiceFile, int chargeTicks, int laidTick, int swellTicks) {
        this.clipSuffix = clipSuffix;
        this.voiceFile = voiceFile;
        this.chargeTicks = chargeTicks;
        this.laidTick = laidTick;
        this.swellTicks = swellTicks;
    }

    /** The tick of the write: for the hand on the chest and for the Stand's fist alike. */
    public int chargeTicks() {
        return chargeTicks;
    }

    /** The clips' length, the release included. */
    public int lengthTicks() {
        return chargeTicks + RELEASE_TICKS;
    }

    /** The tick at which the hand rests on the chest. */
    public int laidTick() {
        return laidTick;
    }

    /** How long before the write the last gathering begins. */
    public int swellTicks() {
        return swellTicks;
    }

    /** The line's file under assets/rotp_twoh/sounds/voice, without its extension. */
    public String voiceFile() {
        return voiceFile;
    }

    /** The user's clip in animations/self_overwrite.animation.json. */
    public String chestClip(boolean rightHand) {
        return "chest_" + clipSuffix + (rightHand ? "_right" : "_left");
    }

    /** The Stand's clip in animations/self_overwrite_stand.animation.json; {@code down} for a user too low for the level blow. */
    public String strikeClip(boolean down) {
        return (down ? "self_strike_down_" : "self_strike_") + clipSuffix;
    }
}
