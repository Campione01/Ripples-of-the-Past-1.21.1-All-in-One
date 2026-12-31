package rotp.core.config.client;

import java.util.List;

/**
 * The looks of the ordinary Stand aura. {@link #CLASSIC} is the aura as it was before there were others: the parameters'
 * own defaults, and none of the shares that stand_aura_composite.fsh takes for the others (its uLook).
 */
public enum StandAuraLook {
    CLASSIC,
    //          chaos  width   chaos   warp    noise  fill   flow   core   edge   flow   rim    inner  flow   outer  flow   edge      waves  2nd   haze
    ANIME_FLAME(0.0F,  0.09F,  0.01F,  0.0F,   5.0F,  0.6F,  0.06F, 0.04F, 0.7F,  0.1F,  0.12F, 0.4F,  0.1F,  0.1F,  0.1F,  0.3F,     1.0F,  0.0F, 0.0F),
    SUBTLE(     0.0F,  0.04F,  0.012F, 0.0F,   5.0F,  0.34F, 0.12F, 0.04F, 0.0F,  0.0F,  0.1F,  0.55F, 0.15F, 0.6F,  0.15F, 0.2F,     0.0F,  0.0F, 1.0F),
    INTENSE(    0.3F,  0.058F, 0.034F, 0.012F, 9.0F,  0.26F, 0.2F,  0.16F, 0.8F,  0.12F, 0.5F,  0.3F,  0.2F,  0.5F,  0.25F, 0.6F,     0.0F,  0.6F, 0.0F),
    /** The player's own numbers; its shares are those of the look they started from ({@link StandAuraSettings#shape}). */
    CUSTOM;

    /** The parameters a look brings, in the order of the table. Every other parameter is at its default in each look. */
    static final List<String> COLUMNS = List.of(
            "chaos", "baseAuraWidth", "auraWidthChaos", "edgeWarpStrength", "noiseScale",
            "fillAlphaBase", "fillAlphaFlow", "coreAlpha", "edgeAlphaBase", "edgeAlphaFlow", "rimAlpha",
            "innerHighlightBase", "innerHighlightFlow", "outerHighlightBase", "outerHighlightFlow", "edgeHighlightStrength");

    private final float[] table;

    StandAuraLook(float... table) {
        this.table = table;
    }

    /** What this look sets the parameter to. */
    public float number(StandAuraSettings.Parameter parameter) {
        int column = COLUMNS.indexOf(parameter.name());
        return column < 0 || table.length == 0 ? parameter.defaultValue() : table[column];
    }

    /** How much of the band is layers of rising waves, 0 to 1. */
    public float waves() {
        return share(0);
    }

    /** The opacity of a second edge between the body and the outer one, 0 to 1. */
    public float secondEdge() {
        return share(1);
    }

    /** How much the band fades outward, 0 to 1. */
    public float haze() {
        return share(2);
    }

    private float share(int index) {
        return table.length == 0 ? 0.0F : table[COLUMNS.size() + index];
    }
}
