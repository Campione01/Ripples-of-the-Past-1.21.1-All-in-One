package rotp.addons.twoh;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TwohOverwriteRuntime.Bound;
import rotp.addons.twoh.TwohSelfOverwrites.SelfWrite;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.net.RaceOverwritePayloads.Action;
import rotp.addons.twoh.net.RaceOverwritePayloads.Details;
import rotp.addons.twoh.net.RaceOverwritePayloads.Phase;
import rotp.addons.twoh.net.RaceOverwritePayloads.Request;
import rotp.addons.twoh.net.RaceOverwritePayloads.Status;
import rotp.addons.twoh.overwrite.OverwriteAvailability;
import rotp.addons.twoh.overwrite.OverwriteLog;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.race.RaceChange;
import rotp.addons.twoh.overwrite.race.RaceJobs;
import rotp.addons.twoh.overwrite.race.RaceJobs.Quote;
import rotp.addons.twoh.overwrite.race.RaceOverwrites.Code;
import rotp.addons.twoh.overwrite.race.RaceWeaknesses;
import rotp.addons.twoh.overwrite.race.ResolveDecay;
import rotp.addons.twoh.selfoverwrite.SelfOverwriteAct;

/** Quotes and commits typed race edits through the Truth Page. What he makes of himself runs as a charge of the runtime. */
final class TwohRaceRuntime {
    private TwohRaceRuntime() {}

    static void request(ServerPlayer player, Request request) {
        var page = TwohOverwriteRuntime.state(player).session;
        if (page == null || !page.matches(player, request.nonce()) || request.action() == Action.DISARM) return;
        var bound = page.resolve(request.target());
        var target = bound == null ? null : target(player, bound);
        boolean write = request.action() == Action.ARM;
        Phase phase = write ? Phase.END : Phase.QUOTE;
        if (target == null || write && TwohOverwriteRuntime.callStand(player) == null) {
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
                var now = new Told(request.target(), edit, quote, RaceJobs.reading(target, edit));
                if (!write) {
                    page.raceTold = now;
                    send(player, request, phase, quote, quote.code());
                    return;
                }
                var pressed = pressed(request, now, page.raceTold);
                Code code = quote.code() != Code.OK ? quote.code() : pressed == null ? Code.QUOTE_CHANGED
                        : RaceJobs.holds(player, target, edit, pressed.quote(), pressed.gauge(), 0);
                if (code != Code.OK) {
                    written(player, page, request, target, now, code);
                } else if (target == player && TwohSoulEnergy.get(player) >= pressed.quote().souls()) {
                    speak(player, page, request, pressed);
                } else {
                    written(player, page, request, target, pressed,
                            RaceJobs.release(player, target, edit, pressed.quote(), pressed.gauge(), 0));
                }
            }
            case DISARM -> { }
        }
    }

    /** The last quote a page was told, with the Stand's gauge it was made at when the change is priced against one. */
    record Told(TargetRef target, RaceJobs.Edit edit, Quote quote, @Nullable ResolveDecay.Reading gauge) {}

    /**
     * What he presses for: the quote of now, unless it costs more than the page shows. Then it is the one the page was
     * told, which only stands while nothing but the gauge has sunk since; null when that is not the price he sees.
     */
    private static @Nullable Told pressed(Request request, Told now, @Nullable Told told) {
        if (request.shownSouls() < 0 || now.quote().souls() <= request.shownSouls()) return now;
        return told != null && told.target().equals(now.target()) && told.edit().equals(now.edit())
                && told.quote().souls() == request.shownSouls() ? told : null;
    }

    private static boolean restores(RaceJobs.Edit edit) {
        return edit instanceof RaceJobs.RestoreRace || edit instanceof RaceJobs.RestoreTraining
                || edit instanceof RaceJobs.RestoreWeakness;
    }

    /** What he makes of himself he speaks first; the price he pressed for is asked again at the end of his line. */
    private static void speak(ServerPlayer player, TwohOverwritePage page, Request request, Told pressed) {
        var act = SelfOverwriteAct.LONG;
        TwohOverwriteCharges.speakOnHimself(player, new SelfWrite(name(pressed.edit()), pressed.quote().souls(), act,
                () -> written(player, page, request, player, pressed, RaceJobs.release(player, player, pressed.edit(),
                        pressed.quote(), pressed.gauge(), act.chargeTicks())), () -> {}));
    }

    private static Component name(RaceJobs.Edit edit) {
        var operation = switch (edit) {
            case RaceJobs.Train train -> train.order().operation().id();
            case RaceJobs.Suppress ignored -> RaceWeaknesses.ID;
            case RaceJobs.Swap ignored -> RaceChange.ID;
            case RaceJobs.RestoreRace ignored -> OwnWrites.RESTORE;
            case RaceJobs.RestoreTraining ignored -> OwnWrites.RESTORE;
            case RaceJobs.RestoreWeakness ignored -> OwnWrites.RESTORE;
        };
        return OwnWrites.operationName(operation);
    }

    /**
     * Tells him what came of an edit, a refusal with the price of now, and shows what he has where his page is still open.
     *
     * @return whether it was written
     */
    private static boolean written(ServerPlayer player, TwohOverwritePage page, Request request, LivingEntity target,
            Told asked, Code code) {
        var edit = asked.edit();
        var quote = asked.quote();
        send(player, request, Phase.END, code == Code.OK ? quote : RaceJobs.preview(player, target, edit), code);
        if (code == Code.NOT_ENOUGH_SOULS) TwohVoice.noSouls(player);
        if (code != Code.OK) return false;
        OverwriteLog.written(player, TheWorldOverHeavenAddon.id("race"), target.getDisplayName().getString(), 0,
                edit.toString(), quote.souls());
        if (restores(edit)) {
            TwohWriteFx.undone(player, target);
        } else {
            TwohWriteFx.show(player.serverLevel(), player, target, target.position(), "race", null);
            TwohVoice.overwriteSound(player.serverLevel(), target.position(), quote.beneficial()
                    ? TwohVoice.WriteSound.SUPPORT : TwohVoice.WriteSound.OFFENSE);
        }
        var state = TwohOverwriteRuntime.state(player);
        if (state.session == page && page.matches(player, request.nonce())) {
            sendDetails(player, request, target);
            TwohPayloads.send(player, page.update(player, state));
        }
        return true;
    }

    private static @Nullable LivingEntity target(ServerPlayer player, Bound bound) {
        if (bound.kind() == TargetKind.SELF) return player;
        if (bound.kind() != TargetKind.MARK) return null;
        var target = TwohOverwriteSession.living(player, bound);
        return target != null && OverwriteMarks.pageReach(player, target) != OverwriteAvailability.Code.TARGET_LOST ? target : null;
    }

    private static void sendDetails(ServerPlayer player, Request request, LivingEntity target) {
        TwohPayloads.send(player, new Details(request.nonce(), request.target(), RaceJobs.view(player, target)));
    }

    private static void send(ServerPlayer player, Request request, Phase phase, Quote quote, Code code) {
        boolean affordable = code == Code.OK && (phase == Phase.END || TwohSoulEnergy.get(player) >= quote.souls());
        TwohPayloads.send(player, new Status(request.nonce(), request.target(), phase, code, quote.souls(), affordable,
                quote.archived(), quote.beneficial(), quote.values()));
    }
}
