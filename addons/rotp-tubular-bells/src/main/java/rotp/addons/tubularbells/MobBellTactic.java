package rotp.addons.tubularbells;

import static rotp.addons.tubularbells.TubularBellsAddon.DOG;
import static rotp.addons.tubularbells.TubularBellsAddon.GUARD;
import static rotp.addons.tubularbells.TubularBellsAddon.REVERT;
import static rotp.addons.tubularbells.TubularBellsAddon.SCENT;
import static rotp.addons.tubularbells.TubularBellsAddon.STAND;
import static rotp.addons.tubularbells.TubularBellsAddon.SWANS;
import static rotp.addons.tubularbells.TubularBellsAddon.TRAP;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import rotp.addons.stand_bearing_creatures.api.MobStandTactic;
import rotp.addons.stand_bearing_creatures.api.MobStandTacticContext;
import rotp.addons.stand_bearing_creatures.config.MobPowerConfig;
import rotp.core.api.creature.Bond;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.creature.Relation;
import rotp.core.api.creature.StandCombatControl;
import rotp.core.api.stand.StandUserSize;
import rotp.core.powersystem.standpower.StandPower;

final class MobBellTactic implements MobStandTactic {
    private static final double TRAP_RANGE = 8.0;
    private static final double CLOSE_RANGE = 3.0;

    @Override
    public boolean suits(LivingEntity creature) {
        // The random pool asks before granting a Stand. This check must never consume the stock.
        return Metal.available(creature, BalloonForm.DOG) || Metal.available(creature, BalloonForm.PLATE)
                || Metal.available(creature, BalloonForm.SWAN);
    }

    @Override
    public boolean think(MobStandTacticContext context) {
        Mob mob = context.mob();
        StandPower power = context.power();
        // Claim even a refused combat think: a generic press cannot select a different scent or bypass a hold.
        if (!(mob.level() instanceof ServerLevel level) || !mob.isAlive() || power.getUser() != mob
                || power.getPowerType() != STAND.get() || MobStandAI.think(mob) != MobStandAI.Think.PRESS
                || !MobStandAI.maySummon(mob, power) || BellActions.inflating(mob)) {
            return true;
        }
        Entity scent = Scent.marked(mob) ? Scent.target(mob, mob.position(), 36) : null;
        boolean decoy = Scent.itemMarked(mob);
        LivingEntity target = context.inCombat() ? context.target() : attackerOfFriend(level, mob, scent, decoy);
        if (target == null || !Scent.canHarm(mob, target) || !MobStandAI.mayStandStrike(mob, target)) {
            release(mob);
            return context.inCombat();
        }

        boolean locked = scent == target;
        boolean retag = !locked && !decoy;
        // Keep native aggro for retreat decisions. Aim even a new trap at the transferred scent.
        Entity aim = decoy ? scent : target;
        boolean visible = aim != null && mob.hasLineOfSight(aim);
        if (retag && (!visible || !Scent.canTag(mob, target))) {
            release(mob);
            return true;
        }

        double distanceSq = mob.distanceToSqr(target);
        boolean guard = context.inCombat() && distanceSq <= CLOSE_RANGE * CLOSE_RANGE && ready(power, GUARD)
                && (BellActions.guarding(mob) || Metal.available(mob, BalloonForm.CUSHION));
        boolean snap = locked && ready(power, REVERT) && canHitCluster(mob, target);
        BalloonForm form = aim == null ? null : choose(mob, power, mob.distanceToSqr(aim), visible, !context.inCombat());
        // A fresh mark only affects future launches.
        boolean attack = snap || form != null;
        if (!guard && !attack) {
            release(mob);
            return true;
        }
        boolean retreat = StandCombatControl.engage(mob, target, true, true) == StandCombatControl.Decision.RETREAT;
        if (retreat && guard) {
            if (!BellActions.guarding(mob) && summon(mob, power)) {
                BellActions.inflate(mob, BalloonForm.CUSHION, mob.position());
            }
            return true;
        }
        BellActions.stopGuard(mob);
        if (retreat || !attack || !summon(mob, power) || !Scent.canHarm(mob, target)) {
            return true;
        }

        if (snap) {
            BellActions.revert(mob);
            return true;
        }
        // An item remains a decoy even if the mob can see the opponent who handed it away.
        if (retag && (!ready(power, SCENT) || !BellActions.tag(mob, target))) {
            return true;
        }
        // Only one inflation attempt per think. A plugged airway must not be charged recoil once per fallback.
        BellActions.inflate(mob, form, aim.position());
        return true;
    }

