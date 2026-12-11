package rotp.addons.twoh;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TwohOverwriteRuntime.Bound;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.net.RaceOverwritePayloads.Details;
import rotp.addons.twoh.net.RaceOverwritePayloads.Phase;
import rotp.addons.twoh.net.RaceOverwritePayloads.Request;
import rotp.addons.twoh.net.RaceOverwritePayloads.Status;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.race.RaceChange;
import rotp.addons.twoh.overwrite.race.RaceJobs;
import rotp.addons.twoh.overwrite.race.RaceJobs.Quote;
import rotp.addons.twoh.overwrite.race.RaceOverwrites.Code;
import rotp.addons.twoh.overwrite.race.ResolveDecay;

/** The typed race assignment held by the normal overwrite input handler. */
final class TwohRaceRuntime {
    private @Nullable Selection armed;
    private @Nullable Charge charge;
    private boolean readyCue;

    /** {@code gauge}: the Stand's resolve gauge as the quote was made at it, which decay alone may move before the write. */
    private record Selection(SessionNonce nonce, TargetRef ref, Bound bound, RaceJobs.Edit edit, Quote quote,
            @Nullable ResolveDecay.Reading gauge) {}
    private record Charge(Selection selection, long startedAt, int ticks) {}

    static void request(ServerPlayer player, Request request) {
        var state = TwohOverwriteRuntime.state(player);
        var page = state.session;
        if (page == null || !page.matches(player, request.nonce())) return;
        var race = state.race;
        var bound = page.resolve(request.target());
        var target = bound == null ? null : target(player, bound);
        if (target == null) {
            send(player, request.nonce(), request.target(), Phase.QUOTE, Quote.rejected(Code.TARGET_LOST), 0, 0);
            return;
        }
        switch (request.action()) {
            case VIEW -> TwohPayloads.send(player, new Details(request.nonce(), request.target(), RaceJobs.view(player, target)));
            case DISCARD -> {
                Code code = player == target && RaceChange.discardOwnArchive(player, request.archive())
                        ? Code.OK : Code.OWNED_RECORD;
                send(player, request.nonce(), request.target(), Phase.QUOTE, Quote.rejected(code), 0, 0);
                if (code == Code.OK) TwohPayloads.send(player, new Details(request.nonce(), request.target(), RaceJobs.view(player, target)));
            }
            case DISARM -> {
                if (!TwohOverwriteRuntime.charging(player)) race.unarm(player);
            }
            case PREVIEW, ARM -> {
                var edit = RaceJobs.canonical(request.edit());
                var quote = RaceJobs.preview(player, target, edit);
                boolean arm = request.action() == rotp.addons.twoh.net.RaceOverwritePayloads.Action.ARM;
                if (arm && TwohOverwriteRuntime.charging(player)) quote = Quote.rejected(Code.UNAVAILABLE);
                if (arm && quote.code() == Code.OK) {
                    race.armed = new Selection(request.nonce(), request.target(), bound, edit, quote,
                            RaceJobs.reading(target, edit));
                    send(player, request.nonce(), request.target(), Phase.ARMED, quote, scaledTicks(player, quote), 0);
                } else {
                    send(player, request.nonce(), request.target(), Phase.QUOTE, quote, scaledTicks(player, quote), 0);
                }
            }
        }
    }

    boolean armed() { return armed != null; }
    boolean charging() { return charge != null; }

    void unarm(ServerPlayer player) {
        if (armed == null) return;
        send(player, armed.nonce(), armed.ref(), Phase.DISARMED, armed.quote(), 0, 0);
        armed = null;
    }

    boolean start(ServerPlayer player) {
        if (charge != null || armed == null) return false;
        var target = target(player, armed.bound());
        int ticks = scaledTicks(player, armed.quote());
        // The wait before the charge and the release share one grace: the release counts the charge's time on top of it.
        Code standing = target == null ? Code.TARGET_LOST
                : RaceJobs.holds(player, target, armed.edit(), armed.quote(), armed.gauge(), 0);
        if (standing != Code.OK) {
            send(player, armed.nonce(), armed.ref(), Phase.END, Quote.rejected(standing), 0, 0);
            armed = null;
            return false;
        }
        charge = new Charge(armed, player.level().getGameTime(), ticks);
        readyCue = false;
        status(player, charge, Phase.START, Code.OK);
        TwohVoice.overwriteChargeStarted(player, false, charge.ticks());
        return true;
    }

