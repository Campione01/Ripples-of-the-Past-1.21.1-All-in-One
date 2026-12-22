package rotp.core.subsystems.soul.client;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import rotp.core.subsystems.soul.SoulAscensionMotion;
import rotp.core.subsystems.soul.SoulAscensionMotion.Pose;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * The pose an ascending soul's model takes (SoulForm): every joint as the key frame has it, the outer layers with the
 * body under them, the whole leaning about the chest toward where it faces; the shape kept to hide the glow behind it
 * under a shader pack (SoulPackLate) the body as drawn; and the model, which every entity of its renderer is drawn
 * with, put back to the last bit as it stood before.
 */
public final class SoulFormSmokeTest {
	private static final Path FORM = Path.of("src/main/java/rotp/core/subsystems/soul/client/SoulForm.java");
	private static final Path LATE = Path.of("src/main/java/rotp/core/subsystems/soul/client/SoulPackLate.java");
	private static final int[] KEY_FRAMES = {0, 24, 56, 96, 122, 140, 164, 200};
	private static final List<String> FAULTS = new ArrayList<>();

	private SoulFormSmokeTest() {}

	public static void run() throws IOException {
		FAULTS.clear();
		player();
		humanoid();
		drawnInThePose();
		keptAsDrawn();
		lean();
		if (!FAULTS.isEmpty()) {
			throw new AssertionError("The soul's posed model: " + String.join("; ", FAULTS));
		}
	}

	public static void main(String[] args) throws IOException {
		run();
		System.out.println("The soul's posed model: joints, outer layers, the lean and the model put back checked");
	}

	private static PlayerModel<LivingEntity> playerModel(boolean slim) {
		return new PlayerModel<>(LayerDefinition.create(PlayerModel.createMesh(CubeDeformation.NONE, slim), 64, 64).bakeRoot(),
				slim);
	}

	private static void player() {
		for (boolean slim : new boolean[] {false, true}) {
			PlayerModel<LivingEntity> model = playerModel(slim);
			// as the last player drawn left it: sneaking, bent, swinging, its sleeves not where its arms are
			model.crouching = true;
			model.body.setRotation(0.5F, 0.1F, 0.0F);
			model.head.setPos(0.0F, 4.2F, 0.0F);
			model.head.xScale = 1.5F;
			model.rightArm.setRotation(-1.2F, 0.3F, 0.2F);
			model.rightArm.setPos(-5.0F, 5.2F, 0.0F);
			model.leftLeg.setRotation(0.7F, 0.0F, -0.1F);
			model.leftLeg.z = 4.0F;
			model.jacket.setRotation(0.4F, 0.0F, 0.0F);
			model.leftSleeve.yScale = 0.5F;
			List<Vec3> before = vertices(model);
			for (int tick : KEY_FRAMES) {
				Pose pose = SoulAscensionMotion.humanoidPose(tick, tick, 1.0F, null);
				SoulForm.Joints joints = new SoulForm.Joints(model);
				check(!model.crouching, "a soul drawn after a sneaking player is bent as one");
				joints.take(pose);
				joints(model, pose, tick);
				follows("jacket", model.jacket, model.body, tick);
				follows("right sleeve", model.rightSleeve, model.rightArm, tick);
				follows("left sleeve", model.leftSleeve, model.leftArm, tick);
				follows("right trouser leg", model.rightPants, model.rightLeg, tick);
				follows("left trouser leg", model.leftPants, model.leftLeg, tick);
				check(!vertices(model).equals(before), "the pose at tick " + tick + " moves nothing");
				joints.restore();
				check(model.crouching && vertices(model).equals(before), "after the pose at tick " + tick
						+ " the shared model is not as it stood");
			}
		}
	}

	private static void humanoid() {
		HumanoidModel<LivingEntity> model = new HumanoidModel<>(LayerDefinition.create(
				HumanoidModel.createMesh(CubeDeformation.NONE, 0.0F), 64, 32).bakeRoot());
		model.leftArm.setRotation(-0.4F, 0.0F, 0.0F);
		List<Vec3> before = vertices(model);
		SoulForm.Joints joints = new SoulForm.Joints(model);
		joints.take(SoulAscensionMotion.humanoidPose(164.0D, 164.0D, 1.0F, null));
		joints(model, SoulAscensionMotion.humanoidPose(164.0D, 164.0D, 1.0F, null), 164);
		joints.restore();
		check(!model.crouching && vertices(model).equals(before), "a humanoid model is not put back as it stood");
	}

