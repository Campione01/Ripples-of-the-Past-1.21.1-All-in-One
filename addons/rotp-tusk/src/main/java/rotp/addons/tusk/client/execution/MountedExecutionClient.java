package rotp.addons.tusk.client.execution;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.Input;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import org.joml.Quaternionf;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.client.TuskSceneIndex;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.addons.tusk.util.ExecutionCameraClip;
import rotp.addons.tusk.util.MountedExecutionAnimation;

/**
 * 0.8.0 MountedExecutionClient: during the mounted execution the user flips up off the horse and hangs in the air
 * (MountedExecutionAnimation's lift, back and roll); his camera rises with him and the horse stands still.
 */
@EventBusSubscriber(modid = TuskAddon.MOD_ID, value = Dist.CLIENT)
public final class MountedExecutionClient {
    private static final Map<Integer, TuskEntity> EXECUTING = new HashMap<>();
    @Nullable private static ClientLevel level;

    private MountedExecutionClient() {}

    @SubscribeEvent
    public static void tick(ClientTickEvent.Pre event) {
        level = Minecraft.getInstance().level;
        EXECUTING.clear();
        if (level == null) {
            return;
        }
        for (TuskEntity stand : TuskSceneIndex.stands()) {
            if (TuskSceneIndex.live(stand) && stand.isExecuting() && stand.getUser() != null) {
                EXECUTING.put(stand.getUser().getId(), stand);
            }
        }
    }

    /** The user's executing Tusk, if this user is in the mounted execution now. */
    @Nullable
    public static TuskEntity stand(@Nullable LivingEntity user) {
        if (user == null || user.level() != level) {
            return null;
        }
        TuskEntity stand = EXECUTING.get(user.getId());
        return stand != null && stand.isExecuting() && stand.getUser() == user ? stand : null;
    }

    @SubscribeEvent
    public static void input(MovementInputUpdateEvent event) {
        if (stand(event.getEntity()) != null && event.getEntity().getVehicle() instanceof AbstractHorse) {
            Input input = event.getInput();
            input.forwardImpulse = 0.0F;
            input.leftImpulse = 0.0F;
            input.jumping = false;
            input.up = false;
            input.down = false;
            input.left = false;
            input.right = false;
        }
    }

    /**
     * The camera's eye moved with the executing local player (first or third person), stopped short of blocks; null
     * when the camera is not his or he is not executing.
     */
    @Nullable
    public static Vec3 liftedEye(BlockGetter level, Entity entity, Vec3 eye, float partial) {
        Vec3 offset = cameraOffset(entity, partial);
        if (offset == null) {
            return null;
        }
        return ExecutionCameraClip.clip(eye, offset, (from, to) -> {
            HitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE,
                    entity));
            return hit.getType() == HitResult.Type.MISS ? null : hit.getLocation();
        });
    }

    /** How far the camera rises and falls back, or null when the camera's entity is not the executing local player. */
    @Nullable
    private static Vec3 cameraOffset(Entity camera, float partial) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || camera != mc.player) {
            return null;
        }
        TuskEntity stand = stand(mc.player);
        if (stand == null) {
            return null;
        }
        MountedExecutionAnimation.Pose pose = MountedExecutionAnimation.at(stand.getExecutionTicks(partial));
        return Vec3.directionFromRotation(0.0F, stand.getExecutionFacing(partial)).scale(pose.back())
                .add(0.0, pose.lift(), 0.0);
    }

    /** The user's body, lifted, pushed back and rolled about his right side. */
    public static void transform(float age, float facing, PoseStack stack) {
        MountedExecutionAnimation.Pose pose = MountedExecutionAnimation.at(age);
        Vec3 forward = Vec3.directionFromRotation(0.0F, facing);
        Vec3 right = forward.cross(new Vec3(0.0, 1.0, 0.0));
        stack.translate(forward.x * pose.back(), pose.lift() + 1.0F, forward.z * pose.back());
        stack.mulPose(new Quaternionf().rotationAxis((float) Math.toRadians(pose.roll()), (float) right.x, 0.0F,
                (float) right.z));
        stack.translate(0.0F, -1.0F, 0.0F);
    }
}
