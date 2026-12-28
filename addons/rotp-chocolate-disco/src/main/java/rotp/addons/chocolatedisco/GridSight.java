package rotp.addons.chocolatedisco;

import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import rotp.core.init.ModStatusEffects;

record GridSight(@Nullable LivingEntity target, @Nullable Vec3 ground) {
    static final TagKey<EntityType<?>> OPTICAL_IMAGES = TagKey.create(Registries.ENTITY_TYPE,
            ResourceLocation.fromNamespaceAndPath(ChocolateDiscoAddon.MOD_ID, "optical_images"));

    static GridSight aim(LivingEntity user, int distance) {
        Vec3 from = user.getEyePosition();
        Vec3 look = user.getViewVector(1);
        Vec3 ray = look.scale(distance);
        Vec3 end = from.add(ray);
        BlockHitResult wall = user.level().clip(new ClipContext(from, end,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, user));
        boolean hit = wall.getType() != HitResult.Type.MISS;
        double limit = hit ? from.distanceToSqr(wall.getLocation()) : distance * distance;
        EntityHitResult entity = ProjectileUtil.getEntityHitResult(user, from, end,
                user.getBoundingBox().expandTowards(ray).inflate(1),
                e -> e instanceof LivingEntity living && e != user && e.isAlive() && e.isPickable()
                        && (!hidden(living) || illusion(living) != null), limit);
        LivingEntity seen = entity == null ? null : apparent(user, (LivingEntity) entity.getEntity(), distance);
        // The column is the block the look met. A nudge past the hit point crosses into the next column at an edge.
        return new GridSight(seen, hit ? Vec3.atCenterOf(wall.getBlockPos()) : null);
    }

    @Nullable
    static LivingEntity apparent(LivingEntity user, LivingEntity target, int distance) {
        if (!target.isAlive() || target.level() != user.level()) return null;
        LivingEntity seen = hidden(target) ? illusion(target) : target;
        return seen != null && seen.isAlive() && !hidden(seen) && user.distanceToSqr(seen) <= distance * distance
                && user.hasLineOfSight(seen) ? seen : null;
    }

    private static boolean hidden(LivingEntity target) {
        return target.isInvisible() || target.hasEffect(ModStatusEffects.FULL_INVISIBILITY);
    }

    @Nullable
    private static LivingEntity illusion(LivingEntity target) {
        if (!target.hasEffect(ModStatusEffects.FULL_INVISIBILITY)) return null;
        // Tagged images carry their source as a synced optional UUID. No fixed data slot or provider class.
        var owner = Optional.of(target.getUUID());
        return target.level().getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(32), image -> {
            if (!image.isAlive() || !image.getType().is(OPTICAL_IMAGES)) return false;
            var fields = image.getEntityData().getNonDefaultValues();
            return fields != null && fields.stream().anyMatch(field ->
                    field.serializer() == EntityDataSerializers.OPTIONAL_UUID && owner.equals(field.value()));
        }).stream().findFirst().orElse(null);
    }
}
