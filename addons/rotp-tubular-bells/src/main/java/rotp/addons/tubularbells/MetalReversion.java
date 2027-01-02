package rotp.addons.tubularbells;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.EventHooks;
import rotp.core.JojoModConfig;
import rotp.core.api.stand.StandBlockBreaking;
import rotp.core.api.stand.StandUserSize;
import rotp.core.api.world.FinishedChunks;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.ModParticles;
import rotp.core.util.functions.DamageUtil;
import rotp.core.util.functions.JojoModUtil;

final class MetalReversion {
    private static final double TRIGGER_RADIUS = 3.0;
    private static final double TRIGGER_DEPTH = 5.0;
    static final double SHARD_RADIUS = 2.5;

    private MetalReversion() {}

    static double shardRadius(BalloonEntity balloon) {
        return SHARD_RADIUS * StandUserSize.stand(balloon.getOwner()).moveSizeScale();
    }

    @Nullable
    static Entity trigger(ServerLevel level, BalloonEntity balloon, LivingEntity user) {
        Vec3 origin = balloon.position();
        double radius = TRIGGER_RADIUS * StandUserSize.moveSizeScale(user);
        double depth = TRIGGER_DEPTH * StandUserSize.moveSizeScale(user);
        if (Scent.marked(user, balloon.scent())) {
            Entity target = Scent.target(user, origin, Math.hypot(radius, depth), balloon.scent());
            return target != null && below(origin, target, radius, depth) && reachable(level, balloon, user, target) ? target : null;
        }
        AABB column = new AABB(origin, origin.add(0, -depth, 0)).inflate(radius, 0, radius);
        List<LivingEntity> foes = level.getEntitiesOfClass(LivingEntity.class, column,
                target -> below(origin, target, radius, depth) && Scent.isHostile(user, target, balloon.scent()));
        foes.sort(Comparator.comparingDouble(target -> target.distanceToSqr(origin)));
        for (LivingEntity foe : foes) {
            if (reachable(level, balloon, user, foe)) {
                return foe;
            }
        }
        return null;
    }

    private static boolean below(Vec3 origin, Entity target, double radius, double depth) {
        Vec3 delta = origin.subtract(target.position());
        return delta.y > 0 && delta.y <= depth
                && delta.horizontalDistanceSqr() <= radius * radius;
    }

