package rotp.core.subsystems.soul.client;

import java.util.Map;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.client.render.EntityMaskPostEffect;
import rotp.core.client.rendertype.ModRenderTypes;
import rotp.core.client.util.functions.ClientUtil;
import rotp.core.core.JojoMod;
import rotp.core.subsystems.soul.SoulAscensionLook;
import rotp.core.subsystems.soul.SoulAscensionLook.Lod;
import rotp.core.subsystems.soul.SoulAscensionLook.Mode;
import rotp.core.subsystems.soul.SoulAscensionLook.Site;
import rotp.core.subsystems.soul.SoulEntity;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * Draws a soul's golden ascension (SoulAscensionLook): the clouds in two rings turning slowly against each other and
 * a layer over the light that fills their heart, the warm light at their opening, the shafts it pours and the soul's
 * glow, all quads of one atlas in one batch of the Stand translucency queue, so that it blends behind and in front of
 * the world as the Stands' faint effects do, with or without a shader pack. Souls seen by others are drawn with their entity; the dying player's own soul is the camera,
 * which the level does not draw, so its clouds, light and shafts are drawn after the entities instead, without the glow
 * and with shafts no brighter than {@link SoulAscensionLook#OWN_VIEW_BEAM_MAX_ALPHA}.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class SoulAscensionFx {
	static final ResourceLocation ATLAS = JojoMod.resLoc(SoulAscensionLook.ATLAS_PATH);
	private static final float ATLAS_SIZE = 128.0F;
	// a hair inside each cell, so that a neighbour's edge texels never show at a quad's border
	private static final float INSET = 0.01F / ATLAS_SIZE;
	private static final int SITE_REFRESH_TICKS = 20;
	// atlas cells of the three cloud kinds half dissolved, then three quarters (SoulAscensionLook.cloudDissolve)
	private static final int[][] DISSOLVED_CLOUDS = {{64, 80}, {96, 80}, {64, 96}, {96, 96}, {64, 112}, {96, 112}};

	private static final Map<SoulEntity, Site> SITES = new WeakHashMap<>();
	private static final Map<SoulEntity, Integer> SITE_TICKS = new WeakHashMap<>();

	private SoulAscensionFx() {}

	/** Where the soul's crown hangs, looked up again once a second. Client thread only. */
	static Site site(SoulEntity soul) {
		Site site = SITES.get(soul);
		Integer checked = SITE_TICKS.get(soul);
		if (site == null || checked == null || soul.tickCount - checked >= SITE_REFRESH_TICKS || soul.tickCount < checked) {
			site = lookUpSite(soul);
			SITES.put(soul, site);
			SITE_TICKS.put(soul, soul.tickCount);
		}
		return site;
	}

	private static Site lookUpSite(SoulEntity soul) {
		int initial = soul.getInitialLifeSpan();
		double anchor = soul.getAnchorY();
		double ceiling = SoulAscensionLook.ceilingHeight(soul.level(), soul.getX(), anchor, soul.getZ(),
				SoulAscensionLook.cloudHeight(initial) + 1.0D);
		boolean skyless = !soul.level().dimensionType().hasSkyLight();
		float daylight = soul.level() instanceof ClientLevel level ? (level.getSkyDarken(1.0F) - 0.2F) / 0.8F : 1.0F;
		return SoulAscensionLook.site(ceiling, initial, skyless, daylight);
	}

	/** The soul's clouds, light, shafts and glow, the pose at the soul; the render type drawn into, null for none. */
	@Nullable
	static RenderType render(SoulEntity soul, float partialTick, PoseStack poseStack, MultiBufferSource buffers,
			boolean ownView) {
		if (EntityMaskPostEffect.isCapturePass() || ClientRenderCompatibility.isIrisShadowPass()) {
			return null;
		}
		int lifeLeft = soul.lifeSpanLeft(true);
		float left = SoulAscensionLook.left(lifeLeft, partialTick);
		if (left <= 0.0F) {
			return null;
		}
		float age = SoulAscensionLook.age(soul.getInitialLifeSpan(), lifeLeft, partialTick);
		boolean resolveUp = SoulAscensionLook.isResolveUp(left);
		Site site = site(soul);
		Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
		Vec3 eye = camera.getPosition();
		double x = Mth.lerp(partialTick, soul.xo, soul.getX());
		double y = Mth.lerp(partialTick, soul.yo, soul.getY());
		double z = Mth.lerp(partialTick, soul.zo, soul.getZ());
		Vector3f view = new Vector3f((float) (eye.x - x), (float) (eye.y - y), (float) (eye.z - z));
		Lod lod = Lod.of(view.length());

		RenderType type = ModRenderTypes.standTranslucentNoDepthWrite(ATLAS);
		Quads quads = new Quads(buffers.getBuffer(type), poseStack.last(), camera);
		float ground = (float) (soul.getAnchorY() - y);
		float crownY = ground + (float) site.cloudHeight();
		float scale = SoulAscensionLook.cloudScale(age);
		float fade = SoulAscensionLook.cloudFade(age, left);
		boolean low = site.mode() == Mode.LOW_CEILING;
		if (fade > 0.01F) {
			drawClouds(quads, age, resolveUp, crownY, scale, fade, site.skyFactor(), site.mode(), lod);
		}
		float reach = SoulAscensionLook.beamReach(age, left);
		if (reach > 0.0F) {
			float top = crownY - 0.15F * scale;
			float bottom = top - (top - ground) * reach;
			drawShafts(quads, view, age, top, bottom, scale,
					SoulAscensionLook.beamAlpha(site, ownView, resolveUp), ownView, low, lod);
		}
		if (!ownView) {
			LivingEntity origin = soul.getOriginEntity();
			float middle = origin != null ? origin.getBbHeight() * 0.5F : 0.9F;
			float alpha = SoulAscensionLook.glowAlpha(
					SoulEntity.fadeAlpha(lifeLeft, soul.getInitialLifeSpan()), resolveUp);
			drawGlow(quads, view, middle, age, resolveUp, alpha);
		}
		return type;
	}

	// the outer ring, 2.9 out and half of 3.2 wide, stays inside SoulEntity's culling box of 4.5 each way; the top layer
	// rises over the light under an open sky and keeps to the crown's height under a ceiling
	private static void drawClouds(Quads quads, float age, boolean resolveUp, float crownY, float scale, float fade,
			float skyFactor, Mode mode, Lod lod) {
		boolean low = mode == Mode.LOW_CEILING;
		int outer = SoulAscensionLook.outerClouds(lod, low);
		int inner = SoulAscensionLook.innerClouds(lod, low);
		int dissolve = SoulAscensionLook.cloudDissolve(fade);
		if (dissolve >= 0) {
			ring(quads, outer, (low ? 0.9F : 2.9F) * scale, crownY, SoulAscensionLook.outerRingTurn(age),
					(low ? 1.0F : 3.2F) * scale, age, 0, dissolve, skyFactor);
			ring(quads, SoulAscensionLook.topClouds(lod, low), 1.1F * scale,
					crownY + (mode == Mode.OPEN_SKY ? 0.5F * scale : 0.0F), SoulAscensionLook.outerRingTurn(age) + 60.0F,
					3.0F * scale, age, outer + inner, dissolve, skyFactor);
		}
		int frame = SoulAscensionLook.sourceFrame(age, resolveUp);
		float half = (low ? 0.7F : 1.7F) * scale * SoulAscensionLook.sourceOpening(fade);
		if (half > 0.02F) {
			quads.facing(0.0F, crownY - 0.2F * scale, 0.0F, half, half, frame * 32, SoulAscensionLook.SOURCE_ROW, 32, 32,
					1.0F);
		}
		if (dissolve >= 0) {
			ring(quads, inner, 1.9F * scale, crownY - 0.3F * scale, SoulAscensionLook.innerRingTurn(age),
					2.6F * scale, age, outer, dissolve, 1.0F);
		}
	}

	private static void ring(Quads quads, int count, float radius, float y, float turnDegrees, float width, float age,
			int firstCloud, int dissolve, float alpha) {
		for (int i = 0; i < count; i++) {
			float angle = (turnDegrees + i * 360.0F / count) * Mth.DEG_TO_RAD;
			int cloud = firstCloud + i;
			int u;
			int v;
			if (dissolve == 0) {
				int cell = (cloud % 3) * 2 + SoulAscensionLook.cloudFrame(age, cloud);
				u = (cell % 4) * 32;
				v = SoulAscensionLook.CLOUD_ROW + (cell / 4) * 16;
			}
			else {
				int[] cell = DISSOLVED_CLOUDS[(dissolve - 1) * 3 + cloud % 3];
				u = cell[0];
				v = cell[1];
			}
			quads.facing(Mth.cos(angle) * radius, y, Mth.sin(angle) * radius, width * 0.5F, width * 0.25F,
					u, v, 32, 16, alpha);
		}
	}

	private static void drawShafts(Quads quads, Vector3f view, float age, float top, float bottom, float scale,
			float alpha, boolean ownView, boolean low, Lod lod) {
		int frame = SoulAscensionLook.beamFrame(age);
		if (!ownView) {
			quads.shaft(view, 0.0F, top, 0.0F, 0.0F, bottom, 0.0F, low ? 0.24F : 0.36F, frame, alpha);
		}
		int oblique = SoulAscensionLook.obliqueShafts(lod, low);
		float turn = SoulAscensionLook.outerRingTurn(age) * 0.5F;
		for (int i = 0; i < oblique; i++) {
			float angle = (turn + 45.0F + i * 360.0F / oblique) * Mth.DEG_TO_RAD;
			float cos = Mth.cos(angle);
			float sin = Mth.sin(angle);
			float from = 0.5F * scale;
			float to = 2.0F;
			quads.shaft(view, cos * from, top, sin * from, cos * to, bottom, sin * to, 0.2F, frame, alpha);
		}
	}

	private static void drawGlow(Quads quads, Vector3f view, float middle, float age, boolean resolveUp, float alpha) {
		if (alpha <= 0.01F) {
			return;
		}
		Vector3f behind = new Vector3f(0.0F, middle, 0.0F).sub(view);
		if (behind.lengthSquared() < 1.0E-6F) {
			return;
		}
		behind.normalize(0.22F);
		float half = 1.3F * SoulAscensionLook.glowScale(age, resolveUp);
		int frame = SoulAscensionLook.glowFrame(age, resolveUp);
		quads.facing(behind.x, middle + behind.y, behind.z, half, half, frame * 32, SoulAscensionLook.GLOW_ROW, 32, 32,
				alpha);
	}

	@SubscribeEvent
	public static void onRenderLevelStage(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		Camera camera = event.getCamera();
		if (!(minecraft.getCameraEntity() instanceof SoulEntity soul) || soul.isRemoved() || camera.isDetached()
				|| soul.isInvisibleTo(minecraft.player)) {
			return;
		}
		float partialTick = ClientUtil.partialTick(event.getPartialTick(), soul);
		Vec3 eye = camera.getPosition();
		PoseStack poseStack = new PoseStack();
		poseStack.translate(Mth.lerp(partialTick, soul.xo, soul.getX()) - eye.x,
				Mth.lerp(partialTick, soul.yo, soul.getY()) - eye.y,
				Mth.lerp(partialTick, soul.zo, soul.getZ()) - eye.z);
		MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
		RenderType type = render(soul, partialTick, poseStack, buffers, true);
		if (type != null) {
			buffers.endBatch(type);
		}
	}

	/** Quads into the atlas batch, positions from the soul. */
	private static final class Quads {
		private final VertexConsumer vertices;
		private final PoseStack.Pose pose;
		private final Matrix4f matrix;
		private final Vector3f right;
		private final Vector3f up;

		Quads(VertexConsumer vertices, PoseStack.Pose pose, Camera camera) {
			this.vertices = vertices;
			this.pose = pose;
			this.matrix = pose.pose();
			this.right = new Vector3f(camera.getLeftVector()).negate();
			this.up = new Vector3f(camera.getUpVector());
		}

		/** A sprite facing the camera, {@code halfWidth} by {@code halfHeight}, from its atlas cell in texels. */
		void facing(float x, float y, float z, float halfWidth, float halfHeight, int u, int v, int width, int height,
				float alpha) {
			if (alpha <= 0.002F) {
				return;
			}
			float rx = right.x * halfWidth;
			float ry = right.y * halfWidth;
			float rz = right.z * halfWidth;
			float ux = up.x * halfHeight;
			float uy = up.y * halfHeight;
			float uz = up.z * halfHeight;
			float u0 = u / ATLAS_SIZE + INSET;
			float u1 = (u + width) / ATLAS_SIZE - INSET;
			float v0 = v / ATLAS_SIZE + INSET;
			float v1 = (v + height) / ATLAS_SIZE - INSET;
			corner(x - rx - ux, y - ry - uy, z - rz - uz, u0, v1, alpha);
			corner(x + rx - ux, y + ry - uy, z + rz - uz, u1, v1, alpha);
			corner(x + rx + ux, y + ry + uy, z + rz + uz, u1, v0, alpha);
			corner(x - rx + ux, y - ry + uy, z - rz + uz, u0, v0, alpha);
		}

		/** A shaft from its top to its bottom, turned about its length toward the camera; the texture's foot at the bottom. */
		void shaft(Vector3f view, float topX, float topY, float topZ, float bottomX, float bottomY, float bottomZ,
				float halfWidth, int frame, float alpha) {
			if (alpha <= 0.002F || topY - bottomY < 0.01F) {
				return;
			}
			Vector3f along = new Vector3f(bottomX - topX, bottomY - topY, bottomZ - topZ);
			Vector3f toEye = new Vector3f(view).sub((topX + bottomX) * 0.5F, (topY + bottomY) * 0.5F,
					(topZ + bottomZ) * 0.5F);
			Vector3f side = along.cross(toEye, new Vector3f());
			if (side.lengthSquared() < 1.0E-6F) {
				return;
			}
			side.normalize(halfWidth);
			float u0 = frame * 16 / ATLAS_SIZE + INSET;
			float u1 = (frame * 16 + 16) / ATLAS_SIZE - INSET;
			float v0 = SoulAscensionLook.SHAFT_ROW / ATLAS_SIZE + INSET;
			float v1 = (SoulAscensionLook.SHAFT_ROW + 32) / ATLAS_SIZE - INSET;
			corner(bottomX - side.x, bottomY - side.y, bottomZ - side.z, u0, v1, alpha);
			corner(bottomX + side.x, bottomY + side.y, bottomZ + side.z, u1, v1, alpha);
			corner(topX + side.x, topY + side.y, topZ + side.z, u1, v0, alpha);
			corner(topX - side.x, topY - side.y, topZ - side.z, u0, v0, alpha);
		}

		// The normal points up: the entity shader's two lights then give the texture's full colour from any side.
		private void corner(float x, float y, float z, float u, float v, float alpha) {
			vertices.addVertex(matrix, x, y, z)
					.setColor(1.0F, 1.0F, 1.0F, alpha)
					.setUv(u, v)
					.setOverlay(OverlayTexture.NO_OVERLAY)
					.setLight(ClientUtil.MAX_LIGHT)
					.setNormal(pose, 0.0F, 1.0F, 0.0F);
		}
	}
}
