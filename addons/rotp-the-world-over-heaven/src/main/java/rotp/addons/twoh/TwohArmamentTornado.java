package rotp.addons.twoh;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;
import rotp.addons.twoh.fx.WhirlwindFxOptions;
import rotp.core.init.ModStatusEffects;

final class TwohArmamentTornado {
    private final ServerLevel level;
    private final Vec3 center;
    private final double influence;
    private final long expiresAt;
    private final Set<UUID> caught = new HashSet<>();

    TwohArmamentTornado(ServerPlayer user, Vec3 center, TwohArmament.ProcTuning tuning, long now) {
        level = user.serverLevel();
        this.center = center;
        influence = 2 * tuning.tornadoRadius();
        expiresAt = now + tuning.tornadoTicks();
        TwohAttacks.sendFx(level, new WhirlwindFxOptions((float) tuning.tornadoRadius(), 0, tuning.tornadoTicks(), true),
                center);
    }

    boolean expired(ServerPlayer user, long now) {
        return user.level() != level || now >= expiresAt;
    }

    /** Whether it draws in whatever stands there. */
    boolean holds(AABB body) {
        return body.distanceToSqr(center) <= influence * influence;
    }

    boolean tick(ServerPlayer user, long now) {
        if (expired(user, now)) {
            return false;
        }
        int timeLeft = (int) (expiresAt - now);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(influence),
                entity -> TwohArmament.mayHit(user, entity) && !entity.getType().is(Tags.EntityTypes.BOSSES)
                        && holds(entity.getBoundingBox()))) {
            Vec3 held = center.add(0, 1, 0);
            AABB box = target.getBoundingBox().move(held.subtract(target.position()));
            if (!level.getWorldBorder().isWithinBounds(box) || level.getBlockCollisions(target, box).iterator().hasNext()) {
                continue;
            }
            if (caught.add(target.getUUID())) {
                target.addEffect(new MobEffectInstance(ModStatusEffects.STUN, timeLeft), user);
            }
            if (target.position().distanceToSqr(held) > 1.0E-6) {
                target.teleportTo(held.x, held.y, held.z);
            }
            target.setDeltaMovement(Vec3.ZERO);
            target.resetFallDistance();
            target.hurtMarked = true;
        }
        return true;
    }
}