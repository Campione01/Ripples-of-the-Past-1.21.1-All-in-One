package rotp.addons.twoh.client.morph.ui;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;

/**
 * The local player's two morph ability slots as the server last sent them (rotp_twoh:morph_ability_state,
 * morph\HANDOFF-M4.md): each slot's ability, its cooldown left when it was sent and its whole length, and the
 * server's flag for the whole row. The cooldown runs down from the client game tick the state arrived on. Render thread
 * only; dropped on leaving the server.
 */
public final class MorphRowState {
    /** One slot: the ability (rotp_twoh:&lt;type&gt;), the cooldown ticks left when sent and the cooldown's length. */
    public record Slot(ResourceLocation ability, int remainingTicks, int cooldownTicks) {}

    /** Both slots (0 primary, 1 secondary; either may be empty), the server's flag and the client tick it arrived. */
    public record Snapshot(@Nullable Slot primary, @Nullable Slot secondary, boolean usable, long receivedAt) {
        @Nullable
        public Slot slot(int wire) {
            return wire == 0 ? primary : wire == 1 ? secondary : null;
        }
    }

    /** A slot as the row shows it: its index on the wire, its ability, the cooldown share left and whether it fires. */
    public record View(int wire, ResourceLocation ability, float cooldown, boolean ready) {}

    @Nullable
    private static Snapshot snapshot;

    private MorphRowState() {}

    public static void accept(@Nullable Slot primary, @Nullable Slot secondary, boolean usable, long now) {
        snapshot = primary == null && secondary == null ? null : new Snapshot(primary, secondary, usable, now);
    }

    @Nullable
    public static Snapshot snapshot() {
        return snapshot;
    }

    public static void reset() {
        snapshot = null;
    }

    /** The cooldown ticks left now. */
    public static int remaining(Slot slot, long receivedAt, long now) {
        return (int) Math.max(0, slot.remainingTicks() - Math.max(0, now - receivedAt));
    }

    /** The share of the cooldown still to run, 0 to 1 (0 for an ability without a cooldown). */
    public static float cooldown(Slot slot, long receivedAt, long now) {
        return slot.cooldownTicks() <= 0 ? 0F
                : Math.min(1F, remaining(slot, receivedAt, now) / (float) slot.cooldownTicks());
    }

    /**
     * The slots the row shows, in wire order: one fires when the server lets the row be used (it clears the flag while
     * he is held in a time stop or cannot act) and its cooldown has run out.
     */
    public static List<View> views(@Nullable Snapshot snap, long now) {
        List<View> out = new ArrayList<>(2);
        if (snap == null) {
            return out;
        }
        for (int wire = 0; wire < 2; wire++) {
            Slot slot = snap.slot(wire);
            if (slot != null) {
                out.add(new View(wire, slot.ability(), cooldown(slot, snap.receivedAt(), now),
                        snap.usable() && remaining(slot, snap.receivedAt(), now) == 0));
            }
        }
        return out;
    }
}
