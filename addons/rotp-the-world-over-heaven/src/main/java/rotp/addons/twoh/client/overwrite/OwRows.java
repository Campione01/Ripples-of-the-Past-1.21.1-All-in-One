package rotp.addons.twoh.client.overwrite;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.overwrite.OwCodes.StateCode;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.net.OverwriteWire;
import rotp.addons.twoh.overwrite.OverwriteAvailability;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition;
import rotp.addons.twoh.overwrite.StandMoveNames;
import rotp.addons.twoh.overwrite.blockstate.BlockFact;
import rotp.core.api.overwrite.SubjectRef;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The page's synced reading of its target rows, apart from TwohClientHooksImpl so that it needs no client: each row's
 * availability facts, checked with the shared OverwriteAvailability, and the options an operation offers on a row.
 * The single-skill seal picks from the target's own moves (server brief 8.3, UC-D34): the server's list for the row,
 * in its order, which an armed option index points into (TwohOverwriteOrder.fromWire).
 */
public final class OwRows {
    private static final String SEAL = "seal_ability";
    private static final String SOME_ENCHANTMENT = "minecraft:mending";
    private static final String SOME_SLOT = "ring";
    private static final Map<String, OverwriteAvailability.Facts> FACTS = new HashMap<>();
    private static final Map<String, Supplier<BlockState>> BLOCKS = new HashMap<>();
    private static boolean ascended;
    private static final Map<String, List<OwModel.Option>> MOVES = new HashMap<>();
    private static double realmShare = Double.NaN;
    private static OverwriteAvailability.Rules rules = OverwriteAvailability.Rules.DEFAULT;

    private OwRows() {}

    /** The server's switches come with its catalogue and outlive a page. */
    public static void rules(OverwriteAvailability.Rules synced) {
        rules = synced;
    }

    /** What the server allows and how far; its defaults until it has said so. */
    public static OverwriteAvailability.Rules rules() {
        return rules;
    }

    /** The highest enchantment level the server takes; 0 for no limit of its own. */
    static int enchantmentCap() {
        return rules.enchantOverwriteMaxLevel();
    }

    /** {@code ends}: what he writes now ends with his own Dark Dimension if he likes, for {@code share}, 0 to 1, of the price. */
    public static void realm(boolean ends, double share) {
        realmShare = ends ? share : Double.NaN;
    }

    /** The share of {@link #realm}; NaN while he writes as everywhere else. */
    static double realmShare() {
        return realmShare;
    }

    public static void clear() {
        ascended = false;
        realmShare = Double.NaN;
        FACTS.clear();
        BLOCKS.clear();
        MOVES.clear();
    }

    public static void self(OverwriteWire.SelfRow row) {
        put(TargetKind.SELF, -1, row.facts().availability());
        ascended = row.ascended();
    }

    public static void put(TargetKind kind, int row, OverwriteAvailability.Facts facts) {
        FACTS.put(key(kind, row), facts);
    }

    /** The block that a row is, looked at anew each time it is asked for. */
    public static void block(TargetKind kind, int row, Supplier<BlockState> state) {
        BLOCKS.put(key(kind, row), state);
    }

    public static void remove(TargetKind kind, int row) {
        FACTS.remove(key(kind, row));
        BLOCKS.remove(key(kind, row));
        MOVES.remove(key(kind, row));
    }

    /** Built-in screens still use their broad living and object categories. Provider modes use exact subjects. */
    public static int targetBits(OverwriteOperationDefinition definition) {
        boolean external = definition.handler() == OverwriteOperationDefinition.Handler.EXTERNAL;
        int bits = 0;
        for (var target : definition.targets()) {
            bits |= switch (target) {
                case SELF -> OwModel.T_SELF;
                case LIVING -> OwModel.T_LIVING | OwModel.T_PLAYER | OwModel.T_MOB;
                case MOB -> OwModel.T_MOB | (external ? 0 : OwModel.T_LIVING);
                case STAND_USER -> OwModel.T_STAND_USER | (external ? 0 : OwModel.T_LIVING);
                case PLAYER -> OwModel.T_PLAYER;
                case DEAD -> OwModel.T_DEAD;
                case BLOCK -> OwModel.T_BLOCK | OwModel.T_FLUID;
                case EMPTY -> OwModel.T_FRONT;
                case ITEM_ENTITY -> OwModel.T_ITEM_ENTITY | (external ? 0 : OwModel.T_OBJECT);
                case PROJECTILE -> OwModel.T_PROJECTILE | (external ? 0 : OwModel.T_OBJECT);
                case OBJECT -> OwModel.T_OBJECT;
                case HELD_ITEM -> OwModel.T_ITEM;
                case STAND -> OwModel.T_STAND;
                case AREA -> OwModel.T_AREA;
                case CELL -> OwModel.T_CELL;
            };
        }
        return bits;
    }

