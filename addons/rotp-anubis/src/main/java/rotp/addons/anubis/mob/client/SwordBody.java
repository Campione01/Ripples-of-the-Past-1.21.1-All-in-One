package rotp.addons.anubis.mob.client;

import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import com.google.common.collect.MapMaker;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.IllagerModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.VillagerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemDisplayContext;
import rotp.addons.anubis.api.HolderAct;
import rotp.addons.anubis.grip.GripView;
import rotp.addons.anubis.grip.Grips;
import rotp.addons.anubis.mob.MobSetup;
import rotp.addons.anubis.mob.Stance;
import rotp.addons.anubis.strike.MoveView;
import rotp.core.api.client.time.ClientEntityClockRates;
import rotp.core.powersystem.entityaction.ActionPhase;

/**
 * The body of a creature or villager the sword has, as one sees it: stiff, the sword arm out in front, everything else dragged after
 * it. One for each of them, from the moment the sword takes them until their body is quite their own again, in their own time: still
 * while time stands still for them. Players and Stands have their own way to hold it. Render thread only.
 */
public final class SwordBody {
    private static final float TAKEN_OR_FREE_IN_TICKS = 6;
    /** In so many ticks it covers about two thirds of the way to the next bearing. */
    private static final float SETTLES_TICKS = 2.5F;
    private static final float LIFTS_TICKS = 1.8F;
    private static final float SINKS_TICKS = 2.2F;
    private static final float CUTS_TICKS = 0.45F;
    private static final float DRAWS_BACK_SHARE_OF_WIND_UP = 0.35F;
    private static final float STAYS_THROUGH_SHARE_OF_RECOVERY = 0.4F;
    /** The game's own swing, which is all another sword than our antique sword has. */
    private static final float PLAIN_SWING_CUTS_SHARE = 0.6F;

    /** Where the shoulders are, to both sides of the neck. */
    private static final float SHOULDER_UNITS = 5;
    private static final float FEET_BELOW_NECK_BLOCKS = 1.5F;
    private static final float HEAD_STAYS_LEVEL_SHARE = 0.85F;
    /** How fast the game's own legs go with the way they cover. */
    private static final float STRIDE_RADIANS = 0.6662F;

    /** The crossed arms of a villager reach neither above their face nor down to their hips; the blade makes up for it. */
    private static final float JOINED_ARMS_LOWEST_DEGREES = 50;
    private static final float JOINED_ARMS_HIGHEST_DEGREES = 110;
    /** Upright before their face; farther back it would go through their head. */
    private static final float JOINED_BLADE_HIGHEST_DEGREES = 176;
    private static final float JOINED_ARMS_TURN_SHARE = 0.5F;
    private static final float JOINED_HANDS_UNITS = 6;

    /** The middle of the fist from where the game puts a held thing, in the frame it draws it in. */
    private static final float FIST_Y_UNITS = -2;
    private static final float FIST_Z_UNITS = 2.46F;

    /** By identity: the game takes two creatures with the same id for equal, and one comes back as another after it was out of sight. */
    private static final Map<LivingEntity, SwordBody> BODIES = new MapMaker().weakKeys().makeMap();
    /** One model draws all creatures of a kind, and those with a root of their own do not put everything back themselves. */
    private static final Set<HierarchicalModel<?>> BENT = Collections.newSetFromMap(new WeakHashMap<>());

    private Bearing now;
    private float ageInTicks;
    /** 0 their own body, 1 quite the sword's. */
    private float taken;
    private HumanoidArm swordArm = HumanoidArm.RIGHT;
    private float stride;
    private float trembleDegrees;

    private SwordBody(Bearing now, float ageInTicks) {
        this.now = now;
        this.ageInTicks = ageInTicks;
    }

    // -- What the game's drawing asks -------------------------------------------------------------------------------------

    /**
     * Between the pose a model has given itself and its drawing. Nothing for anybody the sword has not.
     *
     * @param stack in the space of the model: a turn here turns the whole body with all it wears
     */
    public static void pose(LivingEntity being, EntityModel<?> model, PoseStack stack, float partialTick) {
        if (!BENT.isEmpty() && model instanceof HierarchicalModel<?> shared && BENT.remove(shared)) {
            straighten(shared);
        }
        SwordBody body = being instanceof Mob mob ? follow(mob, partialTick) : null;
        if (body != null && body.bend(model) && !being.isPassenger()) {
            stack.rotateAround(Axis.XP.rotationDegrees(body.now.leans() * body.share()), 0, FEET_BELOW_NECK_BLOCKS, 0);
        }
    }

