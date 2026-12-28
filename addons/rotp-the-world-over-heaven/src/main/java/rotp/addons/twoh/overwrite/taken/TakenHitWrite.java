package rotp.addons.twoh.overwrite.taken;

import java.util.Optional;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.RealityOverwriteEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.overwrite.OverwriteLog;
import rotp.addons.twoh.overwrite.rewind.TwohRewindJournal;

/**
 * The write that the last blow never landed, from the press to its end. It keeps the blow that the player chose, names the
 * price as things stand, and takes souls only for what came back. Whoever lets a charge run in between ends it with
 * {@link #finish} or {@link #cancel}; a second end does nothing. Server thread.
 */
public final class TakenHitWrite {
    /** Its name for the overwrite events, the server's list of disabled writes and the log. */
    public static final ResourceLocation OPERATION = TheWorldOverHeavenAddon.id("hit_taken");

    private final ServerPlayer player;
    private final int id;
    private boolean ended;

    /**
     * What came of it.
     *
     * @param code SUCCESS, or why nothing was written and nothing paid
     * @param souls paid, or asked for in vain
     * @param words the one line for the player; null when there is nothing to say
     */
    public record End(ResultCode code, long souls, @Nullable Component words) {
        /** The blow is over, used up, or healed. */
        public static End nothingLeft() {
            return new End(ResultCode.TARGET_LOST, 0, TakenHitResult.nothingToTakeBack());
        }
    }

    private TakenHitWrite(ServerPlayer player, int id) {
        this.player = player;
        this.id = id;
    }

    /**
     * Fixes the blow at the press; a new one does not replace it.
     *
     * @param id the {@link TakenHitView#id()} that the player saw
     * @return empty when that blow cannot be taken back any more
     */
    public static Optional<TakenHitWrite> press(ServerPlayer player, int id) {
        return TakenHits.hold(player, id).map(hit -> new TakenHitWrite(player, hit.id()));
    }

    /** The blow and its price as things stand now; empty when nothing of it is left to take back. */
    public Optional<TakenHitView> hit() {
        return ended ? Optional.empty() : TakenHits.offer(player).filter(hit -> hit.id() == id);
    }

    /** Why it could not be written now; empty when it could. Changes nothing, so a charge asks it before it begins. */
    public Optional<End> refusal() {
        var hit = hit().orElse(null);
        if (hit == null) return Optional.of(End.nothingLeft());
        if (TwohConfig.overwriteBlocked(player.level())) return Optional.of(forbidden(hit.price()));
        return TwohSoulEnergy.get(player) < hit.price() ? Optional.of(tooFewSouls(hit.price())) : Optional.empty();
    }

    /** Checks everything again, writes it and takes the souls; or changes nothing and says why. */
    public End finish() {
        End end = refusal().orElseGet(this::write);
        cancel();
        return end;
    }

    /** Ends without the write: nothing is paid, and the blow is on offer again as long as its time lasts. */
    public void cancel() {
        if (ended) return;
        ended = true;
        TakenHits.release(player);
    }

    private End write() {
        var hit = hit().orElseThrow();
        long price = hit.price();
        if (NeoForge.EVENT_BUS.post(new RealityOverwriteEvent.Pre(player, OPERATION, player, price)).isCanceled()) {
            return forbidden(price);
        }
        if (!TwohSoulEnergy.trySpend(player, price)) return tooFewSouls(price);
        TakenHitResult result;
        try {
            result = TakenHits.undo(player).orElse(null);
        } catch (RuntimeException failure) {
            TwohSoulEnergy.add(player, price);
            OverwriteLog.brokeOff(player, OPERATION, price, failure);
            return new End(ResultCode.REFUSED, price, Component.translatable("overwrite.rotp_twoh.result.not_applied"));
        }
        long paid = result == null ? 0 : result.price();
        TwohSoulEnergy.add(player, price - paid);
        if (result == null) return End.nothingLeft();
        TwohRewindJournal.recordEntity(player.serverLevel(), player.getUUID(),
                TwohConfig.value(TwohConfig.REWIND_JOURNAL_MAX_ENTRIES));
        NeoForge.EVENT_BUS.post(new RealityOverwriteEvent.Post(player, OPERATION, player, paid));
        OverwriteLog.written(player, OPERATION, player.getScoreboardName(), result.points(), "", paid);
        return new End(ResultCode.SUCCESS, paid, result.message());
    }

    private static End forbidden(long price) {
        return new End(ResultCode.REFUSED_PROTECTED, price, Component.translatable("overwrite.rotp_twoh.state.no_permission"));
    }

    private static End tooFewSouls(long price) {
        return new End(ResultCode.NO_SOULS, price, Component.translatable("message.rotp_twoh.quick.no_souls", price));
    }
}