    /** WORLD -1 is the area selection. Indexed effects have a different authorization path. */
    public static @Nullable SubjectRef.Kind subject(TargetKind target, int row) {
        return switch (target) {
            case SELF -> SubjectRef.Kind.SELF;
            case WORLD -> row == -1 ? SubjectRef.Kind.AREA : null;
            case HELD -> row == 0 || row == 1 ? SubjectRef.Kind.HELD_ITEM : null;
            case STAND -> row >= 0 ? SubjectRef.Kind.STAND : null;
            case MARK, CROSSHAIR -> {
                var facts = FACTS.get(key(target, row));
                if (facts == null || facts.status() == OverwriteAvailability.Code.TRACE) yield null;
                yield switch (facts.target()) {
                    case PLAYER -> SubjectRef.Kind.PLAYER;
                    case MOB -> SubjectRef.Kind.MOB;
                    case ITEM_ENTITY -> SubjectRef.Kind.ITEM_ENTITY;
                    case PROJECTILE -> SubjectRef.Kind.PROJECTILE;
                    case OBJECT -> SubjectRef.Kind.OBJECT;
                    default -> null;
                };
            }
            default -> null;
        };
    }

    /** The server still checks marks, live ability, choices and tier for the selected mode. */
    public static boolean offersExternal(OwModel.OpDef op, TargetKind target, int row) {
        var subject = subject(target, row);
        boolean offered = subject != null && op.schema() != null && op.source().enabled()
                && op.schema().modes().values().stream()
                        .anyMatch(mode -> mode.targets().contains(subject));
        if (!offered || subject != SubjectRef.Kind.HELD_ITEM) return offered;
        var held = OwItems.held(row == 1);
        return held != null && OverwriteAvailability.acceptsHeldItem(op.id(), held.item(), held.count());
    }

    /** A living row as the server sent it. */
    public static void mark(OverwriteWire.MarkRow m) {
        if (m.erased()) {
            // No live subject remains for a provider or a skill seal, even if this row used to be alive.
            remove(TargetKind.MARK, m.row());
            return;
        }
        FACTS.put(key(TargetKind.MARK, m.row()), m.facts().availability());
        MOVES.put(key(TargetKind.MARK, m.row()), moves(m.snapshot().standTypeId(), m.snapshot().sealableAbilities()));
    }

    /** Whether the row's target is too far away for any write now. */
    public static boolean tooFar(TargetKind kind, int row) {
        var facts = FACTS.get(key(kind, row));
        return facts != null && facts.status() == OverwriteAvailability.Code.OUT_OF_REACH;
    }

    /** The operation on that row by the row's synced facts; null when the row has none (the server decides). */
    @Nullable
    public static OverwriteAvailability.Code check(OverwriteOperationDefinition def, OverwriteAvailability.Rules rules,
            TargetKind kind, int row, double magnitude, int option) {
        return check(def, rules, kind, row, magnitude, option, false);
    }

    /** {@code taken}: the server's quote took this very order, so whether it harms a player is no question any more. */
    @Nullable
    private static OverwriteAvailability.Code check(OverwriteOperationDefinition def, OverwriteAvailability.Rules rules,
            TargetKind kind, int row, double magnitude, int option, boolean taken) {
        OverwriteAvailability.Facts facts = FACTS.get(key(kind, row));
        if (facts == null) {
            return null;
        }
        if (OverwriteAvailability.needsAscension(def, facts, ascended)) {
            return OverwriteAvailability.Code.ASCENSION_REQUIRED;
        }
        String chosen = switch (def.handler()) {
            case SEAL_ABILITY -> named(MOVES.getOrDefault(key(kind, row), List.of()), option);
            // the facts know the stack, not the enchantments: the one he chose is the server's to judge
            case ITEM_ENCHANT -> SOME_ENCHANTMENT;
            // nor its slots; the kind he chose has a name as soon as the server has sent its list
            case CURIOS_SLOTS -> Objects.requireNonNullElse(AttrCatalogue.slotAt(option), SOME_SLOT);
            default -> option >= 0 && option < def.options().size() ? def.options().get(option) : "";
        };
        if (taken || def.handler() == OverwriteOperationDefinition.Handler.INDIVIDUAL_TIME) {
            // hostile or not by what the target has now against what is asked: the row's facts do not carry that, so a
            // refusal for a player is the server's (its quote), not the facts' reading of a hostile write
            return OverwriteAvailability.check(def, facts, rules, magnitude, chosen, "", true);
        }
        return OverwriteAvailability.check(def, facts, rules, magnitude, chosen);
    }

