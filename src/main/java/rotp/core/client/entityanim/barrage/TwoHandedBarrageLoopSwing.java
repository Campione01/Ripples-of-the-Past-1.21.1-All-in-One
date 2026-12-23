package rotp.core.client.entityanim.barrage;

import rotp.core.client.entityanim.RotpAnimDefinition;
import rotp.core.client.entityanim.PreFrameEntityAnimCalc.LivingAnimState;
import rotp.core.client.entityanim.barrage.BarrageSwings.BarrageSwing;
import rotp.core.client.entityanim.molang.AnimMolangQuery.AnimMolangVariables;
import rotp.core.client.entityanim.playerbend.ArmsFollowPitch;
import rotp.core.client.entityanim.playerbend.IPlayerBendModel;
import rotp.core.client.entityrender.stand.AfterimageWeapons;
import rotp.core.client.entityrender.stand.StandOutlineBuffers;
import rotp.core.client.util.functions.RGBUtil;
import rotp.core.config.client.BarrageAfterimageStyle;
import rotp.core.config.client.ClientModSettings;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.MathUtil;
import rotp.core.util.functions.UtilFunctions;
import rotp.core.compat.v1_21_4.missingmethods.Model_1_21_2plus;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

public class TwoHandedBarrageLoopSwing extends BarrageSwing {
	protected float animTimeOffset;
	protected final HumanoidArm side;
	protected final Vec3 offset;
	protected final float offsetRoll;
	
	public static float loopLen = 4;

	public TwoHandedBarrageLoopSwing(RotpAnimDefinition barrageAnim, LivingEntity entity, 
			float startingAnim, float animMax, HumanoidArm side, double maxOffset, float animTimeOffset) {
		super(barrageAnim, startingAnim, animMax);
		this.animTimeOffset = animTimeOffset;
		this.side = side;
		double upOffset = (RANDOM.nextDouble() - 0.5) * maxOffset;
		double leftOffset = RANDOM.nextDouble() * maxOffset / 2;
		double frontOffset = RANDOM.nextDouble() * 0.5;
		if (side == HumanoidArm.RIGHT) {
			leftOffset *= -1;
		}
		offset = new Vec3(leftOffset, upOffset, frontOffset);
		offsetRoll = AfterimageStyleMath.offsetRoll(upOffset, leftOffset, maxOffset);
	}

	public static void addSwings(BarrageSwings swings, RotpAnimDefinition barrageAnim, 
			LivingEntity entity, float entityTicks, float animTimeSecs) {
		if (!isPerformingBarrage(entity)) return;
		float ticks = entityTicks;
		float lastLoop = swings.loopLast;
		float loop = ticks / loopLen;
		if (swings.isBarragingAnim && loop > lastLoop) {
			float hits = swings.barrageSwingsPerSecond / 20F * Math.min(loop - lastLoop, 1) * loopLen;
			int swingsToAdd = MathUtil.fractionRandomInc(hits);
			if (swingsToAdd > 0) {
				HumanoidArm side = getPunchingArm(entity);
				double maxOffset = 1 - swings.barragePrecision / 40;
			if (RANDOM.nextBoolean()) side = side.getOpposite();

				for (int i = 0; i < swingsToAdd; i++) {
				if (swings.onlyArm != null) side = swings.onlyArm;
				float x = ((float) i + (RANDOM.nextFloat() - 0.5F) * 0.4F) / swingsToAdd;
					float f = x * loopLen * 0.5F;
					float addTime = strokeAtMiddle(barrageAnim, entity, side, animTimeSecs);
					swings.barrageSwings.add(new TwoHandedBarrageLoopSwing(
							barrageAnim, entity, f, loopLen, side, maxOffset, addTime));
					side = side.getOpposite();
				}
			}
		}
		swings.loopLast = loop;
	}

	/**
	 * A Stand's swing shows its arm's fist furthest out at its middle, when the swing is furthest out too: the clip's own
	 * arm keys say when that is. A clip without a stroke of that arm, and a player's clip, keep the 1.16 reckoning: a
	 * stroke every 4 ticks, right arm first.
	 */
	private static float strokeAtMiddle(RotpAnimDefinition barrageAnim, LivingEntity entity, HumanoidArm side, float animTimeSecs) {
		float middle = loopLen * 0.5F;
		if (entity instanceof StandEntity) {
			float stroke = barrageAnim.armStrokeSeconds(side, barrageAnim.clock.elapsed(middle));
			if (!Float.isNaN(stroke)) {
				return stroke * 20 / barrageAnim.clock.speed - middle;
			}
		}
		return (side == HumanoidArm.LEFT ? middle : 0) + (animTimeSecs - animTimeSecs % loopLen);
	}

