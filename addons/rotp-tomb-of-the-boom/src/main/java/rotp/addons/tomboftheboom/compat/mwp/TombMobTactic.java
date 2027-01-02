package rotp.addons.tomboftheboom.compat.mwp;

import java.util.Comparator;
import javax.annotation.Nullable;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import rotp.addons.stand_bearing_creatures.api.MobStandTactic;
import rotp.addons.stand_bearing_creatures.api.MobStandTacticContext;
import rotp.addons.stand_bearing_creatures.entity.goal.StandPowerMobGoal;
import rotp.addons.stand_bearing_creatures.util.MobPowerUtil;
import rotp.addons.tomboftheboom.ArmorConfig;
import rotp.addons.tomboftheboom.TombConfig;
import rotp.addons.tomboftheboom.VolleyConfig;
import rotp.addons.tomboftheboom.Blademail;
import rotp.addons.tomboftheboom.Magnetism;
import rotp.addons.tomboftheboom.TombAbility;
import rotp.addons.tomboftheboom.TombCombat;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.creature.Relation;
import rotp.core.api.creature.StandCombatControl;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** One decision per MWP think. Leave native movement and target selection to the core. */
final class TombMobTactic implements MobStandTactic {
    @Override
    public boolean think(MobStandTacticContext context) {
        Mob mob = context.mob();
        StandPower power = context.power();
        if (!(mob.level() instanceof ServerLevel level) || MobStandAI.think(mob) != MobStandAI.Think.PRESS) {
            return true;
        }
        LivingEntity chosen = context.target();
        LivingEntity target = chosen == null ? null : StandUtil.getStandUser(chosen);
        boolean fighting = StandPowerMobGoal.canReachTacticTarget(mob, target,
                TombCombat.range(mob, TombConfig.magnetRange())) && TombCombat.enemy(mob, target);
        boolean retreat = false;
        if (fighting) {
            retreat = StandCombatControl.engage(mob, target, true, true) == StandCombatControl.Decision.RETREAT;
        } else {
            StandCombatControl.disengage(mob);
        }

        LivingEntity ally = supportTarget(level, mob, fighting ? target : null);
        if (ally != null && press(mob, power, "blademail", ally)) return true;
        // Claim the think even during cooldowns. The generic pick cannot distinguish harmful and friendly casts.
        if (!fighting || retreat) return true;
        if (!Magnetism.isMarked(mob, target) && press(mob, power, "entity_magnets", target)) return true;
        if (mob.distanceTo(target) <= TombCombat.range(mob, VolleyConfig.range())
                && press(mob, power, "sand_projectiles", target)) return true;
        if (mob.distanceTo(target) <= TombCombat.reach(mob, TombConfig.slashReach())) press(mob, power, "slash", target);
        return true;
    }

    @Nullable
    private static LivingEntity supportTarget(ServerLevel level, Mob mob, @Nullable LivingEntity enemy) {
        var bond = CreatureBonds.bondOf(mob);
        if (bond == null) return null;
        LivingEntity threatened = enemy instanceof Mob attacker ? MobStandAI.target(attacker) : null;
        LivingEntity owner = CreatureBonds.ownerEntity(level, bond.owner());
        if (needsBlades(mob, owner, threatened)) return owner;
        return level.getEntitiesOfClass(LivingEntity.class,
                mob.getBoundingBox().inflate(TombCombat.range(mob, ArmorConfig.bladeRange(false))),
                other -> !(other instanceof StandEntity) && needsBlades(mob, other, threatened))
                .stream().min(Comparator.comparingDouble((LivingEntity other) -> mob.distanceToSqr(other))
                        .thenComparingInt(LivingEntity::getId)).orElse(null);
    }

    private static boolean needsBlades(Mob mob, @Nullable LivingEntity other, @Nullable LivingEntity threatened) {
        if (other == null || other.hasEffect(Blademail.EFFECT)
                || (other != threatened && other.getHealth() >= other.getMaxHealth())) return false;
        Relation side = CreatureBonds.relation(mob, other);
        return side.isFriendly() && StandPowerMobGoal.canReachTacticTarget(mob, other,
                TombCombat.range(mob, ArmorConfig.bladeRange(false)));
    }

    private static boolean press(Mob mob, StandPower power, String name, LivingEntity target) {
        if (!(power.getAbility(name) instanceof TombAbility ability)
                || !MobPowerUtil.isMobSafeAbility(power, ability) || !ability.isAbilityUnlocked(power)
                || !StandAbilityStamina.canPay(ability, power, ability.getStaminaCost(power), false)
                || !ability.checkConditions(power).isPositive()
                || !StandPowerMobGoal.summonTacticStand(mob, power) || ability.wouldBufferInput(mob)) return false;
        ability.pressMob(mob, target);
        return true;
    }
}
