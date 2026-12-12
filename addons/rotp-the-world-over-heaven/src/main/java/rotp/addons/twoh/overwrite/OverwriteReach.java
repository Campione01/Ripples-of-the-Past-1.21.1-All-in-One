package rotp.addons.twoh.overwrite;

import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohRaycast;
import rotp.addons.twoh.net.OverwriteWire.CrosshairKind;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** Shared geometry for the overwrite hint and the server's object target lock. */
public final class OverwriteReach {
    private static final double RAY_LENGTH = 32.0;
    private static final double ENTITY_TIE = 0.001;
    private static final float ENTITY_INFLATION = 0.25F;
    private static final TagKey<EntityType<?>> OBJECTS =
            TagKey.create(Registries.ENTITY_TYPE, TheWorldOverHeavenAddon.id("overwrite/objects"));
    private static final TagKey<EntityType<?>> IMMUNE =
            TagKey.create(Registries.ENTITY_TYPE, TheWorldOverHeavenAddon.id("overwrite/immune"));
    private static final ResourceLocation BLACK_HOLE = TheWorldOverHeavenAddon.id("black_hole");

    private OverwriteReach() {}

    public record Target(CrosshairKind kind, ResourceLocation type, @Nullable BlockPos position,
            @Nullable Direction face, @Nullable UUID entity, Vec3 hit, double distance) {}

    /** Includes hits past the reach limit so the preview can show their distance. */
    public static @Nullable Target pick(Level level, Entity caster, @Nullable StandEntity stand, float partialTick) {
        return pick(level, caster, stand, partialTick, false);
    }

    /** A fist meets the nearest body or object on the same ray. */
    public static @Nullable Target contact(Level level, Entity caster, StandEntity stand) {
        return pick(level, caster, stand, 1, true);
    }

    private static @Nullable Target pick(Level level, Entity caster, @Nullable StandEntity stand, float partialTick,
            boolean contact) {
        if (stand == null || stand.isRemoved() || stand.level() != level) {
            return null;
        }
        Entity eye = stand.isManuallyControlled() ? stand : caster;
        Vec3 from = eye.getEyePosition(partialTick);
        Vec3 to = from.add(eye.getViewVector(partialTick).normalize().scale(RAY_LENGTH));
        var terrain = TwohRaycast.loadedBlocks(level);
        var hit = terrain.clip(new ClipContext(from, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.ANY, eye));
        boolean terrainHit = hit.getType() == HitResult.Type.BLOCK;
        var entityHit = TwohRaycast.clipEntities(level, eye, from, to,
                candidate -> candidate != stand && rayCandidate(candidate, caster, contact), contact ? 0 : ENTITY_INFLATION);
        AABB reach = stand.getBoundingBox();
        if (entityHit != null && (!terrainHit
                || from.distanceTo(entityHit.getLocation()) <= from.distanceTo(hit.getLocation()) + ENTITY_TIE)) {
            Entity target = entityHit.getEntity();
            if (!contact && !isObject(target)) {
                return null;
            }
            Vec3 point = entityHit.getLocation();
            return new Target(CrosshairKind.ENTITY, BuiltInRegistries.ENTITY_TYPE.getKey(target.getType()),
                    null, null, target.getUUID(), point, distance(reach, point));
        }
        if (!terrainHit) {
            return null;
        }

        // Both fluid and outline hits are represented by BlockHitResult.
        var outline = terrain.clip(new ClipContext(from, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, eye));
        boolean fluid = outline.getType() != HitResult.Type.BLOCK
                || from.distanceToSqr(hit.getLocation()) < from.distanceToSqr(outline.getLocation());
        BlockPos position = hit.getBlockPos();
        ResourceLocation id = fluid ? BuiltInRegistries.FLUID.getKey(terrain.getFluidState(position).getType())
                : BuiltInRegistries.BLOCK.getKey(terrain.getBlockState(position).getBlock());
        return new Target(fluid ? CrosshairKind.FLUID : CrosshairKind.BLOCK, id, position, hit.getDirection(),
                null, hit.getLocation(), distance(reach, hit.getLocation()));
    }

    private static boolean rayCandidate(Entity target, Entity caster, boolean contact) {
        return target != caster && (contact ? target.isAlive() : !(target instanceof StandEntity)) && !target.isSpectator()
                && !target.getType().is(IMMUNE) && !BLACK_HOLE.equals(BuiltInRegistries.ENTITY_TYPE.getKey(target.getType()));
    }

    private static boolean isObject(Entity target) {
        return !(target instanceof LivingEntity) || target.getType().is(OBJECTS);
    }

    public static double distance(AABB box, Vec3 point) {
        return distance(box, new AABB(point, point));
    }

    public static double distance(AABB first, AABB second) {
        double x = gap(first.minX, first.maxX, second.minX, second.maxX);
        double y = gap(first.minY, first.maxY, second.minY, second.maxY);
        double z = gap(first.minZ, first.maxZ, second.minZ, second.maxZ);
        return Math.sqrt(x * x + y * y + z * z);
    }

    private static double gap(double firstMin, double firstMax, double secondMin, double secondMax) {
        return Math.max(0, Math.max(firstMin - secondMax, secondMin - firstMax));
    }
}
