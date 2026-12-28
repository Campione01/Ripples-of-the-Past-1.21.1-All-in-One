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
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import rotp.addons.tusk.client.LivingRenderTransforms;
import rotp.addons.tusk.client.act1.TuskNailLayer;
import rotp.addons.tusk.client.breach.BreachDefenderPose;
import rotp.addons.tusk.client.breach.BreachScene;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.addons.tusk.mixin.client.AgeableListModelParts;
import rotp.addons.tusk.util.ExecutionPlayerPose;
import rotp.addons.tusk.util.ExecutionShot;
import rotp.addons.tusk.util.MountedExecutionAnimation;
import rotp.core.client.layer.GlovesLayer;
import rotp.core.mechanics.clothes.client.layer.HumanoidClothesLayer;
import rotp.core.mechanics.clothes.client.layer.HumanoidClothesModel;

/**
 * 0.8.0 ExactExecutionSkin: the mounted executioner and the Love Train defender are drawn limb by limb in the exact
 * pose of their scene, the vanilla limbs cut at elbow and knee so arms and legs bend (each half re-capped at the cut).
 * The renderer mixins open a context per living entity render; the model, its armour and the core's clothes draw through
 * here when it is active, and so does every worn humanoid model of the other layers ({@link SceneLayer}).
 */
public final class ExactExecutionSkin {
    private static final ThreadLocal<Deque<Scene>> CONTEXT = ThreadLocal.withInitial(ArrayDeque::new);
    private static final Map<ModelPart.Cube, Map<Integer, List<Face>>> MESHES = new WeakHashMap<>();
    private static final Map<ModelPart.Cube, Map<Integer, Cut>> CUTS = new WeakHashMap<>();
    // the middle of the player model's arm from its pivot, right and left mirrored
    private static final float ARM_MIDDLE_PX = 1.0F;
    private static final float SLIM_ARM_MIDDLE_PX = 0.5F;
    // render thread only: the body the wrapper armed, drawn where the model itself draws (ExactExecutionBodyMixin)
    @Nullable private static Model armed;

    private ExactExecutionSkin() {}

    public static void begin(LivingEntity entity, float partial, PoseStack stack) {
        TuskEntity stand = MountedExecutionClient.stand(entity);
        if (stand != null) {
            float age = stand.getExecutionTicks(partial);
            float facing = stand.getExecutionFacing(partial);
            Matrix4f root = new Matrix4f(stack.last().pose()).mul(ExecutionShot.playerRoot(facing, age));
            open(new Context(true, age, facing, root, new Matrix3f(root).invert().transpose(), false));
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
            open(new Context(true, breach.getNailAnimationTicks(partial), yaw, root,
                    new Matrix3f(root).invert().transpose(), true));
            return;
        }
        open(Context.NONE);
    }

    // a layer may draw another being with the very model its wearer has: that one finds the model's own poses
    static void open(Context context) {
        Deque<Scene> scenes = CONTEXT.get();
        Scene outer = scenes.peek();
        if (outer != null && outer.inLayer) {
            outer.layer.giveBack();
        }
        scenes.push(new Scene(context));
    }

    public static void end() {
        Deque<Scene> scenes = CONTEXT.get();
        if (scenes.isEmpty()) {
            return;
        }
        scenes.pop();
        Scene outer = scenes.peek();
        if (outer != null && outer.inLayer) {
            outer.layer.lend();
        }
    }

    @Nullable
    private static Context current() {
        Scene scene = CONTEXT.get().peek();
        return scene != null && scene.context.active() ? scene.context : null;
    }

    /**
     * Before a layer draws on the body: lends it the scene's pose, the stack in the trunk's frame and the limbs in the
     * renderer's own model. False when no scene is drawn or the layer takes the exact limbs by itself; when true,
     * {@link #leaveLayer} has to follow, also after an exception.
     *
     * @param layer null for a drawing that is no vanilla layer
     */
    public static boolean enterLayer(EntityModel<?> model, @Nullable RenderLayer<?, ?> layer, PoseStack stack) {
        Scene scene = CONTEXT.get().peek();
        if (scene == null || !scene.context.active() || scene.inLayer || !(model instanceof HumanoidModel<?> humanoid)
                || drawsExactly(layer)) {
            return false;
        }
        if (scene.layer == null || !scene.layer.fits(humanoid)) {
            scene.layer = new SceneLayer(scene.context, humanoid);
        }
        scene.inLayer = true;
        scene.layer.enter(stack, layer instanceof GlovesLayer<?, ?>);
        return true;
    }

