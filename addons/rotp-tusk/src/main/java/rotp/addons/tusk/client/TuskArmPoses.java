package rotp.addons.tusk.client;

import java.util.Map;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;

/**
 * 0.8.0's custom ArmPose values (AIM, AIR_SLASH, RIDER). NeoForge 21.1 adds enum values only through an enum
 * extension file, so a render sets the vanilla pose to EMPTY and records the Tusk pose here; the model post-setup
 * then rotates the arm. Recorded per render, cleared after it.
 */
public final class TuskArmPoses {
    @FunctionalInterface
    public interface Transform {
        void apply(HumanoidModel<?> model, ModelPart arm, LivingEntity entity, HumanoidArm side, float partial);
    }

    private record Recorded(@Nullable Transform right, @Nullable Transform left, float partial) {}

    private static final Map<LivingEntity, Recorded> RECORDED = new WeakHashMap<>();

    public static void record(LivingEntity entity, PlayerModel<?> model, @Nullable Transform right,
            @Nullable Transform left, float partial) {
        if (right != null) {
            model.rightArmPose = HumanoidModel.ArmPose.EMPTY;
        }
        if (left != null) {
            model.leftArmPose = HumanoidModel.ArmPose.EMPTY;
        }
        if (right != null || left != null) {
            RECORDED.put(entity, new Recorded(right, left, partial));
        } else {
            RECORDED.remove(entity);
        }
    }

    public static void clear(LivingEntity entity) {
        RECORDED.remove(entity);
    }

    /** The post-setup callback: applies the recorded poses to the arms and their sleeves. */
    public static void apply(LivingEntity entity, HumanoidModel<?> model) {
        Recorded recorded = RECORDED.get(entity);
        if (recorded == null) {
            return;
        }
        if (recorded.right() != null) {
            recorded.right().apply(model, model.rightArm, entity, HumanoidArm.RIGHT, recorded.partial());
        }
        if (recorded.left() != null) {
            recorded.left().apply(model, model.leftArm, entity, HumanoidArm.LEFT, recorded.partial());
        }
        if (model instanceof PlayerModel<?> player) {
            player.rightSleeve.copyFrom(player.rightArm);
            player.leftSleeve.copyFrom(player.leftArm);
        }
    }

    private TuskArmPoses() {}
}
