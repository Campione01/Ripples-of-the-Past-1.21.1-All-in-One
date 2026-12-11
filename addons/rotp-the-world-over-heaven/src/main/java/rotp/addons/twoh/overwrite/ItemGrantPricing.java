package rotp.addons.twoh.overwrite;

/** The server and client use the same integral item-grant quote. */
public final class ItemGrantPricing {
    private ItemGrantPricing() {}

    public static long itemEffectsPrice(double[] weights, int[] levels, int ticks, int count, int maxSeconds,
            double permanentFactor) {
        if (weights.length != levels.length || ticks < -1 || count < 1 || maxSeconds < 1
                || !Double.isFinite(permanentFactor) || permanentFactor <= 0) {
            throw new IllegalArgumentException("Invalid item grant price input");
        }
        if (weights.length == 0) {
            return 0;
        }
        double sum = 0;
        for (int i = 0; i < weights.length; i++) {
            if (!Double.isFinite(weights[i]) || weights[i] <= 0 || levels[i] < 1) {
                throw new IllegalArgumentException("Invalid item grant effect");
            }
            sum += weights[i] * levels[i] * levels[i];
        }
        double minutes = ticks == -1 ? maxSeconds / 60.0 * permanentFactor : Math.max(0.25, ticks / 1200.0);
        double price = sum * minutes * (1 + 0.25 * (weights.length - 1)) * count;
        return Math.max(1, (long) Math.ceil(price - 1e-9));
    }
}
