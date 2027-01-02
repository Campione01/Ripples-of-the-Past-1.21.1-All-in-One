package rotp.addons.tusk.client.execution;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.addons.tusk.util.ExecutionShot;
import rotp.addons.tusk.util.MountedExecutionAnimation;
import rotp.core.client.util.functions.ClientUtil;

/**
 * 0.8.0 ExecutionStandPose, the placement half: while the mounted execution charges, ACT4 unfolds from beside its
 * user into the captured pose 2, turns into pose 3 when ready, and folds into the nail at the muzzle as it fires. The
 * body pose is the scene clip act4_execution; this is the model root it is drawn from.
 */
public final class ExecutionStandPose {
    /** The captured poses' root (rotp_t 0.8.0 execution_act4_pose2/3.json, node "root", model space px). */
    private static final Vector3f ROOT2_P = new Vector3f(5.30667F, -5.19688F, 2.19903F);
    private static final Quaternionf ROOT2_Q = new Quaternionf(0.025099F, 0.406086F, -0.152592F, 0.900655F).normalize();
    private static final Vector3f ROOT3_P = new Vector3f(10.44757F, -7.84062F, -1.48926F);
    private static final Quaternionf ROOT3_Q = new Quaternionf(0.158364F, 0.38069F, -0.12061F, 0.903022F).normalize();

    private ExecutionStandPose() {}

    public static boolean active(TuskEntity stand, float partial) {
        return stand.isExecutionStandAttached() && stand.getUser() != null
                && MountedExecutionAnimation.unfold(stand.getExecutionTicks(partial)) > 0.0F;
    }

    /** The model root the renderer would use: turned to the body, the skin's scale, the model's 1.501 offset. */
    public static Matrix4f nativeRoot(TuskEntity stand, float partial, float sx, float sy) {
        float bodyYaw = Mth.rotLerp(partial, stand.yBodyRotO, stand.yBodyRot);
        return new Matrix4f()
                .rotateY((float) Math.toRadians(180.0F - bodyYaw))
                .scale(-sx, -sy, sx)
                .translate(0.0F, -1.501F, 0.0F);
    }

    /** The scene's model root relative to the Stand's render origin. */
    public static Matrix4f root(TuskEntity stand, float partial, float sx, float sy) {
        LivingEntity user = stand.getUser();
        float age = stand.getExecutionTicks(partial);
        // the Stand may go on in stopped time that holds its user
        float usersPartial = ClientUtil.partialTick(user);
        float facing = stand.getExecutionFacing(usersPartial);
        float w = MountedExecutionAnimation.unfold(age);
        Matrix4f nativeRoot = nativeRoot(stand, partial, sx, sy);
        MountedExecutionAnimation.Pose motion = MountedExecutionAnimation.at(age);
        Vec3 forward = Vec3.directionFromRotation(0.0F, facing);
        Vec3 offset = user.getPosition(usersPartial).subtract(stand.getPosition(partial))
                .add(forward.scale(motion.back())).add(0.0, motion.lift(), 0.0);
        float ready = MountedExecutionAnimation.ready(age);
        Vector3f p = new Vector3f(ROOT2_P).lerp(ROOT3_P, ready);
        Quaternionf q = new Quaternionf(ROOT2_Q).slerp(ROOT3_Q, ready);
        Matrix4f target = new Matrix4f()
                .translation((float) offset.x, (float) offset.y, (float) offset.z)
                .rotateY((float) Math.toRadians(180.0F - facing))
                .scale(-0.9375F, -0.9375F, 0.9375F)
                .translate(0.0F, -1.501F, 0.0F)
                .translate(0.0F, 0.75F, 0.0F)
                .translate(p.x / 16.0F, p.y / 16.0F, p.z / 16.0F)
                .rotate(q)
                .translate(0.0F, -0.75F, 0.0F);
        Vector3f position = nativeRoot.getTranslation(new Vector3f()).lerp(target.getTranslation(new Vector3f()), w);
        Quaternionf rotation = nativeRoot.getUnnormalizedRotation(new Quaternionf()).normalize()
                .slerp(target.getUnnormalizedRotation(new Quaternionf()).normalize(), w);
        Vector3f scale = nativeRoot.getScale(new Vector3f()).lerp(target.getScale(new Vector3f()), w);
        Matrix4f transform = new Matrix4f().translationRotateScale(position, rotation, scale);
        Vec3 muzzle = ExecutionShot.muzzle(user, age).subtract(stand.getPosition(partial));
        Vector3f nail = new Vector3f((float) muzzle.x, (float) muzzle.y, (float) muzzle.z);
        float size = 1.0F - ExecutionShot.preparation(age);
        return new Matrix4f().translation(nail).scale(size).translate(new Vector3f(nail).negate()).mul(transform);
    }
}
