package rotp.addons.anubis.will;

import javax.annotation.Nullable;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.Saddleable;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import rotp.addons.anubis.api.WillPhase;
import rotp.addons.anubis.api.Wielder;
import rotp.addons.anubis.grip.Grip;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.OwnerCombatMemory;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.DamageUtil;

/** Whom the sword is after when it acts by itself, and whom it leaves alone. */
final class Prey {
    static final double SEES_BLOCKS = 16;
    /** Somebody else has to be nearer than this share of the way to the one it is after before it turns to them. */
    private static final double TURNS_AWAY_SHARE = 0.7;
    private static final double SEES_BLOCKS_SQUARED = SEES_BLOCKS * SEES_BLOCKS;
    private static final int LEVEL_OF_A_NEW_VILLAGER = 1;

    /** How much it wants somebody, from not at all to the most. */
    private enum Wish {
        NOTHING,
        /** They have done nothing, but nobody would miss them either. */
        ANYBODY,
        MONSTER,
        /** The holder has struck them lately. */
        FOUGHT,
        /** They have struck the holder or a creature of theirs lately. */
        FOE
    }

    private Prey() {}

    /**
     * Whom it wants most of all it can see from where the holder stands; null for nobody.
     *
     * @param after whom it is after already: it does not turn from one to another at every step
     */
    @Nullable
    static LivingEntity look(Wielder wielder, @Nullable LivingEntity after) {
        LivingEntity holder = wielder.holder();
        LivingEntity best = null;
        Wish bestWish = Wish.NOTHING;
        double bestWay = Double.MAX_VALUE;
        for (LivingEntity being : holder.level().getEntitiesOfClass(LivingEntity.class, holder.getBoundingBox().inflate(SEES_BLOCKS))) {
            double way = holder.distanceToSqr(being);
            if (way > SEES_BLOCKS_SQUARED) {
                continue;
            }
            Wish wish = wish(wielder, being);
            if (being == after) {
                way *= TURNS_AWAY_SHARE * TURNS_AWAY_SHARE;
            } else if (being instanceof StandEntity) {
                // Its user first, if they can be seen.
                way += SEES_BLOCKS_SQUARED;
            }
            int more = wish.compareTo(bestWish);
            if (wish != Wish.NOTHING && (more > 0 || more == 0 && way < bestWay) && holder.hasLineOfSight(being)) {
                best = being;
                bestWish = wish;
                bestWay = way;
            }
        }
        return best;
    }

    /** Whether it would strike this being now. No question of distance or sight. */
    static boolean wants(Wielder wielder, LivingEntity being) {
        return wish(wielder, being) != Wish.NOTHING;
    }

    private static Wish wish(Wielder wielder, LivingEntity being) {
        if (spares(wielder, being)) {
            return Wish.NOTHING;
        }
        LivingEntity holder = wielder.holder();
        LivingEntity who = StandUtil.getStandUser(being);
        long now = holder.level().getGameTime();
        Grip grip = wielder.grip();
        if (who instanceof Player && grip.phase() != WillPhase.FIT && grip.erosion() < Erosion.TAKES_FROM) {
            return Wish.NOTHING;
        }
        if (OwnerCombatMemory.attackedRecently(holder.getUUID(), who.getUUID(), now)) {
            return Wish.FOE;
        }
        if (OwnerCombatMemory.isFight(holder.getUUID(), who.getUUID(), now)) {
            return Wish.FOUGHT;
        }
        if (who instanceof Mob mob && mob.getTarget() != null && StandUtil.getStandUser(mob.getTarget()) == holder
                || who instanceof Enemy && !(who instanceof NeutralMob calm && !calm.isAngryAt(holder))) {
            return Wish.MONSTER;
        }
        // A player who has done nothing is never struck: the game knows team mates, but not friends.
        boolean fair = who instanceof NeutralMob || who instanceof Enemy || who instanceof Villager;
        return fair && grip.erosion() >= Erosion.WANTS_ANYBODY_FROM ? Wish.ANYBODY : Wish.NOTHING;
    }

    /** {@link rotp.addons.anubis.api.Will#spares}. */
    static boolean spares(Wielder wielder, LivingEntity being) {
        LivingEntity holder = wielder.holder();
        LivingEntity who = StandUtil.getStandUser(being);
        if (who == holder || being == wielder.body() || being instanceof ArmorStand || !being.canBeSeenAsEnemy() || !who.canBeSeenAsEnemy()
                || holder.isPassengerOfSameVehicle(who) || holder.isAlliedTo(who) || !DamageUtil.isNotFriendlyFire(holder, who)) {
            return true;
        }
        if (!(holder instanceof Player player)) {
            // A creature's blade means whom the creature is after, and whoever has struck it.
            return !(holder instanceof Mob mob) || who != mob.getTarget() && who != mob.getLastHurtByMob();
        }
        return who instanceof Player other ? !other.canHarmPlayer(player) : somebodyWouldMissThem(who);
    }

    private static boolean somebodyWouldMissThem(LivingEntity being) {
        if (CreatureBonds.isBonded(being) || being instanceof Mob mob && mob.isLeashed()
                || being instanceof Saddleable mount && mount.isSaddled()) {
            return true;
        }
        // A boat or a cart is always some player's. A monster in one, or with a name, is still a monster.
        if (!(being instanceof Enemy) && (being.hasCustomName() || being.getVehicle() instanceof VehicleEntity)) {
            return true;
        }
        return switch (being) {
            case Bee bee -> bee.hasHive();
            case IronGolem golem -> golem.isPlayerCreated();
            case SnowGolem ignored -> true;
            case Villager villager -> villager.getVillagerXp() > 0 || villager.getVillagerData().getLevel() > LEVEL_OF_A_NEW_VILLAGER;
            default -> being instanceof AbstractVillager;
        };
    }
}
