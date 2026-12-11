package rotp.addons.tusk.client.execution;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import rotp.addons.tusk.client.breach.BreachDefenderPose;
import rotp.addons.tusk.client.breach.BreachScene;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.addons.tusk.util.ExecutionPlayerPose;
import rotp.addons.tusk.util.ExecutionShot;
import rotp.addons.tusk.util.MountedExecutionAnimation;

/**
 * 0.8.0 ExactExecutionSkin: the mounted executioner and the Love Train defender are drawn limb by limb in the exact
 * pose of their scene, the vanilla limbs cut at elbow and knee so arms and legs bend (each half re-capped at the cut).
 * The renderer mixins open a context per living entity render; the model and its armour draw through here when it is
 * active.
 */
public final class ExactExecutionSkin {
    private static final ThreadLocal<Deque<Context>> CONTEXT = ThreadLocal.withInitial(ArrayDeque::new);
    private static final Map<ModelPart.Cube, Map<Integer, List<Face>>> MESHES = new WeakHashMap<>();
    // render thread only: the body the wrapper armed, drawn where the model itself draws (ExactExecutionBodyMixin)
    @Nullable private static Model armed;

    private ExactExecutionSkin() {}

    public static void begin(LivingEntity entity, float partial, PoseStack stack) {
        TuskEntity stand = MountedExecutionClient.stand(entity);
        if (stand != null) {
            float age = stand.getExecutionTicks(partial);
            float facing = stand.getExecutionFacing(partial);
            Matrix4f root = new Matrix4f(stack.last().pose()).mul(ExecutionShot.playerRoot(facing, age));
            CONTEXT.get().push(new Context(true, age, facing, root, new Matrix3f(root).invert().transpose(), false));
            MountedExecutionClient.transform(age, facing, stack);
            return;
        }
        TuskEntity breach = entity instanceof Player ? BreachScene.stagedBy(entity) : null;
        if (breach != null) {
            float yaw = breach.getBreachYaw();
            Vec3 offset = breach.getBreachOrigin().subtract(entity.getPosition(partial));
            Matrix4f root = new Matrix4f(stack.last().pose())
                    .translate((float) offset.x, (float) offset.y, (float) offset.z)
                    .mul(ExecutionShot.playerRoot(yaw, -1.0F));
            CONTEXT.get().push(new Context(true, breach.getNailAnimationTicks(partial), yaw, root,
                    new Matrix3f(root).invert().transpose(), true));
            return;
        }
        CONTEXT.get().push(Context.NONE);
    }

    public static void end() {
        Deque<Context> stack = CONTEXT.get();
        if (!stack.isEmpty()) {
            stack.pop();
        }
    }

    @Nullable
    private static Context current() {
        Context context = CONTEXT.get().peek();
        return context != null && context.active() ? context : null;
    }

    public static float renderYaw(float yaw) {
        Context context = current();
        return context != null ? context.facing() : yaw;
    }

    /** Places a first-person-layer forearm (the nails) on the exact forearm; false when no scene is drawn. */
    public static boolean forearm(ModelPart part, boolean right, PoseStack stack) {
        Context context = current();
        if (context == null) {
            return false;
        }
        float weight = weight(context);
        stack.last().pose().set(context.root());
        stack.last().normal().set(context.normal());
        float cx = right ? -1.0F : 1.0F;
        float cz = 0.0F;
        if (!part.cubes.isEmpty()) {
            ModelPart.Cube cube = part.cubes.get(0);
            cx = (cube.minX + cube.maxX) * 0.5F;
            cz = (cube.minZ + cube.maxZ) * 0.5F;
        }
        ExecutionPlayerPose.Exact target = joint(context, right ? "rightArmLower" : "leftArmLower");
        Quaternionf rotation = new Quaternionf().rotationZYX(part.zRot, part.yRot, part.xRot);
        Vector3f position = rotation.transform(new Vector3f(cx, 4.0F, cz)).add(part.x, part.y, part.z)
                .lerp(target.position(), weight);
        rotation.slerp(target.rotation(), weight);
        stack.translate(position.x / 16.0F, position.y / 16.0F, position.z / 16.0F);
        stack.mulPose(rotation);
        stack.translate(-cx / 16.0F, -0.25F, -cz / 16.0F);
        return true;
    }

    /**
     * The body-draw wrapper arms the scene instead of drawing it, then lets the draw run through every other wrapper:
     * the model's own draw, at the end of that chain, is then drawn exactly, inside the core's part visibility and with
     * the tint the chain hands it. False when no scene draws this model.
     */
    public static boolean arm(Model model) {
        if (current() == null || !(model instanceof HumanoidModel<?>)) {
            return false;
        }
        armed = model;
        return true;
    }

