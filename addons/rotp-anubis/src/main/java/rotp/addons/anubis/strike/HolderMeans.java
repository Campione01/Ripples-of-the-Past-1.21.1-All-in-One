package rotp.addons.anubis.strike;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.player.Player;
import rotp.addons.anubis.api.WantedRule;
import rotp.addons.anubis.api.Wielder;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.OwnerCombatMemory;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * Whom a holder means with a stroke of their own: whoever fights them, and what they aim at. Whoever merely stands there is cut
 * only when aimed at while nobody who fights them is in the way of this stroke. Made for one stroke.
 */
final class HolderMeans implements WantedRule {
    /** Null when the crosshair lies on nobody who is meant. */
    @Nullable
    private final Entity aimedAt;

    private HolderMeans(@Nullable Entity aimedAt) {
        this.aimedAt = aimedAt;
    }

    /** @param met whomever the stroke comes through, the nearest first */
    static HolderMeans among(LivingEntity holder, List<Sweep.Met> met) {
        boolean foeInTheWay = met.stream().anyMatch(being -> isFoe(holder, being.body()));
        return new HolderMeans(met.stream().filter(Sweep.Met::aimedAt).map(Sweep.Met::body)
                .filter(being -> !foeInTheWay || isFoe(holder, being) || isRival(being))
                .min(Comparator.comparing((Entity being) -> !isFoe(holder, being))).orElse(null));
    }

    @Override
    public boolean wants(Wielder wielder, Entity candidate) {
        return candidate == aimedAt || isFoe(wielder.holder(), candidate);
    }

    /** Somebody with a mind of their own: whoever aims at them means them, whoever else is about. */
    private static boolean isRival(Entity being) {
        return being instanceof Player || being instanceof StandEntity;
    }

    static boolean isFoe(LivingEntity holder, Entity being) {
        LivingEntity mind = being instanceof StandEntity stand && stand.getUser() != null ? stand.getUser()
                : being instanceof LivingEntity living ? living : null;
        if (mind == null || mind == holder || belongsTo(holder, mind)) {
            return false;
        }
        if (mind instanceof Mob mob && isAfter(mob.getTarget(), holder)) {
            return true;
        }
        long now = holder.level().getGameTime();
        for (UUID one : List.of(mind.getUUID(), being.getUUID())) {
            if (OwnerCombatMemory.attackedRecently(holder.getUUID(), one, now) || OwnerCombatMemory.isFight(holder.getUUID(), one, now)) {
                return true;
            }
        }
        // An enderman or a piglin that has nothing against them is no enemy yet, nor is what somebody else has tamed.
        return mind instanceof Enemy && !(mind instanceof NeutralMob) && !(mind instanceof Piglin) && !CreatureBonds.isBonded(mind);
    }

    private static boolean isAfter(@Nullable LivingEntity target, LivingEntity holder) {
        return target != null && (target == holder || belongsTo(holder, target)
                || target instanceof StandEntity stand && stand.getUser() == holder);
    }

    private static boolean belongsTo(LivingEntity holder, LivingEntity being) {
        return CreatureBonds.isBondedTo(being, holder.getUUID())
                || being instanceof OwnableEntity owned && holder.getUUID().equals(owned.getOwnerUUID());
    }
}
