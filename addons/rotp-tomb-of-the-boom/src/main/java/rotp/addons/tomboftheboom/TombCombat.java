package rotp.addons.tomboftheboom;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.creature.Relation;
import rotp.core.api.entity.TargetContacts;
import rotp.core.api.stand.StandUserSize;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.config.client.PlayerClientBroadcastedSettings;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.init.ModDamageTypes;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.target.HitResultUtil;
import rotp.core.util.functions.DamageUtil;

public final class TombCombat {
    private TombCombat() {}

    /** A long distance of the user's moves at their present size. */
    public static double range(LivingEntity user, double blocks) {
        return blocks * StandUserSize.stand(user).rangeScale();
    }

    /** The user's own touch at their present size. */
    public static double reach(LivingEntity user, double blocks) {
        return blocks * StandUserSize.stand(user).reachScale();
    }

    /** The area of the user's moves at their present size. */
    public static double size(LivingEntity user, double blocks) {
        return blocks * StandUserSize.stand(user).moveSizeScale();
    }

    /** Resolve the body behind a Stand before checking the caster's own side. */
    public static boolean protectedFromMob(LivingEntity user, LivingEntity other) {
        if (!(user instanceof Mob mob)) return false;
        LivingEntity target = StandUtil.getStandUser(other);
        Relation relation = CreatureBonds.relation(mob, target);
        return relation == Relation.SELF || relation.isFriendly() || mob.isAlliedTo(target)
                || CreatureBonds.isProtectedCreature(mob, target);
    }

    public static boolean enemy(Mob mob, LivingEntity target) {
        return !protectedFromMob(mob, target) && !CreatureBonds.refusesTarget(mob, target)
                && MobStandAI.mayStandStrike(mob, target);
    }

    static ActionTarget aim(LivingEntity user, StandEntity stand, double reach) {
        LivingEntity eye = stand.isManuallyControlled() ? stand : user;
        double precision = PlayerClientBroadcastedSettings.isStandAimAssistEnabled(user) ? stand.getPrecision() : 0;
        return HitResultUtil.clip(eye.getEyePosition(), eye.getLookAngle(), reach, reach,
                user.level(), e -> TargetContacts.owner(e) instanceof LivingEntity body
                        && body != stand && body != user && body.isAlive()
                        && e.isPickable() && !body.isSpectator(), eye, precision);
    }

    public static boolean hit(LivingEntity user, LivingEntity victim, float amount) {
        return hit(user, victim, victim, amount);
    }

    static boolean hit(LivingEntity user, LivingEntity victim, Entity contact, float amount) {
        StandPower power = StandPower.get(user);
        StandEntity stand = power == null ? null : power.getSummonedStandEntity();
        if (user == victim || stand == victim || protectedFromMob(user, victim)
                || (stand != null && !stand.canAttackEntity(victim))) return false;
        LivingEntity source = stand == null ? user : stand;
        DamageSource damage = DamageUtil.make(user.level(), ModDamageTypes.STAND_ATTACK, source, source);
        if (power != null && damage instanceof DamageSourceModified modified) {
            modified.jojo_ripples$setStandPower(power);
        }
        return stand != null ? stand.hurtWithStandAttack(contact, damage, amount)
                : DamageUtil.hurtThroughInvulTicks(contact, damage, amount);
    }
}
