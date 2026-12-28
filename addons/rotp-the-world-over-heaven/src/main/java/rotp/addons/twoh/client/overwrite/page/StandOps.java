package rotp.addons.twoh.client.overwrite.page;

import java.util.Optional;
import java.util.function.IntFunction;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import rotp.addons.twoh.client.overwrite.OwModel;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.client.overwrite.OwModel.StandRow;

/**
 * The two Stand operations on a Stand row, the Stand's vanishing and its degree of awakening (main's R7,
 * OVERWRITE-V3-SERVER-HANDOFF, the section of that name): the erase
 * sends 0 and leaves its author an erased row, recalled and holding the erase's record; the awakening sends a whole
 * level from 0 to the row's own maximum (the catalogue's bound is only the data type's). His own The World Over
 * Heaven is a row too, reached from the Self tab and not among the marked Stands: it takes the awakening alone.
 */
public final class StandOps {
    public static final ResourceLocation ERASE = ResourceLocation.fromNamespaceAndPath("rotp_twoh", "stand_erase");
    public static final ResourceLocation AWAKENING = ResourceLocation.fromNamespaceAndPath("rotp_twoh", "stand_awakening");
    /** The World Over Heaven is one Stand: a row of it on his page is his own. */
    public static final ResourceLocation TWOH = ResourceLocation.fromNamespaceAndPath("rotp_twoh", "the_world_over_heaven");

    private StandOps() {}

    public static boolean own(StandRow row) {
        return TWOH.equals(row.standId());
    }

    /** Erased: recalled with no body, and the erase's record is written on it. */
    public static boolean erased(StandRow row, IntFunction<Optional<OpDef>> defs) {
        return !row.summoned() && row.standEntityId() < 0 && row.states().stream()
                .anyMatch(s -> defs.apply(s.opIndex()).map(d -> ERASE.equals(d.id())).orElse(false));
    }

    /**
     * Whether a Stand row offers the operation: his own the awakening only, an erased one or one without his mark
     * nothing (what is written on it can still be restored), unless the page still stands at that one.
     */
    public static boolean offers(OpDef op, StandRow row, IntFunction<Optional<OpDef>> defs) {
        if (own(row)) {
            return AWAKENING.equals(op.id());
        }
        return (marked(row) || row.held()) && !erased(row, defs);
    }

    /** Whether it is in the list of Stands: not his own, and without his mark only for what is written on it. */
    public static boolean listed(StandRow row) {
        return !own(row) && (!row.held() || !row.states().isEmpty());
    }

    /** Without his mark a Stand is on the page only for what he wrote on it. */
    public static boolean marked(StandRow row) {
        return row.markExpiresAt() >= 0;
    }

    /** The amount the page offers: the awakening's levels on this row, starting at its level; any other op's own. */
    @Nullable
    public static OwModel.Magnitude range(OpDef op, @Nullable StandRow row) {
        OwModel.Magnitude mag = op.magnitude();
        if (mag == null || row == null || !AWAKENING.equals(op.id())) {
            return mag;
        }
        int max = Math.max(0, row.maxResolveLevel());
        return new OwModel.Magnitude(0, max, 1, Math.max(0, Math.min(max, row.resolveLevel())), mag.unit());
    }
}
