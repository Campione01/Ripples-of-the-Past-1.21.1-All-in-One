package rotp.addons.darkbluemoon.ability;

import javax.annotation.Nullable;

import rotp.addons.darkbluemoon.util.DbmWater;
import rotp.core.api.stand.StandUserSize;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Push, from Where's Dark Blue Moon add-on (rotp_dbm, GPL v3; see SOURCE_AND_LICENSE.md): only with its user in water,
 * every living thing within 6 blocks of the Stand's box but the user is thrown away from the Stand, 2.2 blocks a tick
 * along the line from the Stand with its height 0.25 plus 0.3 of the line's, and takes no damage. Donor values: 100
 * stamina, Resolve level 1, cooldown 15, no sound; bubbles on each one pushed. The donor's Push had no pose; this one plays the
 * whirlpool pose for its one perform tick.
 */
public class DbmPushAbility extends DbmStandAction {
    public static final double RADIUS = 6.0;
    public static final double POWER = 2.2;
    public static final double LIFT = 0.25;
    public static final double LIFT_PER_LINE = 0.3;
    public static final float STAMINA = 100.0F;
    public static final int COOLDOWN = 15;
    /** The donor's own number: the rest of this module, from another donor, is open from level 0. */
    public static final int RESOLVE_LEVEL = 1;

    public DbmPushAbility(AbilityType<?> abilityType, AbilityId abilityId) {
        super(abilityType, abilityId, "whirlpool", 1, STAMINA, COOLDOWN, TargetRequirement.NONE);
        resolveLevelToUnlock(RESOLVE_LEVEL);
    }

    @Override
    protected ConditionCheck checkDbmConditions(LivingEntity user, @Nullable StandPower power) {
        return ConditionCheck.noMessage(DbmWater.isInWater(user));
    }

    @Override
    protected void standPerform(DbmAction action, StandEntity stand, LivingEntity user) {
        if (DbmWater.isInWater(user)) {
            push(stand.level(), stand, user);
        }
    }

    /** Pushes what is around the Stand away from it; returns how many were pushed. */
    public static int push(Level level, StandEntity stand, LivingEntity user) {
        AABB box = stand.getBoundingBox().inflate(RADIUS * StandUserSize.of(stand).moveSizeScale());
        int pushed = 0;
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, box)) {
            if (target == user || target instanceof StandEntity) {
                continue;
            }
            Vec3 away = target.position().subtract(stand.position());
            if (away.lengthSqr() < 1.0E-4) {
                continue;
            }
            Vec3 impulse = away.normalize().scale(POWER);
            target.setDeltaMovement(impulse.x, impulse.y * LIFT_PER_LINE + LIFT, impulse.z);
            target.hurtMarked = true;
            pushed++;
            if (level instanceof ServerLevel serverLevel) {
                serverLevel.sendParticles(ParticleTypes.BUBBLE, target.getX(), target.getY() + target.getBbHeight() * 0.5,
                        target.getZ(), 20, 0.3, 0.5, 0.3, 0.05);
            }
        }
        return pushed;
    }
}
