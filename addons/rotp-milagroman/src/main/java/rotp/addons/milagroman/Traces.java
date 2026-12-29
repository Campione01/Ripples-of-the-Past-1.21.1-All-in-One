package rotp.addons.milagroman;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/**
 * What the host has touched last, only to know where their money went when some of it is gone from the bag. Kept in memory:
 * money that is found nowhere comes back all the same.
 */
final class Traces {
    private static final int FRESH_TICKS = 2;

    private record Touched(Place place, long gameTime) {}

    private static final Map<UUID, Touched> BLOCKS = new HashMap<>();
    private static final Map<UUID, Touched> ENTITIES = new HashMap<>();
    /** Money of the host's bag that has become an entity since the bag was counted last. */
    private static final List<Place> LOOSE = new ArrayList<>();

    private Traces() {}

    static void block(ServerPlayer player, BlockPos pos) {
        BLOCKS.put(player.getUUID(), new Touched(Place.of(player.level(), pos), player.level().getGameTime()));
    }

    static void entity(ServerPlayer player, Entity target) {
        ENTITIES.put(player.getUUID(), new Touched(Place.of(target), player.level().getGameTime()));
    }

    static void loose(Entity money) {
        LOOSE.add(Place.of(money));
    }

    static boolean hasLoose() {
        return !LOOSE.isEmpty();
    }

    /** Every place where money that has just left this player's hands may be. */
    static List<Place> gather(ServerPlayer player) {
        var places = new ArrayList<>(LOOSE);
        LOOSE.clear();
        long now = player.level().getGameTime();
        var block = BLOCKS.get(player.getUUID());
        if (block != null && (player.containerMenu != player.inventoryMenu || now - block.gameTime <= FRESH_TICKS)) {
            places.add(block.place);
        }
        var entity = ENTITIES.get(player.getUUID());
        if (entity != null && (player.containerMenu != player.inventoryMenu || now - entity.gameTime <= FRESH_TICKS)) {
            places.add(entity.place);
        }
        return places;
    }

    static void nothingLeft() {
        LOOSE.clear();
    }

    static void forget(UUID player) {
        BLOCKS.remove(player);
        ENTITIES.remove(player);
    }

    static void forgetAll() {
        BLOCKS.clear();
        ENTITIES.clear();
        LOOSE.clear();
    }
}
