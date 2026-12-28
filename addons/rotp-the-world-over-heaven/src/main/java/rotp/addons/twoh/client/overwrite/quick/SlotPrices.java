package rotp.addons.twoh.client.overwrite.quick;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.IntConsumer;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.line.LineTarget;
import rotp.addons.twoh.net.SlotPricesPayload.On;
import rotp.addons.twoh.net.SlotPricesPayload.Price;

import net.minecraft.core.BlockPos;

/**
 * What his slots cost on what he aims at, by the server's word alone. The server is asked as a view opens, and again when he
 * aims at something else or has something else in a slot, or stands elsewhere where a price may go by that. What it said of one
 * target is never shown for another; what does not depend on the target stays until the next answer. Client thread only.
 */
public final class SlotPrices {
    static final int ASK_EVERY_TICKS = 5;
    /** A question without an answer for this long is lost, and asked again. */
    static final int LOST_TICKS = 40;

    private final Map<Integer, Price> told = new HashMap<>();
    @Nullable
    private LineTarget target;
    private List<?> slots = List.of();
    private int number;
    private int sinceAsked = ASK_EVERY_TICKS;
    /** The last question was about what he aims at now and what the slots hold now. */
    private boolean asked;
    private boolean answered;
    /** Where he stood at the last question. */
    @Nullable
    private BlockPos askedAt;

    /**
     * Once a tick while a view is open, first as it opens.
     *
     * @param standing the block he stands in; null for nowhere
     */
    void tick(@Nullable LineTarget aimed, @Nullable BlockPos standing, List<?> held, IntConsumer ask) {
        sinceAsked++;
        if (!isSame(aimed, target)) {
            asked = false;
            told.values().removeIf(price -> price.on() == On.TARGET);
        }
        if (!held.equals(slots)) {
            asked = false;
            told.clear();
        }
        target = aimed;
        slots = held;
        // on his way he is still told what the last question brings: else he would hear nothing until he stops
        boolean waits = asked && !answered;
        boolean moved = !Objects.equals(standing, askedAt) && told.values().stream().anyMatch(price -> price.on() == On.ELSE);
        if (sinceAsked >= (waits ? LOST_TICKS : ASK_EVERY_TICKS) && (waits || !asked || moved)) {
            asked = true;
            answered = false;
            askedAt = standing;
            sinceAsked = 0;
            ask.accept(++number);
        }
    }

    /** Another side of the same block is another aim: what is written in front of a block is written on that side. */
    private static boolean isSame(@Nullable LineTarget one, @Nullable LineTarget other) {
        return one instanceof LineTarget.Being ? other != null && one.isSame(other) : Objects.equals(one, other);
    }

    /** The answer to the question with this number; one that is not the last, or about something else by now, is dropped. */
    void accept(int number, List<Price> prices) {
        if (asked && number == this.number) {
            answered = true;
            told.clear();
            prices.forEach(price -> told.put(price.slot(), price));
        }
    }

    /** Null while nothing is known of this slot. */
    @Nullable
    Price of(int slot) {
        return told.get(slot);
    }

    /** No view is open any more. The next one asks at once, and shows nothing of what was said before. */
    void forget() {
        told.clear();
        target = null;
        slots = List.of();
        asked = false;
        sinceAsked = ASK_EVERY_TICKS;
    }
}
