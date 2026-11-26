package rotp.core.impl.stands.goldexperience.returneffect;

import javax.annotation.Nullable;

import net.minecraft.core.Direction;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ThrownEnderpearl;
import net.minecraft.world.entity.projectile.windcharge.WindCharge;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;

final class ProjectileReturn {
    private ProjectileReturn() {}

    @Nullable
    static ItemStack launch(ReturnContext context, ItemStack stack) {
        if (context.target() == null && !breaksInPlace(stack)) {
            return null;
        }
        Vec3 aim = context.target() != null ? context.aim() : Vec3.ZERO;
        Projectile projectile = create(context, stack, aim);
        if (projectile == null) {
            return null;
        }
        if (context.creator() != null) {
            projectile.setOwner(context.creator());
        } else {
            projectile.ownerUUID = null;
            projectile.cachedOwner = null;
        }
        if (context.target() == null) {
            return impactAtOrigin(context, projectile) ? ItemStack.EMPTY : null;
        }
        if (projectile instanceof AbstractArrow arrow && stack.getItem() instanceof ArrowItem) {
            arrow.setCritArrow(true);
            arrow.shoot(aim.x, aim.y, aim.z, 3.0F, 1.0F);
        } else if (projectile instanceof WindCharge) {
            projectile.shoot(aim.x, aim.y, aim.z, 1.5F, 0.0F);
        } else if (stack.getItem() instanceof ProjectileItem item) {
            var config = item.createDispenseConfig();
            float speed = stack.getItem() instanceof TridentItem ? 2.5F : config.power();
            Vec3 initialMotion = projectile.getDeltaMovement();
            item.shoot(projectile, aim.x, aim.y, aim.z, speed, 0.0F);
            if (projectile.getDeltaMovement().equals(initialMotion)) {
                double initialSpeed = initialMotion.length();
                projectile.shoot(aim.x, aim.y, aim.z, initialSpeed > 0.0D ? (float) initialSpeed : speed, 0.0F);
            }
        } else {
            projectile.shoot(aim.x, aim.y, aim.z, 1.5F, 1.0F);
        }
        return context.level().addFreshEntity(projectile) ? ItemStack.EMPTY : null;
    }

    @Nullable
    private static Projectile create(ReturnContext context, ItemStack stack, Vec3 aim) {
        Vec3 pos = context.origin();
        if (stack.is(Items.ENDER_PEARL)) {
            ThrownEnderpearl pearl = new ThrownEnderpearl(EntityType.ENDER_PEARL, context.level());
            pearl.setPos(pos);
            pearl.setItem(stack);
            return pearl;
        }
        if (stack.getItem() instanceof ArrowItem item && context.creator() != null) {
            AbstractArrow arrow = item.createArrow(context.level(), stack, context.creator(), null);
            arrow.setPos(pos);
            arrow.pickup = AbstractArrow.Pickup.ALLOWED;
            return arrow;
        }
        if (stack.getItem() instanceof ProjectileItem item) {
            Direction facing = context.target() != null ? Direction.getNearest(aim.x, aim.y, aim.z)
                    : context.lifeform().getDirection();
            return item.asProjectile(context.level(), pos, stack, facing);
        }
        return null;
    }

    static boolean impactAtOrigin(ReturnContext context, Projectile projectile) {
        BlockHitResult hit = new BlockHitResult(context.origin(), Direction.UP, context.pos().below(), false);
        if (EventHooks.onProjectileImpact(projectile, hit)) {
            return false;
        }
        projectile.hitTargetOrDeflectSelf(hit);
        return true;
    }

    private static boolean breaksInPlace(ItemStack stack) {
        return stack.is(Items.EGG) || stack.is(Items.SNOWBALL) || stack.is(Items.EXPERIENCE_BOTTLE)
                || stack.is(Items.WIND_CHARGE);
    }
}