    static boolean reachable(ServerLevel level, BalloonEntity balloon, LivingEntity user, Entity target) {
        Vec3 from = balloon.getBoundingBox().getCenter();
        Vec3 to = target.getBoundingBox().getCenter();
        if (unobstructed(level, balloon, from, to)) {
            return true;
        }
        if (balloon.form() != BalloonForm.PLATE || user instanceof Player player && !player.mayBuild()
                || user instanceof Mob mob && !EventHooks.canEntityGrief(level, mob)) {
            return false;
        }

        // Check the whole cut first. Glass in front of a solid wall must not be broken on every proximity check.
        AABB sweep = new AABB(from, to);
        BlockPos min = BlockPos.containing(sweep.minX, sweep.minY, sweep.minZ).below();
        BlockPos max = BlockPos.containing(sweep.maxX, sweep.maxY, sweep.maxZ);
        if (!FinishedChunks.areReadyForCollision(level, min, max)) {
            return false;
        }
        List<BlockPos> cut = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            BlockState state = level.getBlockState(pos);
            if (state.isAir() || state.getCollisionShape(level, pos).clip(from, to, pos) == null) {
                continue;
            }
            float hardness = state.getDestroySpeed(level, pos);
            // Breaking it asks its neighbours.
            if (hardness < 0 || hardness > 3 || state.hasBlockEntity() || !level.getWorldBorder().isWithinBounds(pos)
                    || !FinishedChunks.isReadyWithNeighbours(level, pos)
                    || !(state.is(Tags.Blocks.GLASS_BLOCKS) || state.is(Tags.Blocks.GLASS_PANES)
                    || state.is(BlockTags.WOODEN_DOORS)) || !JojoModUtil.canEntityDestroy(level, pos, state, user)) {
                return false;
            }
            if (state.hasProperty(DoorBlock.HALF)) {
                // breaking one half of a door takes the other along, so the other must be ours to break too
                BlockPos other = state.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER ? pos.above() : pos.below();
                BlockState otherState = level.getBlockState(other);
                if (otherState.is(state.getBlock()) && !JojoModUtil.canEntityDestroy(level, other, otherState, user)) {
                    return false;
                }
            }
            cut.add(pos.immutable());
        }
        for (BlockPos pos : cut) {
            if (level.isEmptyBlock(pos)) {
                continue;
            }
            if (!StandBlockBreaking.hit(level, pos, user)
                    || !level.destroyBlock(pos, JojoModUtil.dropBrokenBlock(user), user)) {
                return false;
            }
        }
        return unobstructed(level, balloon, from, to);
    }

    private static boolean unobstructed(ServerLevel level, BalloonEntity balloon, Vec3 from, Vec3 to) {
        AABB sweep = new AABB(from, to);
        return sweep.maxY >= level.getMinBuildHeight() && sweep.minY < level.getMaxBuildHeight()
                && FinishedChunks.areReady(level, BlockPos.containing(sweep.minX, sweep.minY, sweep.minZ),
                        BlockPos.containing(sweep.maxX, sweep.maxY, sweep.maxZ))
                && level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, balloon))
                        .getType() == HitResult.Type.MISS;
    }

    static void impact(BalloonEntity balloon, LivingEntity user, Entity target) {
        // The scented object itself is a valid decoy. It spends the balloon without destroying the stack.
        if (!(target instanceof LivingEntity victim)) {
            return;
        }
        switch (balloon.form()) {
            case DOG -> {
                if (hit(balloon, user, victim, 9.0F, true)) {
                    Vec3 point = balloon.getBoundingBox().getCenter();
                    ((ServerLevel) victim.level()).sendParticles(ModParticles.BLOOD.get(),
                            point.x, point.y, point.z, 8, 0.1, 0.1, 0.1, 0.08);
                    if (victim.isAlive()) victim.addEffect(new MobEffectInstance(ModStatusEffects.BLEEDING, 80), balloon);
                }
            }
            case SWAN -> {
                if (hit(balloon, user, victim, 9.0F, false) && victim.isAlive()) {
                    DamageUtil.knockback3d(victim, 0.45F, 0, balloon.getYRot());
                }
            }
            case PLATE, SPIKE -> {
                if (hit(balloon, user, victim, 14.0F, false) && victim.isAlive()) {
                    victim.addEffect(new MobEffectInstance(ModStatusEffects.STUN, 20), balloon);
                }
            }
            case CUSHION -> {}
        }
    }

    static void shards(ServerLevel level, BalloonEntity balloon, LivingEntity user) {
        Vec3 origin = balloon.getBoundingBox().getCenter();
        double radius = shardRadius(balloon);
        for (int i = 0; i < 16; i++) {
            double angle = i * Math.PI / 8;
            double x = Math.cos(angle), z = Math.sin(angle);
            level.sendParticles(ParticleTypes.CRIT, origin.x + radius * x, origin.y,
                    origin.z + radius * z, 0, x, 0.06, z, 0.08);
        }
        float damage = switch (balloon.form()) {
            case DOG -> 6.0F;
            case SWAN -> 8.0F;
            case SPIKE, PLATE -> 10.0F;
            case CUSHION -> 0.0F;
        };
        AABB range = new AABB(origin, origin).inflate(radius + 1.0E-7);
        for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, range)) {
            if (inShardReach(balloon, victim)) {
                hit(balloon, user, victim, damage, false);
            }
        }
    }

    static boolean inShardReach(BalloonEntity balloon, LivingEntity victim) {
        Vec3 origin = balloon.getBoundingBox().getCenter();
        AABB box = victim.getBoundingBox();
        if (!(balloon.level() instanceof ServerLevel level) || victim.level() != level
                || box.distanceToSqr(origin) > Mth.square(shardRadius(balloon))) {
            return false;
        }
        Vec3 contact = new Vec3(Mth.clamp(origin.x, box.minX, box.maxX), Mth.clamp(origin.y, box.minY, box.maxY),
                Mth.clamp(origin.z, box.minZ, box.maxZ));
        return unobstructed(level, balloon, origin, contact);
    }

    private static boolean hit(BalloonEntity balloon, LivingEntity user, LivingEntity victim, float base, boolean piercing) {
        if (!Scent.canHarm(user, victim)) {
            return false;
        }
        DamageSource source = DamageUtil.make(balloon.level(), ModDamageTypes.STAND_PROJECTILE, balloon, user);
        // Internal damage and falling metal do not push away from the distant user. Swans push along their flight.
        ((DamageSourceModified) source).jojo_ripples$modifyKnockback(0, 0);
        float amount = base * JojoModConfig.getCommonConfigInstance(false).standDamageMultiplier.get().floatValue();
        if (piercing) {
            amount = DamageUtil.addArmorPiercing(amount, 1.0F, victim, source);
        }
        return amount > 0 && DamageUtil.hurtThroughInvulTicks(victim, source, amount);
    }
}
