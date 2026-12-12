package rotp.addons.twoh;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TwohOverwriteRuntime.Bound;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.RaceOverwritePayloads.Action;
import rotp.addons.twoh.net.RaceOverwritePayloads.Details;
import rotp.addons.twoh.net.RaceOverwritePayloads.Phase;
import rotp.addons.twoh.net.RaceOverwritePayloads.Request;
import rotp.addons.twoh.net.RaceOverwritePayloads.Status;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.race.RaceChange;
import rotp.addons.twoh.overwrite.race.RaceJobs;
import rotp.addons.twoh.overwrite.race.RaceJobs.Quote;
import rotp.addons.twoh.overwrite.race.RaceOverwrites.Code;

/** Quotes and commits typed race edits through the Truth Page. */
final class TwohRaceRuntime {
    private TwohRaceRuntime() {}

    static void request(ServerPlayer player, Request request) {
        var state = TwohOverwriteRuntime.state(player);
        var page = state.session;
        if (page == null || !page.matches(player, request.nonce()) || request.action() == Action.DISARM) return;
        var bound = page.resolve(request.target());
        var target = bound == null ? null : target(player, bound);
        boolean write = request.action() == Action.ARM;
        Phase phase = write ? Phase.END : Phase.QUOTE;
        if (target == null || write && TwohOverwriteRuntime.standFor(player) == null) {
            send(player, request, phase, Quote.rejected(Code.TARGET_LOST), Code.TARGET_LOST);
            return;
        }
        switch (request.action()) {
            case VIEW -> sendDetails(player, request, target);
            case DISCARD -> {
                Code code = player == target && RaceChange.discardOwnArchive(player, request.archive())
                        ? Code.OK : Code.OWNED_RECORD;
                send(player, request, phase, Quote.rejected(code), code);
                if (code == Code.OK) sendDetails(player, request, target);
            }
            case PREVIEW, ARM -> {
                var edit = RaceJobs.canonical(request.edit());
                var quote = RaceJobs.preview(player, target, edit);
                Code code = write && quote.code() == Code.OK
                        ? RaceJobs.release(player, target, edit, quote) : quote.code();
                send(player, request, phase, quote, code);
                if (write && code == Code.NOT_ENOUGH_SOULS) TwohVoice.noSouls(player);
                if (write && code == Code.OK) {
                    var cue = edit instanceof RaceJobs.RestoreRace || edit instanceof RaceJobs.RestoreTraining
                            || edit instanceof RaceJobs.RestoreWeakness ? TwohVoice.WriteSound.NEGATE
                            : quote.beneficial() ? TwohVoice.WriteSound.SUPPORT : TwohVoice.WriteSound.OFFENSE;
                    TwohVoice.overwriteSound(player.serverLevel(), target.position(), cue);
                    if (state.session == page && page.matches(player, request.nonce())) {
                        sendDetails(player, request, target);
                        TwohPayloads.send(player, page.update(player, state));
                    }
                }
            }
            case DISARM -> { }
        }
    }

    private static @Nullable LivingEntity target(ServerPlayer player, Bound bound) {
        if (bound.kind() == TargetKind.SELF) return player;
        if (bound.kind() != TargetKind.MARK) return null;
        var target = TwohOverwriteRuntime.living(player, bound);
        return target != null && OverwriteMarks.hasMark(player, target) ? target : null;
    }

    private static void sendDetails(ServerPlayer player, Request request, LivingEntity target) {
        TwohPayloads.send(player, new Details(request.nonce(), request.target(), RaceJobs.view(player, target)));
    }

    private static void send(ServerPlayer player, Request request, Phase phase, Quote quote, Code code) {
        boolean affordable = code == Code.OK && (phase == Phase.END || TwohSoulEnergy.get(player) >= quote.souls());
        TwohPayloads.send(player, new Status(request.nonce(), request.target(), phase, code, quote.souls(), 0, 0, affordable,
                quote.archived(), quote.beneficial(), quote.values()));
    }
}
