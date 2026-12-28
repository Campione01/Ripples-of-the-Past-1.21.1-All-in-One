package rotp.addons.twentiethcenturyboy.compat.mwp;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.entity.vehicle.MinecartTNT;
import net.minecraft.world.phys.Vec3;
import rotp.addons.stand_bearing_creatures.api.MobStandTactic;
import rotp.addons.stand_bearing_creatures.api.MobStandTacticContext;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.creature.Relation;
import rotp.core.api.creature.StandCombatControl;
import rotp.core.impl.stands._entitybase.StandEntityHeavyPunchAbility;
import rotp.core.impl.stands._entitybase.StandEntityHeavyPunchChargedAbility;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.standpower.entity.StandEntity;

final class GroundingTactic implements MobStandTactic {
    private static final int WARNING_TICKS = 8;

    @Override
    public boolean think(MobStandTacticContext context) {
        Mob mob = context.mob();
        var power = context.power();
        if (!(power.getCurTypeData() instanceof GuardPlan plan)) {
            return false;
        }
        MobStandAI.Think policy = MobStandAI.think(mob);
        if (policy != MobStandAI.Think.PRESS) {
            plan.stopMoving();
            if (policy == MobStandAI.Think.DENIED) {
                plan.standUp(mob, power);
            }
            return true;
        }
        long now = mob.level().getGameTime();
        if (plan.examined == now) {
            return true;
        }
        plan.examined = now;
        if (context.target() instanceof Player player && !CreatureBonds.refusesTarget(mob, player)
                && !mob.isAlliedTo(player) && player.getAttackStrengthScale(0) >= 0.9F
                && player.getAttributeValue(Attributes.ATTACK_DAMAGE) >= 8 && player.hasLineOfSight(mob)
                && mob.getBoundingBox().clip(player.getEyePosition(), player.getEyePosition()
                        .add(player.getLookAngle().scale(player.entityInteractionRange()))).isPresent()) {
            plan.brace(mob, power);
            return true;
        }
        boolean bonded = CreatureBonds.isBonded(mob);
        Vec3 cover = null;
        Relation priority = Relation.NEUTRAL;
        for (Entity hazard : mob.level().getEntities(mob, mob.getBoundingBox().inflate(12),
                entity -> entity.isAlive() && (entity instanceof Mob || entity instanceof StandEntity
                        || entity instanceof Projectile || entity instanceof PrimedTnt || entity instanceof MinecartTNT))) {
            if (blastSoon(hazard, mob) || incoming(hazard, mob)) {
                plan.brace(mob, power);
                return true;
            }
            if (!(hazard instanceof LivingEntity threat)) {
                continue;
            }
            LivingEntity victim = threatenedBy(threat);
            if (victim == null || !victim.isAlive() || victim != mob && !bonded || !threat.hasLineOfSight(victim)) {
                continue;
            }
            LivingEntity attacker = threat instanceof StandEntity stand ? stand.getUser() : threat;
            if (attacker == null || attacker == mob || CreatureBonds.relation(mob, attacker).isFriendly()
                    || mob.isAlliedTo(attacker)) {
                continue;
            }
            if (victim == mob) {
                plan.brace(mob, power);
                return true;
            }
            if (!bonded || MobStandAI.standOnly(mob)) {
                continue;
            }
            Relation relation = CreatureBonds.relation(mob, victim);
            if (!relation.isFriendly() || CreatureBonds.refusesTarget(mob, attacker)
                    || !MobStandAI.mayStandStrike(mob, attacker)) {
                continue;
            }
            // Only the wearer is protected. Step between an attacker and a friend before bracing.
            Vec3 line = hazard.position().subtract(victim.position()).multiply(1, 0, 1);
            Vec3 post = victim.position().add(line.normalize().scale(Math.min(line.length() / 2,
                    (mob.getBbWidth() + victim.getBbWidth()) / 2 + 0.2)));
            if (mob.distanceToSqr(post) <= 0.36 || mob.getBoundingBox().clip(hazard.getEyePosition(),
                    victim.getBoundingBox().getCenter()).isPresent()) {
                plan.brace(mob, power);
                return true;
            }
            if (cover == null || relation == Relation.OWNER && priority != Relation.OWNER) {
                cover = post;
                priority = relation;
            }
        }
        plan.standUp(mob, power);
        if (cover != null) {
            plan.takeCover(mob, cover);
        } else {
            plan.stopMoving();
        }
        return true;
    }

    private static boolean blastSoon(Entity hazard, Mob mob) {
        double distance = hazard.distanceToSqr(mob);
        if (hazard instanceof PrimedTnt tnt) {
            return distance <= 64 && tnt.getFuse() <= WARNING_TICKS;
        }
        if (hazard instanceof MinecartTNT cart) {
            return distance <= 64 && cart.getFuse() >= 0 && cart.getFuse() <= WARNING_TICKS;
        }
        return hazard instanceof Creeper creeper && distance <= (creeper.isPowered() ? 144 : 36)
                && (creeper.isIgnited() || creeper.getSwellDir() > 0) && creeper.getSwelling(1) >= 0.75F;
    }

    private static boolean incoming(Entity hazard, Mob mob) {
        if (!(hazard instanceof Projectile shot) || shot.getOwner() == mob
                || shot.getOwner() instanceof LivingEntity shooter && CreatureBonds.relation(mob, shooter).isFriendly()) {
            return false;
        }
        Vec3 start = shot.position();
        Vec3 motion = shot.getDeltaMovement();
        return motion.dot(mob.getBoundingBox().getCenter().subtract(start)) > 0
                && mob.getBoundingBox().inflate(shot.getBbWidth() / 2).clip(start,
                        start.add(motion.scale(WARNING_TICKS))).isPresent();
    }

    private static LivingEntity threatenedBy(Entity hazard) {
        if (hazard instanceof StandEntity stand) {
            var action = stand.getCurStandAction();
            if (action != null && (action.ability instanceof StandEntityHeavyPunchAbility
                    || action.ability instanceof StandEntityHeavyPunchChargedAbility)
                    && (action.getPhase() == ActionPhase.WINDUP && action.getPhaseTicksLeft() <= WARNING_TICKS
                        || action.getPhase() == ActionPhase.PERFORM)
                    && action.getTaskTarget(stand.level()).getEntity() instanceof LivingEntity target) {
                return target;
            }
        }
        if (hazard instanceof Mob enemy && enemy.isAggressive()) {
            LivingEntity target = MobStandAI.target(enemy);
            if (target == null) {
                return null;
            }
            if (enemy.isUsingItem() && enemy.getUseItem().getItem() instanceof BowItem) {
                return target;
            }
            var attack = enemy.getAttribute(Attributes.ATTACK_DAMAGE);
            if (attack != null && attack.getValue() >= 8
                    && (enemy.isWithinMeleeAttackRange(target)
                        || enemy.distanceToSqr(target) <= StandCombatControl.APPROACH_DISTANCE
                                * StandCombatControl.APPROACH_DISTANCE)) {
                return target;
            }
        }
        return null;
    }
}