    boolean tick(ServerPlayer player) {
        var running = charge;
        if (running == null) return false;
        if (TwohOverwriteRuntime.standFor(player) == null || target(player, running.selection().bound()) == null) {
            cancel(player, ResultCode.TARGET_LOST);
            return false;
        }
        int ticks = held(player, running);
        if (!readyCue && running.ticks() >= 40 && ticks >= running.ticks()
                && TwohSoulEnergy.get(player) >= running.selection().quote().souls()) {
            readyCue = true;
            TwohVoice.overwriteReady(player);
        }
        if (ticks % 10 == 0) status(player, running, Phase.UPDATE, Code.OK);
        return true;
    }

    boolean release(ServerPlayer player, boolean fire) {
        var running = charge;
        if (running == null) return false;
        if (!fire || held(player, running) < running.ticks()) {
            cancel(player, ResultCode.CANCELLED);
            return false;
        }
        charge = null;
        var selection = running.selection();
        var target = target(player, selection.bound());
        Code code = target == null || TwohOverwriteRuntime.standFor(player) == null ? Code.TARGET_LOST
                : RaceJobs.release(player, target, selection.edit(), selection.quote(), selection.gauge(), running.ticks());
        if (code == Code.OK) {
            armed = null;
            TwohOverwriteRuntime.raceCooldown(player, 60);
        } else if (code == Code.NOT_ENOUGH_SOULS) {
            TwohOverwriteRuntime.raceCooldown(player, 20);
            TwohVoice.noSouls(player);
        } else {
            armed = null;
        }
        status(player, running, Phase.END, code);
        return code == Code.OK;
    }

    void cancel(ServerPlayer player, ResultCode reason) {
        var running = charge;
        charge = null;
        if (running == null) return;
        var phase = reason == ResultCode.INTERRUPTED ? Phase.INTERRUPTED : Phase.CANCELLED;
        status(player, running, phase, reason == ResultCode.TARGET_LOST ? Code.TARGET_LOST : Code.OK);
        if (reason == ResultCode.TARGET_LOST) armed = null;
    }

    private static @Nullable LivingEntity target(ServerPlayer player, Bound bound) {
        if (bound.kind() == TargetKind.SELF) return player;
        if (bound.kind() != TargetKind.MARK) return null;
        var target = TwohOverwriteRuntime.living(player, bound);
        return target != null && OverwriteMarks.hasMark(player, target) ? target : null;
    }

    private static int scaledTicks(ServerPlayer player, Quote quote) {
        return quote.code() == Code.OK ? TwohOverwriteRuntime.scaledChargeTicks(player, quote.ticks()) : 0;
    }

    private static int held(ServerPlayer player, Charge charge) {
        return (int) Math.clamp(player.level().getGameTime() - charge.startedAt(), 0, Integer.MAX_VALUE);
    }

    private static void status(ServerPlayer player, Charge charge, Phase phase, Code code) {
        var selection = charge.selection();
        var quote = selection.quote();
        send(player, selection.nonce(), selection.ref(), phase, code == Code.OK ? quote :
                new Quote(code, quote.souls(), quote.ticks(), quote.archived(), quote.beneficial(), quote.values(), null),
                charge.ticks(), held(player, charge));
    }

    private static void send(ServerPlayer player, SessionNonce nonce, TargetRef target, Phase phase, Quote quote,
                             int ticks, int held) {
        TwohPayloads.send(player, new Status(nonce, target, phase, quote.code(), quote.souls(), ticks, held,
                quote.code() == Code.OK && TwohSoulEnergy.get(player) >= quote.souls(),
                quote.archived(), quote.beneficial(), quote.values()));
    }
}
