package rotp.addons.bdth.data;

import java.util.Collection;
import java.util.Set;
import java.util.UUID;

/** The local player's synced copy of its own invitations and pocket fill (1.16's client capability). */
public final class GhostClientState {
    private static volatile Set<UUID> invited = Set.of();
    private static volatile int pocketStacks;

    private GhostClientState() {}

    public static void update(Collection<UUID> newInvited, int newPocketStacks) {
        invited = Set.copyOf(newInvited);
        pocketStacks = newPocketStacks;
    }

    public static void clear() {
        update(Set.of(), 0);
    }

    public static boolean isInvited(UUID id) {
        return invited.contains(id);
    }

    public static int pocketStacks() {
        return pocketStacks;
    }
}
