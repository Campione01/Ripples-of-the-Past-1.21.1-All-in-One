package rotp.addons.twoh.client.canonfx.armament;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.core.api.client.render.StandAuraFx;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * Heaven's armament on this client (CANON-FX.md 13.2; ADDENDUM-52 2 as ruled): while a user's armament is on, the core's
 * Stand aura in its mist style, white-gold, on the user and on his Stand, every frame, for users within {@link #RANGE}
 * blocks. The server sends rotp_twoh:armament (userEntityId, active, permanent, remainingTicks) at its start and end and
 * as users come into tracking; {@link #accept} is that message's entry.
 */
@OnlyIn(Dist.CLIENT)
public final class ArmamentFx {
    public static final int WHITE_GOLD = 0xFFE3A0;
    public static final double RANGE = 32.0;
    static final double STAND_SEARCH = 8.0;

    /** A user's armament: permanent (in his own heaven) or until {@code until} (game time). */
    record State(boolean permanent, long until) {
        boolean on(long gameTime) {
            return permanent || gameTime < until;
        }
    }

    private static final Map<Integer, State> USERS = new HashMap<>();

    private ArmamentFx() {}

    /** rotp_twoh:armament, on the client thread; {@code gameTime} is the client level's game time on arrival. */
    public static void accept(int userEntityId, boolean active, boolean permanent, int remainingTicks, long gameTime) {
        if (!active) {
            USERS.remove(userEntityId);
            return;
        }
        USERS.put(userEntityId, new State(permanent, gameTime + Math.max(0, remainingTicks)));
    }

    /** Before the entities draw (AFTER_SKY): the mist on each armed user in range and on his Stand. */
    public static void queueAuras(ClientLevel level, Vec3 camera) {
        long gameTime = level.getGameTime();
        Iterator<Map.Entry<Integer, State>> it = USERS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Integer, State> e = it.next();
            if (!e.getValue().on(gameTime)) {
                it.remove();
                continue;
            }
            Entity user = level.getEntity(e.getKey());
            if (!(user instanceof LivingEntity living) || user.isRemoved()
                    || user.distanceToSqr(camera) > RANGE * RANGE) {
                continue;
            }
            StandAuraFx.renderAura(living, WHITE_GOLD, StandAuraFx.Style.MIST);
            for (StandEntity stand : level.getEntitiesOfClass(StandEntity.class,
                    living.getBoundingBox().inflate(STAND_SEARCH), s -> s.getUser() == living)) {
                StandAuraFx.renderAura(stand, WHITE_GOLD, StandAuraFx.Style.MIST);
            }
        }
    }

    public static boolean armed(int userEntityId, long gameTime) {
        State s = USERS.get(userEntityId);
        return s != null && s.on(gameTime);
    }

    public static int users() {
        return USERS.size();
    }

    public static void clear() {
        USERS.clear();
    }
}
