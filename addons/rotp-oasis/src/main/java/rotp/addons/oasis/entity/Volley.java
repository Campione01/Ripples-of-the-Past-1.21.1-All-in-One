package rotp.addons.oasis.entity;

import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import net.minecraft.world.entity.Entity;

/** What was spat out in one go, so that not all of it hits one and the same body. */
public final class Volley {
    private final int hitsForEach;
    private final Int2IntOpenHashMap hits = new Int2IntOpenHashMap();

    public Volley(int hitsForEach) {
        this.hitsForEach = hitsForEach;
    }

    boolean mayHit(Entity body) {
        return hits.get(body.getId()) < hitsForEach;
    }

    void hit(Entity body) {
        hits.addTo(body.getId(), 1);
    }
}
