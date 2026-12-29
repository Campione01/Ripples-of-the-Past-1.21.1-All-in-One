package rotp.addons.oasis.entity;

import java.util.List;

import it.unimi.dsi.fastutil.objects.ReferenceLinkedOpenHashSet;
import net.minecraft.world.level.Level;
import rotp.addons.oasis.OasisAddon;

/**
 * Every suit in one world, on each side its own, so that nobody has to go through all entities to find that there is none. The
 * controllers come and go by themselves; the set is an unsaved attachment of its world and ends with it.
 */
public final class SuitsInWorld {
    // By identity: to the game two entities with one id are the same, and the one that leaves would take the one that came along.
    private final ReferenceLinkedOpenHashSet<OasisControllerEntity> suits = new ReferenceLinkedOpenHashSet<>();

    public static SuitsInWorld of(Level level) {
        return level.getData(OasisAddon.SUITS);
    }

    public void add(OasisControllerEntity suit) {
        suits.add(suit);
    }

    public void remove(OasisControllerEntity suit) {
        suits.remove(suit);
    }

    public boolean isEmpty() {
        return suits.isEmpty();
    }

    /** Those there are now, in the order they came. A list of its own: one may leave while somebody goes through it. */
    public List<OasisControllerEntity> now() {
        return List.copyOf(suits);
    }
}
