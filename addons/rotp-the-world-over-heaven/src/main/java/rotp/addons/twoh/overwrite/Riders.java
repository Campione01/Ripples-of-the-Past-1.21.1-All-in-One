package rotp.addons.twoh.overwrite;

import java.util.List;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

/** Whoever rides on something that leaves the world by an overwrite gets off safely. Server thread. */
public final class Riders {
    private Riders() {}

    /**
     * While the mount is still there: once it is gone the game looks for no place beside it.
     *
     * @return who got off, for {@link #stepAside}
     */
    public static List<Entity> letOff(Entity mount) {
        var riders = List.copyOf(mount.getPassengers());
        riders.forEach(Entity::stopRiding);
        return riders;
    }

    /** When something else stands in the mount's place: whom it buries or burns goes to the nearest place where he is safe. */
    public static void stepAside(List<Entity> riders) {
        for (var rider : riders) {
            if (rider.isRemoved() || rider.isPassenger() || !(rider.level() instanceof ServerLevel level)) continue;
            var body = PositionLanding.bounds(rider);
            var place = ReturnPlaces.near(level, rider.position(), body, rider.getType(), rider);
            if (place == null) place = PositionLanding.beside(level, rider.position(), body, rider, List.of(), true);
            if (place != null && !place.equals(rider.position())) rider.teleportTo(place.x, place.y, place.z);
        }
    }
}
