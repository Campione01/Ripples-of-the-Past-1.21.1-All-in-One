package rotp.addons.twoh;

import java.util.function.Consumer;
import java.util.function.Supplier;

import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

/**
 * Creatures for GameTests that name a price or need somebody without a Stand. Stand-Bearing Creatures gives one in twenty a
 * Stand as it first comes into the world, which changes its price and what may be written on it.
 */
public final class TwohCreatureTestFixtures {
    /** The mark of Stand-Bearing Creatures on a creature that has had its chance. */
    private static final String HAD_ITS_STAND_CHANCE = "rotp_mwp:processed";

    private TwohCreatureTestFixtures() {}

    /** To be called before the creature comes into the world: it gets no Stand by chance. */
    public static <T extends Entity> T withoutChanceStand(T creature) {
        creature.getPersistentData().putBoolean(HAD_ITS_STAND_CHANCE, true);
        return creature;
    }

    /** {@link #withoutChanceStand} for what {@code spawn} makes and brings into the world by itself. */
    public static <T> T spawnWithoutChanceStand(Supplier<T> spawn) {
        Consumer<EntityJoinLevelEvent> mark = event -> withoutChanceStand(event.getEntity());
        NeoForge.EVENT_BUS.addListener(EntityJoinLevelEvent.class, mark);
        try {
            return spawn.get();
        } finally {
            NeoForge.EVENT_BUS.unregister(mark);
        }
    }
}
