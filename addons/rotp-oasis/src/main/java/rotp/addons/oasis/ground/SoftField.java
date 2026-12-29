package rotp.addons.oasis.ground;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.FlyingMob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.FlyingAnimal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.Direction;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.entity.OasisControllerEntity;
import rotp.core.api.entity.BossLikeEntities;
import rotp.core.api.gravity.DirectionalGravityApi;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.timestop.TimeStopState;

/** Ground that is soft now: the round a wearer carries with him, or the one his fist leaves for a moment. Server only. */
final class SoftField {
    private static final int LOOKS_EVERY_TICKS = 2;
    /** Nobody falls out of the round for a hair. */
    private static final double RIM_BLOCKS = 0.5;

    final OasisControllerEntity stand;
    final LivingEntity wearer;
    final HardLand land;
    private final Supplier<Vec3> center;
    private final double radius;
    private final BooleanSupplier lasts;
    private boolean ended;

    SoftField(OasisControllerEntity stand, LivingEntity wearer, HardLand land, Supplier<Vec3> center, double radius,
            BooleanSupplier lasts) {
        this.stand = stand;
        this.wearer = wearer;
        this.land = land;
        this.center = center;
        this.radius = radius;
        this.lasts = lasts;
    }

    boolean lasts(ServerLevel level) {
        return !ended && lasts.getAsBoolean() && wearer.level() == level;
    }

    /** Hardens it from outside; the round a wearer carries is switched off with it. */
    void end() {
        ended = true;
        if (Sunken.find(wearer) instanceof Sunken sunken && sunken.land == land) {
            stand.harden();
        }
    }

    /** Takes in whoever has come to stand on it. */
    void look(ServerLevel level) {
        if (level.getGameTime() % LOOKS_EVERY_TICKS != 0) {
            return;
        }
        Vec3 middle = center.get();
        for (LivingEntity body : level.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(middle, radius * 2, radius * 2, radius * 2),
                body -> !body.hasData(OasisAddon.SUNKEN) && body.onGround() && covers(body))) {
            if (!Double.isNaN(SoftGround.surface(level, body.getBoundingBox(), Sunken.fullDepth(body), land))) {
                SunkenBodies.sink(body, land);
            }
        }
    }

    boolean covers(LivingEntity body) {
        double reach = radius + (body.hasData(OasisAddon.SUNKEN) ? RIM_BLOCKS : 0);
        return body.position().distanceToSqr(center.get()) <= reach * reach && takes(stand, wearer, body);
    }

    static boolean takes(OasisControllerEntity stand, LivingEntity wearer, LivingEntity body) {
        if (body == wearer || !body.isAlive() || body instanceof StandEntity || body instanceof ArmorStand
                || body.isPassenger() || body.isNoGravity() || body instanceof FlyingMob || body instanceof FlyingAnimal
                || BossLikeEntities.is(body)) {
            return false;
        }
        if (body instanceof Player player) {
            if (player.isCreative() || player.isSpectator() || player.getAbilities().flying
                    || wearer instanceof ServerPlayer own && !own.canHarmPlayer(player)) {
                return false;
            }
        }
        return stand.canAttack(body)
                && !body.isPassengerOfSameVehicle(wearer)
                && !body.hasIndirectPassenger(wearer)
                && DirectionalGravityApi.getDirection(body) == Direction.DOWN
                && !TimeStopState.shouldFreezeOnServer(body)
                && !PowerEffectImmunity.isImmune(body, wearer, PowerEffectImmunity.Kind.DISPLACEMENT);
    }
}
