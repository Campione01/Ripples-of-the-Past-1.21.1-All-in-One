package rotp.addons.twoh.client.overwrite;

import java.util.Map;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwCodes.StateCode;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.overwrite.position.PositionInput;
import rotp.core.api.overwrite.WriteRequest;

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
            int recordIndex, int shape, @Nullable PositionInput position, int secondRow,
            Map<String, WriteRequest.Input> inputs, boolean domain) {
        public Query {
            inputs = Map.copyOf(inputs);
            if (domain && target != TargetKind.MARK) throw new IllegalArgumentException("A domain needs a marked subject");
        }

        public Query(OpDef op, TargetKind target, int row, double magnitude, int option, boolean permanent,
                int recordIndex, int shape, @Nullable PositionInput position, int secondRow) {
            this(op, target, row, magnitude, option, permanent, recordIndex, shape, position, secondRow, Map.of(), false);
        }

        /** Resolve names in this catalogue. Incomplete inputs can ask for authorized choices. */
        public static Query external(OpDef op, TargetKind target, int row, WriteRequest.Parameters parameters,
                boolean domain) {
            if (op.mode(parameters.option()) == null) throw new IllegalArgumentException("Unknown overwrite mode");
            int option = op.source().options().indexOf(parameters.option());
            int shape = op.shapes().indexOf(parameters.shape());
            if (option < 0 && !parameters.option().isEmpty() || shape < 0 && !parameters.shape().isEmpty()) {
                throw new IllegalArgumentException("Unknown overwrite selection");
            }
            return new Query(op, target, row, parameters.magnitude(), option, parameters.permanent(), -1, shape,
                    null, -1, parameters.inputs(), domain);
        }

        public static Query external(OpDef op, TargetKind target, int row, WriteRequest.Parameters parameters) {
            return external(op, target, row, parameters, false);
        }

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

    public static StateCode availability(Query query) {
        return pricer != null ? pricer.availability(query) : StateCode.OK;
    }

    public static boolean switchedOff(int opIndex) {
        return pricer != null && pricer.switchedOff(opIndex);
    }
}
