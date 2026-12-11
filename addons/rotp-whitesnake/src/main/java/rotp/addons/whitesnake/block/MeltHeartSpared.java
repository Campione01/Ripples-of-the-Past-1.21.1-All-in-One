package rotp.addons.whitesnake.block;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * UF4-CG-D07: the players a creature's melt lets through as the server reckons them (a client knows no bonds), in the
 * form its block entity hands them to clients, and what a client does with them. Plain Java, tested without a game.
 */
public final class MeltHeartSpared {
    private MeltHeartSpared() {}

    public static long[] encode(Collection<UUID> players) {
        long[] words = new long[players.size() * 2];
        int index = 0;
        for (UUID player : players) {
            words[index++] = player.getMostSignificantBits();
            words[index++] = player.getLeastSignificantBits();
        }
        return words;
    }

    public static List<UUID> decode(long[] words) {
        List<UUID> players = new ArrayList<>(words.length / 2);
        for (int index = 0; index + 1 < words.length; index += 2) {
            players.add(new UUID(words[index], words[index + 1]));
        }
        return List.copyOf(players);
    }

    /**
     * Whether a client lets the being through: a listed player, or a mount a listed player steers (it moves on his
     * client). {@code controller} is the player who steers the being, null for none.
     */
    public static boolean spares(List<UUID> spared, boolean player, UUID id, UUID controller) {
        return player && spared.contains(id) || controller != null && spared.contains(controller);
    }
}
