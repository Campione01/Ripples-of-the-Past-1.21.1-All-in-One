package rotp.addons.spicegirl;

import rotp.core.api.block.EntitySoftLandingDecision;
import rotp.core.api.block.EntitySoftLandingProvider;
import rotp.core.api.block.EntitySoftLandingQuery;

import rotp.addons.spicegirl.state.SpiceGirlElasticService;
import rotp.addons.spicegirl.state.SpiceGirlSoftAreaService;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

public final class SpiceGirlSoftLandingProvider
        implements EntitySoftLandingProvider {
    public static final SpiceGirlSoftLandingProvider INSTANCE =
            new SpiceGirlSoftLandingProvider();
    public static final float FALL_DAMAGE_MULTIPLIER = 0.0F;
    public static final double NON_LIVING_BOUNCE_MULTIPLIER = 0.80D;

    private static final EntitySoftLandingDecision SOFT_BOUNCE =
            EntitySoftLandingDecision.softBounce(
                    FALL_DAMAGE_MULTIPLIER,
                    NON_LIVING_BOUNCE_MULTIPLIER);

    private SpiceGirlSoftLandingProvider() {}

    @Override
    public EntitySoftLandingDecision resolve(
            EntitySoftLandingQuery query) {
        if (query.entity() instanceof LivingEntity living) {
            if (!hasLandingVelocity(living) || !isSoftLanding(query.level(), living)) {
                return EntitySoftLandingDecision.pass();
            }
            // Block.updateEntityAfterFallOn would otherwise zero the rebound from LivingFallEvent.
            double speed = -living.getDeltaMovement().y;
            double multiplier = speed < SpiceGirlGameEvents.SETTLE_SPEED
                    ? 0.0D : Math.min(1.0D, SpiceGirlGameEvents.MAX_FALL_BOUNCE / speed);
            return EntitySoftLandingDecision.softBounce(FALL_DAMAGE_MULTIPLIER, multiplier);
        }
        return SpiceGirlSoftAreaService.controllerAt(
                        query.level(), query.position()) != null
                ? SOFT_BOUNCE
                : EntitySoftLandingDecision.pass();
    }

    static boolean hasLandingVelocity(LivingEntity living) {
        return !(living instanceof ServerPlayer) && living.onGround() && living.getDeltaMovement().y < 0.0D;
    }

    static boolean isSoftLanding(ServerLevel level, LivingEntity living) {
        return SpiceGirlElasticService.isElastic(living)
                || SpiceGirlSoftAreaService.isSoftArea(level, living.blockPosition())
                || SpiceGirlSoftAreaService.isSoftArea(level, living.blockPosition().below());
    }
}
