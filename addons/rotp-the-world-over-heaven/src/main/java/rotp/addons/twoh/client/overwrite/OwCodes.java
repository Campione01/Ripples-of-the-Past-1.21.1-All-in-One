package rotp.addons.twoh.client.overwrite;

import java.util.Locale;

import rotp.addons.twoh.TheWorldOverHeavenAddon;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * The closed vocabularies of Reality Overwrite as the client shows them (frontend brief 4, 5, 7): each value names its
 * language key and, where it has one, its sprite. Payload adapters turn the server's names into these with
 * {@link #parse}.
 */
public final class OwCodes {
    private static final String INDIVIDUAL_TIME = "individual_time";

    private OwCodes() {}

    static ResourceLocation sprite(String path) {
        return ResourceLocation.fromNamespaceAndPath(TheWorldOverHeavenAddon.MOD_ID, "overwrite/" + path);
    }

    static String lower(Enum<?> e) {
        return e.name().toLowerCase(Locale.ROOT);
    }

    /** The server's name of a value, or {@code fallback} for a name this client does not know. */
    public static <E extends Enum<E>> E parse(Class<E> type, String name, E fallback) {
        if (name != null) {
            for (E e : type.getEnumConstants()) {
                if (e.name().equalsIgnoreCase(name)) {
                    return e;
                }
            }
        }
        return fallback;
    }

    /** What an operation is: it happens once, it stays (no time limit), or it runs while paid for. */
    public enum Kind {
        EVENT, STATE, PROCESS;

        public Component label() {
            return Component.translatable("overwrite.rotp_twoh.kind." + lower(this));
        }

        public Component note() {
            return Component.translatable("overwrite.rotp_twoh.kind." + lower(this) + ".note");
        }

        public ResourceLocation sprite() {
            return OwCodes.sprite("kind/" + lower(this));
        }
    }

    /**
     * The design's section-5 groups; a group with nothing that fits the target is not shown. TIME (ADDENDUM-62 A, the
     * time flow) is written on the page's Time Flow tab; its colour is the hourglass's sand, for the charge and release.
     * CORPSE is the Saint's Corpse's own writes (owner decision 4), in the relic's old gold.
     */
    public enum Group {
        VITAL(0xFFD04A4A), ATTRIBUTES(0xFF3FA34D), WILL(0xFF8E5BD0), POSITION(0xFF2F9FBF), EXISTENCE(0xFF2B2B3A),
        BLOCK(0xFF8A6A3A), ITEM(0xFFB08A2E), PROJECTILE(0xFF6A7A8A), NEGATION(0xFF8EB4E8), TIME(0xFFE2A03A),
        CORPSE(0xFFD9B44A);

        public final int colour;

        Group(int colour) {
            this.colour = colour;
        }

        public Component label() {
            return Component.translatable("overwrite.rotp_twoh.group." + lower(this));
        }

        public ResourceLocation sprite() {
            return OwCodes.sprite("group/" + lower(this));
        }
    }

    /** Why a target or a row cannot take something now (server brief 11.1). */
    public enum StateCode {
        OK, WRONG_TARGET, DISABLED, PVP_OFF, PROTECTED, IMMUNE, FORM_FORBIDDEN, TARGET_LOST, NO_PERMISSION,
        LIMIT_REACHED, OUT_OF_REACH, OFFLINE, ALREADY_EXISTS,
        // item creation (canon brief 8): never held as an ordinary stack, EPIC, or in the not_creatable tag
        NOT_OWNED, TOO_RARE, SPECIAL,
        // the Saint's Corpse (ADDENDUM-50 and 53): a threshold of parts not met, and something past the limit his
        // parts allow; the refusal's requirement says which parts
        CORPSE_THRESHOLD, CORPSE_LIMIT,
        // the corpse-limits lane's position refusals (limits\HANDOFF-MAIN.md), if the main line registers them
        POSITION_UNSAFE, POSITION_RETURN_LOCKED, POSITION_HISTORY_UNAVAILABLE,
        // the main line's v2 wire (OverwriteAvailability.Code, 2026-11-27): no return point recorded, a meal grant on
        // something that is not eaten, and a mark that became a trace (only the summon applies)
        POSITION_RETURN_POINT_UNAVAILABLE, NOT_EDIBLE, TRACE,
        // the server's SPECIAL where a Stand cannot reach (stand_proof): a held stack, a summon across dimensions that
        // carries such a thing, an erase of a body that carries one; SPECIAL itself stays the creation's refusal
        STAND_PROOF,
        // the server's ALREADY_EXISTS for an individual time: the target already runs at the rate asked (x1 on a target
        // nobody has touched included)
        SAME_RATE;

        public Component label() {
            return Component.translatable("overwrite.rotp_twoh.state." + lower(this));
        }
    }

    /**
     * The server's SPECIAL in its context: on a held stack, a summon (pos_pull, the trace's cross-dimension pull), an
     * erase or an individual time it means something no Stand can touch (stand_proof); otherwise (a form's result) what
     * cannot be created.
     */
    public static StateCode special(TargetKind target, @javax.annotation.Nullable String opPath) {
        return target == TargetKind.HELD || "pos_pull".equals(opPath) || "erase".equals(opPath)
                || INDIVIDUAL_TIME.equals(opPath) ? StateCode.STAND_PROOF : StateCode.SPECIAL;
    }

    /**
     * A server refusal in its operation's context: SPECIAL as {@link #special} reads it, and ALREADY_EXISTS of an
     * individual time as its own (the creation's "already in this world" says nothing of a rate); the rest as it came.
     */
    public static StateCode inContext(StateCode state, TargetKind target, @javax.annotation.Nullable String opPath) {
        if (state == StateCode.SPECIAL) {
            return special(target, opPath);
        }
        return state == StateCode.ALREADY_EXISTS && INDIVIDUAL_TIME.equals(opPath) ? StateCode.SAME_RATE : state;
    }

    /** A charge's ALREADY_EXISTS of an individual time: a refusal for its rate, not the creation's result. */
    public static boolean sameRate(@javax.annotation.Nullable ResultCode code, @javax.annotation.Nullable String opPath) {
        return code == ResultCode.ALREADY_EXISTS && INDIVIDUAL_TIME.equals(opPath);
    }

    /** The corpse-limits lane's draft names for a threshold refusal (its Requirement.rejection()). */
    private static final java.util.Set<String> THRESHOLD_NAMES = java.util.Set.of("CORPSE_PART_REQUIRED",
            "CORPSE_SPINE_AND_THREE_REQUIRED", "CORPSE_ALL_NINE_REQUIRED");

    /** A refusal's state code by the server's name, the lane's threshold names included; null for an unknown one. */
    public static StateCode state(String name) {
        if (name != null && THRESHOLD_NAMES.contains(name.toUpperCase(Locale.ROOT))) {
            return StateCode.CORPSE_THRESHOLD;
        }
        return parse(StateCode.class, name, null);
    }

    /** How one entry of a charge ended; a refusal can carry the {@link StateCode} that names its reason. */
    public enum ResultCode {
        SUCCESS, CANCELLED, INTERRUPTED, NO_SOULS, TARGET_LOST, OUT_OF_REACH, REFUSED_PROTECTED, COUNTERED, REFUSED,
        OFFLINE, ALREADY_EXISTS,
        // ADDENDUM-53: written, held to the limit the Saint's Corpse allows (the frontend's name for the server's CLAMP)
        CLAMPED;

        public String key() {
            return "overwrite.rotp_twoh.result." + lower(this);
        }
    }

    /** A dead record's category, shown as a badge beside its name. */
    public enum DeadCategory {
        // ERASED: a player the user erased (the v2 wire's DeadRow); its price restores his truth, not a revive
        FOLLOWER, PLAYER, OTHER, ERASED;

        public Component label() {
            return Component.translatable("gui.rotp_twoh.page.dead." + lower(this));
        }

        public ResourceLocation sprite() {
            return OwCodes.sprite("dead/" + lower(this));
        }
    }

    /** What makes souls drain each second on the soul row. */
    public enum OvertimeKind {
        TIME_STOP, REALM, BLACK_HOLE, FIST_ERASE;

        public Component label() {
            return Component.translatable("hud.rotp_twoh.overtime." + lower(this));
        }

        public ResourceLocation sprite() {
            return OwCodes.sprite("overtime/" + lower(this));
        }
    }

    /** What a form change turns its source into (server brief 8.4): a block, an item or an entity type. */
    public enum FormKind {
        BLOCK, ITEM, ENTITY
    }

    /**
     * A row of the server's lists; the client only ever sends these back, never an id or a position. STAND is a marked
     * Stand (the v8 page's Stand rows): its user and type, whether summoned or recalled.
     */
    public enum TargetKind {
        MARK, DEAD, CROSSHAIR, CROSSHAIR_FRONT, SELF, HELD, WORLD, STAND, NONE
    }

    /** What the crosshair row locked when the page opened. */
    public enum CrosshairKind {
        BLOCK, FLUID, ENTITY;

        public Component label() {
            return Component.translatable("gui.rotp_twoh.page.crosshair." + lower(this));
        }
    }
}
