package rotp.addons.twoh;

import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import rotp.addons.twoh.TwohOverwriteRuntime.Bound;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.PositionEchoPayloads.Reply;
import rotp.addons.twoh.net.PositionEchoPayloads.Request;
import rotp.addons.twoh.net.PositionEchoPayloads.Trace;
import rotp.addons.twoh.net.TouchPress;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.OverwritePosition;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.core.powersystem.standpower.entity.StandEntity;

import static rotp.addons.twoh.TheWorldOverHeavenAddon.id;

/** Server-side read of a single existing Truth Page selection or the user's current quick write. */
final class TwohPositionEcho {
    private static final ResourceLocation REWIND = id("pos_rewind");
    private static final ResourceLocation RESTORE = id("restore_truth");

    private TwohPositionEcho() {}

    static void register(PayloadRegistrar registrar) {
        var optional = registrar.optional();
        optional.playToServer(Request.TYPE, Request.STREAM_CODEC, (request, context) -> {
            if (!(context.player() instanceof ServerPlayer player) || player.connection == null
                    || !player.connection.hasChannel(Reply.TYPE)) return;
            boolean accepted = request.nonce() == null ? TwohOverwriteSession.acceptRequest(player)
                    : TwohOverwriteSession.acceptRequest(player, request.nonce());
            if (accepted) TwohPayloads.send(player, new Reply(request, preview(player, request)));
        });
        optional.playToClient(Reply.TYPE, Reply.STREAM_CODEC, (reply, context) -> reply.receive());
    }

    static @Nullable Trace preview(ServerPlayer player, Request request) {
        if (TwohOverwriteRuntime.standFor(player) == null) return null;
        var state = TwohOverwriteRuntime.state(player);
        if (request.nonce() == null) {
            var order = TwohOverwriteOrder.armed(player);
            if (order == null || !REWIND.equals(order.id())) return null;
            var bound = armedTarget(player, order);
            return bound == null ? null : checked(player, bound, order);
        }

        var page = state.session;
        if (page == null || !page.matches(player, request.nonce())) return null;
        var bound = page.resolve(request.target());
        if (bound == null) return null;
        UUID record = null;
        if (request.recordIndex() >= 0) {
            var target = TwohOverwriteSession.living(player, bound);
            if (target == null) return null;
            record = page.livingRestoreId(target, request.recordIndex());
            if (record == null) return null;
        }
        var operation = record != null || bound.kind() == TargetKind.DEAD
                || TwohOverwriteSession.displaced(player, bound) != null ? RESTORE : REWIND;
        var definition = OverwriteDefinitions.current().operation(operation);
        if (definition == null) return null;
        var mode = switch (bound.kind()) {
            case SELF -> TargetMode.SELF;
            case DEAD -> TargetMode.LATEST_DEAD;
            default -> TargetMode.CROSSHAIR;
        };
        return checked(player, bound, new TwohOverwriteOrder(operation, mode, definition.defaultMagnitude(),
                "", definition.defaultOption(), false, record));
    }

    private static @Nullable Bound armedTarget(ServerPlayer player, TwohOverwriteOrder order) {
        if (order.mode() == TargetMode.SELF) return new Bound(TargetKind.SELF, null, false);
        if (order.mode() != TargetMode.CROSSHAIR) return null;
        // The strike's own ray and reach, which mark nobody.
        var hit = new TwohOverwriteRuntime().strikeTarget(player, TouchPress.PLAIN).getEntity();
        if (hit instanceof StandEntity stand) hit = stand.getUser();
        if (!(hit instanceof LivingEntity target) || !OverwriteMarks.hasMark(player, target)) return null;
        return new Bound(TargetKind.MARK, target.getUUID(), false);
    }

    private static @Nullable Trace checked(ServerPlayer player, Bound bound, TwohOverwriteOrder order) {
        var definition = order.definition();
        boolean rewind = REWIND.equals(order.id());
        if (definition == null || (rewind
                ? definition.handler() != Handler.POSITION || !"rewind".equals(definition.defaultOption())
                : definition.handler() != Handler.RESTORE_TRUTH)) return null;
        // This is the normal write preflight, including live mark, range, corpse, PvP and landing rules.
        if (TwohOverwriteChecks.check(player, bound, order).code() != Code.OK) return null;
        if (bound.kind() == TargetKind.DEAD) {
            var vessel = TwohOverwriteSession.conversionVessel(player, bound);
            return vessel == null ? null : landing(player, vessel);
        }
        var erased = TwohOverwriteSession.displaced(player, bound);
        if (erased != null) return new Trace(erased.dimension(), -1, null, erased.position(), List.of());
        var target = TwohOverwriteSession.living(player, bound);
        if (target == null) return null;
        if (rewind) return OverwritePosition.echo(player, target, true, null);
        var record = OverwriteStates.find(target, order.record());
        if (record != null) {
            if (!record.author().equals(player.getUUID()) || !OverwriteStates.active(target, record)) return null;
            return OverwritePosition.echo(player, target, false, record);
        }
        var form = ConversionService.record(player.server, order.record()).orElse(null);
        if (form == null || !form.author().equals(player.getUUID())
                || !TwohOverwriteView.conversionMatchesLiving(target, form)) return null;
        return form.vessel() ? landing(player, form) : OverwritePosition.echo(player, target, false, null);
    }

    /** The representation may have moved since the page opened. Never expose its holder or the spectator. */
    private static @Nullable Trace landing(ServerPlayer player, ConversionService.RecordView form) {
        return ConversionService.landing(player.server, form.id())
                .map(place -> new Trace(place.level().dimension().location(), -1, null, place.position(), List.of())).orElse(null);
    }
}