    /** @param depth of the stack before {@link #enterLayer} */
    public static void leaveLayer(PoseStack stack, int depth) {
        Scene scene = CONTEXT.get().peek();
        if (scene != null && scene.inLayer) {
            scene.inLayer = false;
            scene.layer.giveBack();
        }
        LivingRenderTransforms.restore(stack, depth);
    }

    // these reckon from the pose the model has outside the scene, which a lent one would count twice
    private static boolean drawsExactly(@Nullable RenderLayer<?, ?> layer) {
        return layer instanceof HumanoidArmorLayer<?, ?, ?> || layer instanceof ItemInHandLayer<?, ?>
                || layer instanceof HumanoidClothesLayer<?, ?> || layer instanceof TuskNailLayer;
    }

    /** The turn to the trunk in the scene, for what hangs on a garment's trunk; false when no scene is drawn. */
    public static boolean torso(ModelPart body, PoseStack stack) {
        Context context = current();
        if (context == null) {
            return false;
        }
        stack.last().pose().set(context.root());
        stack.last().normal().set(context.normal());
        move(stack, taken(body.storePose(), frame(context, "torso"), weight(context), new Vector3f()));
        return true;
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

    /**
     * AgeableListModel.renderToBuffer at HEAD: true when it drew the armed model, or one a layer has the body wear, so
     * the vanilla draw is skipped.
     */
    public static boolean drawArmed(Model model, PoseStack stack, VertexConsumer out, int light, int overlay,
            int color) {
        if (armed == null || armed != model) {
            return model instanceof HumanoidModel<?> humanoid
                    && drawWorn(humanoid, stack, out, light, overlay, color);
        }
        armed = null;
        return render(model, stack, out, light, overlay, color);
    }

    // drawn from the wearer's poses, not the model's: a layer may have copied the lent ones or set its own on top
    private static boolean drawWorn(HumanoidModel<?> model, PoseStack stack, VertexConsumer out, int light, int overlay,
            int color) {
        Scene scene = CONTEXT.get().peek();
        if (scene == null || !scene.inLayer || !scene.layer.wears(model, stack)) {
            return false;
        }
        stack.pushPose();
        scene.layer.toRoot(stack);
        Draw draw = new Draw(scene.context, weight(scene.context), stack, out, light, overlay, color, scene.layer);
        if (model instanceof HumanoidClothesModel clothes) {
            draw.clothes(clothes);
        } else {
            draw.figure(model, drawnParts(model));
        }
        stack.popPose();
        return true;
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

    /** Draws a humanoid model (body, armour or clothes) in the scene's exact pose; false to let the model draw itself. */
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
        if (model instanceof HumanoidClothesModel clothes) {
            draw.clothes(clothes);
            stack.popPose();
            return true;
        }
        draw.figure(humanoid, drawnParts(humanoid));
        stack.popPose();
        return true;
    }

    // what the model itself draws: some leave limbs out (a hat, a mask), some have parts besides the limbs
    private static List<ModelPart> drawnParts(HumanoidModel<?> model) {
        AgeableListModelParts lists = (AgeableListModelParts) model;
        List<ModelPart> parts = new ArrayList<>();
        lists.rotp_t$headParts().forEach(parts::add);
        lists.rotp_t$bodyParts().forEach(parts::add);
        return parts;
    }

    static float weight(Context context) {
        return context.defender() ? 1.0F : MountedExecutionAnimation.skinWeight(context.age());
    }

    private static ExecutionPlayerPose.Exact joint(Context context, String name) {
        return context.defender() ? BreachDefenderPose.exact(name, context.age())
                : ExecutionPlayerPose.exact(name, context.age());
    }

    static ExecutionPlayerPose.Exact frame(Context context, String name) {
        ExecutionPlayerPose.Exact target = joint(context, name);
        Vector3f position = new Vector3f(target.position());
        Quaternionf rotation = context.defender() ? new Quaternionf(target.rotation())
                : ExecutionPlayerPose.skinRotation(name, context.age());
        if (name.equals("torso")) {
            position.add(rotation.transform(new Vector3f(0.0F, -12.0F, 0.0F)));
        }
        return new ExecutionPlayerPose.Exact(position, rotation);
    }

    /**
     * Where a limb's half stands: its own pose, taken over by the scene's as the weight rises.
     *
     * @param middle the point of the half that comes to lie on the scene's joint, from the limb's pivot, in pixels
     */
    static ExecutionPlayerPose.Exact taken(PartPose own, ExecutionPlayerPose.Exact frame, float weight, Vector3f middle) {
        Quaternionf turn = new Quaternionf().rotationZYX(own.zRot, own.yRot, own.xRot);
        Vector3f position = turn.transform(new Vector3f(middle)).add(own.x, own.y, own.z).lerp(frame.position(), weight);
        return new ExecutionPlayerPose.Exact(position, turn.slerp(frame.rotation(), weight));
    }

    /** The way from the scene's root to the frame in which the trunk still has its own pose, in pixels. */
    static ExecutionPlayerPose.Exact trunk(Context context, PartPose body) {
        ExecutionPlayerPose.Exact placed = taken(body, frame(context, "torso"), weight(context), new Vector3f());
        Quaternionf turn = new Quaternionf(placed.rotation())
                .mul(new Quaternionf().rotationZYX(body.zRot, body.yRot, body.xRot).conjugate());
        Vector3f position = new Vector3f(placed.position()).sub(turn.transform(new Vector3f(body.x, body.y, body.z)));
        return new ExecutionPlayerPose.Exact(position, turn);
    }

    /** The point of a limb's half that lies on the scene's joint, by the limb's first box, from its pivot, in pixels. */
    static Vector3f middle(ModelPart part, String name, int slice) {
        Vector3f middle = new Vector3f(0.0F, offsetY(slice), 0.0F);
        if (slice == 0) {
            return middle;
        }
        if (!part.cubes.isEmpty()) {
            ModelPart.Cube cube = part.cubes.get(0);
            middle.x = (cube.minX + cube.maxX) * 0.5F;
            middle.z = (cube.minZ + cube.maxZ) * 0.5F;
        } else if (name.contains("Arm")) {
            middle.x = name.startsWith("right") ? -ARM_MIDDLE_PX : ARM_MIDDLE_PX;
        }
        return middle;
    }

    private static float offsetY(int slice) {
        return slice == 1 ? -2.0F : slice == 2 ? 4.0F : slice == 4 ? 6.0F : 0.0F;
    }

    static void move(PoseStack stack, ExecutionPlayerPose.Exact to) {
        stack.translate(to.position().x / 16.0F, to.position().y / 16.0F, to.position().z / 16.0F);
        stack.mulPose(to.rotation());
    }

    /** @param worn holds the wearer's limbs, which count instead of the parts' own; null for body, armour and clothes */
    record Draw(Context context, float weight, PoseStack stack, VertexConsumer out, int light, int overlay, int color,
            @Nullable SceneLayer worn) {
        Draw(Context context, float weight, PoseStack stack, VertexConsumer out, int light, int overlay, int color) {
            this(context, weight, stack, out, light, overlay, color, null);
        }

        /** @param drawn the parts the model draws; those that are no limb hang on the trunk */
        void figure(HumanoidModel<?> model, List<ModelPart> drawn) {
            List<ModelPart> left = new ArrayList<>(drawn);
            whole(left, model.body, "torso");
            whole(left, model.head, "head");
            whole(left, model.hat, "head");
            bent(left, model.rightArm, "rightArm", true);
            bent(left, model.leftArm, "leftArm", true);
            bent(left, model.rightLeg, "rightLeg", false);
            bent(left, model.leftLeg, "leftLeg", false);
            if (model instanceof PlayerModel<?> player) {
                whole(left, player.jacket, "torso");
                bent(left, player.rightSleeve, "rightArm", true);
                bent(left, player.leftSleeve, "leftArm", true);
                bent(left, player.rightPants, "rightLeg", false);
                bent(left, player.leftPants, "leftLeg", false);
            }
            if (left.isEmpty()) {
                return;
            }
            stack.pushPose();
            move(stack, trunk(context, own(model.body, "torso")));
            for (ModelPart part : left) {
                part.render(stack, out, light, overlay, color);
            }
            stack.popPose();
        }

        private void whole(List<ModelPart> left, ModelPart part, String name) {
            if (left.remove(part)) {
                part(part, name, 0);
            }
        }

        private void bent(List<ModelPart> left, ModelPart part, String name, boolean arm) {
            if (left.remove(part)) {
                limb(part, name, arm);
            }
        }

        private PartPose own(ModelPart part, String name) {
            return worn != null ? worn.own(name) : part.storePose();
        }

        void clothes(HumanoidClothesModel model) {
            clothes(model.body, "torso", 0, 0.0F);
            clothes(model.head, "head", 0, 0.0F);
            clothes(model.hat, "head", 0, 0.0F);
            clothesLimb(model.rightArm, "rightArm", true, -ARM_MIDDLE_PX);
            clothesLimb(model.rightArmSlim, "rightArm", true, -SLIM_ARM_MIDDLE_PX);
            clothesLimb(model.leftArm, "leftArm", true, ARM_MIDDLE_PX);
            clothesLimb(model.leftArmSlim, "leftArm", true, SLIM_ARM_MIDDLE_PX);
            clothesLimb(model.rightLeg, "rightLeg", false, 0.0F);
            clothesLimb(model.leftLeg, "leftLeg", false, 0.0F);
        }

        void clothesLimb(ModelPart part, String name, boolean arm, float centerX) {
            clothes(part, name, arm ? 1 : 3, centerX);
            clothes(part, name + "Lower", arm ? 2 : 4, centerX);
        }

        // Clothes hang their boxes in children of the limb (slots, the coat, turned boxes), and a cuff's own middle is
        // not the arm's: the limb is cut and centred as a whole, so what sits on it bends with it.
        void clothes(ModelPart part, String name, int slice, float centerX) {
            if (!part.visible) {
                return;
            }
            Vector3f middle = new Vector3f(centerX, offsetY(slice), 0.0F);
            place(part, name, middle);
            branch(part, slice, new Matrix4f(), middle);
            stack.popPose();
        }

        // inLimb: from the part's own space to the limb's, in pixels; a whole part (slice 0) turns the stack instead
        private void branch(ModelPart part, int slice, Matrix4f inLimb, Vector3f middle) {
            if (!part.skipDraw) {
                for (ModelPart.Cube cube : part.cubes) {
                    faces(slice == 0 ? mesh(cube, 0) : cutInLimb(cube, slice, inLimb), middle);
                }
            }
            children(part, slice, inLimb, middle);
        }

        private void children(ModelPart part, int slice, Matrix4f inLimb, Vector3f middle) {
            for (ModelPart child : part.children.values()) {
                if (!child.visible) {
                    continue;
                }
                if (slice == 0) {
                    stack.pushPose();
                    child.translateAndRotate(stack);
                    branch(child, 0, inLimb, middle);
                    stack.popPose();
                } else {
                    branch(child, slice, new Matrix4f(inLimb).translate(child.x, child.y, child.z)
                            .rotateZYX(child.zRot, child.yRot, child.xRot)
                            .scale(child.xScale, child.yScale, child.zScale), middle);
                }
            }
        }

        void limb(ModelPart part, String name, boolean arm) {
            part(part, name, arm ? 1 : 3);
            part(part, name + "Lower", arm ? 2 : 4);
        }

        // slice 0 whole; 1, 2 an arm's upper and lower half (cut 4 px down), 3, 4 a leg's (cut 6 px down)
        void part(ModelPart part, String name, int slice) {
            if (!part.visible || part.cubes.isEmpty() && part.children.isEmpty()) {
                return;
            }
            Vector3f middle = worn != null ? worn.middle(name) : middle(part, name, slice);
            place(part, name, middle);
            if (!part.skipDraw) {
                for (ModelPart.Cube cube : part.cubes) {
                    faces(mesh(cube, slice), middle);
                }
            }
            children(part, slice, new Matrix4f(), middle);
            stack.popPose();
        }

        /** Pushes the pose of the limb's half. */
        private void place(ModelPart part, String name, Vector3f middle) {
            stack.pushPose();
            move(stack, taken(own(part, name), frame(context, name), weight, middle));
        }

        private void faces(List<Face> faces, Vector3f middle) {
            float centerX = middle.x;
            float offsetY = middle.y;
            float centerZ = middle.z;
            PoseStack.Pose pose = stack.last();
            for (Face face : faces) {
                if (face.atCut() && worn != null && worn.openAtCut()) {
                    continue;
                }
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

    /** One half of a box on a limb, cut where the limb is cut; empty when the box lies wholly on the other half. */
    static List<Face> cutInLimb(ModelPart.Cube cube, int slice, Matrix4f inLimb) {
        synchronized (CUTS) {
            Map<Integer, Cut> cuts = CUTS.computeIfAbsent(cube, k -> new HashMap<>());
            Cut cut = cuts.get(slice);
            if (cut == null || !cut.inLimb().equals(inLimb)) {
                cut = new Cut(new Matrix4f(inLimb), buildInLimb(cube, slice, inLimb));
                cuts.put(slice, cut);
            }
            return cut.faces();
        }
    }

    private static List<Face> buildInLimb(ModelPart.Cube cube, int slice, Matrix4f inLimb) {
        float mid = cutY(slice);
        boolean upper = upperHalf(slice);
        Matrix3f normals = new Matrix3f(inLimb).invert().transpose();
        List<Face> whole = new ArrayList<>();
        float low = Float.POSITIVE_INFINITY;
        float high = Float.NEGATIVE_INFINITY;
        for (ModelPart.Polygon polygon : cube.polygons) {
            List<Vertex> vertices = new ArrayList<>();
            for (ModelPart.Vertex v : polygon.vertices) {
                Vector3f p = inLimb.transformPosition(new Vector3f(v.pos));
                low = Math.min(low, p.y);
                high = Math.max(high, p.y);
                vertices.add(new Vertex(p.x, p.y, p.z, v.u, v.v));
            }
            whole.add(new Face(vertices, normals.transform(new Vector3f(polygon.normal)).normalize()));
        }
        if (upper ? low >= mid && high > mid : high <= mid) {
            return List.of();
        }
        List<Face> result = new ArrayList<>();
        for (Face face : whole) {
            List<Vertex> vertices = clip(face.vertices(), mid, upper);
            if (vertices.size() >= 3) {
                result.add(new Face(List.copyOf(vertices), face.normal()));
            }
        }
        if (low < mid && high > mid) {
            for (Face face : whole) {
                // a tilted box has no end face the cut could borrow: it stays open there
                if (upper ? face.normal().y > 0.999F : face.normal().y < -0.999F) {
                    List<Vertex> cap = new ArrayList<>();
                    for (Vertex v : face.vertices()) {
                        cap.add(new Vertex(v.x(), mid, v.z(), v.u(), v.v()));
                    }
                    result.add(new Face(cap, new Vector3f(0.0F, upper ? 1.0F : -1.0F, 0.0F), true));
                    break;
                }
            }
        }
        return List.copyOf(result);
    }

    // where a limb is cut, in pixels from its pivot: an arm at the elbow, a leg at the knee
    private static float cutY(int slice) {
        return slice <= 2 ? 4.0F : 6.0F;
    }

    private static boolean upperHalf(int slice) {
        return slice == 1 || slice == 3;
    }

    private static List<Face> build(ModelPart.Cube cube, int slice) {
        List<Face> result = new ArrayList<>();
        float mid = cutY(slice);
        boolean upper = upperHalf(slice);
        float low = Float.POSITIVE_INFINITY;
        float high = Float.NEGATIVE_INFINITY;
        for (ModelPart.Polygon polygon : cube.polygons) {
            for (ModelPart.Vertex v : polygon.vertices) {
                low = Math.min(low, v.pos.y);
                high = Math.max(high, v.pos.y);
            }
        }
        // a glove's box lies wholly below the elbow: no end face at the cut for it
        if (slice != 0 && (upper ? low >= mid && high > mid : high <= mid)) {
            return List.of();
        }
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
        if (slice != 0 && low < mid && high > mid) {
            for (ModelPart.Polygon polygon : cube.polygons) {
                if (upper ? polygon.normal.y > 0.9F : polygon.normal.y < -0.9F) {
                    List<Vertex> cap = new ArrayList<>();
                    for (ModelPart.Vertex v : polygon.vertices) {
                        cap.add(new Vertex(v.pos.x, mid, v.pos.z, v.u, v.v));
                    }
                    result.add(new Face(cap, new Vector3f(0.0F, upper ? 1.0F : -1.0F, 0.0F), true));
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

    record Context(boolean active, float age, float facing, Matrix4f root, Matrix3f normal, boolean defender) {
        static final Context NONE = new Context(false, -1.0F, 0.0F, new Matrix4f(), new Matrix3f(), false);
    }

    /** One living render, a scene or not, and the pose its layers borrow. */
    private static final class Scene {
        final Context context;
        @Nullable SceneLayer layer;
        boolean inLayer;

        Scene(Context context) {
            this.context = context;
        }
    }

    private record Cut(Matrix4f inLimb, List<Face> faces) {}

    /** @param atCut the box's own end face, laid into the cut to close it */
    record Face(List<Vertex> vertices, Vector3f normal, boolean atCut) {
        Face(List<Vertex> vertices, Vector3f normal) {
            this(vertices, normal, false);
        }
    }

    record Vertex(float x, float y, float z, float u, float v) {
        Vertex mix(Vertex b, float t) {
            return new Vertex(x + (b.x - x) * t, y + (b.y - y) * t, z + (b.z - z) * t, u + (b.u - u) * t, v + (b.v - v) * t);
        }
    }
}
