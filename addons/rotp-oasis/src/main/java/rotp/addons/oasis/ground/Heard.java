package rotp.addons.oasis.ground;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import rotp.addons.oasis.OasisSpec;
import rotp.addons.oasis.network.HeardPayload;

/** The rings of what this client's wearer has just heard. Client only. */
public final class Heard {
    /** @param since the game time it was heard at */
    public record Ring(Vec3 at, long since) {}

    private static final List<Ring> RINGS = new ArrayList<>();

    private Heard() {}

    public static void on(Player player, HeardPayload payload) {
        RINGS.add(new Ring(payload.at(), player.level().getGameTime()));
    }

    /** Whether there is nothing at all; else some of them may be over already. */
    public static boolean isEmpty() {
        return RINGS.isEmpty();
    }

    /** The rings that can still be seen. */
    public static List<Ring> rings(long now) {
        RINGS.removeIf(ring -> now - ring.since > OasisSpec.HEARD_RING_TICKS || now < ring.since);
        return List.copyOf(RINGS);
    }

    public static void forget() {
        RINGS.clear();
    }
}
