package rotp.addons.d4c.item;

import java.util.Set;

import rotp.addons.d4c.D4CCorpseRegistry;
import rotp.addons.d4c.mixin.ItemEntityAgeAccess;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

/** Ground-item behavior shared by the parts, eye bundle and complete corpse. */
public abstract class SaintCorpseItem extends Item {
    protected SaintCorpseItem(Properties properties) {
        super(properties.fireResistant());
    }

    @Override
    public boolean canBeHurtBy(ItemStack stack, DamageSource source) {
        // This hook receives no level (environmental damage has no source entity).
        return !D4CCorpseRegistry.enforced(ServerLifecycleHooks.getCurrentServer())
                && super.canBeHurtBy(stack, source);
    }

    @Override
    public boolean onEntityItemUpdate(ItemStack stack, ItemEntity entity) {
        if (!(entity.level() instanceof ServerLevel level) || !D4CCorpseRegistry.enforced(level.getServer())) {
            return false;
        }

        // Keep the vanilla, NBT-safe clock just below expiry. This also works for
        // existing drops and lets them age normally as soon as uniqueness is disabled.
        if (entity.getAge() >= entity.lifespan - 1) {
            ((ItemEntityAgeAccess) entity).d4c$setAge(entity.lifespan - 2);
        }
        if (entity.getY() >= level.getMinBuildHeight()) {
            return false;
        }

        entity.setDeltaMovement(Vec3.ZERO);
        double x = entity.getX();
        double z = entity.getZ();
        int blockX = entity.getBlockX();
        int blockZ = entity.getBlockZ();
        var pos = new BlockPos.MutableBlockPos();
        var context = CollisionContext.of(entity);
        for (int y = level.getMaxBuildHeight() - 1; y >= level.getMinBuildHeight(); y--) {
            pos.set(blockX, y, blockZ);
            double top = level.getBlockState(pos).getCollisionShape(level, pos, context)
                    .max(Direction.Axis.Y, z - blockZ, x - blockX);
            if (Double.isFinite(top)) {
                double landingY = y + top + 0.01D;
                if (!level.getBlockCollisions(entity, entity.getBoundingBox()
                        .move(0.0D, landingY - entity.getY(), 0.0D)).iterator().hasNext()) {
                    entity.teleportTo(x, landingY, z);
                    return false;
                }
            }
        }

        ServerLevel overworld = level.getServer().overworld();
        Vec3 spawn = Vec3.atBottomCenterOf(overworld.getSharedSpawnPos());
        return entity.teleportTo(overworld, spawn.x, spawn.y, spawn.z, Set.of(),
                entity.getYRot(), entity.getXRot()) && level != overworld;
    }
}
