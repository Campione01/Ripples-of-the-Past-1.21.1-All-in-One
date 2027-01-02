package rotp.addons.survivor;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import it.unimi.dsi.fastutil.objects.ReferenceLinkedOpenHashSet;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import rotp.core.api.stand.StandUserSize;
import rotp.core.api.timestop.StoppedTime;

/**
 * Everybody on the server who has Survivor, so that a wet creature need not search a hundred blocks around itself to find that
 * nobody has. They are put down when they get the Stand, when they come into a level and on each tick of the Stand, and struck
 * out at the end of the tick in which they have lost it or are gone.
 */
public final class SurvivorUsers {
    // By identity: to the game a respawned player equals the one before.
    private static final Set<LivingEntity> USERS = new ReferenceLinkedOpenHashSet<>();

    private SurvivorUsers() {}

    /** Server side; whoever has the Stand. A creature that is in no level, such as a copy made to look ahead, is not meant. */
    static void hasStand(LivingEntity user) {
        if (!user.level().isClientSide() && user.isAddedToLevel()) USERS.add(user);
    }

    /** A creature is about to come into a level, new or loaded with its chunk. */
    public static void joins(LivingEntity creature) {
        if (SurvivorAddon.isSurvivorUser(creature)) USERS.add(creature);
    }

    public static void endOfTick() {
        USERS.removeIf(user -> user.isRemoved() || !SurvivorAddon.isSurvivorUser(user));
    }

    public static void clear() {
        USERS.clear();
    }

    /**
     * Server side. The users with Survivor out whose influence, which follows each user's own size, covers the creature;
     * none that a stop of time holds.
     */
    public static <T extends LivingEntity> List<T> inRange(Class<T> type, LivingEntity creature, double range) {
        if (USERS.isEmpty()) return List.of();
        AABB body = creature.getBoundingBox();
        var near = new ArrayList<T>();
        for (LivingEntity user : USERS) {
            if (type.isInstance(user) && user.isAlive() && user.level() == creature.level()
                    && user.level().getEntity(user.getId()) == user && SurvivorAddon.isSurvivorOut(user)
                    && !StoppedTime.holds(user)
                    && user.getBoundingBox().intersects(body.inflate(range * StandUserSize.stand(user).rangeScale()))) {
                near.add(type.cast(user));
            }
        }
        return near;
    }
}
