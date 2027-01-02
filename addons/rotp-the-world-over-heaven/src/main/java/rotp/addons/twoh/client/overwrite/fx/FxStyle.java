package rotp.addons.twoh.client.overwrite.fx;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwCodes.Group;

/**
 * What is seen of a write on its target: by the operation when the payload names it, else by its group. An existence release
 * on a dead record is a revive, on a thing an erase. ERASE is only our own erase of a living being, whose picture comes with a
 * payload of its own.
 */
public enum FxStyle {
    /** The one picture of every write, whatever it does: the Stand's aura flares up on what is written on. */
    FLARE,
    /** The same where somebody is moved: at the place they leave and where they arrive. */
    POSITION,
    /** The same where a shape is given up. */
    RESHAPE,
    /** A thing is taken away: a front runs over it, as over a written block. */
    ERASE_OBJECT,
    /** A world rule: the ground there is bent, and no more. */
    WORLD,
    /** Drawn elsewhere, by EraseFx and by ReviveFx. */
    ERASE, REVIVE;

    public boolean flares() {
        return this == FLARE || this == POSITION || this == RESHAPE;
    }

    /**
     * Whether its flare ends with the body it is on, as that dies or leaves ({@link BodyBond}). Not where somebody was moved
     * from and to, nor where a shape was given up, whose body is another one afterwards: those are shown at their place. To
     * hold somebody where they are, or to stop or throw them, is a position write that puts nobody elsewhere.
     *
     * @param ownPath the operation's path when it is one of ours (rotp_twoh), else null
     */
    public boolean goesWithItsBody(@Nullable String ownPath) {
        return this == FLARE || this == POSITION && ("pos_anchor".equals(ownPath) || "pos_momentum".equals(ownPath));
    }

    /** What gives way for a moment as a write is released. */
    enum Twist { NOTHING, STAND, TARGET, OWN_VIEW }

    /**
     * What is written on is bent (PetalFx). But whoever writes on themself is not: their own view gives way instead, in
     * first person; and that only for what is written on their body, not for a thing they hold or carry.
     *
     * @param onStand  the write is on a Stand that this client has
     * @param byItself the target writes on itself
     * @param ownEyes  the viewer looks out of the target
     * @param onAnItem what the target holds or carries is written on
     */
    static Twist twist(boolean onStand, boolean byItself, boolean ownEyes, boolean onAnItem) {
        if (onStand) {
            return Twist.STAND;
        }
        if (!byItself) {
            return Twist.TARGET;
        }
        return ownEyes && !onAnItem ? Twist.OWN_VIEW : Twist.NOTHING;
    }

    /** @param ownPath the operation's path when it is one of ours (rotp_twoh), else null */
    public static FxStyle of(@Nullable String ownPath, Group group, boolean deadTarget, boolean livingTarget) {
        FxStyle byOperation = ownPath != null ? byOperation(ownPath, livingTarget) : null;
        if (byOperation != null) {
            return byOperation;
        }
        return switch (group) {
            case POSITION -> POSITION;
            case EXISTENCE -> deadTarget ? REVIVE : livingTarget ? FLARE : ERASE_OBJECT;
            default -> FLARE;
        };
    }

    /** What is not in the catalogue of operations says what it is in the payload's group: a world rule, a race change. */
    @Nullable
    public static FxStyle byWord(String group) {
        return switch (group) {
            case "world" -> WORLD;
            case "race" -> FLARE;
            default -> null;
        };
    }

    /** Null for those that their group describes. */
    @Nullable
    private static FxStyle byOperation(String path, boolean livingTarget) {
        return switch (path) {
            case "erase" -> livingTarget ? ERASE : ERASE_OBJECT;
            case "form" -> livingTarget ? RESHAPE : null;
            case "fist_erase" -> FLARE;
            case "revive" -> REVIVE;
            case "area_rewind", "area_note", "area_return" -> WORLD;
            default -> null;
        };
    }

    /**
     * Every overwrite released on a target bends it for a moment by default, one brought back from the dead as it is seen again.
     * Only the living erase does not: its own payload takes the body away.
     */
    public static boolean lightWarp(FxStyle style) {
        return style != ERASE;
    }
}
