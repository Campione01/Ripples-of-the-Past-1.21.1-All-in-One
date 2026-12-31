package rotp.core.impl.stands.hierophant.client;

import java.util.List;
import java.util.stream.Stream;

import rotp.core.client.entityrender.stand.HumanoidPart;
import rotp.core.client.entityrender.stand.StandEntityModel;
import rotp.core.client.entityrender.stand.StandEntityRenderState;
import rotp.core.client.entityrender.stand.StandEntityRenderer;
import rotp.core.client.rendertype.ModRenderTypes;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.util.functions.ClientUtil;
import rotp.core.impl.stands.hierophant.HierophantGreenEntity;
import rotp.core.impl.stands.hierophant.HierophantUnravelling;
import rotp.core.impl.stands.hierophant.PuppetMouth;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Hierophant Green as every Stand is drawn, and its way into a body and out again: part by part, from the legs up, it comes
 * apart into threads that go in at the mouth.
 */
public class HierophantGreenRenderer extends StandEntityRenderer<HierophantGreenEntity, StandEntityRenderState,
		StandEntityModel<HierophantGreenEntity, StandEntityRenderState>> {
	/** A thread's head and its end each take this share of the whole time from the Stand to the mouth. */
	private static final float WAY_SHARE = 0.27F;
	/** This much later than its head a thread's end leaves the Stand. */
	private static final float LENGTH_SHARE = 0.18F;
	private static final int PIECES = 8;
	private static final double SWAY_BLOCKS = 0.12D;
	/** The corners of a thread lie on the pixels of the world around it. */
	private static final double PIXEL_BLOCKS = 1.0D / 16.0D;

	/**
	 * @param part what it is made of: gone from the Stand once the thread has left
	 * @param leavesAt the share of the whole time
	 * @param heightShare where on the Stand it begins, of its height
	 * @param sideBlocks where on the Stand it begins, to its right
	 * @param bowBlocks how far it swings out on its way, to the right
	 */
	private record Thread(HumanoidPart part, float leavesAt, double heightShare, double sideBlocks, double bowBlocks) {}

	private static final List<Thread> THREADS = List.of(
			new Thread(HumanoidPart.LEGS, 0.00F, 0.08D, -0.14D, -0.7D),
			new Thread(HumanoidPart.LEGS, 0.06F, 0.12D, 0.14D, 0.8D),
			new Thread(HumanoidPart.LEGS, 0.12F, 0.36D, -0.10D, 0.3D),
			new Thread(HumanoidPart.LEFT_ARM, 0.20F, 0.60D, -0.38D, -1.0D),
			new Thread(HumanoidPart.RIGHT_ARM, 0.27F, 0.60D, 0.38D, 1.0D),
			new Thread(HumanoidPart.BODY, 0.34F, 0.50D, 0.08D, -0.4D),
			new Thread(HumanoidPart.BODY, 0.42F, 0.72D, -0.12D, 0.5D),
			new Thread(HumanoidPart.HEAD, 0.55F, 0.90D, 0.00D, -0.2D));

	private final ModelPart threadPiece = HGStringAbstractRenderer.createStringSegment();
	private float alpha = 1.0F;

	public HierophantGreenRenderer(EntityRendererProvider.Context context) {
		super(context);
	}

	@Override
	public void extractRenderState(HierophantGreenEntity hierophant, StandEntityRenderState renderState, float partialTick) {
		super.extractRenderState(hierophant, renderState, partialTick);
		alpha = renderState.alpha;
		float share = hierophant.unravelling().share(partialTick);
		if (share > 0.0F) {
			renderState.visibleParts = stillWhole(renderState.visibleParts, share);
			renderState.classicSolidParts = stillWhole(renderState.classicSolidParts, share);
			renderState.classicOutlineParts = stillWhole(renderState.classicOutlineParts, share);
		}
	}

	private static HumanoidPart[] stillWhole(HumanoidPart[] parts, float share) {
		return Stream.of(parts)
				.filter(part -> THREADS.stream().anyMatch(thread -> thread.part == part && share < thread.leavesAt))
				.toArray(HumanoidPart[]::new);
	}

	/** Its user looks at whom it goes into, often with the Stand itself out of the picture. */
	@Override
	public boolean shouldRender(HierophantGreenEntity hierophant, Frustum frustum, double camX, double camY, double camZ) {
		LivingEntity body = hierophant.unravelling().body();
		return super.shouldRender(hierophant, frustum, camX, camY, camZ)
				|| body != null && frustum.isVisible(new AABB(hierophant.position(), body.getEyePosition()).inflate(1.0D));
	}

	@Override
	public void render(HierophantGreenEntity hierophant, float entityYaw, float partialTicks, PoseStack poseStack,
			MultiBufferSource bufferSource, int light) {
		super.render(hierophant, entityYaw, partialTicks, poseStack, bufferSource, light);
		HierophantUnravelling unravelling = hierophant.unravelling();
		LivingEntity body = unravelling.body();
		float share = unravelling.share(partialTicks);
		if (body == null || share <= 0.0F || share >= 1.0F || alpha <= 0.0F
				|| hierophant.isInvisible() && hierophant.isInvisibleTo(Minecraft.getInstance().player)) {
			return;
		}
		StandSkin skin = getStandSkin(hierophant);
		ResourceLocation base = HGStringAbstractRenderer.BASE_TEXTURE;
		ResourceLocation glow = HGStringAbstractRenderer.GLOW_TEXTURE;
		Vec3 mouth = PuppetMouth.of(body, ClientUtil.partialTick(body)).subtract(hierophant.getPosition(partialTicks));
		renderThreads(hierophant, mouth, share, partialTicks, poseStack, bufferSource,
				skin != null ? skin.getTexture(base) : base, light);
		renderThreads(hierophant, mouth, share, partialTicks, poseStack, bufferSource,
				skin != null ? skin.getTexture(glow) : glow, ClientUtil.MAX_LIGHT);
	}

	private void renderThreads(HierophantGreenEntity hierophant, Vec3 mouth, float share, float partialTick,
			PoseStack poseStack, MultiBufferSource bufferSource, ResourceLocation texture, int light) {
		VertexConsumer vertices = bufferSource.getBuffer(ModRenderTypes.asStandCrowd(ModRenderTypes.standTranslucent(texture)));
		Vec3 right = Vec3.directionFromRotation(0.0F, Mth.rotLerp(partialTick, hierophant.yBodyRotO, hierophant.yBodyRot) + 90.0F);
		float clock = hierophant.tickCount + partialTick;
		for (int i = 0; i < THREADS.size(); i++) {
			Thread thread = THREADS.get(i);
			float head = Mth.clamp((share - thread.leavesAt) / WAY_SHARE, 0.0F, 1.0F);
			float end = Mth.clamp((share - thread.leavesAt - LENGTH_SHARE) / WAY_SHARE, 0.0F, 1.0F);
			if (head <= end) {
				continue;
			}
			Vec3 from = right.scale(thread.sideBlocks).add(0.0D, thread.heightShare * hierophant.getBbHeight(), 0.0D);
			double sway = Math.sin(clock * 0.5D + i * 2.1D) * SWAY_BLOCKS;
			Vec3 bow = from.add(mouth).scale(0.5D).add(right.scale(thread.bowBlocks + sway))
					.add(0.0D, Math.abs(thread.bowBlocks) * 0.4D - sway, 0.0D);
			Vec3 last = onTheWay(from, bow, mouth, end);
			for (int piece = 1; piece <= PIECES; piece++) {
				Vec3 next = onTheWay(from, bow, mouth, Mth.lerp((float) piece / PIECES, end, head));
				renderPiece(last, next, poseStack, vertices, light);
				last = next;
			}
		}
	}

	private void renderPiece(Vec3 from, Vec3 to, PoseStack poseStack, VertexConsumer vertices, int light) {
		Vec3 extent = to.subtract(from);
		double length = extent.length();
		if (length < 1.0E-3D) {
			return;
		}
		poseStack.pushPose();
		poseStack.translate(to.x, to.y, to.z);
		HGStringAbstractRenderer.layAlong(poseStack, extent);
		poseStack.scale(1.0F, 1.0F, (float) length / HGStringAbstractRenderer.REPEATING_PART_LENGTH);
		HGStringAbstractRenderer.renderStringSegment(threadPiece, poseStack, vertices, light, alpha);
		poseStack.popPose();
	}

	/** A bow from the Stand to the mouth, its corners on whole pixels. */
	private static Vec3 onTheWay(Vec3 from, Vec3 bow, Vec3 mouth, float share) {
		Vec3 place = from.lerp(bow, share).lerp(bow.lerp(mouth, share), share);
		return new Vec3(onPixel(place.x), onPixel(place.y), onPixel(place.z));
	}

	private static double onPixel(double blocks) {
		return Math.round(blocks / PIXEL_BLOCKS) * PIXEL_BLOCKS;
	}
}
