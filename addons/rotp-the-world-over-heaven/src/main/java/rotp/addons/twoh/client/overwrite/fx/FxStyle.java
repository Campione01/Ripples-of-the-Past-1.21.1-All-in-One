package rotp.addons.twoh.client.overwrite.fx;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwCodes.Group;

/**
 * Which release effect a target gets (frontend brief 8, gate sheet 02): by the operation when the payload names it,
 * else by its group. Without the operation the life group shows the gold light and attributes keep their icon still
 * (the coordinator's fallback, 2026-11-26); an existence release on a dead record is a revive, on anything else an erase.
 */
public enum FxStyle {
    SHATTER(12), GOLD_LIGHT(20), WILL(14), POSITION(10), RIPPLE(16), RESTORE_RIPPLE(16), GLYPH_UP(18),
    GLYPH_DOWN(18), GLYPH_STILL(18), ERASE(FxMath.ERASE_TICKS), ERASE_OBJECT(10), REVIVE(FxMath.REVIVE_TICKS),
    BURST(10);

    public final int ticks;

    FxStyle(int ticks) {
        this.ticks = ticks;
    }

    public boolean glyph() {
        return this == GLYPH_UP || this == GLYPH_DOWN || this == GLYPH_STILL;
    }

    /**
     * @param ownPath the operation's path when it is one of ours (rotp_twoh), else null
     * @param raise   +1 raised, -1 lowered, 0 not known (the attribute operations' sign of the magnitude)
     */
    public static FxStyle of(@Nullable String ownPath, Group group, boolean deadTarget, boolean livingTarget,
            int raise) {
        if (ownPath != null) {
            FxStyle byOp = byOperation(ownPath, livingTarget, raise);
            if (byOp != null) {
                return byOp;
            }
        }
        return switch (group) {
            case VITAL, CORPSE -> GOLD_LIGHT;
            case ATTRIBUTES -> raise > 0 ? GLYPH_UP : raise < 0 ? GLYPH_DOWN : GLYPH_STILL;
            case WILL -> WILL;
            case POSITION -> POSITION;
            case NEGATION, TIME -> RIPPLE;
            case EXISTENCE -> deadTarget ? REVIVE : livingTarget ? ERASE : ERASE_OBJECT;
            case BLOCK, ITEM, PROJECTILE -> BURST;
        };
    }

    @Nullable
    private static FxStyle byOperation(String path, boolean livingTarget, int raise) {
        if (path.startsWith("attr/")) {
            return raise > 0 ? GLYPH_UP : raise < 0 ? GLYPH_DOWN : GLYPH_STILL;
        }
        if (path.startsWith("will_")) {
            return WILL;
        }
        if (path.startsWith("pos_")) {
            return POSITION;
        }
        return switch (path) {
            case "harm" -> SHATTER;
            case "heal", "restore_full", "cleanse", "undying" -> GOLD_LIGHT;
            case "effect_beneficial" -> GLYPH_UP;
            case "effect_hostile", "purge" -> GLYPH_DOWN;
            case "negate_self", "negate_field", "recall_stand" -> RIPPLE;
            case "restore_truth" -> RESTORE_RIPPLE;
            case "erase" -> livingTarget ? ERASE : ERASE_OBJECT;
            case "revive" -> REVIVE;
            default -> null;
        };
    }

    /**
     * Negating a target and recalling a Stand show the light warp alone (TW-OWFX-3): their coloured ripples drew a thick
     * ring round the target. Every other operation keeps its own release.
     */
    public static boolean warpOnly(@Nullable String ownPath) {
        return "negate_target".equals(ownPath) || "recall_stand".equals(ownPath);
    }

    /** The will release's colour by operation (gate sheet 02): submit gold, truce white, incite red, forbid purple, stop grey. */
    public static int willColour(@Nullable String ownPath, int groupColour) {
        if (ownPath == null) {
            return groupColour;
        }
        return switch (ownPath) {
            case "will_ally" -> 0xF4C95D;
            case "will_pacify" -> 0xFFFFFF;
            case "will_enrage" -> 0xD9383A;
            case "will_forbid" -> 0x8E5BD0;
            case "will_stop" -> 0x8F8F99;
            default -> groupColour & 0xFFFFFF;
        };
    }
}