    /** Clothes that are a model of their own have just posed themselves like the game's creature: they go along with the body instead. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void dress(LivingEntity being, EntityModel<?> body, EntityModel<?> clothes) {
        if (shareOf(being) > 0 && body instanceof HumanoidModel posed && clothes instanceof HumanoidModel worn) {
            posed.copyPropertiesTo(worn);
        }
    }

    /** Before a held thing is drawn: a blade at a right angle to an outstretched arm would stand like a torch. */
    public static void bendWrist(LivingEntity being, HumanoidArm arm, PoseStack stack) {
        SwordBody body = BODIES.isEmpty() ? null : BODIES.get(being);
        if (body != null && body.swordArm == arm) {
            body.turnBlade(stack, body.now.along());
        }
    }

    /** Draws the sword in the outstretched hands of a villager. False for everybody else: then the game draws it as it always does. */
    public static boolean drawInJoinedHands(LivingEntity being, EntityModel<?> model, ItemInHandRenderer renderer, PoseStack stack,
            MultiBufferSource buffers, int light) {
        SwordBody body = BODIES.isEmpty() ? null : BODIES.get(being);
        InteractionHand hand = body == null ? null : Grips.handWithSpirit(being);
        if (hand == null || !(model instanceof VillagerModel<?> villager)) {
            return false;
        }
        stack.pushPose();
        villager.root().getChild("arms").translateAndRotate(stack);
        // From here as the game does it for every other hand.
        stack.mulPose(Axis.XP.rotationDegrees(-90));
        stack.mulPose(Axis.YP.rotationDegrees(180));
        stack.translate(0, 0.125F, -JOINED_HANDS_UNITS / 16);
        body.turnBlade(stack, body.joinedBladeAlong());
        renderer.renderItem(being, being.getItemInHand(hand), ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, false, stack, buffers, light);
        stack.popPose();
        return true;
    }

    /** How far the sword has them, 0 for not at all to 1. */
    static float shareOf(LivingEntity being) {
        SwordBody body = BODIES.isEmpty() ? null : BODIES.get(being);
        return body == null ? 0 : body.share();
    }

    private float share() {
        return taken * taken * (3 - 2 * taken);
    }

    // -- What it does -----------------------------------------------------------------------------------------------------

    @Nullable
    private static SwordBody follow(Mob mob, float partialTick) {
        boolean held = GripView.of(mob) != null;
        SwordBody body = BODIES.isEmpty() ? null : BODIES.get(mob);
        if (body == null) {
            if (!held) {
                return null;
            }
            body = new SwordBody(aim(mob, partialTick).bearing(), ClientEntityClockRates.ageInTicks(mob, partialTick));
            BODIES.put(mob, body);
        }
        body.goOn(mob, held, partialTick);
        if (!held && body.taken == 0) {
            BODIES.remove(mob);
            return null;
        }
        return body;
    }

    private void goOn(Mob mob, boolean held, float partialTick) {
        float age = ClientEntityClockRates.ageInTicks(mob, partialTick);
        float ticks = Math.max(age - ageInTicks, 0);
        ageInTicks = age;
        taken = Mth.approach(taken, held ? 1 : 0, ticks / TAKEN_OR_FREE_IN_TICKS);
        InteractionHand hand = Grips.handWithSpirit(mob);
        if (hand != null) {
            swordArm = hand == InteractionHand.MAIN_HAND ? mob.getMainArm() : mob.getMainArm().getOpposite();
        }
        Aim aim = aim(mob, partialTick);
        now = now.toward(aim.bearing(), 1 - (float) Math.exp(-ticks / aim.ticks()));
        stride = now.strides() * pace(mob, partialTick) * Mth.cos(mob.walkAnimation.position(partialTick) * STRIDE_RADIANS);
        // Two that never meet, so that no eye finds a rhythm in it.
        trembleDegrees = 0.5F * Mth.sin(age * 1.9F) + 0.35F * Mth.sin(age * 2.7F + 1);
    }

