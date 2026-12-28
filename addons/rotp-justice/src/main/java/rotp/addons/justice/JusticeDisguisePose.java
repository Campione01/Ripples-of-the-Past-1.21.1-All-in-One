package rotp.addons.justice;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

/** Partial-tick inputs shared by both disguise models. */
public final class JusticeDisguisePose {
    private JusticeDisguisePose() {}

    public static float bodyYaw(LivingEntity entity, float partialTick) {
        return Mth.rotLerp(partialTick, entity.yBodyRotO, entity.yBodyRot);
    }

    public static float headYaw(LivingEntity entity, float partialTick) {
        float head = Mth.rotLerp(partialTick, entity.yHeadRotO, entity.yHeadRot);
        return Mth.wrapDegrees(head - bodyYaw(entity, partialTick));
    }

    public static float pitch(LivingEntity entity, float partialTick) {
        return Mth.lerp(partialTick, entity.xRotO, entity.getXRot());
    }

    public static float limbPosition(LivingEntity entity, float partialTick) {
        return entity.walkAnimation.position(partialTick);
    }

    public static float limbSpeed(LivingEntity entity, float partialTick) {
        return Math.min(1.0F, entity.walkAnimation.speed(partialTick));
    }
}
