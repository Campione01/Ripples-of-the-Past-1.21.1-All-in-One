package rotp.addons.d4c;

import java.lang.reflect.Method;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;

import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;

/**
 * Who Love Train's misfortune spares (owner 2026-11-25, 「排除友方」): the D4C user himself and his vessel, those on his
 * team, players he may not harm, what he owns and, on a core with the creature layer, the beings friendly to him.
 */
final class D4CMisfortuneFilter {
    private D4CMisfortuneFilter() {}

    /** The being whose friends are spared: a Stand's user for a Stand. */
    @Nullable
    static LivingEntity userOf(@Nullable LivingEntity holder) {
        return holder instanceof StandEntity stand && stand.getUser() != null ? stand.getUser() : holder;
    }

    static boolean spares(@Nullable LivingEntity user, LivingEntity candidate) {
        if (user == null) {
            return false;
        }
        if (candidate == user) {
            return true;
        }
        if (user instanceof ServerPlayer player && candidate.getUUID().equals(D4CLoveTrainManga.vesselOf(player))) {
            return true;
        }
        if (user.isAlliedTo(candidate)) {
            return true;
        }
        if (user instanceof Player player && candidate instanceof Player other && !player.canHarmPlayer(other)) {
            return true;
        }
        if (candidate instanceof OwnableEntity owned && user.getUUID().equals(owned.getOwnerUUID())) {
            return true;
        }
        return candidate instanceof Mob mob && CreatureRelation.friendly(mob, user);
    }

    static boolean hasCreatureLayer() {
        return CreatureRelation.RELATION != null;
    }

    // The core's creature layer (bonded creatures, Gold Experience lifeforms, dinosaurs) is newer than the shared pin.
    private static final class CreatureRelation {
        @Nullable private static final Method RELATION = find("rotp.core.api.creature.CreatureBonds", "relation",
                Mob.class, LivingEntity.class);
        @Nullable private static final Method FRIENDLY = find("rotp.core.api.creature.Relation", "isFriendly");
        private static boolean warned;

        @Nullable
        private static Method find(String type, String name, Class<?>... parameters) {
            try {
                return Class.forName(type).getMethod(name, parameters);
            }
            catch (ClassNotFoundException absentOnOldCore) {
                return null;
            }
            catch (NoSuchMethodException e) {
                throw new IllegalStateException("Missing " + type + "." + name, e);
            }
        }

        private static boolean friendly(Mob creature, LivingEntity user) {
            if (RELATION == null || FRIENDLY == null) {
                return false;
            }
            try {
                return (Boolean) FRIENDLY.invoke(RELATION.invoke(null, creature, user));
            }
            catch (ReflectiveOperationException | RuntimeException e) {
                if (!warned) {
                    warned = true;
                    LogUtils.getLogger().warn("D4C could not ask the core how {} relates to {}", creature, user, e);
                }
                return false;
            }
        }
    }
}