    private static float pace(Mob mob, float partialTick) {
        return Math.min(mob.walkAnimation.speed(partialTick), 1);
    }

    /** @param ticks how fast it goes there: smaller is faster */
    private record Aim(Bearing bearing, float ticks) {}

    private static Aim aim(Mob mob, float partialTick) {
        MoveView move = MoveView.of(mob, partialTick);
        if (move != null) {
            return ofMove(move);
        }
        float plainSwing = mob.getAttackAnim(partialTick);
        if (plainSwing > 0) {
            return plainSwing < PLAIN_SWING_CUTS_SHARE ? new Aim(Bearing.Cut.SLASHES.getFirst().through(), CUTS_TICKS)
                    : new Aim(Bearing.HANGS_LOW, SINKS_TICKS);
        }
        Stance stance = MobSetup.stanceOf(mob);
        if (stance != null) {
            return switch (stance) {
                case LIFTED -> new Aim(Bearing.LIFTED, LIFTS_TICKS);
                case OPEN -> new Aim(Bearing.HANGS_LOW, SINKS_TICKS);
            };
        }
        return new Aim(Bearing.STANDS.toward(Bearing.COMES, pace(mob, partialTick)), SETTLES_TICKS);
    }

    private static Aim ofMove(MoveView move) {
        Bearing.Cut cut = switch (move.act()) {
            case PHASING -> Bearing.Cut.PHASING;
            case DRAW_SLASH -> Bearing.Cut.DRAW_SLASH;
            case GUARD -> null;
            default -> Bearing.Cut.SLASHES.get(move.step() % Bearing.Cut.SLASHES.size());
        };
        if (cut == null) {
            return new Aim(Bearing.GUARDS, LIFTS_TICKS);
        }
        // The dash comes before its stroke.
        if (move.phase() == ActionPhase.WINDUP || move.act() == HolderAct.DRAW_SLASH && move.phase() == ActionPhase.PERFORM) {
            return new Aim(cut.drawnBack(), Math.max(move.phaseLengthTicks() * DRAWS_BACK_SHARE_OF_WIND_UP, CUTS_TICKS));
        }
        return move.phase() == ActionPhase.PERFORM || move.phaseTicks() < move.phaseLengthTicks() * STAYS_THROUGH_SHARE_OF_RECOVERY
                ? new Aim(cut.through(), CUTS_TICKS) : new Aim(Bearing.HANGS_LOW, SINKS_TICKS);
    }

    // -- The parts of the models ------------------------------------------------------------------------------------------

    /** @return false for a model without arms we know */
    private boolean bend(EntityModel<?> model) {
        if (model instanceof HumanoidModel<?> human) {
            boolean right = swordArm == HumanoidArm.RIGHT;
            human.head.xRot -= headBack();
            bendArms(human.body, right ? human.rightArm : human.leftArm, right ? human.leftArm : human.rightArm);
            bendLegs(human.riding, right ? human.rightLeg : human.leftLeg, right ? human.leftLeg : human.rightLeg);
            human.hat.copyFrom(human.head);
            if (human instanceof PlayerModel<?> clothed) {
                clothed.leftSleeve.copyFrom(clothed.leftArm);
                clothed.rightSleeve.copyFrom(clothed.rightArm);
                clothed.leftPants.copyFrom(clothed.leftLeg);
                clothed.rightPants.copyFrom(clothed.rightLeg);
                clothed.jacket.copyFrom(clothed.body);
            }
            return true;
        }
        if (model instanceof IllagerModel<?> illager) {
            BENT.add(illager);
            ModelPart root = illager.root();
            boolean right = swordArm == HumanoidArm.RIGHT;
            root.getChild("arms").visible = false;
            root.getChild("right_arm").visible = true;
            root.getChild("left_arm").visible = true;
            illager.getHead().xRot -= headBack();
            bendArms(root.getChild("body"), root.getChild(right ? "right_arm" : "left_arm"), root.getChild(right ? "left_arm" : "right_arm"));
            bendLegs(illager.riding, root.getChild(right ? "right_leg" : "left_leg"), root.getChild(right ? "left_leg" : "right_leg"));
            return true;
        }
        if (model instanceof VillagerModel<?> villager) {
            BENT.add(villager);
            ModelPart root = villager.root();
            villager.getHead().xRot -= headBack();
            ModelPart arms = root.getChild("arms");
            turn(arms, -joinedArmsRaised() - now.leans() - trembleDegrees, now.outward() * JOINED_ARMS_TURN_SHARE, 0);
            turn(root.getChild("body"), 0, now.shoulderBack() * JOINED_ARMS_TURN_SHARE, 0);
            bendLegs(villager.riding, root.getChild("right_leg"), root.getChild("left_leg"));
            return true;
        }
        return false;
    }

