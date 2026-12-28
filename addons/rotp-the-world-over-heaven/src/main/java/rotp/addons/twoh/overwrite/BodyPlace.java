package rotp.addons.twoh.overwrite;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.PartEntity;

/**
 * How a body's parts lay around it, in blocks from its own place, to put it back as a whole. It keeps no part itself: a part
 * knows its body, and whoever remembers this by the body would never let go of it. Server side only.
 */
record BodyPlace(List<Vec3> partOffsets) {
    static BodyPlace of(Entity body) {
        return new BodyPlace(parts(body).map(part -> part.position().subtract(body.position())).toList());
    }

    private static Stream<PartEntity<?>> parts(Entity body) {
        var parts = body.isMultipartEntity() ? body.getParts() : null;
        return parts == null ? Stream.empty() : Arrays.stream(parts).filter(Objects::nonNull);
    }

    /** Puts the body at {@code place}, which need not be where it stood. Its speed is the caller's matter. */
    void putBack(Entity body, Vec3 place) {
        Vec3 way = place.subtract(body.position());
        if (body instanceof ServerPlayer player) {
            player.connection.teleport(place.x, place.y, place.z, player.getYRot(), player.getXRot());
        } else {
            body.setPos(place);
        }
        var known = partOffsets.iterator();
        parts(body).forEach(part -> {
            // One that was set before the body went away lies right already.
            Vec3 before = known.hasNext() ? known.next() : null;
            Vec3 now = part.position().subtract(place);
            if (before == null || now.add(way).distanceToSqr(before) < now.distanceToSqr(before)) {
                part.setPos(part.position().add(way));
            }
        });
    }
}