	private static String compact(Path file) throws IOException {
		return Files.readString(file, StandardCharsets.UTF_8).replaceAll("//[^\n]*", "").replaceAll("\\s+", "");
	}

	// The shape kept to hide the glow is the body as drawn: drawn again, at once, while the model holds the pose, so
	// the same vertices of all twelve parts, sleeves, trouser legs, jacket and hat with them.
	private static void keptAsDrawn() throws IOException {
		String code = compact(FORM);
		int posed = code.indexOf("if(joints!=null){joints.take(pose);}");
		int drawn = code.indexOf("model.renderToBuffer(poseStack,buffers.getBuffer(renderType),");
		int kept = code.indexOf("SoulPackLate.keepForm(livingRenderer.getTextureLocation(entity),"
				+ "form->model.renderToBuffer(poseStack,form,");
		int restored = code.indexOf("finally{poseStack.popPose();");
		boolean atOnce = compact(LATE).contains("form.accept(vertices);MeshDatamesh=vertices.build();");
		check(posed >= 0 && drawn > posed && kept > drawn && restored > kept && atOnce,
				"the shape kept to hide the glow is not taken at once, while the model holds its pose: " + posed + ", "
						+ drawn + ", " + kept + ", " + restored);

		for (boolean slim : new boolean[] {false, true}) {
			PlayerModel<LivingEntity> model = playerModel(slim);
			List<Vec3> standing = vertices(model);
			for (int tick : new int[] {56, 122, 164}) {
				Pose pose = SoulAscensionMotion.humanoidPose(tick, tick, 1.0F, null);
				PoseStack stack = new PoseStack();
				SoulForm.lean(stack, pose, SoulAscensionMotion.HUMANOID_PIVOT);
				SoulForm.Joints joints = new SoulForm.Joints(model);
				joints.take(pose);
				Vertices body = new Vertices();
				model.renderToBuffer(stack, body, 0, 0, -1);
				Vertices shape = new Vertices();
				Consumer<VertexConsumer> form = into -> model.renderToBuffer(stack, into, 0, 0, -1);
				form.accept(shape);
				joints.restore();
				// a part is a box of six quads
				check(shape.at.size() == 12 * 24 && shape.at.equals(body.at), "at tick " + tick
						+ " the shape kept to hide the glow has " + shape.at.size() + " vertices, not the drawn body's "
						+ body.at.size());
				for (int part = 0; part < 12; part++) {
					int from = part * 24;
					check(!shape.at.subList(from, from + 24).equals(standing.subList(from, from + 24)),
							"at tick " + tick + " part " + part + " of the kept shape stands unposed");
				}
			}
		}
	}

	// Read from the source: the drawing needs a renderer, which a smoke run lacks.
	private static void drawnInThePose() throws IOException {
		String code = compact(FORM);
		int held = code.indexOf("Jointsjoints=pose!=null&&humanoid!=null?newJoints(humanoid):null;");
		int set = code.indexOf("model.setupAnim(entity,");
		int posed = code.indexOf("if(joints!=null){joints.take(pose);}");
		int drawn = code.indexOf("model.renderToBuffer(poseStack,buffers.getBuffer(renderType),");
		int restored = code.indexOf("finally{poseStack.popPose();model.young=young;model.riding=riding;"
				+ "model.attackTime=attackTime;if(joints!=null){joints.restore();}}");
		check(held >= 0 && set > held && posed > set && drawn > posed && restored > drawn,
				"a soul is not drawn in its pose, set after the model's own, with the shared model put back whatever happens: "
						+ held + ", " + set + ", " + posed + ", " + drawn + ", " + restored);
	}

	private static void joints(HumanoidModel<?> model, Pose pose, int tick) {
		turned("head", model.head, pose.headPitch(), pose.headYaw(), 0.0F, tick);
		turned("body", model.body, 0.0F, 0.0F, 0.0F, tick);
		turned("right arm", model.rightArm, pose.rightArmX(), pose.rightArmY(), pose.rightArmZ(), tick);
		turned("left arm", model.leftArm, pose.leftArmX(), pose.leftArmY(), pose.leftArmZ(), tick);
		turned("right leg", model.rightLeg, pose.rightLegX(), 0.0F, pose.rightLegZ(), tick);
		turned("left leg", model.leftLeg, pose.leftLegX(), 0.0F, pose.leftLegZ(), tick);
		follows("hat", model.hat, model.head, tick);
	}

