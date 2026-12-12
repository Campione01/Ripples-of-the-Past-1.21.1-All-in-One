package rotp.addons.twoh.client.overwrite;

import java.util.List;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwCodes.ResultCode;
import rotp.addons.twoh.client.overwrite.OwModel.CrosshairRow;
import rotp.addons.twoh.client.overwrite.OwModel.Page;
import rotp.addons.twoh.client.overwrite.OwModel.Result;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * The action-bar line at the end of a charge (brief 7, result flash): the reason in words for everything that did not
 * simply succeed. One line: shortage first, else the first entry that did not go through, with how many more. A
 * refusal for the Saint's Corpse names what it takes, and a write held to the limit says so (ADDENDUM-53).
 */
public final class OwFeedback {
    private OwFeedback() {}

    static void announce(List<Result> results) {
        for (Result r : results) {
            if (sizeNoRoom(r)) {
                rotp.addons.twoh.client.overwrite.fx.SizeFx.refused();
                break;
            }
        }
        Component line = line(results);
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

    /** A success says nothing (its flash is enough), except a revive; a cancel says nothing. */
    private static boolean quiet(Result r) {
        if (r.code() == ResultCode.CANCELLED) {
            return true;
        }
        return r.code() == ResultCode.SUCCESS && !isRevive(r);
    }

    /** The body size refused because the larger body finds no room (POSITION_UNSAFE on rotp_twoh:attr/scale). */
    static boolean sizeNoRoom(Result r) {
        return r.code() == ResultCode.REFUSED && r.reason() == OwCodes.StateCode.POSITION_UNSAFE
                && OwState.defs().op(r.opIndex()).map(BodySize::is).orElse(false);
    }

    static boolean isRevive(Result r) {
        return OwState.defs().op(r.opIndex()).map(op -> "revive".equals(op.id().getPath())).orElse(false);
    }

    private static Component entry(Result r) {
        return switch (r.code()) {
            case SUCCESS -> Component.translatable("overwrite.rotp_twoh.result.revived", r.target());
            case OUT_OF_REACH -> Component.translatable(r.code().key(), r.target(), OwText.oneDecimal(r.number()),
                    OwText.oneDecimal(reach()));
            case REFUSED -> sizeNoRoom(r) ? Component.translatable("overwrite.rotp_twoh.result.size_no_room", r.target())
                    : Component.translatable(r.code().key(), CorpseCaps.reason(r.reason(), r.need()));
            case CLAMPED -> clamped(r);
            case INTERRUPTED, COUNTERED -> Component.translatable(r.code().key());
            default -> Component.translatable(r.code().key(), r.target());
        };
    }

    /** "Written at your limit: 16 blocks", and the part that would raise it when the server names one. */
    static Component clamped(Result r) {
        String unit = OwState.defs().op(r.opIndex()).map(op -> op.magnitude() != null ? op.magnitude().unit() : "")
                .orElse("");
        Component value = CorpseCaps.number(unit, r.number());
        return r.need() != null ? Component.translatable("overwrite.rotp_twoh.result.clamped.needs", value,
                r.need().who()) : Component.translatable(ResultCode.CLAMPED.key(), value);
    }

    /** The reach the crosshair row named, else the server's default object reach. */
    private static double reach() {
        Page page = OwState.page();
        CrosshairRow row = page != null ? page.crosshair() : null;
        return row != null && row.reach() > 0 ? row.reach() : 4.5;
    }
}
