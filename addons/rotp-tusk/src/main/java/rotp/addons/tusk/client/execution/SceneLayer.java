package rotp.addons.tusk.client.execution;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import rotp.addons.tusk.util.ExecutionPlayerPose;

/**
 * Whatever else a scene body wears. While one of its layers is drawn, the pose stack stands in the frame of the scene's
 * trunk and the renderer's model holds the scene's limbs, reckoned from there, so a layer goes along whether it takes
 * its place from the stack (cape, elytra), from a part (a block on the head) or from a copy of the model. An uncut limb
 * takes the pose of its upper half. The model is shared by all players: {@link #giveBack} returns the very same floats.
 */
final class SceneLayer {
    // a worn model stands where the body does, in its size or as a shell around it; a figure beside or on it does not
    private static final float WORN_OFFSET_MAX_PX = 3.0F;
    private static final float WORN_SCALE_MIN = 0.9F;
    private static final float WORN_SCALE_MAX = 1.5F;
    private static final float WORN_SKEW_MAX = 0.05F;
    private static final float POLE_SINE = 0.99999F;

    private final ExactExecutionSkin.Context context;
    private final HumanoidModel<?> model;
    private final PartPose body;
    private final ExecutionPlayerPose.Exact trunk;
    private final List<Held> held = new ArrayList<>();
    private final Map<String, PartPose> own = new HashMap<>();
    private final Map<String, Vector3f> middles = new HashMap<>();
    private Matrix4f fromEntry = new Matrix4f();
    private boolean openAtCut;

    /** @param model the renderer's model in the pose it has for this frame outside the scene */
    SceneLayer(ExactExecutionSkin.Context context, HumanoidModel<?> model) {
        this.context = context;
        this.model = model;
        body = model.body.storePose();
        trunk = ExactExecutionSkin.trunk(context, body);
        own.put("torso", body);
        middles.put("torso", new Vector3f());
        limb("head", 0, model.head, model.hat);
        if (model instanceof PlayerModel<?> player) {
            limb("rightArm", 1, model.rightArm, player.rightSleeve);
            limb("leftArm", 1, model.leftArm, player.leftSleeve);
            limb("rightLeg", 3, model.rightLeg, player.rightPants);
            limb("leftLeg", 3, model.leftLeg, player.leftPants);
        } else {
            limb("rightArm", 1, model.rightArm);
            limb("leftArm", 1, model.leftArm);
            limb("rightLeg", 3, model.rightLeg);
            limb("leftLeg", 3, model.leftLeg);
        }
    }

    /** @param slice of the limb's upper half, 0 for the whole head; the lower half's is the next */
    private void limb(String name, int slice, ModelPart... parts) {
        PartPose pose = parts[0].storePose();
        Vector3f middle = ExactExecutionSkin.middle(parts[0], name, slice);
        own.put(name, pose);
        middles.put(name, middle);
        if (slice != 0) {
            own.put(name + "Lower", pose);
            middles.put(name + "Lower", ExactExecutionSkin.middle(parts[0], name, slice + 1));
        }
        ExecutionPlayerPose.Exact placed = ExactExecutionSkin.taken(pose, ExactExecutionSkin.frame(context, name),
                ExactExecutionSkin.weight(context), middle);
        Quaternionf back = new Quaternionf(trunk.rotation()).conjugate();
        Quaternionf turn = new Quaternionf(back).mul(placed.rotation());
        Vector3f at = back.transform(new Vector3f(placed.position()).sub(trunk.position()))
                .sub(turn.transform(new Vector3f(middle)));
        Vector3f angles = angles(turn);
        PartPose scene = PartPose.offsetAndRotation(at.x, at.y, at.z, angles.x, angles.y, angles.z);
        for (ModelPart part : parts) {
            held.add(new Held(part, part.storePose(), scene));
        }
    }

