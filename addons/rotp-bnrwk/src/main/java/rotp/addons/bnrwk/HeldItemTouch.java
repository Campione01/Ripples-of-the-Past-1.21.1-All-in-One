package rotp.addons.bnrwk;

import javax.annotation.Nullable;

import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Server-side grip positions, in blocks, independent of the client's held-item renderer. */
final class HeldItemTouch {
    private HeldItemTouch() {}

    static Vec3 grip(LivingEntity target, InteractionHand hand) {
        boolean right = (target.getMainArm() == HumanoidArm.RIGHT) == (hand == InteractionHand.MAIN_HAND);
        float yaw = target.yBodyRot * Mth.DEG_TO_RAD;
        Vec3 forward = new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw));
        Vec3 side = new Vec3(-forward.z, 0, forward.x).scale(right ? 1 : -1);
        double scale = target.getScale();
        double shoulder = target.getEyeHeight() - 0.245 * scale;
        double reach = 0.24;
        double down = 0.535;
        double lateral = 0.33;
        if (target.isSwimming() || target.isFallFlying()) {
            shoulder = target.getBbHeight() * 0.5;
            reach = 0.72;
            down = 0;
        } else if (target.isUsingItem() && target.getUsedItemHand() == hand) {
            switch (target.getUseItem().getUseAnimation()) {
                case EAT, DRINK -> { lateral = 0.14; reach = 0.29; down = -0.10; }
                case BLOCK -> { lateral = 0.20; reach = 0.45; down = 0.10; }
                case BOW, CROSSBOW, SPYGLASS -> {
                    return target.getEyePosition().add(target.getViewVector(1).scale(0.56 * scale))
                            .add(side.scale(0.10 * scale));
                }
                case SPEAR -> { reach = -0.19; down = -0.31; }
                default -> { reach = 0.37; down = 0.40; }
            }
        } else if (target instanceof Zombie zombie) {
            reach = 0.62;
            down = zombie.isAggressive() ? -0.04 : 0.18;
        } else if (target.swinging && target.swingingArm == hand) {
            double swing = Math.sin(Math.PI * target.getAttackAnim(1));
            reach += 0.39 * swing;
            down -= 0.58 * swing;
        } else if (target.isCrouching()) {
            reach += 0.12;
            down -= 0.08;
        }
        return target.position().add(0, shoulder - down * scale, 0)
                .add(forward.scale(reach * scale)).add(side.scale(lateral * scale));
    }

    /** The body and the first blocking surface hide grips on the far side. */
    @Nullable
    static BombUtil.Touch clip(LivingEntity target, Vec3 start, Vec3 end) {
        Vec3 visibleEnd = target.getBoundingBox().clip(start, end).orElse(end);
        double radius = 0.15 * target.getScale();
        BombUtil.Touch nearest = null;
        for (InteractionHand hand : InteractionHand.values()) {
            if (target.getItemInHand(hand).isEmpty()) continue;
            Vec3 center = grip(target, hand);
            AABB box = new AABB(center, center).inflate(radius);
            Vec3 hit = box.contains(start) ? start : box.clip(start, visibleEnd).orElse(null);
            if (hit != null) {
                nearest = new BombUtil.Touch(hit, BombUtil.faceFromEntityHit(target, hit), target, hand);
                visibleEnd = hit;
            }
        }
        return nearest;
    }
}
