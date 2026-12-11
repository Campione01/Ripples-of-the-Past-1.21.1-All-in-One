package rotp.addons.twoh;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class TwohOvertimePricing {
    private static final BigDecimal MAX_SOULS = BigDecimal.valueOf(Long.MAX_VALUE);

    private TwohOvertimePricing() {}

    static long rate(long base, int doublingSeconds, int paidSeconds) {
        return Math.round(base * Math.pow(2.0, paidSeconds / (double) doublingSeconds));
    }

    public static Payment quote(long rate, double multiplier, double realmFactor, BigDecimal carry) {
        if (realmFactor == 1.0) {
            return new Payment((long) Math.ceil(rate * multiplier), carry);
        }
        // The whole debit and the remaining decimal are derived from the same amount each second.
        BigDecimal debt = BigDecimal.valueOf(rate).multiply(BigDecimal.valueOf(multiplier))
                .multiply(BigDecimal.valueOf(realmFactor)).add(carry);
        BigDecimal whole = debt.setScale(0, RoundingMode.FLOOR);
        return new Payment(whole.min(MAX_SOULS).longValueExact(), debt.subtract(whole));
    }

    public record Payment(long souls, BigDecimal carry) {}
}
