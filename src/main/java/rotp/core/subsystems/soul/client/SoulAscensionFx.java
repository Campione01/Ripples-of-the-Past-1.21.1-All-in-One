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
import rotp.core.subsystems.soul.SoulAscensionLook.Cell;
import rotp.core.subsystems.soul.SoulAscensionLook.Layout;
import rotp.core.subsystems.soul.SoulAscensionLook.Lod;
import rotp.core.subsystems.soul.SoulAscensionLook.Mode;
import rotp.core.subsystems.soul.SoulAscensionLook.Site;
import rotp.core.subsystems.soul.SoulAscensionLook.Tint;
import rotp.core.subsystems.soul.SoulEntity;
import rotp.core.subsystems.soul.client.real.SoulRealFx;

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
 * Draws a soul's golden ascension in its pixel look (SoulAscensionLook): the light first, screened onto the world
 * (SoulLightRenderType): the warm light and its backing behind the dome's opening, the veil and the filaments down to the
 * ground, the soul's glow; then the light the clouds give off as they fade in or out, screened on in a batch of its own
 * (the glow atlas holds the cloud cells premultiplied); then the clouds in one batch of the Stand translucency queue,
 * sorted back to front and blended over the light: the strands rising from the body, the curtains round the soul's path
 * and the dome's two rings. Souls
 * seen by others are drawn with their entity; the dying player's own soul is the camera, which the level does not draw,
 * so its look is drawn after the entities instead, without the glow, the strands and the filaments that reach the
 * ground, the curtains fainter. The parts are
 * drawn from a {@link Frame} of values, which a soul's descent onto its body (SoulDescentFx) takes from its own timeline.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class SoulAscensionFx {
	static final ResourceLocation ATLAS = JojoMod.resLoc(SoulAscensionLook.ATLAS_PATH);
	static final ResourceLocation GLOW_ATLAS = JojoMod.resLoc(SoulAscensionLook.GLOW_ATLAS_PATH);
	private static final float ATLAS_SIZE = SoulAscensionLook.ATLAS_SIZE;
	// a hair inside each cell, so that a neighbour's edge texels never show at a quad's border
	private static final float INSET = 0.01F / ATLAS_SIZE;
	private static final int SITE_REFRESH_TICKS = 20;

	// the dome's rings, their sheets (half sizes) and heights about the crown, staggered so that the sheets overlap
	private static final float INNER_RADIUS = 1.35F;
	private static final float OUTER_RADIUS = 2.35F;
	private static final float INNER_HALF_WIDTH = 1.8F;
	private static final float INNER_HALF_HEIGHT = 0.9F;
	private static final float OUTER_HALF_WIDTH = 2.2F;
	private static final float OUTER_HALF_HEIGHT = 1.05F;
	private static final float[] INNER_HEIGHTS = {0.35F, 0.6F, 0.2F, 0.7F, 0.45F};
	private static final float[] OUTER_HEIGHTS = {-0.35F, -0.1F, -0.55F, -0.2F, -0.45F};
	// the curtains: turned from the camera's side of the axis (degrees), height as a share of the crown's, distance out;
	// two walls at the sides, the lower sheets farther out so that they open downward like an arch, and the channel of
	// light down the middle left clear (the light is drawn under the clouds)
	private static final float[][] CURTAINS = {{80.0F, 0.55F, 2.9F}, {-80.0F, 0.58F, 2.9F}, {115.0F, 0.72F, 2.5F},
			{-115.0F, 0.69F, 2.5F}};
	private static final float CURTAIN_HALF_WIDTH = 1.4F;
	private static final float CURTAIN_HALF_HEIGHT = 0.9625F;
	// the filaments: bearing (degrees), distance out at the top, lean (degrees), width, 1 if it reaches the ground
	private static final float[][] FILAMENTS = {{20.0F, 0.25F, 3.0F, 0.22F, 1.0F}, {200.0F, 0.45F, 5.0F, 0.24F, 1.0F},
			{115.0F, 0.55F, 2.0F, 0.38F, 1.0F}, {300.0F, 1.75F, 6.0F, 0.28F, 0.0F}, {165.0F, 1.9F, 7.0F, 0.30F, 0.0F}};
	private static final float SHORT_FILAMENT_SHARE = 0.4F;

	private static final Map<SoulEntity, Site> SITES = new WeakHashMap<>();
	private static final Map<SoulEntity, Integer> SITE_TICKS = new WeakHashMap<>();

	private SoulAscensionFx() {}

	/** Where the soul's crown hangs, looked up again once a second. Client thread only. */
	public static Site site(SoulEntity soul) {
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

	/** Which clouds show their brighter sheets: by ring and number. */
	interface Brightness {
		boolean bright(int cloud, boolean innerRing);
	}

	/**
	 * The look's values at one frame: the clouds' fade, size and spread, the curtains' fade, the strands' opacity and rise,
	 * the light's fade and size, the veil's and each filament's opacity, reach and frame, and the colours. The fades are
	 * against full strength and the night's factors are applied when drawn; the veil and the filaments carry theirs.
	 */
	record Frame(float age, boolean resolveUp, float domeFade, float domeScale, float spread, float curtainFade,
			float wispAlpha, float wispRise, float sourceFade, float sourceScale, float veil, float[] filamentReach,
			float[] filamentAlpha, int[] filamentFrame, Tint cloudTint, Tint beamTint, Brightness brightness) {}

	/** The golden ascension's frame, {@code age} ticks from the soul's spawn and {@code left} before its end. */
	static Frame ascension(float age, float left, Site site, float axisDistance) {
		boolean resolveUp = SoulAscensionLook.isResolveUp(left);
		int count = SoulAscensionLook.filaments();
		float[] reach = new float[count];
		float[] alpha = new float[count];
		int[] frames = new int[count];
		for (int i = 0; i < count; i++) {
			reach[i] = SoulAscensionLook.filamentReach(age, left, i);
			alpha[i] = SoulAscensionLook.filamentAlpha(site, resolveUp, age, left, i, axisDistance);
			frames[i] = SoulAscensionLook.filamentFrame(age, i, resolveUp);
		}
		return new Frame(age, resolveUp, SoulAscensionLook.domeFade(age, left), SoulAscensionLook.domeScale(age, left),
				1.0F + (SoulAscensionLook.DISSOLVE_SPREAD - 1.0F) * SoulAscensionLook.dissolve(left),
				SoulAscensionLook.curtainFade(age, left), SoulAscensionLook.wispAlpha(age), SoulAscensionLook.wispRise(age),
				SoulAscensionLook.sourceFade(age, left), SoulAscensionLook.sourceScale(left),
				SoulAscensionLook.veilAlpha(site, resolveUp, age, left, axisDistance), reach, alpha, frames,
				SoulAscensionLook.cloudTint(site), SoulAscensionLook.beamTint(site),
				(cloud, innerRing) -> SoulAscensionLook.brightCloud(left, cloud, innerRing));
	}

	/** One frame of a soul's look, positions from the pose: the soul's, or a descending body's feet. */
	record Scene(Frame frame, Site site, Layout layout, float ground, float crownY, Vector3f view, float axisDistance,
			float towardX, float towardZ, boolean ownView) {
		/**
		 * @param view from the pose to the camera
		 */
		static Scene of(Frame frame, Site site, Layout layout, float ground, float crownY, Vector3f view, boolean ownView,
				Camera camera) {
			float axisDistance = axisDistance(view);
			float towardX = view.x;
			float towardZ = view.z;
			if (axisDistance < 0.05F) {
				// on the axis: the camera's side is behind where it looks
				Vector3f look = camera.getLookVector();
				towardX = -look.x;
				towardZ = -look.z;
			}
			float toward = Mth.sqrt(towardX * towardX + towardZ * towardZ);
			if (toward < 1.0E-3F) {
				towardX = 0.0F;
				towardZ = 1.0F;
				toward = 1.0F;
			}
			return new Scene(frame, site, layout, ground, crownY, view, axisDistance, towardX / toward, towardZ / toward,
					ownView);
		}

		static float axisDistance(Vector3f view) {
			return Mth.sqrt(view.x * view.x + view.z * view.z);
		}

		boolean low() {
			return site.mode() == Mode.LOW_CEILING;
		}
	}

	/** The soul's light and clouds, the pose at the soul; the clouds' render type, null for none. */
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
		Site site = site(soul);
		Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
		Vec3 eye = camera.getPosition();
		double x = Mth.lerp(partialTick, soul.xo, soul.getX());
		double y = Mth.lerp(partialTick, soul.yo, soul.getY());
		double z = Mth.lerp(partialTick, soul.zo, soul.getZ());
		Vector3f view = new Vector3f((float) (eye.x - x), (float) (eye.y - y), (float) (eye.z - z));
		float ground = (float) (soul.getAnchorY() - y);
		Layout layout = SoulAscensionLook.layout(ownView ? Lod.NEAR : Lod.of(view.length()),
				site.mode() == Mode.LOW_CEILING);
		Scene scene = Scene.of(ascension(age, left, site, Scene.axisDistance(view)), site, layout, ground,
				ground + (float) site.cloudHeight(), view, ownView, camera);

		// the light first: its batch is drawn before the clouds', which then lie over it
		Quads light = new Quads(buffers.getBuffer(SoulLightRenderType.of(ATLAS)), poseStack.last(), camera, true);
		drawLight(light, scene);
		if (!ownView) {
			LivingEntity origin = soul.getOriginEntity();
			float middle = origin != null ? origin.getBbHeight() * 0.5F : 0.9F;
			drawGlow(light, scene, middle, SoulAscensionLook.glowAlpha(
					SoulEntity.fadeAlpha(lifeLeft, soul.getInitialLifeSpan()), site));
		}
		drawCloudGlow(new Quads(buffers.getBuffer(SoulLightRenderType.of(GLOW_ATLAS)), poseStack.last(), camera, true),
				scene);
		RenderType clouds = ModRenderTypes.standEmissiveNoDepthWrite(ATLAS);
		drawClouds(new Quads(buffers.getBuffer(clouds), poseStack.last(), camera, false), scene);
		return clouds;
	}

	static void drawLight(Quads quads, Scene scene) {
		Frame frame = scene.frame();
		Layout layout = scene.layout();
		boolean low = scene.low();
		float scale = frame.domeScale();
		float source = frame.sourceFade() * SoulAscensionLook.sourceNightFactor(scene.site());
		if (layout.sourceQuads() > 0 && source > 0.002F) {
			float y = scene.crownY() + (low ? 0.0F : 0.3F * scale);
			quads.color(Tint.WHITE);
			if (layout.sourceQuads() > 1) {
				// the deep backing: wider and fainter, a little behind the light as the camera sees it
				Vector3f back = new Vector3f(0.0F, y, 0.0F).sub(scene.view());
				if (back.lengthSquared() > 1.0E-6F) {
					back.normalize(0.8F);
				}
				quads.facing(back.x, y + 0.2F + back.y, back.z, 3.2F * scale, 3.2F * scale, Cell.SOURCE_BACK, source);
			}
			float half = (low ? 0.7F : 1.6F) * scale * frame.sourceScale();
			quads.facing(0.0F, y, 0.0F, half, half, frame.resolveUp() ? Cell.SOURCE_RESOLVE_UP : Cell.SOURCE, source);
		}

		quads.color(frame.beamTint());
		float veil = frame.veil();
		if (layout.veilPlanes() > 0 && veil > 0.002F) {
			float top = scene.crownY() - 0.3F * scale;
			if (layout.veilPlanes() > 1) {
				quads.trapezoid(top, scene.ground(), 0.6F * scale, 1.0F, 1.0F, 0.0F, Cell.VEIL, veil);
				quads.trapezoid(top, scene.ground(), 0.6F * scale, 1.0F, 0.0F, 1.0F, Cell.VEIL, veil);
			}
			else {
				quads.trapezoid(top, scene.ground(), 0.6F * scale, 1.0F, -scene.towardZ(), scene.towardX(), Cell.VEIL, veil);
			}
		}
		for (int i = 0; i < layout.filaments(); i++) {
			float reach = frame.filamentReach()[i];
			float alpha = frame.filamentAlpha()[i];
			if (reach <= 0.0F || alpha <= 0.002F) {
				continue;
			}
			float[] filament = FILAMENTS[i];
			boolean toGround = low || filament[4] > 0.0F;
			if (toGround && scene.ownView()) {
				// they hang beside the axis the own eyes rise up: a band across the view
				continue;
			}
			// the tops reach up into the cloud base, toward the light
			float top = toGround ? scene.crownY() - (low ? 0.1F : 0.15F) : scene.crownY() - 0.9F;
			float length = toGround ? top - (scene.ground() + 0.5F)
					: SHORT_FILAMENT_SHARE * (scene.crownY() - scene.ground());
			if (length < 0.2F) {
				continue;
			}
			float angle = filament[0] * Mth.DEG_TO_RAD;
			float cos = Mth.cos(angle);
			float sin = Mth.sin(angle);
			float out = low ? 0.0F : filament[1] * scale;
			float lean = out + (float) Math.tan(filament[2] * Mth.DEG_TO_RAD) * length;
			float reachOut = Mth.lerp(reach, out, lean);
			quads.shaft(scene.view(), cos * out, top, sin * out, cos * reachOut, top - length * reach, sin * reachOut,
					filament[3] * 0.5F, Cell.filament(frame.filamentFrame()[i]), alpha);
		}
	}

	static void drawGlow(Quads quads, Scene scene, float middle, float alpha) {
		if (scene.layout().glow() == 0 || alpha <= 0.002F) {
			return;
		}
		Vector3f behind = new Vector3f(0.0F, middle, 0.0F).sub(scene.view());
		if (behind.lengthSquared() < 1.0E-6F) {
			return;
		}
		behind.normalize(0.25F);
		boolean resolveUp = scene.frame().resolveUp();
		float scale = SoulAscensionLook.glowScale(scene.frame().age(), resolveUp);
		quads.color(Tint.WHITE);
		quads.facing(behind.x, middle + behind.y, behind.z, 0.85F * scale, 1.2F * scale,
				resolveUp ? Cell.GLOW_RESOLVE_UP : Cell.GLOW, alpha);
	}

	static void drawClouds(Quads quads, Scene scene) {
		drawClouds(quads, scene, false);
	}

	/** The light the clouds give off as they fade in or out (SoulAscensionLook.cloudGlow), in the sky light's colour. */
	static void drawCloudGlow(Quads quads, Scene scene) {
		drawClouds(quads, scene, true);
	}

	// the outer ring, 2.35 out and half of 4.4 wide, spread by 1.12 at the end, stays inside SoulEntity's culling box
	// (SoulAscensionLook.CROWN_REACH)
	private static void drawClouds(Quads quads, Scene scene, boolean glow) {
		Frame frame = scene.frame();
		Layout layout = scene.layout();
		float age = frame.age();
		Brightness brightness = frame.brightness();
		// the night thins the clouds' matter, not their light
		float night = glow ? 1.0F : SoulAscensionLook.cloudNightFactor(scene.site());
		quads.color(glow ? frame.beamTint() : frame.cloudTint());

		// the strands never stand opaque: they glow by their own opacity
		float wisp = glow ? SoulAscensionLook.cloudGlow(frame.wispAlpha()) : frame.wispAlpha() * night;
		if (layout.wisps() > 0 && !scene.ownView() && wisp > 0.002F) {
			float rise = frame.wispRise();
			float out = 0.7F + 0.5F * rise;
			float y = scene.ground() + 1.9F + 3.0F * rise;
			for (int i = 0; i < layout.wisps(); i++) {
				// beside the body as the camera sees it
				float side = i == 0 ? -out : out;
				quads.upright(-scene.towardZ() * side, y, scene.towardX() * side, 0.45F, 1.9F,
						i == 0 ? Cell.WISP_0 : Cell.WISP_1, wisp);
			}
		}

		float spread = frame.spread();
		float curtainFade = frame.curtainFade();
		float curtain = (glow ? SoulAscensionLook.cloudGlow(curtainFade) : curtainFade) * SoulAscensionLook.CURTAIN_ALPHA
				* night * (scene.ownView() ? 0.5F : 1.0F);
		if (layout.curtains() > 0 && curtain > 0.002F) {
			float height = scene.crownY() - scene.ground();
			float facing = (float) Mth.atan2(scene.towardZ(), scene.towardX());
			for (int i = 0; i < layout.curtains(); i++) {
				float[] placed = CURTAINS[i];
				float angle = facing + placed[0] * Mth.DEG_TO_RAD;
				float breath = 0.12F * Mth.sin((age / 60.0F + i * 0.25F) * Mth.TWO_PI);
				float out = placed[2] * spread;
				quads.facing(Mth.cos(angle) * out, scene.ground() + height * placed[1] + breath, Mth.sin(angle) * out,
						CURTAIN_HALF_WIDTH * spread, CURTAIN_HALF_HEIGHT * spread,
						Cell.curtain(i, brightness.bright(i, false)), curtain);
			}
		}

		float fade = (glow ? SoulAscensionLook.cloudGlow(frame.domeFade()) : frame.domeFade()) * night;
		if (fade <= 0.002F) {
			return;
		}
		float scale = frame.domeScale();
		float crownY = scene.crownY();
		if (scene.low()) {
			// a small ring just under the ceiling
			ring(quads, layout.innerClouds(), 0.55F * scale, crownY, 0.8F * scale, 0.4F * scale, null,
					SoulAscensionLook.innerRingTurn(age), brightness, true, SoulAscensionLook.INNER_CLOUD_ALPHA * fade);
			return;
		}
		if (layout.innerClouds() == 0) {
			// far away: the whole crown in one sheet
			if (layout.outerClouds() > 0) {
				quads.facing(0.0F, crownY, 0.0F, 4.1F * scale, 2.05F * scale,
						Cell.cloud(0, brightness.bright(0, false)), SoulAscensionLook.INNER_CLOUD_ALPHA * fade);
			}
			return;
		}
		// fewer, wider sheets at middle distance, so that the rings stay closed
		float widen = layout.innerClouds() < 5 ? 1.25F : 1.0F;
		ring(quads, layout.outerClouds(), OUTER_RADIUS * scale, crownY, OUTER_HALF_WIDTH * scale * widen,
				OUTER_HALF_HEIGHT * scale * widen, OUTER_HEIGHTS, SoulAscensionLook.outerRingTurn(age) + 36.0F, brightness,
				false, SoulAscensionLook.OUTER_CLOUD_ALPHA * fade);
		ring(quads, layout.innerClouds(), INNER_RADIUS * scale, crownY, INNER_HALF_WIDTH * scale * widen,
				INNER_HALF_HEIGHT * scale * widen, INNER_HEIGHTS, SoulAscensionLook.innerRingTurn(age), brightness, true,
				SoulAscensionLook.INNER_CLOUD_ALPHA * fade);
	}

	private static void ring(Quads quads, int count, float radius, float crownY, float halfWidth, float halfHeight,
			@Nullable float[] heights, float turnDegrees, Brightness brightness, boolean inner, float alpha) {
		float scale = halfHeight / (inner ? INNER_HALF_HEIGHT : OUTER_HALF_HEIGHT);
		for (int i = 0; i < count; i++) {
			float angle = (turnDegrees + i * 360.0F / count) * Mth.DEG_TO_RAD;
			float y = crownY + (heights != null ? heights[i % heights.length] * scale : 0.0F);
			quads.facing(Mth.cos(angle) * radius, y, Mth.sin(angle) * radius, halfWidth, halfHeight,
					Cell.cloud(inner ? i + 1 : i, brightness.bright(i, inner)), alpha);
		}
	}

	@SubscribeEvent
	public static void onRenderLevelStage(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		Camera camera = event.getCamera();
		if (!(minecraft.getCameraEntity() instanceof SoulEntity soul) || soul.isRemoved() || camera.isDetached()
				|| soul.isInvisibleTo(minecraft.player) || SoulRealFx.claims(soul)) {
			return;
		}
		float partialTick = ClientUtil.partialTick(event.getPartialTick(), soul);
		Vec3 eye = camera.getPosition();
		PoseStack poseStack = new PoseStack();
		poseStack.translate(Mth.lerp(partialTick, soul.xo, soul.getX()) - eye.x,
				Mth.lerp(partialTick, soul.yo, soul.getY()) - eye.y,
				Mth.lerp(partialTick, soul.zo, soul.getZ()) - eye.z);
		MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
		RenderType clouds = render(soul, partialTick, poseStack, buffers, true);
		if (clouds != null) {
			buffers.endBatch(SoulLightRenderType.of(ATLAS));
			buffers.endBatch(SoulLightRenderType.of(GLOW_ATLAS));
			buffers.endBatch(clouds);
		}
	}

	/**
	 * Quads into one batch, positions from the soul, in the vertex colour last set; for the screened light, that colour
	 * premultiplied by each quad's alpha.
	 */
	static final class Quads {
		private final VertexConsumer vertices;
		private final PoseStack.Pose pose;
		private final Matrix4f matrix;
		private final Vector3f right;
		private final Vector3f up;
		private final Vector3f level;
		private final boolean premultiplied;
		private float red = 1.0F;
		private float green = 1.0F;
		private float blue = 1.0F;

		Quads(VertexConsumer vertices, PoseStack.Pose pose, Camera camera, boolean premultiplied) {
			this.vertices = vertices;
			this.pose = pose;
			this.premultiplied = premultiplied;
			this.matrix = pose.pose();
			this.right = new Vector3f(camera.getLeftVector()).negate();
			this.up = new Vector3f(camera.getUpVector());
			Vector3f flat = new Vector3f(right.x, 0.0F, right.z);
			this.level = flat.lengthSquared() > 1.0E-6F ? flat.normalize() : new Vector3f(1.0F, 0.0F, 0.0F);
		}

		void color(Tint tint) {
			red = tint.r();
			green = tint.g();
			blue = tint.b();
		}

		/** A sprite facing the camera, {@code halfWidth} by {@code halfHeight}. */
		void facing(float x, float y, float z, float halfWidth, float halfHeight, Cell cell, float alpha) {
			quad(x, y, z, right.x * halfWidth, right.y * halfWidth, right.z * halfWidth, up.x * halfHeight,
					up.y * halfHeight, up.z * halfHeight, cell, alpha);
		}

		/** A sprite standing upright, turned toward the camera about the vertical. */
		void upright(float x, float y, float z, float halfWidth, float halfHeight, Cell cell, float alpha) {
			quad(x, y, z, level.x * halfWidth, 0.0F, level.z * halfWidth, 0.0F, halfHeight, 0.0F, cell, alpha);
		}

		private void quad(float x, float y, float z, float rx, float ry, float rz, float ux, float uy, float uz, Cell cell,
				float alpha) {
			if (alpha <= 0.002F) {
				return;
			}
			float u0 = cell.u / ATLAS_SIZE + INSET;
			float u1 = (cell.u + cell.width) / ATLAS_SIZE - INSET;
			float v0 = cell.v / ATLAS_SIZE + INSET;
			float v1 = (cell.v + cell.height) / ATLAS_SIZE - INSET;
			corner(x - rx - ux, y - ry - uy, z - rz - uz, u0, v1, alpha);
			corner(x + rx - ux, y + ry - uy, z + rz - uz, u1, v1, alpha);
			corner(x + rx + ux, y + ry + uy, z + rz + uz, u1, v0, alpha);
			corner(x - rx + ux, y - ry + uy, z - rz + uz, u0, v0, alpha);
		}

		/** A plane narrowing upward from {@code bottomHalf} to {@code topHalf}, across the horizontal (ax, az). */
		void trapezoid(float topY, float bottomY, float topHalf, float bottomHalf, float ax, float az, Cell cell,
				float alpha) {
			if (alpha <= 0.002F || topY - bottomY < 0.01F) {
				return;
			}
			float u0 = cell.u / ATLAS_SIZE + INSET;
			float u1 = (cell.u + cell.width) / ATLAS_SIZE - INSET;
			float v0 = cell.v / ATLAS_SIZE + INSET;
			float v1 = (cell.v + cell.height) / ATLAS_SIZE - INSET;
			corner(-ax * bottomHalf, bottomY, -az * bottomHalf, u0, v1, alpha);
			corner(ax * bottomHalf, bottomY, az * bottomHalf, u1, v1, alpha);
			corner(ax * topHalf, topY, az * topHalf, u1, v0, alpha);
			corner(-ax * topHalf, topY, -az * topHalf, u0, v0, alpha);
		}

		/** A strip from its top to its bottom, turned about its length toward the camera; the texture's top at the top. */
		void shaft(Vector3f view, float topX, float topY, float topZ, float bottomX, float bottomY, float bottomZ,
				float halfWidth, Cell cell, float alpha) {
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
			float u0 = cell.u / ATLAS_SIZE + INSET;
			float u1 = (cell.u + cell.width) / ATLAS_SIZE - INSET;
			float v0 = cell.v / ATLAS_SIZE + INSET;
			float v1 = (cell.v + cell.height) / ATLAS_SIZE - INSET;
			corner(bottomX - side.x, bottomY - side.y, bottomZ - side.z, u0, v1, alpha);
			corner(bottomX + side.x, bottomY + side.y, bottomZ + side.z, u1, v1, alpha);
			corner(topX + side.x, topY + side.y, topZ + side.z, u1, v0, alpha);
			corner(topX - side.x, topY - side.y, topZ - side.z, u0, v0, alpha);
		}

		// The clouds' material is unlit (ModRenderTypes.standEmissiveNoDepthWrite), so they keep the texture's full colour from
		// any side, whatever normal a shader pack writes over this one; up is the normal a lit program draws at full colour too.
		private void corner(float x, float y, float z, float u, float v, float alpha) {
			float weight = premultiplied ? alpha : 1.0F;
			vertices.addVertex(matrix, x, y, z)
					.setColor(red * weight, green * weight, blue * weight, alpha)
					.setUv(u, v)
					.setOverlay(OverlayTexture.NO_OVERLAY)
					.setLight(ClientUtil.MAX_LIGHT)
					.setNormal(pose, 0.0F, 1.0F, 0.0F);
		}
	}
}