    public static void disarm() {
        armed = null;
    }

    /** AgeableListModel.renderToBuffer at HEAD: true when it drew the armed model, so the vanilla draw is skipped. */
    public static boolean drawArmed(Model model, PoseStack stack, VertexConsumer out, int light, int overlay,
            int color) {
        if (armed == null || armed != model) {
            return false;
        }
        armed = null;
        return render(model, stack, out, light, overlay, color);
    }

    /**
     * ItemInHandLayer's hand: a held item follows the exact forearm, not the vanilla arm; false when no scene draws
     * the model. PlayerModel moves a slim arm's pivot half a pixel outward for the item, kept here.
     */
    public static boolean hand(Object model, HumanoidArm arm, PoseStack stack) {
        if (!(model instanceof HumanoidModel<?> humanoid)) {
            return false;
        }
        boolean right = arm == HumanoidArm.RIGHT;
        ModelPart part = right ? humanoid.rightArm : humanoid.leftArm;
        if (!forearm(part, right, stack)) {
            return false;
        }
        if (model instanceof PlayerModel<?> && !part.cubes.isEmpty()) {
            ModelPart.Cube cube = part.cubes.get(0);
            float narrow = 4.0F - (cube.maxX - cube.minX);
            if (narrow > 0.0F) {
                stack.translate((right ? 0.5F : -0.5F) * narrow / 16.0F, 0.0F, 0.0F);
            }
        }
        return true;
    }

    /** Draws a humanoid model (body or armour) in the scene's exact pose; false to let the model draw itself. */
    public static boolean render(Model model, PoseStack stack, VertexConsumer out, int light, int overlay, int color) {
        Context context = current();
        if (context == null || !(model instanceof HumanoidModel<?> humanoid)) {
            return false;
        }
        float weight = weight(context);
        stack.pushPose();
        stack.last().pose().set(context.root());
        stack.last().normal().set(context.normal());
        Draw draw = new Draw(context, weight, stack, out, light, overlay, color);
        draw.part(humanoid.body, "torso", 0);
        draw.part(humanoid.head, "head", 0);
        draw.part(humanoid.hat, "head", 0);
        draw.limb(humanoid.rightArm, "rightArm", true);
        draw.limb(humanoid.leftArm, "leftArm", true);
        draw.limb(humanoid.rightLeg, "rightLeg", false);
        draw.limb(humanoid.leftLeg, "leftLeg", false);
        if (model instanceof PlayerModel<?> player) {
            draw.part(player.jacket, "torso", 0);
            draw.limb(player.rightSleeve, "rightArm", true);
            draw.limb(player.leftSleeve, "leftArm", true);
            draw.limb(player.rightPants, "rightLeg", false);
            draw.limb(player.leftPants, "leftLeg", false);
        }
        stack.popPose();
        return true;
    }

    private static float weight(Context context) {
        return context.defender() ? 1.0F : MountedExecutionAnimation.skinWeight(context.age());
    }

    private static ExecutionPlayerPose.Exact joint(Context context, String name) {
        return context.defender() ? BreachDefenderPose.exact(name, context.age())
                : ExecutionPlayerPose.exact(name, context.age());
    }

