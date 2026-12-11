package rotp.addons.twoh.client.overwrite;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.net.OverwriteWire;
import rotp.addons.twoh.overwrite.OverwriteAvailability;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition;
import rotp.addons.twoh.overwrite.StandMoveNames;

import net.minecraft.resources.ResourceLocation;

/**
 * The page's synced reading of its target rows, apart from TwohClientHooksImpl so that it needs no client: each row's
 * availability facts, checked with the shared OverwriteAvailability, and the options an operation offers on a row.
 * The single-skill seal picks from the target's own moves (server brief 8.3, UC-D34): the server's list for the row,
 * in its order, which an armed option index points into (TwohOverwriteOrder.fromWire).
 */
public final class OwRows {
    private static final String SEAL = "seal_ability";
    private static final Map<String, OverwriteAvailability.Facts> FACTS = new HashMap<>();
    private static final Map<String, List<OwModel.Option>> MOVES = new HashMap<>();

    private OwRows() {}

    public static void clear() {
        FACTS.clear();
        MOVES.clear();
    }

    public static void put(TargetKind kind, int row, OverwriteAvailability.Facts facts) {
        FACTS.put(key(kind, row), facts);
    }

    public static void remove(TargetKind kind, int row) {
        FACTS.remove(key(kind, row));
        MOVES.remove(key(kind, row));
    }

    /** A living row as the server sent it. */
    public static void mark(OverwriteWire.MarkRow m) {
        FACTS.put(key(TargetKind.MARK, m.row()), m.facts().availability());
        MOVES.put(key(TargetKind.MARK, m.row()), moves(m.snapshot().standTypeId(), m.snapshot().sealableAbilities()));
    }

    /** The operation on that row by the row's synced facts; null when the row has none (the server decides). */
    @Nullable
    public static OverwriteAvailability.Code check(OverwriteOperationDefinition def, OverwriteAvailability.Rules rules,
            TargetKind kind, int row, double magnitude, int option) {
        OverwriteAvailability.Facts facts = FACTS.get(key(kind, row));
        if (facts == null) {
            return null;
        }
        String chosen = def.handler() == OverwriteOperationDefinition.Handler.SEAL_ABILITY
                ? named(MOVES.getOrDefault(key(kind, row), List.of()), option)
                : option >= 0 && option < def.options().size() ? def.options().get(option) : "";
        if (def.handler() == OverwriteOperationDefinition.Handler.INDIVIDUAL_TIME) {
            // hostile or not by the rate the target has now against the one asked: the row's facts do not carry that rate,
            // so a refusal for a player is the server's (its quote), not the facts' reading of a hostile write
            return OverwriteAvailability.check(def, facts, rules, magnitude, chosen, "", true);
        }
        return OverwriteAvailability.check(def, facts, rules, magnitude, chosen);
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
