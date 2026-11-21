package rotp.core.api.temporal;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.Event;

/** Fired before deliberate Stand recall or replacement can lose a feature session's originating power. */
public final class TemporalSuspensionInvalidationEvent extends Event {
    public enum Reason { RECALL, STAND_CHANGE }

    private final ServerPlayer player;
    private final Reason reason;

    public TemporalSuspensionInvalidationEvent(ServerPlayer player, Reason reason) {
        this.player = player;
        this.reason = reason;
    }

    public ServerPlayer player() {
        return player;
    }

    public Reason reason() {
        return reason;
    }
}
