package rotp.addons.tusk.client.execution;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import javax.annotation.Nullable;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import rotp.addons.tusk.client.fx.PixelFx;
import rotp.addons.tusk.client.fx.TuskRenderTypes;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.addons.tusk.util.ExecutionPlayerPose;
import rotp.addons.tusk.util.ExecutionShot;
import rotp.addons.tusk.util.MountedExecutionAnimation;

/** The execution's hooks into effects drawn by other classes (0.8.0 GoldenSpinEffects, TuskNailLayer, spin). */
public final class ExecutionVisuals {
    private static final String[] RING_LIMBS = {"torso", "leftArm", "leftArmLower", "rightArm", "leftLeg",
            "leftLegLower", "rightLeg", "rightLegLower"};
    private static final Vector3f ORIGIN = new Vector3f();
    private static final Vector3f X = new Vector3f(1.0F, 0.0F, 0.0F);
    private static final Vector3f Z = new Vector3f(0.0F, 0.0F, 1.0F);

    public record AuraAnchor(Vec3 position, float yaw, float age) {}

    private ExecutionVisuals() {}

    /** The executioner's golden aura follows his body as it flips up off the horse. */
    @Nullable
    public static AuraAnchor auraAnchor(Player player, float partial) {
        TuskEntity stand = MountedExecutionClient.stand(player);
        if (stand == null) {
            return null;
        }
        float age = stand.getExecutionTicks(partial);
        float yaw = stand.getExecutionFacing(partial);
        return new AuraAnchor(player.getPosition(partial).add(ExecutionShot.bodyCenterOffset(yaw, age)), yaw, age);
    }

    /**
     * 0.8.0 GoldenSpinEffects.poseRings: while the executioner hangs in the air, spinning gold rings run round his
     * torso and limbs, each tilting on its own; four arcs a ring, on a pixel grid.
     *
     * @param glow the caller's {@link TuskRenderTypes#glow()}, whose batch the caller ends
     */
    public static boolean poseRings(PoseStack stack, MultiBufferSource buffers, RenderType glow, Vec3 at, float yaw,
            float age, float time, int seed) {
        if (age < 16.0F || age >= MountedExecutionAnimation.READY) {
            return false;
        }
        float alpha = Math.min(1.0F, (age - 16.0F) / 2.0F) * (1.0F - MountedExecutionAnimation.ready(age));
        VertexConsumer out = buffers.getBuffer(glow);
        stack.pushPose();
        stack.translate(at.x, at.y, at.z);
        stack.mulPose(ExecutionShot.playerRoot(yaw, age));
        for (String name : RING_LIMBS) {
            ExecutionPlayerPose.Exact limb = ExecutionPlayerPose.exact(name, age);
            stack.pushPose();
            Vector3f p = limb.position();
            stack.translate(p.x / 16.0F, p.y / 16.0F, p.z / 16.0F);
            stack.mulPose(limb.rotation());
            boolean torso = name.equals("torso");
            int count = torso ? 3 : 2;
            float radius = torso ? 0.34F : name.contains("Leg") ? 0.21F : 0.2F;
            float cell = PixelFx.gridFor(radius + 0.035F);
            for (int ring = 0; ring < count; ring++) {
                float y = torso ? (-2.0F - ring * 4) / 16.0F : (1.5F + ring * 3) / 16.0F;
                stack.pushPose();
                stack.translate(0.0F, y, 0.0F);
                stack.mulPose(tilt(seed + name.hashCode() + ring * 131, time));
                float spin = time * 0.95F + ring * 0.7F;
                for (int arc = 0; arc < 4; arc++) {
                    float start = spin + arc * (float) (Math.PI / 2.0);
                    float length = (float) (Math.PI * 0.4);
                    PixelFx.arc(stack.last().pose(), out, ORIGIN, X, Z, radius, cell, start, length, cell,
                            PixelFx.color(0xFFBE37, 145.0F / 255.0F * alpha));
                    PixelFx.arc(stack.last().pose(), out, ORIGIN, X, Z, radius, cell * 0.5F, start, length, cell,
                            PixelFx.color(0xFFF5AA, alpha));
                }
                stack.popPose();
            }
            stack.popPose();
        }
        stack.popPose();
        return true;
    }

    /** 0.8.0 ExecutionRingMotion.tilt: a ring's slow wobble, its own phase from the seed. */
    public static Quaternionf tilt(int seed, float time) {
        double phase = ((long) seed * 2654435769L & 65535L) * Math.PI / 32768.0;
        float angle = (float) (Math.toRadians(15.0) * (0.65 * Math.sin(time * 0.16 + phase)
                + 0.35 * Math.sin(time * 0.071 + phase * 3.0)));
        double axis = time * 0.077 + phase;
        return new Quaternionf().rotationAxis(angle, (float) Math.cos(axis), 0.0F, (float) Math.sin(axis));
    }

    /** 0.8.0 ExecutionTargetFacing.active: the execution holds the victim facing the drill, not spinning. */
    public static boolean targetFacingActive(LivingEntity entity) {
        return ExecutionTargetFacing.active(entity);
    }

    /** Moves the pose to the exact-skin forearm during a scene; false when the vanilla arm applies. */
    public static boolean forearm(ModelPart arm, boolean right, PoseStack stack) {
        return ExactExecutionSkin.forearm(arm, right, stack);
    }
}
