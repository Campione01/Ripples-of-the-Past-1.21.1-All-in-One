package rotp.core.api.timestop;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import rotp.core.api.stand.WorldStateExemptions;
import rotp.core.api.stand.ZeroingSpectatorAccess;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.timestop.TimeStopState;

/** Live physics decision on either side. Ordinary stops and sight grants do not restrict an action here. */
public final class TimeStopRestrictions {
    private TimeStopRestrictions() {}

    public static boolean isHeldByAbsoluteStop(@Nullable Entity entity) {
        if (entity == null || entity.isRemoved()) return false;
        if (entity.level() instanceof ServerLevel level) {
            var key = ModDataAttachmentTypes.TIME_STOP.get();
            return level.hasData(key) && Boolean.FALSE.equals(level.getData(key).absoluteServerMovement(entity));
        }
        return Boolean.FALSE.equals(TimeStopState.absoluteClientMovement(entity));
    }

    /** A held user can still control an independently exempt Stand such as Requiem. */
    public static boolean blocksStandInput(LivingEntity user) {
        if (!isHeldByAbsoluteStop(user)) return false;
        StandPower power = StandPower.get(user);
        return power == null || !exemptStand(power);
    }

    private static boolean exemptStand(StandPower power) {
        var stand = power.getSummonedStandEntity();
        return stand != null && stand.isAlive() && WorldStateExemptions.isExemptFromAbsoluteStop(stand);
    }

    /** Return to Zero also works with the Stand away. Its registration belongs to the actual moveset. */
    public static boolean blocksAbility(LivingEntity user, @Nullable Ability ability) {
        if (!isHeldByAbsoluteStop(user)) return false;
        if (ability == null || ability.abilityId.powerClass() != PowerClass.STAND) return true;
        StandPower power = StandPower.get(user);
        if (power == null) return true;
        if (ZeroingSpectatorAccess.isZeroingAbility(power, ability)) return false;
        return !exemptStand(power) || power.getAbility(ability.name()) != ability;
    }
}