    private record Draw(Context context, float weight, PoseStack stack, VertexConsumer out, int light, int overlay,
            int color) {
        void limb(ModelPart part, String name, boolean arm) {
            part(part, name, arm ? 1 : 3);
            part(part, name + "Lower", arm ? 2 : 4);
        }

        // slice 0 whole; 1, 2 an arm's upper and lower half (cut 4 px down), 3, 4 a leg's (cut 6 px down)
        void part(ModelPart part, String name, int slice) {
            if (!part.visible || part.skipDraw) {
                return;
            }
            ExecutionPlayerPose.Exact target = joint(context, name);
            Vector3f position = new Vector3f(target.position());
            Quaternionf rotation = context.defender() ? new Quaternionf(target.rotation())
                    : ExecutionPlayerPose.skinRotation(name, context.age());
            if (name.equals("torso")) {
                position.add(rotation.transform(new Vector3f(0.0F, -12.0F, 0.0F)));
            }
            for (ModelPart.Cube cube : part.cubes) {
                float centerX = slice == 0 ? 0.0F : (cube.minX + cube.maxX) * 0.5F;
                float centerZ = slice == 0 ? 0.0F : (cube.minZ + cube.maxZ) * 0.5F;
                float offsetY = slice == 1 ? -2.0F : slice == 2 ? 4.0F : slice == 4 ? 6.0F : 0.0F;
                Quaternionf vanilla = new Quaternionf().rotationZYX(part.zRot, part.yRot, part.xRot);
                Vector3f p = vanilla.transform(new Vector3f(centerX, offsetY, centerZ)).add(part.x, part.y, part.z)
                        .lerp(position, weight);
                Quaternionf q = vanilla.slerp(rotation, weight);
                stack.pushPose();
                stack.translate(p.x / 16.0F, p.y / 16.0F, p.z / 16.0F);
                stack.mulPose(q);
                PoseStack.Pose pose = stack.last();
                for (Face face : mesh(cube, slice)) {
                    Vector3f normal = pose.normal().transform(new Vector3f(face.normal()));
                    List<Vertex> vs = face.vertices();
                    if (vs.size() == 4) {
                        for (Vertex v : vs) {
                            emit(pose, v, centerX, offsetY, centerZ, normal);
                        }
                    } else {
                        for (int i = 1; i < vs.size() - 1; i++) {
                            emit(pose, vs.get(0), centerX, offsetY, centerZ, normal);
                            emit(pose, vs.get(i), centerX, offsetY, centerZ, normal);
                            emit(pose, vs.get(i + 1), centerX, offsetY, centerZ, normal);
                            emit(pose, vs.get(i + 1), centerX, offsetY, centerZ, normal);
                        }
                    }
                }
                stack.popPose();
            }
        }

        private void emit(PoseStack.Pose pose, Vertex v, float cx, float oy, float cz, Vector3f normal) {
            out.addVertex(pose.pose(), (v.x() - cx) / 16.0F, (v.y() - oy) / 16.0F, (v.z() - cz) / 16.0F)
                    .setColor(color)
                    .setUv(v.u(), v.v())
                    .setOverlay(overlay)
                    .setLight(light)
                    .setNormal(normal.x, normal.y, normal.z);
        }
    }

    private static List<Face> mesh(ModelPart.Cube cube, int slice) {
        synchronized (MESHES) {
            return MESHES.computeIfAbsent(cube, k -> new HashMap<>()).computeIfAbsent(slice, s -> build(cube, s));
        }
    }

    private static List<Face> build(ModelPart.Cube cube, int slice) {
        List<Face> result = new ArrayList<>();
        float mid = slice <= 2 ? 4.0F : 6.0F;
        boolean upper = slice == 1 || slice == 3;
        for (ModelPart.Polygon polygon : cube.polygons) {
            List<Vertex> vertices = new ArrayList<>();
            for (ModelPart.Vertex v : polygon.vertices) {
                vertices.add(new Vertex(v.pos.x, v.pos.y, v.pos.z, v.u, v.v));
            }
            if (slice != 0) {
                vertices = clip(vertices, mid, upper);
            }
            if (vertices.size() >= 3) {
                result.add(new Face(List.copyOf(vertices), new Vector3f(polygon.normal)));
            }
        }
        if (slice != 0) {
            for (ModelPart.Polygon polygon : cube.polygons) {
                if (upper ? polygon.normal.y > 0.9F : polygon.normal.y < -0.9F) {
                    List<Vertex> cap = new ArrayList<>();
                    for (ModelPart.Vertex v : polygon.vertices) {
                        cap.add(new Vertex(v.pos.x, mid, v.pos.z, v.u, v.v));
                    }
                    result.add(new Face(cap, new Vector3f(0.0F, upper ? 1.0F : -1.0F, 0.0F)));
                    break;
                }
            }
        }
        return List.copyOf(result);
    }

    private static List<Vertex> clip(List<Vertex> input, float mid, boolean upper) {
        List<Vertex> output = new ArrayList<>();
        if (input.isEmpty()) {
            return output;
        }
        Vertex a = input.get(input.size() - 1);
        boolean insideA = upper ? a.y() <= mid : a.y() >= mid;
        for (Vertex b : input) {
            boolean insideB = upper ? b.y() <= mid : b.y() >= mid;
            if (insideA != insideB) {
                output.add(a.mix(b, (mid - a.y()) / (b.y() - a.y())));
            }
            if (insideB) {
                output.add(b);
            }
            a = b;
            insideA = insideB;
        }
        return output;
    }

    private record Context(boolean active, float age, float facing, Matrix4f root, Matrix3f normal, boolean defender) {
        static final Context NONE = new Context(false, -1.0F, 0.0F, new Matrix4f(), new Matrix3f(), false);
    }

    private record Face(List<Vertex> vertices, Vector3f normal) {}

    private record Vertex(float x, float y, float z, float u, float v) {
        Vertex mix(Vertex b, float t) {
            return new Vertex(x + (b.x - x) * t, y + (b.y - y) * t, z + (b.z - z) * t, u + (b.u - u) * t, v + (b.v - v) * t);
        }
    }
}
