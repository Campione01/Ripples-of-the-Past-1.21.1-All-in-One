package rotp.addons.tusk.ability;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.TuskConfig;
import rotp.addons.tusk.entity.NailAirBladeEntity;
import rotp.addons.tusk.entity.SurfacePath;
import rotp.addons.tusk.util.TuskMultipartTargets;
import rotp.core.api.stand.StandUserSize;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.init.ModDamageTypes;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.DamageUtil;

public final class TuskShockwave {
    private TuskShockwave() {}

    public static void disableBlock(LivingEntity target, int ticks) {
        if (target instanceof StandEntity stand) {
            stand.breakStandBlocking(ticks);
        } else if (target instanceof Player player && player.isBlocking()) {
            player.getCooldowns().addCooldown(player.getUseItem().getItem(), ticks);
            player.stopUsingItem();
            player.level().broadcastEntityEvent(player, (byte) 30);
        }
    }

    public static void release(LivingEntity user) {
        int act = TuskAddon.act(user);
        if (!(user.level() instanceof ServerLevel world) || act > TuskAddon.ACT_3) {
            return;
        }

        double range = StandUserSize.moveSizeScale(user) * switch (act) {
            case TuskAddon.ACT_2 -> 8.0;
            case TuskAddon.ACT_3 -> 10.0;
            default -> 5.0;
        };
        double half = range / 2.0;
        double multiplier = TuskConfig.scratchDamage(act);
        Vec3 start = user.getEyePosition();
        Vec3 forward = user.getLookAngle();
        Vec3 mid = start.add(forward.scale(half));
        Vec3 end = start.add(forward.scale(range));
        NailAirBladeEntity dust = new NailAirBladeEntity(user, world);
        dust.setScratchSheet((float) range, user.getYRot());
        dust.setPos(user.position().add(0.0, 0.025, 0.0));
        world.addFreshEntity(dust);
        emitGroundParticles(world, start, end, (int) (range * 4.0));

        Vec3 extent = new Vec3(half, half, half);
        List<LivingEntity> targets = TuskMultipartTargets.livingIn(world, new AABB(mid.subtract(extent), mid.add(extent)),
                entity -> entity != user && entity.isAlive() && !entity.isSpectator());
        StandPower power = StandPower.get(user);

        for (LivingEntity target : targets) {
            if (SurfacePath.distanceToBox(start, target.getBoundingBox()) > range || target.isPassengerOfSameVehicle(user)) {
                continue;
            }
            if (target instanceof StandEntity stand && (stand.getUser() == user || targets.contains(stand.getUser()))) {
                continue;
            }
            if (user instanceof Player player && target instanceof Player victim && !player.canHarmPlayer(victim)) {
                continue;
            }

            Vec3 delta = target.getBoundingBox().getCenter().subtract(start);
            float yaw = (float) (Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90.0);
            float pitch = (float) -Math.toDegrees(Math.atan2(delta.y, delta.horizontalDistance()));
            if (Math.abs(Mth.wrapDegrees(yaw - user.getYRot())) > 100.0F || Math.abs(Mth.wrapDegrees(pitch - user.getXRot())) > 100.0F) {
                continue;
            }

            DamageSource source = new DamageSource(DamageUtil.type(world, ModDamageTypes.STAND_ATTACK), user);
            ((DamageSourceModified) source).jojo_ripples$setStandPower(power);
            float damage = (float) ((target instanceof Player ? 2 : 4) * multiplier);
            if (DamageUtil.hurtThroughInvulTicks(TuskMultipartTargets.firstBodyPart(target), source, damage)) {
                Vec3 away = target.position().subtract(user.position()).multiply(1.0, 0.0, 1.0).normalize();
                if (away.lengthSqr() < 0.001) {
                    away = forward.multiply(1.0, 0.0, 1.0).normalize();
                }
                target.setDeltaMovement(away.scale(1.4).add(0.0, 0.2, 0.0));
                target.hurtMarked = true;
            } else if (target.isBlocking() || target instanceof StandEntity) {
                disableBlock(target, 50);
            }
        }
    }

    private static void emitGroundParticles(ServerLevel world, Vec3 start, Vec3 end, int segments) {
        for (int i = 0; i < segments; i++) {
            Vec3 pos = start.lerp(end, (double) i / segments);
            BlockPos ground = BlockPos.containing(pos);
            for (int depth = 0; depth < 4 && !world.getBlockState(ground).isSolid(); depth++) {
                ground = ground.below();
            }

            BlockState block = world.getBlockState(ground);
            if (!block.isAir()) {
                world.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, block),
                        pos.x, ground.getY() + 0.8, pos.z, 2, 0.05, 0.01, 0.05, 0.01);
                if (i % 5 == 0) {
                    world.sendParticles(new DustParticleOptions(new Vector3f(1.0F, 1.0F, 1.0F), 1.0F),
                            pos.x, ground.getY() + 1.1, pos.z, 2, 0.1, 0.1, 0.1, 0.0);
                }
            }
        }
    }
}