    /**
     * The x, y and z turns with which a model part (rotationZYX) stands as {@code q}, also where y is a right angle.
     * The quaternion's own getEulerAnglesZYX is wrong in JOML 1.10.5 (core OfficialPlayerBones).
     */
    static Vector3f angles(Quaternionf q) {
        float sine = 2.0F * (q.w * q.y - q.x * q.z);
        if (Math.abs(sine) > POLE_SINE) {
            return new Vector3f(2.0F * (float) Math.atan2(q.x, q.w), Math.copySign((float) (Math.PI / 2.0), sine), 0.0F);
        }
        return new Vector3f((float) Math.atan2(q.w * q.x + q.y * q.z, 0.5F - q.x * q.x - q.y * q.y), (float) Math.asin(sine),
                (float) Math.atan2(q.w * q.z + q.x * q.y, 0.5F - q.y * q.y - q.z * q.z));
    }

    /** Whether the model still is as it was read, so that this reading holds for the next layer too. */
    boolean fits(HumanoidModel<?> other) {
        if (other != model || !same(model.body.storePose(), body)) {
            return false;
        }
        for (Held limb : held) {
            if (!same(limb.part().storePose(), limb.own())) {
                return false;
            }
        }
        return true;
    }

    private static boolean same(PartPose a, PartPose b) {
        return a.x == b.x && a.y == b.y && a.z == b.z && a.xRot == b.xRot && a.yRot == b.yRot && a.zRot == b.zRot;
    }

    /**
     * Pushes the trunk's frame and lends the model the scene's limbs.
     *
     * @param openAtCut see {@link #openAtCut()}
     */
    void enter(PoseStack stack, boolean openAtCut) {
        this.openAtCut = openAtCut;
        stack.pushPose();
        stack.last().pose().set(context.root());
        stack.last().normal().set(context.normal());
        ExactExecutionSkin.move(stack, trunk);
        fromEntry = new Matrix4f(stack.last().pose()).invert();
        lend();
    }

    void lend() {
        for (Held limb : held) {
            set(limb.part(), limb.scene());
        }
    }

    void giveBack() {
        for (Held limb : held) {
            set(limb.part(), limb.own());
        }
    }

    // not loadPose: it would reset the part's scale
    private static void set(ModelPart part, PartPose pose) {
        part.setPos(pose.x, pose.y, pose.z);
        part.setRotation(pose.xRot, pose.yRot, pose.zRot);
    }

    /** Whether a humanoid model a layer draws here is worn on this body, not a figure of its own size and place. */
    boolean wears(HumanoidModel<?> worn, PoseStack stack) {
        if (worn.young != model.young) {
            return false;
        }
        Matrix4f moved = new Matrix4f(fromEntry).mul(stack.last().pose());
        for (int column = 0; column < 3; column++) {
            for (int row = 0; row < 3; row++) {
                float value = moved.get(column, row);
                if (column == row ? value < WORN_SCALE_MIN || value > WORN_SCALE_MAX : Math.abs(value) > WORN_SKEW_MAX) {
                    return false;
                }
            }
        }
        return near(moved.m30() * 16.0F, moved.m31() * 16.0F, moved.m32() * 16.0F)
                && near(worn.body.x - body.x, worn.body.y - body.y, worn.body.z - body.z);
    }

    private static boolean near(float x, float y, float z) {
        return Math.abs(x) <= WORN_OFFSET_MAX_PX && Math.abs(y) <= WORN_OFFSET_MAX_PX && Math.abs(z) <= WORN_OFFSET_MAX_PX;
    }

    /** From the trunk's frame back to the scene's root, keeping what the layer itself did to the stack (a shell's scale). */
    void toRoot(PoseStack stack) {
        Vector3f at = trunk.position();
        stack.mulPose(new Quaternionf(trunk.rotation()).conjugate());
        stack.translate(-at.x / 16.0F, -at.y / 16.0F, -at.z / 16.0F);
    }

    /** The pose this limb has outside the scene; a worn model may hold the lent one, a mixture, or one of its own. */
    PartPose own(String name) {
        return own.get(name);
    }

    /** The middle of the wearer's limb: what is worn keeps its place beside it, also a box that is not centred on it. */
    Vector3f middle(String name) {
        return middles.get(name);
    }

    /**
     * Whether what the layer draws stays open where a limb is cut. A glove does: its end face is the metal at the fingers,
     * which must not stand at the elbow, and the arm in it is closed by itself.
     */
    boolean openAtCut() {
        return openAtCut;
    }

    private record Held(ModelPart part, PartPose own, PartPose scene) {}
}
