package rotp.addons.twoh.client.overwrite;

import java.util.List;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwCodes.ResultCode;
import rotp.addons.twoh.client.overwrite.OwCodes.StateCode;
import rotp.addons.twoh.client.overwrite.OwModel.CrosshairRow;
import rotp.addons.twoh.client.overwrite.OwModel.Page;
import rotp.addons.twoh.client.overwrite.OwModel.Result;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * The action-bar line at the end of a charge (brief 7): the reason in words for everything that did not simply succeed.
 * One line: shortage first, else the first entry that did not go through, with how many more. A
 * refusal for the Saint's Corpse names what it takes (ADDENDUM-53).
 */
public final class OwFeedback {
    private OwFeedback() {}

    /** @param untold those of the results that no sentence beside their target tells */
    static void announce(List<Result> untold) {
        Component line = line(untold);
        Minecraft minecraft = Minecraft.getInstance();
        if (line != null && minecraft.player != null) {
            minecraft.player.displayClientMessage(line, true);
        }
    }

    @Nullable
    public static Component line(List<Result> results) {
        Result shortage = null;
        Result first = null;
        int others = 0;
        for (Result r : results) {
            if (r.code() == ResultCode.NO_SOULS) {
                if (shortage == null) {
                    shortage = r;
                }
                continue;
            }
            if (quiet(r)) {
                continue;
            }
            if (first == null) {
                first = r;
            }
            else {
                others++;
            }
        }
        if (shortage != null) {
            return Component.translatable(ResultCode.NO_SOULS.key(), OwText.souls((long) shortage.number()),
                    shortage.stillWaiting());
        }
        if (first == null) {
            return null;
        }
        Component one = entry(first);
        return others > 0 ? Component.translatable("overwrite.rotp_twoh.result.more", one, others) : one;
    }

    /** What he has done himself needs no words: a write shows in the world as far as it went, and he knows what he stopped. */
    static boolean quiet(Result r) {
        return r.succeeded() || r.code() == ResultCode.RUNNING || r.code() == ResultCode.CANCELLED;
    }

    /** The body size refused because the larger body finds no room (POSITION_UNSAFE on rotp_twoh:attr/scale). */
    static boolean sizeNoRoom(Result r) {
        return r.code() == ResultCode.REFUSED && r.reason() == OwCodes.StateCode.POSITION_UNSAFE
                && OwState.defs().op(r.opIndex()).map(BodySize::is).orElse(false);
    }

    private static Component entry(Result r) {
        return switch (r.code()) {
            case OUT_OF_REACH -> named(r) && r.number() > 0 ? Component.translatable(r.code().key(), r.target(),
                    OwText.oneDecimal(r.number()), OwText.oneDecimal(reach())) : why(r);
            case REFUSED -> sizeNoRoom(r) ? Component.translatable("overwrite.rotp_twoh.result.size_no_room", r.target())
                    : why(r);
            case INTERRUPTED, COUNTERED, WAITS, OCCUPIED, TRY_AGAIN -> Component.translatable(r.code().key());
            default -> named(r) ? Component.translatable(r.code().key(), r.target()) : why(r);
        };
    }

    /** What was gone before the server could look at it comes back without a name. */
    private static boolean named(Result r) {
        return !r.target().getString().isEmpty();
    }

    /** Why an entry was not written, beside or without its target's name; null for one that needs no words. */
    @Nullable
    public static Component why(Result r) {
        return switch (r.code()) {
            case SUCCESS, CLAMPED, CLAMPED_BY_TARGET, RUNNING, CANCELLED -> null;
            case NO_SOULS -> Component.translatable(r.code().key(), OwText.souls((long) r.number()));
            case INTERRUPTED, COUNTERED, WAITS, OCCUPIED, TRY_AGAIN -> Component.translatable(r.code().key());
            case REFUSED_PROTECTED -> StateCode.PROTECTED.label();
            case REFUSED -> r.need() == null && (r.reason() == null || r.reason() == StateCode.OK)
                    ? Component.translatable("overwrite.rotp_twoh.result.not_applied")
                    : CorpseCaps.reason(r.reason(), r.need());
            default -> OwCodes.parse(StateCode.class, r.code().name(), StateCode.WRONG_TARGET).label();
        };
    }

    /** The reach the crosshair row named, else the server's default object reach. */
    private static double reach() {
        Page page = OwState.page();
        CrosshairRow row = page != null ? page.crosshair() : null;
        return row != null && row.reach() > 0 ? row.reach() : 4.5;
    }
}
