package rotp.addons.thehand.ability;

import net.minecraft.world.entity.Entity;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.entity.NailHoleEntity;

final class TuskHoles {
    private TuskHoles() {}

    static boolean canErase(Entity target) {
        if (!(target instanceof NailHoleEntity hole)) {
            return false;
        }
        if (hole.isInfiniteHole()) {
            return true;
        }
        var state = TuskAddon.state(hole.getUser());
        if (state == null) {
            return true;
        }
        var travel = state.holes();
        return !travel.active() || (travel.hole() != hole && travel.entryHole() != hole);
    }
}
