package rotp.addons.oasis.ability;

import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.OasisSpec;
import rotp.addons.oasis.entity.OasisControllerEntity;
import rotp.addons.oasis.ground.HardLand;
import rotp.addons.oasis.ground.SoftGround;
import rotp.addons.oasis.ground.SunkenBodies;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** The fist into the ground: a wave runs out from it, hurts who stands on ground that gives way, and takes them to the waist. */
public final class GroundShockAbility extends ChargedOasisAbility {
    public GroundShockAbility(AbilityType<?> type, AbilityId id) {
        super(type, id, Shock::new, OasisSpec.CHARGE_TICKS, 1, OasisSpec.SHOCK_RECOVERY_TICKS,
                OasisSpec.SHOCK_STAMINA, OasisSpec.SHOCK_COOLDOWN_TICKS);
    }

    @Override
    protected ConditionCheck checkWearer(OasisControllerEntity stand, LivingEntity wearer) {
        return ConditionCheck.noMessage(standsOnSoftenable(wearer.level(), wearer, HardLand.NONE));
    }

    private static boolean standsOnSoftenable(Level level, LivingEntity body, HardLand land) {
        return !Double.isNaN(SoftGround.surface(level, body.getBoundingBox(), OasisSpec.SINK_MAX_BLOCKS, land));
    }

    private static final class Shock extends Charged {
        Shock(EntityActionType ability) {
            super(ability);
        }

        @Override
        protected void goOff(OasisControllerEntity stand, LivingEntity wearer) {
            Level level = level();
            Vec3 middle = wearer.position();
            double radius = OasisSpec.SHOCK_RADIUS_BLOCKS;
            long ends = level.getGameTime() + OasisSpec.SHOCK_SOFT_TICKS;
            HardLand land = SunkenBodies.softenPlace(stand, wearer, middle, radius, () -> level.getGameTime() < ends);
            stand.shocked(wearer.blockPosition(), land);
            level.playSound(null, middle.x, middle.y, middle.z, OasisAddon.SHOCK.get(), stand.getSoundSource(), 1, 1);
            level.playSound(null, middle.x, middle.y, middle.z, OasisAddon.SHOCK_GROUND.get(), stand.getSoundSource(), 1, 1);
            for (LivingEntity body : level.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(middle, radius * 2, radius * 2, radius * 2),
                    body -> body != wearer && !(body instanceof StandEntity) && standsOnSoftenable(level, body, land))) {
                double distance = body.position().distanceTo(middle);
                if (distance <= radius) {
                    DamageSource source = makePunchDamageSource();
                    ((DamageSourceModified) source).jojo_ripples$modifyKnockback(0, 0);
                    standEntityAttack(stand, body, source,
                            (float) Mth.lerp(distance / radius, OasisSpec.SHOCK_DAMAGE_MIDDLE, OasisSpec.SHOCK_DAMAGE_RIM));
                }
            }
        }
    }
}
