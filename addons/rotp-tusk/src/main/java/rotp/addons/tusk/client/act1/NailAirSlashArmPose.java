package rotp.addons.tusk.client.act1;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.state.TuskState;

public final class NailAirSlashArmPose {
    private NailAirSlashArmPose() {}

    public static float throwProgress(int ticks, float partial) {
        float p = Mth.clamp((10 - ticks + partial) / 5.0F, 0.0F, 1.0F);
        return 1.0F - (1.0F - p) * (1.0F - p) * (1.0F - p);
    }

    public static void first(ModelPart transform, ModelPart form, ModelPart arm, boolean right, boolean charge,
            int throwTicks, float partial) {
        transform.z -= 2.0F;
        if (charge || throwTicks > 0) {
            float p = charge ? 0.0F : throwProgress(throwTicks, partial);
            transform.y += Mth.lerp(p, 1.5F, -1.5F);
        }
    }

    public static void third(ModelPart part, ModelPart head, LivingEntity player, HumanoidArm arm, float partial) {
        float side = arm == HumanoidArm.RIGHT ? 1.0F : -1.0F;
        TuskState state = TuskAddon.state(player);
        boolean charged = NailAirSlashEffects.charged(player);
        if (state != null && (charged || state.airThrowTicks() > 0)) {
            float p = charged ? 0.0F : throwProgress(state.airThrowTicks(), partial);
            part.xRot = Mth.lerp(p, -0.3F, -2.5F) + head.xRot * 0.35F;
            part.yRot = head.yRot + side * Mth.lerp(p, 0.3F, -0.25F);
            part.zRot = side * Mth.lerp(p, -0.9F, -0.85F);
        } else {
            part.xRot = -1.35F + head.xRot * 0.5F;
            part.yRot = head.yRot - side * 0.08F;
            part.zRot = side * 0.12F;
        }
    }
}
