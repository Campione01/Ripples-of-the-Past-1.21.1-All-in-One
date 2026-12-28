package rotp.addons.bastet.magnet;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.addons.bastet.BastetAddon;
import rotp.core.api.stand.StandUserSize;
import rotp.core.powersystem.standpower.StandPower;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

/**
 * 1.16 MagnetizedData: who is magnetized and for how many more ticks, server side, by UUID. Not saved, as in 1.16
 * (its saveToNBT/loadFromNBT were never called).
 */
public final class MagnetizedData {
    public static final int MAX_DURATION = 2400;
    /** 1.16 isWithinBastetRange: a Bastet user within 20 blocks keeps a creature magnetized. */
    public static final double MAX_RANGE = 20.0D;

    private static final String CREATURE_SOURCE = "rotp_mwp:bastet_magnet_owner";
    private record Magnetization(int ticks, @Nullable UUID owner) {}
    private static final Map<UUID, Magnetization> MAGNETIZED = new HashMap<>();

    private MagnetizedData() {}

    public static void clearAll() {
        MAGNETIZED.clear();
    }

    public static boolean isMagnetized(LivingEntity entity) {
        return MAGNETIZED.containsKey(entity.getUUID());
    }

    public static int getDuration(LivingEntity entity) {
        Magnetization state = MAGNETIZED.get(entity.getUUID());
        return state == null ? 0 : state.ticks();
    }

    /** 0 as it is magnetized, rising to 1 as the magnetization runs out. */
    public static float getProgress(LivingEntity entity) {
        int ticks = getDuration(entity);
        return ticks <= 0 ? 0.0F : 1.0F - (float) ticks / MAX_DURATION;
    }

    public static void magnetize(LivingEntity entity) {
        magnetize(entity, null);
    }

    public static void magnetize(LivingEntity entity, @Nullable UUID owner) {
        MAGNETIZED.put(entity.getUUID(), new Magnetization(MAX_DURATION, owner));
    }

    @Nullable
    static LivingEntity outletUser(LivingEntity target) {
        Magnetization state = MAGNETIZED.get(target.getUUID());
        if (state == null || state.owner() == null || !(target.level() instanceof ServerLevel level)) {
            return null;
        }
        return level.getEntity(state.owner()) instanceof LivingEntity owner && owner != target ? owner : null;
    }

    public static void rememberCreatureOutlet(LivingEntity entity, UUID owner) {
        entity.getPersistentData().putUUID(CREATURE_SOURCE, owner);
    }

    public static void clearMagnetization(LivingEntity entity) {
        MAGNETIZED.remove(entity.getUUID());
        entity.getPersistentData().remove(CREATURE_SOURCE);
    }

    /** 1.16 MagnetizedData.onLivingTick, server side. */
    public static void tick(LivingEntity entity) {
        UUID uuid = entity.getUUID();
        if (!entity.isAlive()) {
            clearMagnetization(entity);
            return;
        }
        Magnetization state = MAGNETIZED.get(uuid);
        if (state == null) {
            return;
        }
        if (state.ticks() <= 0 || !isWithinBastetRange(entity)) {
            clearMagnetization(entity);
            return;
        }
        MAGNETIZED.put(uuid, new Magnetization(state.ticks() - 1, state.owner()));
        MagnetForceHandler.applyMagnetForce(entity);
    }

    /**
     * The nearest other user in range supplies the existing Stand damage share.
     * Attack credit is separate and follows the actual outlet.
     */
    @Nullable
    public static StandPower bastetPowerNear(LivingEntity entity) {
        if (!(entity.level() instanceof ServerLevel level)) {
            return null;
        }
        LivingEntity creature = creatureOutletOwner(level, entity);
        LivingEntity nearest = creature != entity ? creature : null;
        for (ServerPlayer player : level.players()) {
            if (player != entity && inRange(player, entity) && BastetAddon.isBastetUser(player)
                    && (nearest == null || player.distanceToSqr(entity) < nearest.distanceToSqr(entity))) {
                nearest = player;
            }
        }
        return nearest != null ? StandPower.get(nearest) : null;
    }

    private static boolean inRange(LivingEntity user, LivingEntity entity) {
        return user.distanceToSqr(entity) <= Mth.square(MAX_RANGE * StandUserSize.stand(user).rangeScale());
    }

    private static boolean isWithinBastetRange(LivingEntity entity) {
        if (!(entity.level() instanceof ServerLevel level)) {
            return false;
        }
        if (creatureOutletOwner(level, entity) != null) {
            return true;
        }
        for (ServerPlayer player : level.players()) {
            if (inRange(player, entity) && BastetAddon.isBastetUser(player)) {
                return true;
            }
        }
        return false;
    }

    @Nullable
    private static Mob creatureOutletOwner(ServerLevel level, LivingEntity entity) {
        var data = entity.getPersistentData();
        if (data.hasUUID(CREATURE_SOURCE) && level.getEntity(data.getUUID(CREATURE_SOURCE)) instanceof Mob owner
                && owner.isAlive() && inRange(owner, entity)
                && BastetAddon.isBastetUser(owner)) {
            return owner;
        }
        return null;
    }
}
