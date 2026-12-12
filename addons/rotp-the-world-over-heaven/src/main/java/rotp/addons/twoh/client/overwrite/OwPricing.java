package rotp.addons.twoh.client.overwrite;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwCodes.StateCode;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.overwrite.position.PositionInput;

/**
 * Prices and availability for the page's previews. The brief has the client use the server's shared classes
 * (OverwriteCost, OverwriteAvailability) with the synced numbers and never re-implement them; the payload side
 * installs a pricer built on them. Until it does, no price is shown (an em dash) and nothing is refused here: the
 * server decides anyway.
 */
public final class OwPricing {
    /**
     * One request for a preview; {@code shape} is the place of a block shape in the catalogue's list (0: single); a
     * position operation's destination and second marked row (audit C9), priced as they will be written.
     */
    public record Query(OpDef op, TargetKind target, int row, double magnitude, int option, boolean permanent,
            int recordIndex, int shape, @Nullable PositionInput position, int secondRow) {
        public Query(OpDef op, TargetKind target, int row, double magnitude, int option, boolean permanent,
                int recordIndex, int shape) {
            this(op, target, row, magnitude, option, permanent, recordIndex, shape, null, -1);
        }

        public Query(OpDef op, TargetKind target, int row, double magnitude, int option, boolean permanent,
                int recordIndex) {
            this(op, target, row, magnitude, option, permanent, recordIndex, 0);
        }
    }

    public interface Pricer {
        /** The price, or -1 when it cannot be priced. */
        long price(Query query);

        /** The charge in ticks for a total. */
        int chargeTicks(long total);

        /** Whether the operation can be used on the target now, and if not, why. */
        StateCode availability(Query query);

        /** Whether the server has switched the operation off altogether (its config, or no support yet). */
        default boolean switchedOff(int opIndex) {
            return false;
        }
    }

    private static Pricer pricer;

    private OwPricing() {}

    public static void install(Pricer installed) {
        pricer = installed;
    }

    public static long price(Query query) {
        return pricer != null ? pricer.price(query) : -1;
    }

    public static int chargeTicks(long total) {
        return pricer != null ? pricer.chargeTicks(total) : OwText.fallbackChargeTicks(total);
    }

    public static StateCode availability(Query query) {
        return pricer != null ? pricer.availability(query) : StateCode.OK;
    }

    public static boolean switchedOff(int opIndex) {
        return pricer != null && pricer.switchedOff(opIndex);
    }
}
