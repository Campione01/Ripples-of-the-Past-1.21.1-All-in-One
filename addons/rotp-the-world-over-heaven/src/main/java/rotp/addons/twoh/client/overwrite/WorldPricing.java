package rotp.addons.twoh.client.overwrite;

import rotp.addons.twoh.client.overwrite.WorldModel.Order;

/**
 * The world rules' prices the World tab previews (server brief 10.1; ADDENDUM-52), from the world-rules lane's shared
 * price code the payload side installs. Until it is installed every price is unknown and nothing is computed here.
 */
public final class WorldPricing {
    /**
     * A rule's price: the opening price (the whole price of an inscribed or a one-time rule; the realm price inside
     * one's Heaven) and the price per second while held. An opening below 0 is unknown.
     */
    public record Quote(long opening, double perSecond) {
        public static final Quote UNKNOWN = new Quote(-1, 0);

        public boolean known() {
            return opening >= 0;
        }

        /** The souls missing for the opening price; none while the price is unknown, which only the server can then say. */
        public long missing(long souls) {
            return Math.max(0, opening - souls);
        }
    }

    public interface Pricer {
        Quote quote(Order order, int dimensionCount);
    }

    private static Pricer pricer = (order, dimensions) -> Quote.UNKNOWN;

    private WorldPricing() {}

    public static void install(Pricer installed) {
        pricer = installed;
    }

    public static Quote quote(Order order, int dimensionCount) {
        return pricer.quote(order, dimensionCount);
    }
}
