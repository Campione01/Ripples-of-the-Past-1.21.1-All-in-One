package rotp.addons.sbrextras.guns;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.Vec3;
import rotp.core.api.entity.TargetContacts;
import rotp.core.customobjects.entity_projectile.TommyGunBulletEntity;

final class GunShot {
    private GunShot() {}

    static void fire(Player player, ItemStack stack, GunKind kind, GunKind.Shot mode) {
        var level = player.level();
        boolean off = player.getOffhandItem() == stack;
        InteractionHand hand = off ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        Vec3 crosshair = crosshair(player);
        Entity target = mode == GunKind.ASSISTED ? deadeye(player) : null;
        // The muzzle is checked against what the shot is fired at, so an assisted target is chosen first.
        Vec3 origin = origin(player, kind, off, target != null ? center(target) : crosshair);
        for (int i = 0; i < mode.count(); i++) {
            var bullet = new TommyGunBulletEntity(player, level);
            // The core bullet has base damage 2 and already handles through-invulnerability hits.
            bullet.setDamageFactor(mode.damage() / 2.0F);
            Vec3 from = origin.subtract(0, bullet.getBbHeight() / 2, 0);
            Vec3 to = crosshair;
            float speed = 2;
            if (target != null) {
                speed = 4;
                Vec3 center = center(target);
                to = center.add(TargetContacts.owner(target).getDeltaMovement().scale(from.distanceTo(center) / speed));
            }
            Vec3 direction = to.subtract(from);
            bullet.shoot(direction.x, direction.y, direction.z, speed, mode.spread());
            bullet.setPos(from);
            GunAbilityHooks.launch(player, hand, stack, bullet);
        }
        if (kind == GunKind.SHOTGUN && GunEnchantments.has(stack, level, GunEnchantments.KICKBACK)) {
            player.push(player.getLookAngle().scale(-1.1).add(0, .25, 0));
            player.hurtMarked = true;
        }
    }

    private static Vec3 center(Entity entity) {
        return entity.position().add(0, entity.getBbHeight() * .6, 0);
    }

    private static Entity deadeye(Player player) {
        Vec3 eyes = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        Entity best = null;
        double score = .906;
        for (var contact : TargetContacts.candidates(player.level(), player, player.getBoundingBox().inflate(18), null)) {
            if (!(TargetContacts.owner(contact) instanceof LivingEntity entity)
                    || (contact != entity || entity.isMultipartEntity()) && !contact.isPickable()
                    || !entity.isAlive() || entity.isSpectator() || player.isAlliedTo(entity)
                    || !(entity instanceof Mob || entity instanceof Player)
                    || entity instanceof OwnableEntity pet && pet.getOwner() == player) {
                continue;
            }
            Vec3 offset = center(contact).subtract(eyes);
            double dot = offset.normalize().dot(look);
            if (offset.lengthSqr() <= 18 * 18 && dot > score && player.hasLineOfSight(contact)) {
                best = contact;
                score = dot;
            }
        }
        return best;
    }

    private static Vec3 origin(Player player, GunKind kind, boolean off, Vec3 aim) {
        Vec3 eye = player.getEyePosition();
        boolean aimed = player.isUsingItem() && player.getUseItem() == (off ? player.getOffhandItem() : player.getMainHandItem())
                && !GunItem.dual(player);
        Vec3 offset = switch (kind) {
            case REVOLVER -> aimed ? new Vec3(0, -.11, 1.11) : new Vec3(.24, -.25, 1.42);
            case SHOTGUN -> aimed ? new Vec3(0, -.11, 1.77) : new Vec3(.12, -.42, 2.05);
            case WINCHESTER -> aimed ? new Vec3(0, -.04, 1.9) : new Vec3(.12, -.22, 2.22);
        };
        Vec3 right = Vec3.directionFromRotation(0, player.getYRot() + 90);
        Vec3 forward = player.getLookAngle();
        double side = (player.getMainArm() == HumanoidArm.LEFT) != off ? -offset.x : offset.x;
        Vec3 delta = right.scale(side).add(right.cross(forward).scale(offset.y)).add(forward.scale(offset.z))
                .scale(player.getScale());
        // A muzzle at or past the aim point would fire backwards. Keep half a block in front of it.
        return delta.length() + .5 < eye.distanceTo(aim) ? eye.add(delta) : eye;
    }

    private static Vec3 crosshair(Player player) {
        Vec3 start = player.getEyePosition();
        Vec3 end = start.add(player.getLookAngle().scale(64));
        Vec3 block = player.level().clip(new ClipContext(start, end, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, player)).getLocation();
        var hit = ProjectileUtil.getEntityHitResult(player, start, block,
                player.getBoundingBox().expandTowards(block.subtract(start)).inflate(1),
                e -> e.isPickable() && !e.isSpectator() && !(e instanceof TommyGunBulletEntity),
                start.distanceToSqr(block));
        return hit == null ? block : hit.getLocation();
    }
}
