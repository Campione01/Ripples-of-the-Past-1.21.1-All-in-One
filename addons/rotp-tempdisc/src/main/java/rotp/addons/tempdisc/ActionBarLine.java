package rotp.addons.tempdisc;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.server.level.ServerPlayer;

/**
 * The line above the hotbar, which the countdown shares with every other message sent there: the core's refusals, another
 * add-on's, a command's. The countdown stays off it for {@link #HOLD_TICKS} after any of them, so the reason can be read.
 * Kept apart from the event class so that the packet hook loads nothing of the core.
 */
public final class ActionBarLine {
    static final int HOLD_TICKS = 40;
    // Players whose line was taken, with the ticks left; the hook may run off the server thread.
    private static final Map<UUID, Integer> HELD = new ConcurrentHashMap<>();
    private static volatile Component countdown;

    private ActionBarLine() {}

    /** Called for every packet sent to a player, before it goes out. */
    public static void onSend(ServerPlayer player, Packet<?> packet) {
        Component text = packet instanceof ClientboundSystemChatPacket chat && chat.overlay() ? chat.content()
                : packet instanceof ClientboundSetActionBarTextPacket bar ? bar.text() : null;
        if (text != null && text != countdown) {
            hold(player);
        }
    }

    static void hold(ServerPlayer player) {
        HELD.put(player.getUUID(), HOLD_TICKS);
    }

    static boolean held(ServerPlayer player) {
        return HELD.containsKey(player.getUUID());
    }

    static void tick(ServerPlayer player) {
        if (!HELD.isEmpty()) {
            HELD.computeIfPresent(player.getUUID(), (id, left) -> left > 0 ? left - 1 : null);
        }
    }

    static void forget(ServerPlayer player) {
        HELD.remove(player.getUUID());
    }

    /** The countdown's own line, which does not hold itself back. */
    static void showCountdown(ServerPlayer player, Component text) {
        countdown = text;
        try {
            player.displayClientMessage(text, true);
        }
        finally {
            countdown = null;
        }
    }
}
