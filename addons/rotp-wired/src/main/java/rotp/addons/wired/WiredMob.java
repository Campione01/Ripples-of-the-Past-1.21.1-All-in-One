package rotp.addons.wired;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.creature.Relation;
import rotp.core.api.creature.StandCombatControl;
import rotp.core.api.stand.StandUserSize;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

final class WiredMob {
    private WiredMob() {}

    static boolean hostile(Mob mob, LivingEntity target) {
        if (target == null || target == mob || !target.isAlive() || target.level() != mob.level()
                || target.isSpectator() || mob.isAlliedTo(target) || CreatureBonds.refusesTarget(mob, target)
                || CreatureBonds.isProtectedCreature(mob, target)) return false;
        Relation relation = CreatureBonds.relation(mob, target);
        return relation != Relation.SELF && !relation.isFriendly()
                && (!MobStandAI.standOnly(mob) || MobStandAI.mayStandStrike(mob, target));
    }

    static void act(ServerLevel level, Mob mob, StandPower power, LivingEntity supplied) {
        WiredData data = WiredData.of(mob);
        LivingEntity enemy = hostile(mob, supplied) ? supplied : null;
        LivingEntity rescue = null;
        var bond = CreatureBonds.bondOf(mob);
        if (bond != null) {
            int priority = Integer.MAX_VALUE;
            for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(32),
                    e -> e != mob && e.isAlive() && !e.isSpectator() && !(e instanceof StandEntity))) {
                Relation relation = CreatureBonds.relationUnder(bond, mob, other);
                if (relation.isFriendly() && other.fallDistance > 3 && other.getDeltaMovement().y < 0
                        && !other.onGround() && other.getY() < mob.getY() && mob.distanceToSqr(other) <= 32 * 32
                        && mob.hasLineOfSight(other)) {
                    if (rescue == null || relation == Relation.OWNER) rescue = other;
                } else if (relation == Relation.HOSTILE && hostile(mob, other)) {
                    int rank = CreatureBonds.threatClass(bond, mob, other);
                    if (rank >= 0 && (rank < priority
                            || rank == priority && mob.distanceToSqr(other) < mob.distanceToSqr(enemy))) {
                        priority = rank;
                        enemy = other;
                    }
                }
            }
        }
        if (enemy == null && StandCombatControl.isEngaged(mob)) StandCombatControl.disengage(mob);
        if (rescue == null && enemy == null) return;
        if (!power.isSummoned() && (!MobStandAI.maySummon(mob, power)
                || !power.getPowerType().summon(mob, power))) return;
        if (rescue != null) cast(mob, data, power, rescue, true);
        if (enemy != null && StandCombatControl.engage(mob, enemy, true, true) != StandCombatControl.Decision.RETREAT) {
            cast(mob, data, power, enemy, false);
        }
    }

    private static void cast(Mob mob, WiredData data, StandPower power, LivingEntity target, boolean rescue) {
        int free = -1;
        for (int slot = 0; slot < 2; slot++) {
            WiredHook line = data.hook(slot);
            if (line != null && line.serving(target, rescue)) return;
            if (free < 0 && (line == null || !line.workingLine())) free = slot;
        }
        if (free < 0) return;
        String name = free == 0 ? "wired_hook" : "wired_hook_right";
        Ability ability = power.getAbility(name);
        if (!ability.isAbilityUnlocked(power) || !ability.checkConditions(power).isPositive()) return;
        Vec3 from = mob.getEyePosition().subtract(0, 0.14, 0);
        Vec3 aim = target.getBoundingBox().getCenter();
        boolean remote = from.distanceToSqr(aim) > Mth.square(32 * StandUserSize.stand(mob).rangeScale())
                || !mob.hasLineOfSight(target);
        if (remote) {
            if (rescue || !data.session().ambush(mob, target, data)) return;
            from = data.exit();
        }
        WiredHook line = new WiredHook((remote ? WiredAddon.POT_HOOK : WiredAddon.HOOK).get(), mob.level());
        line.castForMob(mob, free, from, target, rescue);
        if (mob.level().addFreshEntity(line)) {
            data.bind(free, line);
            data.hold(free, -1);
            StandAbilityStamina.consume(ability, power, ability.getStaminaCost(power), false);
            ability.setCooldownOnUse(power);
            WiredAbility.play(mob, WiredAddon.SHOT.get());
            data.publish(mob);
        }
    }
}