    private float headBack() {
        return now.leans() * HEAD_STAYS_LEVEL_SHARE * share() * Mth.DEG_TO_RAD;
    }

    private float joinedArmsRaised() {
        return Mth.clamp(now.raised(), JOINED_ARMS_LOWEST_DEGREES, JOINED_ARMS_HIGHEST_DEGREES);
    }

    /** The blade points where it would in an arm that reaches farther. */
    private float joinedBladeAlong() {
        float raised = joinedArmsRaised();
        return Math.max(now.along() - now.raised() + raised, raised + 90 - JOINED_BLADE_HIGHEST_DEGREES);
    }

    private void bendArms(ModelPart body, ModelPart sword, ModelPart other) {
        float side = swordArm == HumanoidArm.RIGHT ? 1 : -1;
        float back = now.shoulderBack() * Mth.DEG_TO_RAD;
        turn(body, body.xRot * Mth.RAD_TO_DEG, side * now.shoulderBack(), body.zRot * Mth.RAD_TO_DEG);
        turn(sword, -now.raised() - now.leans() - trembleDegrees, side * now.outward(), 0);
        turn(other, -now.otherRaised() - stride * 0.4F, side * (now.shoulderBack() * 0.5F - now.otherOutward() * 0.3F), -side * now.otherOutward());
        shift(sword, -side * Mth.cos(back) * SHOULDER_UNITS, Mth.sin(back) * SHOULDER_UNITS);
        shift(other, side * Mth.cos(back) * SHOULDER_UNITS, -Mth.sin(back) * SHOULDER_UNITS);
    }

    private void bendLegs(boolean sits, ModelPart sword, ModelPart other) {
        if (!sits) {
            turn(sword, -now.swordLeg() + stride, sword.yRot * Mth.RAD_TO_DEG, sword.zRot * Mth.RAD_TO_DEG);
            turn(other, -now.otherLeg() - stride, other.yRot * Mth.RAD_TO_DEG, other.zRot * Mth.RAD_TO_DEG);
        }
    }

    private void turn(ModelPart part, float xDegrees, float yDegrees, float zDegrees) {
        part.xRot = Mth.lerp(share(), part.xRot, xDegrees * Mth.DEG_TO_RAD);
        part.yRot = Mth.lerp(share(), part.yRot, yDegrees * Mth.DEG_TO_RAD);
        part.zRot = Mth.lerp(share(), part.zRot, zDegrees * Mth.DEG_TO_RAD);
    }

    private void shift(ModelPart arm, float xUnits, float zUnits) {
        arm.x = Mth.lerp(share(), arm.x, xUnits);
        arm.z = Mth.lerp(share(), arm.z, zUnits);
    }

    private void turnBlade(PoseStack stack, float alongDegrees) {
        stack.rotateAround(Axis.XP.rotationDegrees(-alongDegrees * share()), 0, FIST_Y_UNITS / 16, FIST_Z_UNITS / 16);
    }

    /** What such a model does not set anew for the next creature it draws. */
    private static void straighten(HierarchicalModel<?> model) {
        ModelPart root = model.root();
        root.getChild("body").resetPose();
        if (model instanceof IllagerModel<?>) {
            for (String name : new String[] {"right_arm", "left_arm"}) {
                ModelPart arm = root.getChild(name);
                arm.setPos(arm.getInitialPose().x, arm.getInitialPose().y, arm.getInitialPose().z);
            }
        } else {
            root.getChild("arms").resetPose();
        }
    }
}