    private static boolean summon(Mob mob, StandPower power) {
        // A successful summon has no StandEntity for this Stand.
        return power.isSummoned() || STAND.get().summon(mob, power);
    }

    private static boolean ready(StandPower power, ResourceLocation move) {
        var blocked = MobPowerConfig.BLOCKED_STAND_ACTIONS_FOR_MOBS.get();
        return !power.isAbilityOnCooldown(move.getPath()) && !blocked.contains(move.getPath())
                && !blocked.contains(move.toString());
    }

    private static void release(Mob mob) {
        BellActions.stopGuard(mob);
        StandCombatControl.disengage(mob);
    }

    @Nullable
    private static BalloonForm choose(Mob mob, StandPower power, double distanceSq, boolean visible, boolean protecting) {
        double trapRange = TRAP_RANGE * StandUserSize.stand(mob).reachScale();
        boolean trap = visible && distanceSq <= trapRange * trapRange && ready(power, TRAP)
                && BellActions.hasRoomAndMetal(mob, BalloonForm.PLATE);
        if (trap && (protecting || distanceSq <= CLOSE_RANGE * CLOSE_RANGE)) {
            return BalloonForm.PLATE;
        }
        boolean swans = ready(power, SWANS) && BellActions.hasRoomAndMetal(mob, BalloonForm.SWAN);
        if (swans && (!visible || distanceSq > trapRange * trapRange)) {
            return BalloonForm.SWAN;
        }
        if (ready(power, DOG) && BellActions.hasRoomAndMetal(mob, BalloonForm.DOG)) {
            return BalloonForm.DOG;
        }
        if (swans) {
            return BalloonForm.SWAN;
        }
        return trap ? BalloonForm.PLATE : null;
    }

    private static boolean canHitCluster(Mob mob, LivingEntity target) {
        // A direct swan hit is stronger. Only trade it for shards if the flock can hit another foe too.
        var balloons = BellState.active(mob);
        if (balloons.isEmpty() || !balloons.stream().allMatch(balloon -> balloon.form() == BalloonForm.SWAN
                && MetalReversion.inShardReach(balloon, target)
                && Scent.marked(mob, balloon.scent())
                && Scent.target(mob, balloon.getBoundingBox().getCenter(), 36, balloon.scent()) == target)) {
            return false;
        }
        return balloons.stream().anyMatch(balloon -> !mob.level().getEntitiesOfClass(LivingEntity.class,
                balloon.getBoundingBox().inflate(MetalReversion.shardRadius(balloon)),
                other -> other != target && Scent.isHostile(mob, other) && MobStandAI.mayStandStrike(mob, other)
                        && MetalReversion.inShardReach(balloon, other)).isEmpty());
    }

    @Nullable
    private static LivingEntity attackerOfFriend(ServerLevel level, Mob mob, @Nullable Entity scent, boolean decoy) {
        Bond bond = CreatureBonds.bondOf(mob);
        if (bond == null || MobStandAI.standOnly(mob)) {
            return null;
        }
        double range = Math.min(20, bond.defenceRadius());
        LivingEntity best = null;
        int bestPriority = Integer.MAX_VALUE;
        for (LivingEntity candidate : level.getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(range))) {
            if (candidate == mob || !candidate.isAlive() || mob.distanceToSqr(candidate) > range * range) {
                continue;
            }
            int priority = priority(mob, bond, candidate);
            if (priority < 0 || priority > bestPriority || !Scent.canHarm(mob, candidate)
                    || !decoy && scent != candidate && !Scent.canTag(mob, candidate)
                    || !MobStandAI.mayStandStrike(mob, candidate) || !mob.hasLineOfSight(candidate)) {
                continue;
            }
            if (best == null || priority < bestPriority || mob.distanceToSqr(candidate) < mob.distanceToSqr(best)) {
                bestPriority = priority;
                best = candidate;
            }
        }
        return best;
    }

    private static int priority(Mob mob, Bond bond, LivingEntity candidate) {
        if (candidate instanceof Mob enemy) {
            LivingEntity victim = MobStandAI.target(enemy);
            if (victim != null && victim.isAlive() && victim.level() == mob.level()) {
                Relation relation = CreatureBonds.relationUnder(bond, mob, victim);
                if (relation == Relation.OWNER) return 0;
                if (relation == Relation.FRIEND) return 1;
            }
        }
        // A recent attacker can be a player or a mob that already changed targets.
        return switch (CreatureBonds.threatClass(bond, mob, candidate)) {
            case 0 -> 0;
            case 2 -> 1;
            default -> -1;
        };
    }
}
