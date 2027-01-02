package rotp.addons.twoh.overwrite.conversion.abilities;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.EvokerFangs;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.EntityBasedExplosionDamageCalculator;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.InfestedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.event.EventHooks;
import rotp.addons.twoh.TwohRaycast;
import rotp.addons.twoh.overwrite.PositionRestrictions;
import rotp.addons.twoh.worldrules.TwohWorldRuleHooks;
import rotp.addons.twoh.worldrules.TwohWorldRules;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Denial;
import rotp.core.api.world.FinishedChunks;

final class MorphWorldAbilities {
    private static final double LANDING_EPSILON = 1.0E-5;
    private static final double FANG_SPACING = 1.25;
    private static final int RANDOM_TELEPORT_ATTEMPTS = 16;

    private MorphWorldAbilities() {}

    static boolean explode(MorphAbilityContext context, MorphAbilitySpec spec) {
        ServerPlayer player = context.player();
        ServerLevel level = context.level();
        boolean grief = spec.flag("grief", true);
        boolean fire = grief && spec.flag("fire", false);
        var calculator = new EntityBasedExplosionDamageCalculator(player) {
            @Override
            public boolean shouldBlockExplode(Explosion explosion, BlockGetter reader, BlockPos pos,
                    BlockState state, float power) {
                // Native explosions use the same position list for block damage and ignition.
                return explosion.interactsWithBlocks()
                        && !TwohWorldRuleHooks.deniesMobBlockChange(player, pos, Denial.BLOCK_BREAK)
                        && (!fire || !TwohWorldRuleHooks.deniesBlockChange(level, pos, Denial.BLOCK_PLACE, player))
                        && super.shouldBlockExplode(explosion, reader, pos, state, power);
            }

            @Override
            public boolean shouldDamageEntity(Explosion explosion, Entity target) {
                return target != player && (!(target instanceof LivingEntity living) || context.canAffect(living));
            }

            @Override
            public float getKnockbackMultiplier(Entity target) {
                return target == player || (target instanceof LivingEntity living && !context.canAffect(living))
                        ? 0.0F : super.getKnockbackMultiplier(target);
            }
        };
        if (!player.isSilent()) {
            level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CREEPER_PRIMED,
                    player.getSoundSource(), 1.0F, 0.5F);
        }
        context.after(spec.integer("fuse", 30), () -> {
            float radius = context.charged()
                    ? (float) spec.number("charged_radius", 6) : (float) spec.number("radius", 3);
            level.explode(player, level.damageSources().explosion(player, player), calculator, player.position(),
                    radius, fire, grief ? Level.ExplosionInteraction.MOB : Level.ExplosionInteraction.NONE);
        });
        return true;
    }

    static boolean teleport(MorphAbilityContext context, MorphAbilitySpec spec) {
        return switch (spec.text("mode", "look")) {
            case "look" -> teleportLook(context, spec.number("distance", 32));
            case "random" -> teleportRandom(context, spec.number("distance", 8));
            default -> false;
        };
    }

    private static boolean teleportLook(MorphAbilityContext context, double distance) {
        ServerPlayer player = context.player();
        ServerLevel level = context.level();
        if (player.isPassenger() || player.isVehicle()) {
            return false;
        }
        var hit = lookBlock(context, distance);
        if (hit.getType() != HitResult.Type.BLOCK) {
            return false;
        }
        Vec3 aim = hit.getDirection() == Direction.UP ? hit.getLocation()
                : Vec3.atBottomCenterOf(hit.getBlockPos().relative(hit.getDirection()));
        if (!PositionRestrictions.canTeleport(player, level.dimension(), aim)) {
            return false;
        }
        var event = EventHooks.onEnderTeleport(player, aim.x, aim.y, aim.z);
        if (event.isCanceled() || player.level() != level || player.isPassenger() || player.isVehicle()) {
            return false;
        }
        Vec3 origin = player.position();
        Vec3 landing = teleportLanding(level, player, event.getTarget(), distance);
        if (landing == null || !allowsLanding(level, player, origin, landing)) {
            return false;
        }
        finishTeleport(level, player, origin, landing);
        if (!player.isSilent()) {
            level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.ENDERMAN_TELEPORT,
                    player.getSoundSource(), 1.0F, 1.0F);
            level.playSound(null, landing.x, landing.y, landing.z, SoundEvents.ENDERMAN_TELEPORT,
                    player.getSoundSource(), 1.0F, 1.0F);
        }
        return true;
    }

    private static boolean teleportRandom(MorphAbilityContext context, double distance) {
        ServerPlayer player = context.player();
        ServerLevel level = context.level();
        if (distance <= 0 || player.isVehicle()
                || TwohWorldRules.denies(level, player.blockPosition(), Denial.TELEPORT, player, player, null)) {
            return false;
        }

        Vec3 origin = player.position();
        var random = player.getRandom();
        int verticalRange = Mth.ceil(Math.min(distance, level.getLogicalHeight()));
        int minY = level.getMinBuildHeight();
        int maxY = minY + level.getLogicalHeight() - 1;
        for (int i = 0; i < RANDOM_TELEPORT_ATTEMPTS; i++) {
            double x = origin.x + (random.nextDouble() - 0.5) * (2 * distance);
            double y = Mth.clamp(origin.y + random.nextInt(-verticalRange, verticalRange), minY, maxY);
            double z = origin.z + (random.nextDouble() - 0.5) * (2 * distance);
            var event = EventHooks.onChorusFruitTeleport(player, x, y, z);
            if (event.isCanceled() || player.level() != level || !player.isAlive() || player.isVehicle()) {
                return false;
            }

            Vec3 landing = teleportLanding(level, player, event.getTarget(), distance);
            if (landing == null || !allowsLanding(level, player, origin, landing)) {
                continue;
            }
            if (player.isPassenger()) {
                player.stopRiding();
                if (player.isPassenger()) {
                    return false;
                }
            }
            finishTeleport(level, player, origin, landing);
            level.playSound(null, landing.x, landing.y, landing.z, SoundEvents.CHORUS_FRUIT_TELEPORT,
                    player.getSoundSource(), 1.0F, 1.0F);
            player.resetFallDistance();
            return true;
        }
        return false;
    }

    private static boolean allowsLanding(ServerLevel level, ServerPlayer player, Vec3 origin, Vec3 landing) {
        return landing.distanceToSqr(origin) > LANDING_EPSILON * LANDING_EPSILON
                && PositionRestrictions.canTeleport(player, level.dimension(), landing)
                && !TwohWorldRules.denies(level, BlockPos.containing(landing), Denial.TELEPORT, player, player, null);
    }

    private static void finishTeleport(ServerLevel level, ServerPlayer player, Vec3 origin, Vec3 landing) {
        player.teleportTo(landing.x, landing.y, landing.z);
        level.broadcastEntityEvent(player, (byte) 46);
        level.gameEvent(GameEvent.TELEPORT, origin, GameEvent.Context.of(player));
    }

    @Nullable
    private static Vec3 teleportLanding(ServerLevel level, ServerPlayer player, Vec3 point, double distance) {
        if (!Double.isFinite(point.x) || !Double.isFinite(point.y) || !Double.isFinite(point.z)
                || !level.getWorldBorder().isWithinBounds(point.x, point.z)) {
            return null;
        }
        var ground = BlockPos.containing(point.x, point.y - LANDING_EPSILON, point.z).mutable();
        if (!level.isInWorldBounds(ground) || !loaded(level, ground)) {
            return null;
        }
        int minY = Mth.floor(Math.max(level.getMinBuildHeight(), player.getY() - distance - 1));
        CollisionContext collision = CollisionContext.of(player);
        BlockGetter blocks = TwohRaycast.loadedBlocks(level);
        for (; ground.getY() >= minY; ground.move(Direction.DOWN)) {
            BlockState state = blocks.getBlockState(ground);
            if (dangerous(state)) {
                return null;
            }
            var shape = state.getCollisionShape(blocks, ground, collision);
            if (!shape.isEmpty()) {
                double top = ground.getY() + shape.max(Direction.Axis.Y);
                Vec3 landing = new Vec3(point.x, top, point.z);
                if (top > point.y + LANDING_EPSILON || landing.distanceToSqr(player.position()) > distance * distance) {
                    return null;
                }
                return canStandAt(level, player, landing) ? landing : null;
            }
        }
        return null;
    }

    private static boolean canStandAt(ServerLevel level, ServerPlayer player, Vec3 landing) {
        AABB box = player.getBoundingBox().move(landing.subtract(player.position()));
        BlockPos min = BlockPos.containing(box.minX, box.minY, box.minZ);
        BlockPos max = BlockPos.containing(box.maxX - LANDING_EPSILON, box.maxY - LANDING_EPSILON,
                box.maxZ - LANDING_EPSILON);
        if (box.maxY > level.getMaxBuildHeight() || !level.getWorldBorder().isWithinBounds(box)
                || !FinishedChunks.areReadyForCollision(level, min, max) || !level.noCollision(player, box)
                || level.noBlockCollision(player, box.move(0, -LANDING_EPSILON, 0))) {
            return false;
        }
        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            if (dangerous(level.getBlockState(pos))) {
                return false;
            }
        }
        return true;
    }

    private static boolean dangerous(BlockState state) {
        return !state.getFluidState().isEmpty() || EntityType.PLAYER.isBlockDangerous(state);
    }

    static boolean callFriends(MorphAbilityContext context, MorphAbilitySpec spec) {
        ServerPlayer player = context.player();
        ServerLevel level = context.level();
        double radius = spec.number("radius", 5);
        if (radius <= 0 || !EventHooks.canEntityGrief(level, player)) {
            return false;
        }

        BlockPos origin = player.blockPosition();
        int extent = Mth.ceil(radius);
        boolean wokeFriends = false;
        for (BlockPos candidate : BlockPos.betweenClosed(origin.offset(-extent, -extent, -extent),
                origin.offset(extent, extent, extent))) {
            if (origin.distSqr(candidate) > radius * radius || !level.isInWorldBounds(candidate)
                    || !level.getWorldBorder().isWithinBounds(candidate) || !loaded(level, candidate)) {
                continue;
            }
            BlockState state = level.getBlockState(candidate);
            if (state.getBlock() instanceof InfestedBlock
                    && FinishedChunks.areReady(level, candidate.offset(-1, 0, -1), candidate.offset(1, 0, 1))
                    && EventHooks.onEntityDestroyBlock(player, candidate, state)) {
                wokeFriends |= level.destroyBlock(candidate, true, player);
            }
        }
        return wokeFriends;
    }

    static boolean summonFangs(MorphAbilityContext context, MorphAbilitySpec spec) {
        ServerPlayer player = context.player();
        Vec3 direction = context.direction();
        float heading = (float) Mth.atan2(direction.z, direction.x);
        int warmup = spec.integer("warmup", 0);
        if (player.isShiftKeyDown() && spec.flag("circle", true)) {
            boolean inner = fangRing(context, heading, 5, 1.5, warmup);
            boolean outer = fangRing(context, heading + (float) (Math.PI * 2.0 / 5.0), 8, 2.5, warmup + 3);
            return inner || outer;
        }

        int count = spec.integer("line_count", 16);
        double range = FANG_SPACING * count;
        var target = context.attackTarget(range, false);
        double targetY = player.getY();
        if (target != null) {
            targetY = target.contact().getY();
        } else {
            var hit = lookBlock(context, range);
            if (hit.getType() == HitResult.Type.BLOCK) {
                targetY = hit.getLocation().y;
            }
        }
        double minY = Math.min(player.getY(), targetY);
        double maxY = Math.max(player.getY(), targetY) + 1.0;
        boolean spawned = false;
        for (int i = 0; i < count; i++) {
            spawned |= fang(context, heading, FANG_SPACING * (i + 1), minY, maxY, warmup + i, true);
        }
        return spawned;
    }

    private static boolean fangRing(MorphAbilityContext context, float heading, int count, double radius, int warmup) {
        double y = context.player().getY();
        boolean spawned = false;
        for (int i = 0; i < count; i++) {
            float angle = heading + (float) (i * Math.PI * 2.0 / count);
            spawned |= fang(context, angle, radius, y, y + 1.0, warmup, false);
        }
        return spawned;
    }

    private static boolean fang(MorphAbilityContext context, float angle, double distance,
            double minY, double maxY, int warmup, boolean line) {
        ServerPlayer player = context.player();
        ServerLevel level = context.level();
        double x = player.getX() + Mth.cos(angle) * distance;
        double z = player.getZ() + Mth.sin(angle) * distance;
        var pos = BlockPos.containing(x, Math.min(maxY, level.getMaxBuildHeight() - 1), z).mutable();
        if (!level.getWorldBorder().isWithinBounds(x, z) || !loaded(level, pos)) {
            return false;
        }
        int lowest = Math.max(level.getMinBuildHeight() + 1, Mth.floor(minY) - 1);
        BlockGetter blocks = TwohRaycast.loadedBlocks(level);
        for (; pos.getY() >= lowest; pos.move(Direction.DOWN)) {
            BlockPos below = pos.below();
            if (blocks.getBlockState(below).isFaceSturdy(blocks, below, Direction.UP)) {
                var shape = blocks.getBlockState(pos).getCollisionShape(blocks, pos);
                double y = pos.getY() + (shape.isEmpty() ? 0.0 : shape.max(Direction.Axis.Y));
                var fangs = new EvokerFangs(level, x, y, z, angle, warmup, player);
                if (line) MorphPartImpacts.mark(fangs);
                if (level.addFreshEntity(fangs)) {
                    level.gameEvent(GameEvent.ENTITY_PLACE, new Vec3(x, y, z), GameEvent.Context.of(player));
                    return true;
                }
                return false;
            }
        }
        return false;
    }

    private static BlockHitResult lookBlock(MorphAbilityContext context, double distance) {
        ServerPlayer player = context.player();
        ServerLevel level = context.level();
        Vec3 from = player.getEyePosition();
        Vec3 to = from.add(context.direction().scale(distance));
        ClipContext ray = new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player);
        Direction backwards = Direction.getNearest(from.x - to.x, from.y - to.y, from.z - to.z);
        BlockGetter blocks = TwohRaycast.loadedBlocks(level);
        return BlockGetter.traverseBlocks(from, to, ray, (clip, pos) -> {
            if (!loaded(level, pos)) {
                return BlockHitResult.miss(to, backwards, pos.immutable());
            }
            BlockState state = blocks.getBlockState(pos);
            return blocks.clipWithInteractionOverride(from, to, pos, clip.getBlockShape(state, blocks, pos), state);
        }, clip -> BlockHitResult.miss(to, backwards, BlockPos.containing(to)));
    }

    private static boolean loaded(ServerLevel level, BlockPos pos) {
        return level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null;
    }
}
