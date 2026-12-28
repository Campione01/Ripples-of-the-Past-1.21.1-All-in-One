package rotp.addons.twoh.client.overwrite.timeflow;

import java.util.Iterator;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.overwrite.OwModel;
import rotp.addons.twoh.client.overwrite.OwState;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.timeflow.TimeFlowPayloads;
import rotp.addons.twoh.timeflow.TwohTimeFlow;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Sends edits and receives authoritative snapshots on the optional time-flow channel. Client thread only. */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
public final class TimeFlowClient {
    /** The operation, as the catalogue names it. */
    static final net.minecraft.resources.ResourceLocation OP = TheWorldOverHeavenAddon.id("time_flow");
    private static final TimeFlowSession SESSION = new TimeFlowSession(new TimeFlowDraft());
    private static final TimeFlowPayloads.StateReceiver INCOMING = new TimeFlowPayloads.StateReceiver();
    // At most five edit fragments per second, leaving room in the shared overwrite request window.
    private static final int PART_GAP_TICKS = 4;
    private static long clientTicks;
    private static long nextPartTick;
    @Nullable private static TimeFlowSession.Request uploading;
    @Nullable private static Iterator<TimeFlowPayloads.Edit> outgoing;
    private static boolean heard;

    private TimeFlowClient() {}

    static TimeFlowSession session() {
        return SESSION;
    }

    /** Whether the server sent anything on the channel since this client joined. */
    static boolean heard() {
        return heard;
    }

    /** Publish the session, quote, aimed area and fields only after the complete snapshot arrives. */
    public static void accept(TimeFlowPayloads.StatePart part) {
        TimeFlowPayloads.State state = INCOMING.accept(part);
        if (state == null) return;
        heard = true;
        SESSION.draft().setDefaultRate(defaultRate());
        SESSION.owner(owner());
        UUID nonce = state.nonce() != null ? state.nonce().value() : null;
        if (SESSION.accept(nonce, state.limits(), state.aimed(), state.reply(), state.fields(), now())) {
            clearUpload();
            TimeFlowBeings.newSession();
        }
        if (state.reply() != null && state.reply().taken() && SESSION.mayAim()) {
            TimeFlowAim.start(SESSION.aimed());
        }
    }

    /** Whose draft this is: the world (the save's name, or the server's address) and the player. */
    private static String owner() {
        Minecraft minecraft = Minecraft.getInstance();
        String world = minecraft.getSingleplayerServer() != null
                ? "sp:" + minecraft.getSingleplayerServer().getWorldData().getLevelName()
                : minecraft.getCurrentServer() != null ? "mp:" + minecraft.getCurrentServer().ip : "?";
        return world + "|" + (minecraft.player != null ? minecraft.player.getUUID() : "");
    }

    /** The operation's default rate from the synced catalogue (overwrite_ops/time_flow.json: 2). */
    private static float defaultRate() {
        for (OwModel.OpDef op : OwState.defs().ops()) {
            if (OP.equals(op.id()) && op.magnitude() != null) {
                return (float) op.magnitude().initial();
            }
        }
        return 2F;
    }

    /** An older server can leave the optional time-flow channel absent. */
    public static boolean channel() {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        return connection != null && connection.hasChannel(TimeFlowPayloads.Edit.TYPE)
                && connection.hasChannel(TimeFlowPayloads.StatePart.TYPE);
    }

    static void send(TimeFlowSession.Request request) {
        if (!channel()) return;
        uploading = request;
        outgoing = TimeFlowPayloads.editParts(new TimeFlowPayloads.Edit(SessionNonce.from(request.nonce()),
                request.revision(), request.purpose(), request.spec(), request.shownSouls()));
        SESSION.beginTransfer(request);
        sendPart();
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        clientTicks++;
        sendPart();
    }

    private static void sendPart() {
        var parts = outgoing;
        var request = uploading;
        if (parts == null || request == null || clientTicks < nextPartTick) return;
        if (!channel() || !request.nonce().equals(SESSION.nonce())) {
            clearUpload();
            return;
        }
        PacketDistributor.sendToServer(parts.next());
        nextPartTick = clientTicks + PART_GAP_TICKS;
        if (!parts.hasNext()) clearUpload();
    }

    private static void clearUpload() {
        if (uploading != null) SESSION.endTransfer(uploading, now());
        uploading = null;
        outgoing = null;
    }

    static void stop(UUID field) {
        UUID nonce = SESSION.stop(field, now());
        if (nonce != null && channel()) {
            PacketDistributor.sendToServer(new TimeFlowPayloads.Stop(SessionNonce.from(nonce), field));
        }
    }

    /** His fields as the server last listed them (scope, place, rate, in force or paused). */
    public static List<TwohTimeFlow.ActiveRow> fields() {
        return SESSION.fields();
    }

    @Nullable
    static UUID nonce() {
        return SESSION.nonce();
    }

    static long now() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.level != null ? minecraft.level.getGameTime() : 0L;
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        SESSION.clear();
        INCOMING.clear();
        clearUpload();
        nextPartTick = clientTicks;
        TimeFlowBeings.forget();
        heard = false;
    }
}
