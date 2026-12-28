package rotp.addons.inasilentway.construct;

import java.util.Comparator;
import javax.annotation.Nullable;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import rotp.addons.inasilentway.InASilentWayAddon;
import rotp.addons.inasilentway.SoundBank;
import rotp.addons.inasilentway.SoundKind;
import rotp.addons.stand_bearing_creatures.api.MobStandTactic;
import rotp.addons.stand_bearing_creatures.api.MobStandTacticContext;
import rotp.addons.stand_bearing_creatures.api.MobStandTactics;
import rotp.addons.stand_bearing_creatures.entity.goal.StandPowerMobGoal;
import rotp.addons.stand_bearing_creatures.util.MobPowerUtil;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.creature.Relation;
import rotp.core.api.creature.StandCombatControl;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;

/** Loaded only with Stand-Bearing Creatures. Runs on its existing think cadence. */
public final class SilentWayMobTactic implements MobStandTactic {
    private static final double RANGE = SoundHomunculus.RANGE;
    private static final double BODY_REACH = 5.0;

    public static void register() {
        MobStandTactics.register(InASilentWayAddon.STAND.getId(), new SilentWayMobTactic());
    }

    @Override
    public boolean think(MobStandTacticContext context) {
        Mob mob = context.mob();
        StandPower power = context.power();
        if (!(mob.level() instanceof ServerLevel level) || MobStandAI.think(mob) != MobStandAI.Think.PRESS) {
            return true;
        }
        if (CreatureBonds.isBonded(mob) && protect(level, mob, power)) return true;

        LivingEntity target = MobStandAI.target(mob);
        if (target == null) target = context.target();
        if (target != null) target = StandUtil.getStandUser(target);
        if (!enemy(mob, target)) target = threat(level, mob);
        if (target == null) {
            if (StandCombatControl.isEngaged(mob)) StandCombatControl.disengage(mob);
            // A rejected friendly target must not fall through to a random attack.
            return context.inCombat();
        }

        SoundBank bank = SoundBank.get(mob);
        if (bank.selected() == SoundKind.NONE) {
            bank.next();
            if (bank.selected() == SoundKind.NONE && gatherSweep(mob)) bank.select(SoundKind.WHOOSH);
        }
        boolean ready = bank.has(bank.selected()) && available(power, ConstructAbilities.HOMUNCULUS);
        var decision = StandCombatControl.engage(mob, target, true, ready);
        if (decision == StandCombatControl.Decision.RETREAT) return true;
        if (ready && StandPowerMobGoal.summonTacticStand(mob, power)) {
            var chase = (ConstructAbility) power.getAbility(ConstructAbilities.HOMUNCULUS);
            if (chase.pressForMob(mob, power, target, null)) return true;
        }
        // Let the normal goal use basic melee only against its own valid, reachable foe.
        return context.target() != target || mob.distanceToSqr(target) > BODY_REACH * BODY_REACH;
    }

    private static boolean available(StandPower power, String name) {
        return power.getAbility(name) instanceof ConstructAbility move && MobPowerUtil.isMobSafeAbility(power, move)
                && !power.isAbilityOnCooldown(name) && StandAbilityStamina.canPay(power, move.getStaminaCost(power));
    }

    private static boolean enemy(Mob mob, @Nullable LivingEntity other) {
        return other != null && other.isAlive() && other.level() == mob.level() && !other.isSpectator()
                && !other.isInvulnerable() && mob.distanceToSqr(other) <= SoundHomunculus.range(mob) * SoundHomunculus.range(mob)
                && !SoundKind.friendly(mob, other) && !CreatureBonds.refusesTarget(mob, other)
                && MobStandAI.mayStandStrike(mob, other);
    }

    @Nullable
    private static LivingEntity threat(ServerLevel level, Mob mob) {
        var bond = CreatureBonds.bondOf(mob);
        if (bond == null) return null;
        return level.getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(SoundHomunculus.range(mob)),
                        other -> CreatureBonds.relation(mob, other) == Relation.HOSTILE && enemy(mob, other))
                .stream().min(Comparator.comparingInt((LivingEntity other) -> CreatureBonds.threatClass(bond, mob, other))
                        .thenComparingDouble(other -> mob.distanceToSqr(other))
                        .thenComparingInt(LivingEntity::getId)).orElse(null);
    }

    // A creature can make the same audible sweep a player can harvest. Only the
    // server sound event unlocks it, so a silenced swing cannot supply a glyph.
    private static boolean gatherSweep(Mob mob) {
        SoundBank bank = SoundBank.get(mob);
        if (!bank.has(SoundKind.WHOOSH)) {
            mob.swing(InteractionHand.MAIN_HAND);
            mob.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1F, 1F);
        }
        return bank.has(SoundKind.WHOOSH);
    }

    private static boolean protect(ServerLevel level, Mob mob, StandPower power) {
        if (!available(power, ConstructAbilities.DEFLECT)) return false;
        var shots = level.getEntitiesOfClass(Projectile.class, mob.getBoundingBox().inflate(RANGE),
                shot -> shot.isAlive() && shot.getDeltaMovement().lengthSqr() > 0);
        if (shots.isEmpty()) return false;
        var allies = level.getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(BODY_REACH),
                ally -> ally.isAlive() && !ally.isSpectator() && ally == StandUtil.getStandUser(ally)
                        && mob.distanceToSqr(ally) <= BODY_REACH * BODY_REACH
                        && CreatureBonds.relation(mob, ally).isFriendly());
        allies.sort(Comparator.comparing(ally -> CreatureBonds.relation(mob, ally) != Relation.OWNER));
        for (LivingEntity ally : allies) {
            for (Projectile shot : shots) {
                LivingEntity shooter = StandNullificationEvent.standUserOf(shot);
                if (shooter != null && SoundKind.friendly(mob, shooter)) continue;
                Vec3 path = shot.getDeltaMovement().scale(15);
                if (ally.getBoundingBox().inflate(shot.getBbWidth() / 2).clip(shot.position(),
                        shot.position().add(path)).isEmpty()
                        || !ActiveConstructs.canDeflect(shot, () -> KanaConstruct.protect(mob, ally, path.reverse()))) continue;
                if (!gatherSweep(mob) || !StandPowerMobGoal.summonTacticStand(mob, power)) return false;
                var guard = (ConstructAbility) power.getAbility(ConstructAbilities.DEFLECT);
                return guard.pressForMob(mob, power, ally, path.reverse());
            }
        }
        return false;
    }
}
