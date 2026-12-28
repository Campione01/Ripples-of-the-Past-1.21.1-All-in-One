package rotp.addons.twoh.overwrite.conversion.body;

import net.minecraft.world.phys.Vec3;

/** Standing on a walking block: which one, and where it was when it last took its rider along. */
public final class Ride {
    final WalkingBody body;
    Vec3 at;

    Ride(WalkingBody body) {
        this.body = body;
        at = body.footing();
    }
}
