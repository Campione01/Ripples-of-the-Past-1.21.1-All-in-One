package rotp.addons.sugarmountain;

import java.util.Comparator;
import java.util.List;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import rotp.addons.stand_bearing_creatures.api.MobStandTacticContext;
import rotp.addons.stand_bearing_creatures.api.MobStandTactics;
import rotp.addons.stand_bearing_creatures.entity.goal.StandPowerMobGoal;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.creature.Relation;
import rotp.core.api.creature.StandCombatControl;
import rotp.core.powersystem.standpower.StandPower;

/** Loaded only when Stand-Bearing Creatures is present. */
final class SugarMobTactic {
    private static final double TRADE_RANGE = 6.0D;

    private SugarMobTactic() {}

    static void register() {
        MobStandTactics.register(SugarStand.ID, SugarMobTactic::think);
    }

    private static boolean think(MobStandTacticContext context) {
        Mob mob = context.mob();
        StandPower power = context.power();
        if (!(mob.level() instanceof ServerLevel level) || !mob.isAlive() || power.getUser() != mob
                || MobStandAI.think(mob) != MobStandAI.Think.PRESS) {
            return true;
        }
        if (offerTrade(level, mob, power)) {
            return true;
        }
        LivingEntity target = context.target();
        if (!context.inCombat() || target == null || !enemy(mob, target)) {
            return true; // Never give a friendly target to the generic attack picker.
        }
        if (SugarStand.remaining(target) == 0 && summon(mob, power)
                && StandCombatControl.engage(mob, target, true, true) != StandCombatControl.Decision.RETREAT) {
            SugarStand.tribute(mob, target);
        }
        // A refused cast or an active tribute also claims this think.
        return true;
    }

    private static boolean enemy(Mob mob, LivingEntity target) {
        if (target != MobStandAI.target(mob) || target == mob || !target.isAlive() || target.level() != mob.level()
                || mob.isAlliedTo(target) || CreatureBonds.refusesTarget(mob, target)) {
            return false;
        }
        // An unbonded monster's native combat target is always NEUTRAL in the bond API.
        return (!CreatureBonds.isBonded(mob) || CreatureBonds.relation(mob, target) == Relation.HOSTILE)
                && MobStandAI.mayStandStrike(mob, target);
    }

    private static boolean offerTrade(ServerLevel level, Mob mob, StandPower power) {
        if (!CreatureBonds.isBonded(mob) && mob.getTeam() == null) {
            return false;
        }
        List<ServerPlayer> debtors = level.getEntitiesOfClass(ServerPlayer.class, mob.getBoundingBox().inflate(TRADE_RANGE),
                player -> !player.isSpectator() && FairTrade.needsTrade(player) && !FairTrade.pending(player)
                        && (CreatureBonds.relation(mob, player).isFriendly() || mob.isAlliedTo(player))
                        && StandPowerMobGoal.canReachTacticTarget(mob, player, TRADE_RANGE));
        debtors.sort(Comparator.comparing((ServerPlayer player) -> CreatureBonds.relation(mob, player) != Relation.OWNER)
                .thenComparingDouble(player -> mob.distanceToSqr(player)));
        for (ServerPlayer debtor : debtors) {
            if (summon(mob, power) && SugarStand.trade(mob, debtor)) {
                return true;
            }
        }
        return false;
    }

    private static boolean summon(Mob mob, StandPower power) {
        // The MWP summon helper requires a visible StandEntity. Sugar Mountain has no body.
        return MobStandAI.maySummon(mob, power) && (power.isSummoned() || power.getPowerType().summon(mob, power));
    }
}
