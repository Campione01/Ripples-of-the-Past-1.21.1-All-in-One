package rotp.addons.twoh.client.overwrite;

import java.util.Locale;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.hud.CorpsePart;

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
     * time flow) is written on the page's Time Flow tab. CORPSE is the Saint's Corpse's own writes (owner decision 4).
     */
    public enum Group {
        VITAL, ATTRIBUTES, WILL, POSITION, EXISTENCE, BLOCK, ITEM, PROJECTILE, NEGATION, TIME, CORPSE;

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
        CORPSE_THRESHOLD, CORPSE_LIMIT, REVIVE_PART, REVIVE_ALL,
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
        SAME_RATE, ASCENSION_REQUIRED,
        // the price is no longer the one shown: nothing was written
        PRICE_CHANGED,
        // the server's POSITION_UNSAFE, ALREADY_EXISTS and corpse codes as inContext reads them: what it would become
        // or what would go back has no place there, the target is so already, it bears nothing that could be taken back,
        // and it holds as many parts of the Saint's Corpse as he does
        NO_ROOM, ALREADY_SO, NOTHING_TO_RESTORE, FEWER_PARTS,
        // an erase over an area with nothing in it, and a speed that the body's present form sets
        AREA_EMPTY, FORM_DECIDES,
        // a seal on one cell of a store that spans several blocks
        PART_OF_WHOLE,
        // the block or thing is a being in another form: it is not erased, and nothing is put in its place
        BEING_INSIDE,
        // the server's NO_ROOM for a thing on its way to him
        BAG_FULL;

        public Component label() {
            if (this == REVIVE_ALL) return CorpseCaps.Need.ALL.needs();
            if (this == REVIVE_PART) {
                var unlock = CorpseLimitText.unlock(TheWorldOverHeavenAddon.id("revive"),
                        values -> values.getOrDefault("general_targets", 0D) != 0);
                return (unlock.need() != null ? unlock.need() : CorpseCaps.Need.part(CorpsePart.HEART)).needs();
            }
            return Component.translatable("overwrite.rotp_twoh.state." + lower(this));
        }
    }

    /**
     * The server's SPECIAL in its context: on a held stack, a summon (pos_pull, the trace's cross-dimension pull), an
     * erase or an individual time it means something no Stand can touch (stand_proof); otherwise (a form's result) what
     * cannot be created.
     */
    public static StateCode special(TargetKind target, @javax.annotation.Nullable String opPath) {
        return target == TargetKind.HELD || target == TargetKind.CELL && !"form".equals(opPath) || "pos_pull".equals(opPath)
                || "erase".equals(opPath) || INDIVIDUAL_TIME.equals(opPath) || opPath != null && opPath.startsWith("block_")
                ? StateCode.STAND_PROOF : StateCode.SPECIAL;
    }

    /** A server refusal in its operation's context; one that reads the same everywhere as it came. */
    public static StateCode inContext(StateCode state, TargetKind target, @javax.annotation.Nullable String opPath) {
        return switch (state) {
            case SPECIAL -> special(target, opPath);
            case ALREADY_EXISTS -> already(opPath);
            // an undo says it of things and blocks alone: for a being that comes back, room is made
            case POSITION_UNSAFE -> "form".equals(opPath) || "restore_truth".equals(opPath) ? StateCode.NO_ROOM : state;
            case NO_ROOM -> "cell_take".equals(opPath) ? StateCode.BAG_FULL : state;
            case CORPSE_THRESHOLD -> "corpse_passive_suppression".equals(opPath) ? StateCode.FEWER_PARTS : state;
            default -> state;
        };
    }

    /** Only one brought back can be "in this world already"; of anything else ALREADY_EXISTS says that it is so. */
    private static StateCode already(@javax.annotation.Nullable String opPath) {
        return switch (opPath) {
            case "revive" -> StateCode.ALREADY_EXISTS;
            case INDIVIDUAL_TIME -> StateCode.SAME_RATE;
            case "restore_truth" -> StateCode.NOTHING_TO_RESTORE;
            case null -> StateCode.ALREADY_EXISTS;
            default -> StateCode.ALREADY_SO;
        };
    }

    /** A charge's ALREADY_EXISTS that is a refusal with its own reason, not the result of one brought back. */
    public static boolean alreadySo(@javax.annotation.Nullable ResultCode code, @javax.annotation.Nullable String opPath) {
        return code == ResultCode.ALREADY_EXISTS && already(opPath) != StateCode.ALREADY_EXISTS;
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

    /** Revive distinguishes ordinary creatures from players and bosses before the threshold names collapse. */
    public static StateCode state(String name, @javax.annotation.Nullable String opPath) {
        if ("revive".equals(opPath)) {
            if ("CORPSE_PART_REQUIRED".equals(name)) return StateCode.REVIVE_PART;
            if ("CORPSE_ALL_NINE_REQUIRED".equals(name)) return StateCode.REVIVE_ALL;
        }
        return state(name);
    }

    /** How one entry of a charge ended; a refusal can carry the {@link StateCode} that names its reason. */
    public enum ResultCode {
        SUCCESS, CANCELLED, INTERRUPTED, NO_SOULS, TARGET_LOST, OUT_OF_REACH, REFUSED_PROTECTED, COUNTERED, REFUSED,
        OFFLINE, ALREADY_EXISTS, AREA_EMPTY, FORM_DECIDES,
        // ADDENDUM-53: written, held to the limit the Saint's Corpse allows (the frontend's name for the server's CLAMP)
        CLAMPED,
        // an undo that is done as soon as its thing can be reached
        WAITS,
        // written as far as the target's own body let it: no part of the Saint's Corpse would help
        CLAMPED_BY_TARGET,
        // not written, and for no reason of its own: the page changed as he pressed
        TRY_AGAIN,
        // an undo that is done as soon as its place is free
        OCCUPIED,
        // an undo that goes on before his eyes
        RUNNING;

        public String key() {
            return switch (this) {
                case WAITS -> "message.rotp_twoh.overwrite.form_waits";
                case OCCUPIED -> "gui.rotp_twoh.external.occupied";
                default -> "overwrite.rotp_twoh.result." + lower(this);
            };
        }
    }

    /** A dead record's category, shown as a badge beside its name. */
    public enum DeadCategory {
        FOLLOWER, PLAYER, OTHER;

        public Component label() {
            return Component.translatable("gui.rotp_twoh.page.dead." + lower(this));
        }

        public ResourceLocation sprite() {
            return OwCodes.sprite("dead/" + lower(this));
        }
    }

    /** What a form change turns its source into (server brief 8.4): a block, an item or an entity type. */
    public enum FormKind {
        BLOCK, ITEM, ENTITY
    }

    /**
     * A row of the server's lists; the client only ever sends these back, never an id or a position. STAND is a marked
     * Stand (the v8 page's Stand rows): its user and type, whether summoned or recalled. CELL is one of {@link OwCells}.
     */
    public enum TargetKind {
        MARK, DEAD, CROSSHAIR, CROSSHAIR_FRONT, SELF, HELD, WORLD, STAND, NONE, CELL
    }

    /** What the crosshair row locked when the page opened. */
    public enum CrosshairKind {
        BLOCK, FLUID, ENTITY;

        public Component label() {
            return Component.translatable("gui.rotp_twoh.page.crosshair." + lower(this));
        }
    }
}