	/** The player's afterimage style; the default one before the settings are loaded (an offline render). */
	private static BarrageAfterimageStyle afterimageStyle() {
		BarrageAfterimageStyle style = ClientModSettings.getInstance() != null
				? ClientModSettings.getSettingsReadOnly().barrageAfterimageStyle : null;
		return style != null ? style : BarrageAfterimageStyle.DEFAULT;
	}

	private static boolean isPerformingBarrage(LivingEntity entity) {
		return LivingComponentAction.getCurEntityAction(entity) != null
				&& LivingComponentAction.getCurEntityAction(entity).getPhase() == ActionPhase.PERFORM;
	}

	private static HumanoidArm getPunchingArm(LivingEntity entity) {
		if (entity instanceof StandEntity stand) {
			InteractionHand punchingHand = stand.getPunchingHand();
			return UtilFunctions.getHandSide(stand, punchingHand);
		}
		return entity.getMainArm();
	}

	@Override
	public void poseAndRender(EntityModel<?> model, 
			PoseStack poseStack, VertexConsumer buffer, 
			int packedLight, int packedOverlay, int color, float xRot) {
		AfterimageArm standArm = BarrageSwings.standArm(model, side);
		if (standArm == null && !BarrageSwings.setOnlyOneArmVisible(model, side)) {
			return;
		}
		float loopCompletion = ticks / ticksMax;
		float swingAmount = AfterimageStyleMath.swingAmount(loopCompletion);
		BarrageAfterimageStyle style = afterimageStyle();
		double zAdditional = 0.5 * swingAmount;
		Vec3 offsetRot = new Vec3(offset.x, -offset.y, offset.z + zAdditional).xRot(xRot * MathUtil.DEG_TO_RAD);
		poseStack.pushPose();
		poseStack.translate(offsetRot.x, offsetRot.y, -offsetRot.z);
		
		LivingAnimState animState = LivingAnimState.reusedInstance;
		animState.reset();
		animState.actionPhase = ActionPhase.PERFORM;
		animState.phaseTime = ticks + animTimeOffset;
		AnimMolangVariables molangVariables = AnimMolangVariables.set(xRot, 0, 0);
		
		// 1.16 KosmXPlayerBarrageAnim.poseModel: the arm shows the clip tick of its own swing
		float seconds = barrageAnim.clock.pingPong
				? barrageAnim.clock.afterimageSeconds(loopCompletion, side == HumanoidArm.RIGHT)
				: barrageAnim.getAnimTime(animState);
		if (standArm != null) {
			standArm.pose(barrageAnim, molangVariables, seconds, AfterimageStyleMath.convergence(style, swingAmount),
					AfterimageStyleMath.coneRoll(style, offsetRoll));
		}
		else {
			barrageAnim.animate(model, molangVariables, null, seconds, 1);
		}
		ModelPart arm = BarrageSwings.getNoXRotArm(model, side);
		// 1.16 KosmXPlayerBarrageAnim: afterimage arms follow the look pitch as well
		Vector3f armAngles = new Vector3f(arm.xRot, arm.yRot, arm.zRot);
		if (standArm == null) {
			// a Stand's arm has closed in its own pose, before its pitch; a player's closes here, before the pitch follow
			AfterimageStyleMath.converge(style, armAngles, swingAmount, offsetRoll);
		}
		ArmsFollowPitch.tiltArms(barrageAnim.instructionTimelines, xRot, armAngles, null);
		// a Stand's clip turns the arm with the look through an xrot bone, which a suit worn on a player's model does not have
		if (model instanceof IPlayerBendModel && barrageAnim.boneChannels(side == HumanoidArm.LEFT ? "left_arm_xrot" : "right_arm_xrot") != null) {
			ArmsFollowPitch.rotateAngles(armAngles, xRot * MathUtil.DEG_TO_RAD);
		}
		arm.xRot = armAngles.x;
		arm.yRot = armAngles.y;
		arm.zRot = armAngles.z;
		
		// a Stand model turns its arms with its own body bone; the player's body bone is outside the model
		if (model instanceof IPlayerBendModel bends) {
			poseStack.mulPose(AfterimageBodyTwist.takeSwing(bends.jojo_ripples$animMainBody().yRot));
		}
		
		// XXX (barrage anim) some layers are not translucent (armor, clothes, mannequin model, etc.)
		float alpha = AfterimageStyleMath.alpha(style, swingAmount);
		color = RGBUtil.scaleAlpha(color, alpha);
		AfterimageWeapons.note(model, side, poseStack, alpha);
		ModelPart drawn = standArm != null ? standArm.enter(poseStack) : ((Model_1_21_2plus) model).jojo_ripples$root();
		StandOutlineBuffers.beginSwing(alpha);
		try {
			drawn.render(poseStack, buffer, packedLight, packedOverlay, color);
		}
		finally {
			StandOutlineBuffers.endSwing();
		}
		poseStack.popPose();
	}
}