    /** Whether the operation is made for what this row is, by some option at least; true where the row has no facts. */
    public static boolean fits(OwModel.OpDef op, TargetKind kind, int row) {
        OverwriteOperationDefinition def = op.source();
        if (def == null || !FACTS.containsKey(key(kind, row))) {
            return true;
        }
        BlockFact fact = def.blockFact();
        Supplier<BlockState> block = BLOCKS.get(key(kind, row));
        if (fact != null && block != null && fact.choices(block.get()).size() < 2) {
            return false;
        }
        for (int option = 0; option < Math.max(1, choices(op, kind, row).size()); option++) {
            if (check(def, rules, kind, row, def.defaultMagnitude(), option) != OverwriteAvailability.Code.WRONG_TARGET) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether an order can be written on a row now, and if not why: the server's answer to that very order when it
     * refused it, else what the row's record and synced facts say; OK where the page knows nothing (the server decides).
     */
    public static StateCode availability(@Nullable OwModel.Page page, OwPricing.Query q, @Nullable StateCode answered) {
        OverwriteOperationDefinition def = q.op().source();
        if (def == null) {
            return StateCode.OK;
        }
        if (page != null && !page.allowsOperation(q.target(), q.row(), def.handler())) {
            return StateCode.WRONG_TARGET;
        }
        if (q.target() == TargetKind.STAND || def.handler() == OverwriteOperationDefinition.Handler.EXTERNAL) {
            // no facts come with a Stand row: the server's quote says whether it can be written now
            return answered != null ? answered : StateCode.OK;
        }
        if (answered != null && answered != StateCode.OK) {
            return answered;
        }
        if (page != null && def.handler() == OverwriteOperationDefinition.Handler.RESTORE_TRUTH) {
            var restore = page.restoreStatus(q.target(), q.row());
            if (restore.isPresent()) {
                return q.recordIndex() == -1 ? restore.get() : StateCode.WRONG_TARGET;
            }
        }
        if (q.target() == TargetKind.DEAD) {
            return page == null ? StateCode.OK : page.deadRow(q.row()).map(OwModel.DeadRow::state)
                    .orElse(StateCode.TARGET_LOST);
        }
        OverwriteAvailability.Code code = check(def, rules, q.target(), q.row(), q.magnitude(), q.option(),
                answered == StateCode.OK);
        StateCode state = code == null ? StateCode.OK : OwCodes.state(code.name());
        return state != null ? state : StateCode.WRONG_TARGET;
    }

    /** What the operation's option cycler offers on that row. */
    public static List<OwModel.Option> choices(OwModel.OpDef op, TargetKind kind, int row) {
        return seal(op) ? MOVES.getOrDefault(key(kind, row), List.of()) : op.options();
    }

    /**
     * Whether the page shows that cycler: one option is no choice (block_harden's "unbreakable", pos_*), an attribute
     * is chosen from its own list; a seal names one of the target's moves even when he has only one.
     */
    public static boolean cycles(OwModel.OpDef op, TargetKind kind, int row) {
        return seal(op) ? !choices(op, kind, row).isEmpty() : op.options().size() > 1 && !AttrUi.attribute(op);
    }

    private static boolean seal(OwModel.OpDef op) {
        return TheWorldOverHeavenAddon.MOD_ID.equals(op.id().getNamespace()) && SEAL.equals(op.id().getPath());
    }

    private static String named(List<OwModel.Option> options, int index) {
        return index >= 0 && index < options.size() ? options.get(index).id() : "";
    }

    private static List<OwModel.Option> moves(@Nullable ResourceLocation stand, List<ResourceLocation> moves) {
        List<OwModel.Option> out = new ArrayList<>(moves.size());
        for (ResourceLocation move : moves) {
            out.add(new OwModel.Option(move.toString(), StandMoveNames.of(stand, move)));
        }
        return List.copyOf(out);
    }

    private static String key(TargetKind kind, int row) {
        return kind.name() + ":" + row;
    }
}
