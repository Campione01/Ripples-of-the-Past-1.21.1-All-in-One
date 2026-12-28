package rotp.addons.twoh.client.overwrite;

import javax.annotation.Nullable;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.TwohStands;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.fx.OwFx;
import rotp.addons.twoh.client.overwrite.page.TruthPageScreen;
import rotp.addons.twoh.net.OverwriteWire;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.net.PositionEchoPayloads;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Which position echo the client asks for (TWOH time HANDOFF-FRONTEND, position echo): on the Truth Page, Rewind
 * Position chosen for himself or a mark, Restore Truth under the pointer on one of his states written on himself or a
 * mark, or Restore Truth chosen on a dead row; outside the page, the armed Rewind Position. {@link EchoQuery} says when
 * to ask; the answer is matched against the very request sent and drawn by {@link OwFx}. Client thread only.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
public final class PositionEchoes {
    static final String REWIND = "pos_rewind";
    static final String RESTORE = "restore_truth";
    private static final EchoQuery QUERY = new EchoQuery();
    @Nullable
    private static SessionNonce session;
    private static TargetKind kind = TargetKind.NONE;
    private static int row = -1;
    private static int record = -1;
    @Nullable
    private static PositionEchoPayloads.Request sent;
    private static boolean shown;

    private PositionEchoes() {}

    /** The page, each frame: the echo its selection asks for, or {@link EchoQuery.Source#NONE}. */
    public static void page(SessionNonce nonce, EchoQuery.Source source, TargetKind target, int targetRow,
            int recordIndex) {
        want(source, nonce, target, targetRow, recordIndex);
    }

    private static void want(EchoQuery.Source source, @Nullable SessionNonce nonce, TargetKind target, int targetRow,
            int recordIndex) {
        if (QUERY.want(source, nonce, target.ordinal(), targetRow, recordIndex, now())) {
            session = nonce;
            kind = target;
            row = targetRow;
            record = recordIndex;
            sent = null;
            hide();
        }
    }

    /** Whether {@code op} is one of ours by this path. */
    public static boolean is(@Nullable OwModel.OpDef op, String path) {
        return op != null && TheWorldOverHeavenAddon.MOD_ID.equals(op.id().getNamespace())
                && path.equals(op.id().getPath());
    }

    public static boolean isRewind(@Nullable OwModel.OpDef op) {
        return is(op, REWIND);
    }

    public static boolean isRestore(@Nullable OwModel.OpDef op) {
        return is(op, RESTORE);
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }
        long now = now();
        if (!(mc.screen instanceof TruthPageScreen)) {
            OwModel.Armed armed = OwState.armed();
            OwModel.OpDef op = armed != null ? OwState.defs().op(armed.opIndex()).orElse(null) : null;
            boolean rewind = isRewind(op) && TwohStands.isTwoh(mc.player) && !OwState.twohDisabled();
            want(rewind ? EchoQuery.Source.ARMED : EchoQuery.Source.NONE, null, TargetKind.NONE, -1, -1);
        }
        if (shown && QUERY.expired(now)) {
            hide();
        }
        int id = QUERY.due(now);
        if (id < 0 || !channel()) {
            return;
        }
        PositionEchoPayloads.Request request = request(id);
        if (request != null) {
            sent = request;
            PacketDistributor.sendToServer(request);
        }
    }

    /** The request for the current selection, or null when it is not one the server takes. */
    @Nullable
    private static PositionEchoPayloads.Request request(int id) {
        try {
            return switch (QUERY.source()) {
                case ARMED -> PositionEchoPayloads.Request.armed(id);
                case REWIND -> session == null || kind != TargetKind.SELF && kind != TargetKind.MARK ? null
                        : PositionEchoPayloads.Request.rewind(session, id, ref(kind, row));
                case RESTORE -> session == null || kind != TargetKind.SELF && kind != TargetKind.MARK
                        && kind != TargetKind.DEAD ? null
                        : PositionEchoPayloads.Request.restore(session, id, ref(kind, row),
                                kind == TargetKind.DEAD ? -1 : record);
                case NONE -> null;
            };
        }
        catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static OverwriteWire.TargetRef ref(TargetKind target, int targetRow) {
        return switch (target) {
            case MARK -> new OverwriteWire.TargetRef(OverwriteWire.TargetKind.MARK, targetRow);
            case DEAD -> new OverwriteWire.TargetRef(OverwriteWire.TargetKind.DEAD, targetRow);
            default -> new OverwriteWire.TargetRef(OverwriteWire.TargetKind.SELF, -1);
        };
    }

    /** rotp_twoh:position_echo_result: drawn only when it answers the latest request; a null trace clears. */
    public static void accept(PositionEchoPayloads.Reply reply) {
        PositionEchoPayloads.Request request = sent;
        if (request == null || !request.equals(reply.request()) || !QUERY.answers(reply.request().requestId())) {
            return;
        }
        QUERY.answered(now());
        if (reply.trace() == null) {
            hide();
            return;
        }
        OwFx.showEcho(reply.trace());
        shown = true;
    }

    private static void hide() {
        if (shown) {
            OwFx.clearEcho();
            shown = false;
        }
    }

    /** An older server can leave the optional echo channel absent. */
    static boolean channel() {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        return connection != null && connection.hasChannel(PositionEchoPayloads.Request.TYPE);
    }

    private static long now() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null ? mc.level.getGameTime() : 0L;
    }

    public static void reset() {
        QUERY.reset();
        session = null;
        kind = TargetKind.NONE;
        row = -1;
        record = -1;
        sent = null;
        shown = false;
        OwFx.clearEcho();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            reset();
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        reset();
    }
}
