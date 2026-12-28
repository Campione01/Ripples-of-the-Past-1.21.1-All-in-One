package rotp.addons.anubis.client.render;

import java.util.Map;
import java.util.Optional;

import javax.annotation.Nullable;

import org.joml.Vector3f;

import com.google.common.collect.MapMaker;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.anubis.client.fx.FxTime;
import rotp.addons.anubis.client.fx.SwordHand;
import rotp.core.client.entityanim.RotpAnimDefinition;
import rotp.core.client.entityanim.pose.AnimFramePose;
import rotp.core.client.entityrender.stand.StandEntityRenderState;
import rotp.core.compat.v1_21_4.missingmethods.Model_1_21_2plus;
import rotp.core.compat.v1_21_4.renderstate.RenderStateCrutches;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.MathUtil;

/**
 * The sword arm of a Stand that would have the blade before its own chest in the stance its model draws: whenever it is in that stance,
 * the arm hangs down instead. Every other pose stays what it is, and the arm goes from one to the other without a jump. Which Stand
 * that is, and both places of the arm, stand in the Stand's own file ({@link BodyClips#restWithSword}). Render thread only.
 */
public final class RestingArm {
    /** An arm turned no farther than this from the model's own stance is in it, or as good as back in it. */
    private static final float IN_ITS_STANCE_DEGREES = 30;
    private static final float TO_REST_TICKS = 4;
    private static final float OUT_OF_REST_TICKS = 2;
    /** Whoever has not seen it for so long does not see the end of what it did then. */
    private static final float FORGOTTEN_UNSEEN_TICKS = 5;

    /** By identity: the game takes two entities with the same id for equal. */
    private static final Map<StandEntity, RestingArm> ARMS = new MapMaker().weakKeys().makeMap();
    private static final Vector3f KEY = new Vector3f();
    /** The arm of the Stand that was posed last, null if that one has none, and the Stand's id. */
    @Nullable
    private static RestingArm posedLast;
    private static int posedLastId;

    private final RotpAnimDefinition clip;
    private final AnimFramePose ownStance = new AnimFramePose();
    private final AnimFramePose hanging = new AnimFramePose();
    private AnimFramePose shown;
    /** Where the arm was when it was last sent elsewhere, and where it was sent: the way between them fades. */
    private AnimFramePose from;
    private AnimFramePose to;
    private boolean rests;
    private float sentAt;
    private float shownAt;

    private RestingArm(RotpAnimDefinition clip, EntityModel<?> model, float now) {
        this.clip = clip;
        clip.calcAnimPose(null, null, 0, 1, ownStance, KEY);
        clip.calcAnimPose(null, null, clip.lengthInSeconds, 1, hanging, KEY);
        shown = drawn(model);
        from = shown;
        to = shown;
        sentAt = now;
        shownAt = now;
    }

    /** Between the pose a model has given itself and its drawing. Nothing without the sword, and nothing for nearly every Stand. */
    public static void pose(LivingEntity being, EntityModel<?> model) {
        if (!(being instanceof StandEntity stand)) {
            return;
        }
        InteractionHand hand = SwordHand.of(stand);
        RotpAnimDefinition clip = hand == null ? null : BodyClips.restWithSword(stand, hand);
        if (clip == null) {
            ARMS.remove(stand);
            posedLast = null;
            return;
        }
        float partialTick = FxTime.partialOf(stand);
        float now = stand.tickCount + partialTick;
        RestingArm arm = ARMS.get(stand);
        if (arm == null || arm.clip != clip) {
            arm = new RestingArm(clip, model, now);
            ARMS.put(stand, arm);
        }
        AnimFramePose drawn = arm.drawn(model);
        arm.follow(drawn, !BodyClips.isOnItsLegs(stand) && !BodyClips.isPosed(stand, partialTick) && arm.isInItsStance(drawn), now);
        arm.apply(model);
        posedLast = arm;
        posedLastId = stand.getId();
    }

    /**
     * After the core has let a model pose itself once more within one drawing: the arm is again where {@link #pose} has shown it, for
     * whatever is still to be drawn, the sword first of all. Only for the Stand being drawn; a drawing without an entity has no id.
     */
    public static void putBack(EntityModel<?> model) {
        StandEntityRenderState drawn = RenderStateCrutches.currentStandEntityRenderState;
        if (posedLast != null && drawn != null && drawn.entityId == posedLastId) {
            posedLast.apply(model);
        }
    }

    private void follow(AnimFramePose drawn, boolean restsNow, float now) {
        AnimFramePose wanted = restsNow ? hanging : drawn;
        if (now < shownAt || now - shownAt > FORGOTTEN_UNSEEN_TICKS) {
            from = wanted.deepCopy();
            to = from;
            sentAt = now;
        } else if (restsNow != rests) {
            from = shown;
            to = wanted.deepCopy();
            sentAt = now;
        }
        rests = restsNow;
        shownAt = now;
        float share = Mth.clamp((now - sentAt) / (rests ? TO_REST_TICKS : OUT_OF_REST_TICKS), 0, 1);
        shown = wanted.deepCopy();
        shown.addDifference(from, to, 1 - share * share * (3 - 2 * share));
    }

    /** The bones of the clip as the model has them now, in the clip's own terms. */
    private AnimFramePose drawn(EntityModel<?> model) {
        AnimFramePose drawn = new AnimFramePose();
        for (String bone : hanging.pose.keySet()) {
            part(model, bone).ifPresent(part -> {
                PartPose initial = part.getInitialPose();
                drawn.getForModelPart(bone).rotationOffset.set(part.xRot - initial.xRot, part.yRot - initial.yRot, part.zRot - initial.zRot);
            });
        }
        return drawn;
    }

    private boolean isInItsStance(AnimFramePose drawn) {
        float most = IN_ITS_STANCE_DEGREES * Mth.DEG_TO_RAD;
        return ownStance.pose.entrySet().stream().allMatch(bone -> {
            Vector3f there = bone.getValue().rotationOffset;
            Vector3f here = drawn.getForModelPart(bone.getKey()).rotationOffset;
            return Math.abs(MathUtil.wrapRadians(here.x - there.x)) < most && Math.abs(MathUtil.wrapRadians(here.y - there.y)) < most
                    && Math.abs(MathUtil.wrapRadians(here.z - there.z)) < most;
        });
    }

    private void apply(EntityModel<?> model) {
        shown.pose.forEach((bone, frame) -> part(model, bone).ifPresent(part -> {
            PartPose initial = part.getInitialPose();
            part.xRot = initial.xRot + frame.rotationOffset.x;
            part.yRot = initial.yRot + frame.rotationOffset.y;
            part.zRot = initial.zRot + frame.rotationOffset.z;
        }));
    }

    private static Optional<ModelPart> part(EntityModel<?> model, String bone) {
        return ((Model_1_21_2plus) model).jojo_ripples$getAnyDescendantWithName(bone);
    }
}
