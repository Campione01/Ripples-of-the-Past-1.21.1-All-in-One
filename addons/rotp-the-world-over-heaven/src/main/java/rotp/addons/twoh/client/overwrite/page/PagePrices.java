package rotp.addons.twoh.client.overwrite.page;

import java.util.List;
import java.util.function.LongSupplier;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import rotp.addons.twoh.client.overwrite.OwQuotes;
import rotp.addons.twoh.client.overwrite.line.LineOffer;

/** The price a page row shows before and after the server's quote. Pure. */
public final class PagePrices {
    /** The price of an inscription the server has yet to quote. */
    public static final long PENDING = -2;

    private PagePrices() {}

    /**
     * The server's quote once it came, none (-1) when it refused this very inscription; before its answer
     * {@link #PENDING} while it will answer (live pass L2: a local 4 showed before the server's 245), else, with no
     * quote channel, the local estimate.
     */
    public static long shown(@Nullable OwQuotes.Answer answer, boolean serverQuotes, LongSupplier local) {
        return answer == null && serverQuotes ? PENDING : OwQuotes.priceOr(answer, local);
    }

    /** Whether a write may be pressed at this price: the page shows him one, and he has the souls for it. */
    public static boolean payable(long price, long souls) {
        return price >= 0 && price <= souls;
    }

    /**
     * A write at this price, which he can pay or not, with what goes with it by {@code answer}, the server's word on it;
     * without a price it is still being asked.
     */
    static LineOffer offer(long price, long souls, @Nullable OwQuotes.Answer answer) {
        if (price < 0) {
            return LineOffer.asking();
        }
        LineOffer priced = LineOffer.at(price, payable(price, souls));
        Component with = note(answer);
        return with == null ? priced : new LineOffer(priced.state(), price, priced.reason(), List.of(with));
    }

    /** What the server says beside a price: how much goes with the thing that is written on. */
    @Nullable
    static Component note(@Nullable OwQuotes.Answer answer) {
        return answer == null || !answer.priced() || answer.detail() == null || answer.detail().label() == null ? null
                : answer.detail().label().component();
    }
}