	private static void turned(String name, ModelPart part, float x, float y, float z, int tick) {
		check(Math.abs(part.xRot - x * Mth.DEG_TO_RAD) < 1.0E-6F && Math.abs(part.yRot - y * Mth.DEG_TO_RAD) < 1.0E-6F
				&& Math.abs(part.zRot - z * Mth.DEG_TO_RAD) < 1.0E-6F, "at tick " + tick + " the " + name + " is turned "
						+ part.xRot + ", " + part.yRot + ", " + part.zRot + "; the pose has " + x + ", " + y + ", " + z
						+ " degrees");
	}

	private static void follows(String name, ModelPart outer, ModelPart inner, int tick) {
		check(outer.x == inner.x && outer.y == inner.y && outer.z == inner.z && outer.xRot == inner.xRot
				&& outer.yRot == inner.yRot && outer.zRot == inner.zRot && outer.xScale == inner.xScale
				&& outer.yScale == inner.yScale && outer.zScale == inner.zScale, "at tick " + tick + " the " + name
						+ " does not follow the body under it");
	}

	private static void lean() {
		float pivot = SoulAscensionMotion.HUMANOID_PIVOT;
		for (float bodyYaw : new float[] {0.0F, 90.0F, -155.0F}) {
			for (int tick : KEY_FRAMES) {
				Pose pose = SoulAscensionMotion.humanoidPose(tick, 0.0D, 1.0F, null);
				PoseStack stack = new PoseStack();
				stack.mulPose(Axis.YP.rotationDegrees(180.0F - bodyYaw));
				SoulForm.lean(stack, pose, pivot);
				Vec3 facing = SoulAscensionMotion.heading(bodyYaw);
				Vec3 chest = new Vec3(stack.last().pose().transformPosition(new Vector3f(0.0F, pivot, 0.0F)));
				Vec3 crown = new Vec3(stack.last().pose().transformPosition(new Vector3f(0.0F, pivot + 0.9F, 0.0F)));
				double lean = Math.toRadians(pose.lean());
				check(chest.distanceTo(new Vec3(0.0D, pivot, 0.0D)) < 1.0E-5D && crown.distanceTo(
						facing.scale(0.9D * Math.sin(lean)).add(0.0D, pivot + 0.9D * Math.cos(lean), 0.0D)) < 1.0E-5D,
						"facing " + bodyYaw + " at tick " + tick + " a lean of " + pose.lean() + " puts the chest at " + chest
								+ " and the head at " + crown + "; the chest stays, the head goes toward " + facing);
			}
		}
		// the roll turns about the chest too, and the bob lifts the whole
		Pose swaying = SoulAscensionMotion.humanoidPose(22.5D, 22.5D, 1.0F, null);
		PoseStack stack = new PoseStack();
		SoulForm.lean(stack, swaying, pivot);
		Vec3 chest = new Vec3(stack.last().pose().transformPosition(new Vector3f(0.0F, pivot, 0.0F)));
		Vec3 crown = new Vec3(stack.last().pose().transformPosition(new Vector3f(0.0F, pivot + 0.9F, 0.0F)));
		check(swaying.bob() > 0.05F && chest.distanceTo(new Vec3(0.0D, pivot + swaying.bob(), 0.0D)) < 1.0E-5D
				&& Math.abs(Math.abs(crown.x) - 0.9D * Math.sin(Math.toRadians(2.2D))) < 1.0E-3D, "swaying the chest is at "
						+ chest + " and the head at " + crown + "; bobbing " + swaying.bob() + ", rolling " + swaying.roll());
	}

	// every vertex the model draws as it stands
	private static List<Vec3> vertices(HumanoidModel<?> model) {
		Vertices drawn = new Vertices();
		model.renderToBuffer(new PoseStack(), drawn, 0, 0, -1);
		return drawn.at;
	}

	private static void check(boolean condition, String fault) {
		if (!condition && FAULTS.size() < 12) {
			FAULTS.add(fault);
		}
	}

	private static final class Vertices implements VertexConsumer {
		private final List<Vec3> at = new ArrayList<>();

		@Override
		public VertexConsumer addVertex(float x, float y, float z) {
			at.add(new Vec3(x, y, z));
			return this;
		}

		@Override
		public VertexConsumer setColor(int red, int green, int blue, int alpha) {
			return this;
		}

		@Override
		public VertexConsumer setUv(float u, float v) {
			return this;
		}

		@Override
		public VertexConsumer setUv1(int u, int v) {
			return this;
		}

		@Override
		public VertexConsumer setUv2(int u, int v) {
			return this;
		}

		@Override
		public VertexConsumer setNormal(float x, float y, float z) {
			return this;
		}
	}
}
