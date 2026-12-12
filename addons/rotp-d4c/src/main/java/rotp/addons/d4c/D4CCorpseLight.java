package rotp.addons.d4c;

import java.lang.reflect.Method;
import java.util.UUID;
import java.util.function.BiPredicate;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.fml.ModList;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.OwnerCombatMemory;

/** Offers the holder and nearby allies to TWOH for cleansing. */
public final class D4CCorpseLight {
    private static final double RANGE = 8.0D;
    private static final int PART_COOLDOWN = 60 * 20;
    private static final int COMPLETE_COOLDOWN = 30 * 20;
    static final String READY_AT = "rotp_d4c.corpse_light_ready_at";

    private D4CCorpseLight() {}

    public static boolean available() {
        return ModList.get().isLoaded("rotp_twoh");
    }

    public static boolean trigger(ServerPlayer holder) {
        if (!available()) return false;
        return pulse(holder, TwohClear::apply);
    }

    static boolean pulse(ServerPlayer holder, BiPredicate<LivingEntity, LivingEntity> clear) {
        if (!holder.isAlive() || !D4CCorpseFinderService.hasAnyPart(holder)) {
            return false;
        }
        var level = holder.serverLevel();
        var persisted = holder.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        long now = level.getGameTime();
        if (persisted.getLong(READY_AT) > now) {
            return false;
        }
        boolean cleared = clear.test(holder, holder);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, holder.getBoundingBox().inflate(RANGE),
                entity -> entity != holder && entity.isAlive() && holder.distanceToSqr(entity) <= RANGE * RANGE)) {
            if (isAlly(holder, target, now)) {
                cleared |= clear.test(holder, target);
            }
        }
        if (cleared) {
            int cooldown = D4CSaintCorpse.hasPart(holder, D4CAddon.COMPLETE_SAINT_CORPSE.getId())
                    ? COMPLETE_COOLDOWN : PART_COOLDOWN;
            persisted.putLong(READY_AT, now + cooldown);
            holder.getPersistentData().put(Player.PERSISTED_NBT_TAG, persisted);
        }
        return cleared;
    }

    private static boolean isAlly(ServerPlayer holder, LivingEntity target, long now) {
        UUID holderId = holder.getUUID();
        if (holder.isAlliedTo(target) || CreatureBonds.alliedByBond(holder, target)
                || target instanceof OwnableEntity pet && holderId.equals(pet.getOwnerUUID())) {
            return true;
        }
        if (!(target instanceof ServerPlayer)) {
            return false;
        }
        UUID targetId = target.getUUID();
        return !OwnerCombatMemory.isFight(holderId, targetId, now) && !OwnerCombatMemory.isFight(targetId, holderId, now)
                && !OwnerCombatMemory.attackedRecently(holderId, targetId, now)
                && !OwnerCombatMemory.attackedRecently(targetId, holderId, now);
    }

    private static final class TwohClear {
        @Nullable private static final Method CLEAR = find();

        @Nullable
        private static Method find() {
            try {
                Class<?> runtime = Class.forName("rotp.addons.twoh.TwohOverwriteRuntime");
                return runtime.getMethod("clearCorpseLight", LivingEntity.class, LivingEntity.class);
            } catch (NoSuchMethodException olderTwoh) {
                return null;
            } catch (ClassNotFoundException exception) {
                throw new IllegalStateException("TWOH does not expose its overwrite runtime", exception);
            }
        }

        private static boolean apply(LivingEntity holder, LivingEntity target) {
            if (CLEAR == null) return false;
            try {
                return (boolean) CLEAR.invoke(null, holder, target);
            } catch (ReflectiveOperationException exception) {
                throw new IllegalStateException("Could not clear the overwrite with the Corpse Light", exception);
            }
        }
    }
}
