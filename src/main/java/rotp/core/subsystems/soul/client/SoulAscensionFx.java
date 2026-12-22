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
import rotp.core.client.timeflow.ClientEntityTimeFlow;
import rotp.core.client.util.functions.ClientUtil;
import rotp.core.core.JojoMod;
import rotp.core.subsystems.soul.SoulAscensionLook;
import rotp.core.subsystems.soul.SoulAscensionLook.Cell;
import rotp.core.subsystems.soul.SoulAscensionLook.Layout;
import rotp.core.subsystems.soul.SoulAscensionLook.Lod;
import rotp.core.subsystems.soul.SoulAscensionLook.Mode;
import rotp.core.subsystems.soul.SoulAscensionLook.Site;
import rotp.core.subsystems.soul.SoulAscensionLook.Tint;
import rotp.core.subsystems.soul.SoulAscensionMotion;
import rotp.core.subsystems.soul.SoulAscensionMotion.CrownFrame;
import rotp.core.subsystems.soul.SoulAscensionMotion.Line;
import rotp.core.subsystems.soul.SoulEntity;
import rotp.core.subsystems.soul.client.real.SoulRealFx;

import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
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
 * sorted back to front and blended over the light: the strands rising from the body, the curtains beside the soul's path
 * and the dome's two rings. All of it hangs along the soul's slanted path (SoulAscensionMotion) and clears away from an
 * eye close to it. Souls seen by others are drawn with their entity; the dying player's own soul is the camera, which the
 * level does not draw, so its look is drawn after the entities instead, without the glow, the strands and the filaments
 * that reach the ground. The parts are drawn from a {@link Frame} of values, which a soul's descent onto its body
 * (SoulDescentFx) takes from its own timeline and draws right over the body.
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
	// a descent's curtains (an ascension's stand beside its path, SoulAscensionMotion): turned from the camera's side of the
	// axis (degrees), height as a share of the crown's, distance out; two walls at the sides, the lower sheets farther out
	// so that they open downward like an arch, and the channel of light down the middle left clear (the light is drawn
	// under the clouds)
	private static final float[][] CURTAINS = {{80.0F, 0.55F, 2.9F}, {-80.0F, 0.58F, 2.9F}, {115.0F, 0.72F, 2.5F},
			{-115.0F, 0.69F, 2.5F}};
	private static final float CURTAIN_HALF_WIDTH = 1.4F;
	private static final float CURTAIN_HALF_HEIGHT = 0.9625F;
	// the filaments' widths (SoulAscensionMotion places them, the first LONG_FILAMENTS down to the ground)
	private static final float[] FILAMENT_WIDTHS = {0.22F, 0.24F, 0.38F, 0.28F, 0.30F};
	private static final float WISP_HALF_WIDTH = 0.45F;
	private static final int WISP_SEGMENTS = 8;
	private static final double DESCENT_LIGHT_ABOVE = 0.3D;
	// half the width of a flat sheet that holds as much light as a round veil, against the veil's radius
	private static final float VEIL_FLATTENED = Mth.PI / 4.0F;
	private static final float EDGE_ON = 0.05F;
	// the cells a sheet near the eye is drawn in, so that it clears away over 1.6 blocks without a step
	private static final float CLEAR_CELL = 0.4F;
	private static final int MAX_CLEAR_CELLS = 32;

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
		SoulAscensionMotion.Obstacles obstacles = SoulAscensionMotion.Obstacles.in(soul.level());
		Mode mode = SoulAscensionMotion.mode(obstacles, soul.getAnchor(), soul.getAscendYaw(), soul.getSlant(),
				soul.getSpan());
		double crownHeight = SoulAscensionMotion.crownHeight(obstacles, soul.getAnchor(), soul.getAscendYaw(),
				soul.getSlant(), soul.getSpan());
		boolean skyless = !soul.level().dimensionType().hasSkyLight();
		float daylight = soul.level() instanceof ClientLevel level ? (level.getSkyDarken(1.0F) - 0.2F) / 0.8F : 1.0F;
		return SoulAscensionLook.ascensionSite(mode, crownHeight, skyless, daylight);
	}

	/** The partial tick the soul is drawn with: in a slow time field one of its ticks lasts several of the client's. */
	public static float partialTick(DeltaTracker timer, SoulEntity soul) {
		return ClientEntityTimeFlow.partialTick(soul, ClientUtil.partialTick(timer, soul));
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

	/**
	 * An ascension's way from the pose: its place of death, the way and the slant of its path, how far it goes, how
	 * high its crown hangs.
	 */
	record Way(Vec3 anchor, float ascendYaw, float slant, SoulAscensionMotion.Span span, double crownHeight) {
		CrownFrame crown() {
			return SoulAscensionMotion.crown(ascendYaw, slant, crownHeight, span).moved(anchor);
		}

		/** How far the camera ({@code view} from the pose) is from the light's axis. */
		float axisDistance(Vector3f view) {
			return (float) SoulAscensionMotion.axisDistance(new Vec3(view), anchor, crown().middle());
		}
	}

	/**
	 * One frame of a soul's look, positions from the pose: the soul's, or a descending body's feet, whose clouds hang
	 * right over it ({@code way} null).
	 */
	record Scene(Frame frame, Site site, Layout layout, float ground, CrownFrame crown, @Nullable Way way, Vector3f view,
			float towardX, float towardZ, boolean ownView) {
		/**
		 * @param view from the pose to the camera
		 */
		static Scene ascending(Frame frame, Site site, Layout layout, Way way, Vector3f view, boolean ownView) {
			return new Scene(frame, site, layout, (float) way.anchor().y, way.crown(), way, view, 0.0F, 1.0F, ownView);
		}

		/**
		 * @param view from the pose to the camera
		 */
		static Scene of(Frame frame, Site site, Layout layout, float ground, float crownY, Vector3f view, boolean ownView,
				Camera camera) {
			float axisDistance = Mth.sqrt(view.x * view.x + view.z * view.z);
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
			return new Scene(frame, site, layout, ground, SoulAscensionMotion.uprightCrown(crownY), null, view,
					towardX / toward, towardZ / toward, ownView);
		}

		boolean low() {
			return site.mode() == Mode.LOW_CEILING;
		}

		float crownY() {
			return (float) crown.middle().y;
		}

		/** The eye the clouds and the light clear away from; none in a descent. */
		@Nullable
		Vector3f clearEye() {
			return way != null ? view : null;
		}

		Line filament(int index) {
			if (way == null) {
				return SoulAscensionMotion.uprightFilament(index, low(), ground, crownY(), frame.domeScale());
			}
			Line line = SoulAscensionMotion.filament(index, way.ascendYaw(), way.slant(), way.crownHeight(),
					frame.domeScale(), way.span());
			return new Line(line.top().add(way.anchor()), line.foot().add(way.anchor()));
		}
	}

	/** The soul's light and clouds, the pose at the soul; the clouds' render type, null for none. */
	@Nullable
	static RenderType render(SoulEntity soul, float partialTick, PoseStack poseStack, MultiBufferSource buffers,
			boolean ownView) {
		if (EntityMaskPostEffect.isCapturePass() || ClientRenderCompatibility.isIrisShadowPass()) {
			return null;
		}
		float age = soul.drawnAge(partialTick);
		float left = soul.getInitialLifeSpan() - age;
		if (left <= 0.0F) {
			return null;
		}
		Site site = site(soul);
		Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
		Vec3 eye = camera.getPosition();
		double x = Mth.lerp(partialTick, soul.xo, soul.getX());
		double y = Mth.lerp(partialTick, soul.yo, soul.getY());
		double z = Mth.lerp(partialTick, soul.zo, soul.getZ());
		Vector3f view = new Vector3f((float) (eye.x - x), (float) (eye.y - y), (float) (eye.z - z));
		Way way = new Way(soul.getAnchor().subtract(x, y, z), soul.getAscendYaw(), soul.getSlant(), soul.getSpan(),
				site.cloudHeight());
		Layout layout = SoulAscensionLook.layout(ownView ? Lod.NEAR : Lod.of(view.length()),
				site.mode() == Mode.LOW_CEILING);
		Scene scene = Scene.ascending(ascension(age, left, site, way.axisDistance(view)), site, layout, way, view, ownView);

		// the light first: its batch is drawn before the clouds', which then lie over it
		Quads light = new Quads(buffers.getBuffer(SoulLightRenderType.of(ATLAS)), poseStack.last(), camera, true);
		drawLight(light, scene);
		if (!ownView) {
			LivingEntity origin = soul.getOriginEntity();
			float middle = origin != null ? origin.getBbHeight() * 0.5F : 0.9F;
			drawGlow(light, scene, middle, SoulAscensionLook.glowAlpha(
					SoulEntity.fadeAlpha(left, soul.getInitialLifeSpan()), site));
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
		quads.clearOf(null);
		if (layout.sourceQuads() > 0 && source > 0.002F) {
			double above = scene.way() != null ? SoulAscensionMotion.PIXEL_LIGHT_ABOVE : DESCENT_LIGHT_ABOVE;
			Vector3f at = scene.crown().at(0.0D, low ? 0.0D : above * scale, 0.0D).toVector3f();
			quads.color(Tint.WHITE);
			if (layout.sourceQuads() > 1) {
				// the deep backing: wider and fainter, a little behind the light as the camera sees it
				Vector3f back = new Vector3f(at).sub(scene.view());
				if (back.lengthSquared() > 1.0E-6F) {
					back.normalize(0.8F);
				}
				quads.facing(at.x + back.x, at.y + 0.2F + back.y, at.z + back.z, 3.2F * scale, 3.2F * scale,
						Cell.SOURCE_BACK, source);
			}
			float half = (low ? 0.7F : 1.6F) * scale * frame.sourceScale();
			quads.facing(at.x, at.y, at.z, half, half, frame.resolveUp() ? Cell.SOURCE_RESOLVE_UP : Cell.SOURCE, source);
		}

		quads.clearOf(scene.clearEye());
		quads.color(frame.beamTint());
		if (layout.veilPlanes() > 0 && frame.veil() > 0.002F) {
			drawVeil(quads, scene);
		}
		for (int i = 0; i < layout.filaments(); i++) {
			float reach = frame.filamentReach()[i];
			float alpha = frame.filamentAlpha()[i];
			if (reach <= 0.0F || alpha <= 0.002F) {
				continue;
			}
			boolean toGround = low || i < SoulAscensionMotion.LONG_FILAMENTS;
			if (toGround && scene.ownView()) {
				// they hang beside the axis the own eyes rise up: a band across the view
				continue;
			}
			Line line = scene.filament(i);
			if (line.top().y - line.foot().y < 0.2D) {
				continue;
			}
			quads.shaft(scene.view(), line.top().toVector3f(), line.top().lerp(line.foot(), reach).toVector3f(),
					FILAMENT_WIDTHS[i] * 0.5F, Cell.filament(frame.filamentFrame()[i]), alpha);
		}
	}

	// the light's veil: two planes across each other along the light's way down, or one turned to the camera
	private static void drawVeil(Quads quads, Scene scene) {
		Way way = scene.way();
		float scale = scene.frame().domeScale();
		boolean one = scene.layout().veilPlanes() == 1;
		Vector3f top = scene.crown().at(0.0D, -0.3D * scale, 0.0D).toVector3f();
		Vector3f foot;
		float topHalf;
		float footHalf;
		Vector3f[] across;
		if (way == null) {
			foot = new Vector3f(0.0F, scene.ground(), 0.0F);
			topHalf = 0.6F * scale;
			footHalf = 1.0F;
			across = one ? new Vector3f[] {new Vector3f(-scene.towardZ(), 0.0F, scene.towardX())}
					: new Vector3f[] {new Vector3f(1.0F, 0.0F, 0.0F), new Vector3f(0.0F, 0.0F, 1.0F)};
		}
		else {
			foot = way.anchor().add(SoulAscensionMotion.lightFoot(way.ascendYaw(), way.slant())).toVector3f();
			topHalf = (float) SoulAscensionMotion.VEIL_RADIUS_TOP * VEIL_FLATTENED * scale;
			footHalf = (float) SoulAscensionMotion.VEIL_RADIUS_FOOT * VEIL_FLATTENED;
			Vector3f down = new Vector3f(foot).sub(top);
			Vector3f toEye = new Vector3f(scene.view()).sub(foot);
			Vector3f side = scene.crown().side().toVector3f();
			Vector3f along = new Vector3f(down).cross(side).normalize();
			// the soul's own eyes rise in the plane along the way: seen edge on it would only flicker as a hair line
			across = one ? new Vector3f[] {toEye.cross(down)}
					: Math.abs(toEye.dot(side)) < EDGE_ON ? new Vector3f[] {side} : new Vector3f[] {side, along};
		}
		for (Vector3f plane : across) {
			if (plane.lengthSquared() > 1.0E-6F) {
				plane.normalize();
				quads.sheet(top, foot, new Vector3f(plane).mul(topHalf), new Vector3f(plane).mul(footHalf), Cell.VEIL,
						scene.frame().veil());
			}
		}
	}

	static void drawGlow(Quads quads, Scene scene, float middle, float alpha) {
		if (scene.layout().glow() == 0 || alpha <= 0.002F) {
			return;
		}
		quads.clearOf(null);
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
		Way way = scene.way();
		quads.clearOf(scene.clearEye());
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
				Cell cell = i == 0 ? Cell.WISP_0 : Cell.WISP_1;
				if (way != null) {
					quads.ribbon(scene.view(), strand(way, i, rise, age), WISP_HALF_WIDTH, cell, wisp);
					continue;
				}
				// beside the body as the camera sees it
				float side = i == 0 ? -out : out;
				quads.upright(-scene.towardZ() * side, y, scene.towardX() * side, WISP_HALF_WIDTH, 1.9F, cell, wisp);
			}
		}

		float spread = frame.spread();
		float curtainFade = frame.curtainFade();
		// a descent's own view halves them; an ascension's clear away from the eyes near them instead
		float curtain = (glow ? SoulAscensionLook.cloudGlow(curtainFade) : curtainFade) * SoulAscensionLook.CURTAIN_ALPHA
				* night * (scene.ownView() && way == null ? 0.5F : 1.0F);
		if (layout.curtains() > 0 && curtain > 0.002F) {
			float height = scene.crownY() - scene.ground();
			float facing = (float) Mth.atan2(scene.towardZ(), scene.towardX());
			for (int i = 0; i < layout.curtains(); i++) {
				Cell cell = Cell.curtain(i, brightness.bright(i, false));
				float breath = 0.12F * Mth.sin((age / 60.0F + i * 0.25F) * Mth.TWO_PI);
				if (way != null) {
					double up = SoulAscensionMotion.wallUp(i, way.crownHeight()) + breath;
					double side = SoulAscensionMotion.wallSide(i) * spread;
					Vector3f at = way.anchor().add(SoulAscensionMotion.beside(up, side, way.ascendYaw(), way.slant(),
							way.span())).toVector3f();
					double shown = SoulAscensionMotion.wallShown(new Vec3(scene.view()).subtract(way.anchor()), up, side,
							way.ascendYaw(), way.slant(), way.span());
					quads.facing(at.x, at.y, at.z, CURTAIN_HALF_WIDTH * spread, CURTAIN_HALF_HEIGHT * spread, cell,
							curtain * (float) shown);
					continue;
				}
				float[] placed = CURTAINS[i];
				float angle = facing + placed[0] * Mth.DEG_TO_RAD;
				float out = placed[2] * spread;
				quads.facing(Mth.cos(angle) * out, scene.ground() + height * placed[1] + breath, Mth.sin(angle) * out,
						CURTAIN_HALF_WIDTH * spread, CURTAIN_HALF_HEIGHT * spread, cell, curtain);
			}
		}

		float fade = (glow ? SoulAscensionLook.cloudGlow(frame.domeFade()) : frame.domeFade()) * night;
		if (fade <= 0.002F) {
			return;
		}
		float scale = frame.domeScale();
		CrownFrame crown = scene.crown();
		if (scene.low()) {
			// a small ring just under the ceiling
			ring(quads, layout.innerClouds(), 0.55F * scale, crown, 0.8F * scale, 0.4F * scale, null,
					SoulAscensionLook.innerRingTurn(age), brightness, true, SoulAscensionLook.INNER_CLOUD_ALPHA * fade);
			return;
		}
		if (layout.innerClouds() == 0) {
			// far away: the whole crown in one sheet
			if (layout.outerClouds() > 0) {
				Vector3f middle = crown.middle().toVector3f();
				quads.facing(middle.x, middle.y, middle.z, 4.1F * scale, 2.05F * scale,
						Cell.cloud(0, brightness.bright(0, false)), SoulAscensionLook.INNER_CLOUD_ALPHA * fade);
			}
			return;
		}
		// fewer, wider sheets at middle distance, so that the rings stay closed
		float widen = layout.innerClouds() < 5 ? 1.25F : 1.0F;
		ring(quads, layout.outerClouds(), OUTER_RADIUS * scale, crown, OUTER_HALF_WIDTH * scale * widen,
				OUTER_HALF_HEIGHT * scale * widen, OUTER_HEIGHTS, SoulAscensionLook.outerRingTurn(age) + 36.0F, brightness,
				false, SoulAscensionLook.OUTER_CLOUD_ALPHA * fade);
		ring(quads, layout.innerClouds(), INNER_RADIUS * scale, crown, INNER_HALF_WIDTH * scale * widen,
				INNER_HALF_HEIGHT * scale * widen, INNER_HEIGHTS, SoulAscensionLook.innerRingTurn(age), brightness, true,
				SoulAscensionLook.INNER_CLOUD_ALPHA * fade);
	}

	private static void ring(Quads quads, int count, float radius, CrownFrame crown, float halfWidth, float halfHeight,
			@Nullable float[] heights, float turnDegrees, Brightness brightness, boolean inner, float alpha) {
		float scale = halfHeight / (inner ? INNER_HALF_HEIGHT : OUTER_HALF_HEIGHT);
		for (int i = 0; i < count; i++) {
			float angle = (turnDegrees + i * 360.0F / count) * Mth.DEG_TO_RAD;
			Vector3f at = crown.at(Mth.cos(angle) * radius, heights != null ? heights[i % heights.length] * scale : 0.0F,
					Mth.sin(angle) * radius).toVector3f();
			quads.facing(at.x, at.y, at.z, halfWidth, halfHeight, Cell.cloud(inner ? i + 1 : i, brightness.bright(i, inner)),
					alpha);
		}
	}

	private static Vector3f[] strand(Way way, int strand, float rise, float age) {
		Vector3f[] points = new Vector3f[WISP_SEGMENTS + 1];
		for (int k = 0; k <= WISP_SEGMENTS; k++) {
			double share = SoulAscensionMotion.strandShare(k / (double) WISP_SEGMENTS, rise);
			points[k] = way.anchor().add(SoulAscensionMotion.strand(strand, share, age, way.ascendYaw(), way.slant(),
					way.span())).toVector3f();
		}
		return points;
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
		float partialTick = partialTick(event.getPartialTick(), soul);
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
		// what is drawn clears away from this eye (SoulAscensionMotion.nearEyeFade); null to draw all of it
		@Nullable
		private Vector3f clearEye;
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

		void clearOf(@Nullable Vector3f eye) {
			clearEye = eye;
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
			patch(new Vector3f(x - rx - ux, y - ry - uy, z - rz - uz), new Vector3f(x + rx - ux, y + ry - uy, z + rz - uz),
					new Vector3f(x + rx + ux, y + ry + uy, z + rz + uz), new Vector3f(x - rx + ux, y - ry + uy, z - rz + uz),
					cell, 0.0F, 1.0F, alpha);
		}

		/** A plane from its top to its foot, half as wide there as the two vectors across; the texture's top at the top. */
		void sheet(Vector3f top, Vector3f foot, Vector3f topHalf, Vector3f footHalf, Cell cell, float alpha) {
			if (top.y - foot.y < 0.01F) {
				return;
			}
			patch(new Vector3f(foot).sub(footHalf), new Vector3f(foot).add(footHalf), new Vector3f(top).add(topHalf),
					new Vector3f(top).sub(topHalf), cell, 0.0F, 1.0F, alpha);
		}

		/** A strip from its top to its bottom, turned about its length toward the camera; the texture's top at the top. */
		void shaft(Vector3f view, Vector3f top, Vector3f bottom, float halfWidth, Cell cell, float alpha) {
			Vector3f toEye = new Vector3f(view).sub(new Vector3f(top).add(bottom).mul(0.5F));
			Vector3f side = new Vector3f(bottom).sub(top).cross(toEye);
			if (side.lengthSquared() < 1.0E-6F) {
				return;
			}
			side.normalize(halfWidth);
			sheet(top, bottom, side, side, cell, alpha);
		}

		/** A strip through {@code points}, bottom first, each of its lengths turned toward the camera. */
		void ribbon(Vector3f view, Vector3f[] points, float halfWidth, Cell cell, float alpha) {
			int last = points.length - 1;
			Vector3f[] sides = new Vector3f[points.length];
			for (int k = 0; k <= last; k++) {
				Vector3f side = new Vector3f(points[Math.max(k - 1, 0)]).sub(points[Math.min(k + 1, last)])
						.cross(new Vector3f(view).sub(points[k]));
				sides[k] = side.lengthSquared() < 1.0E-6F ? new Vector3f(level).mul(halfWidth) : side.normalize(halfWidth);
			}
			for (int k = 0; k < last; k++) {
				patch(new Vector3f(points[k]).sub(sides[k]), new Vector3f(points[k]).add(sides[k]),
						new Vector3f(points[k + 1]).add(sides[k + 1]), new Vector3f(points[k + 1]).sub(sides[k + 1]), cell,
						k / (float) last, (k + 1) / (float) last, alpha);
			}
		}

		// A flat patch by its corners, round from the bottom left, over the cell's height from one share of it (0 at its
		// bottom) to another; near the eye it clears away from, in cells small enough for the fade.
		private void patch(Vector3f a, Vector3f b, Vector3f c, Vector3f d, Cell cell, float from, float to, float alpha) {
			if (alpha <= 0.002F) {
				return;
			}
			float u0 = cell.u / ATLAS_SIZE + INSET;
			float u1 = (cell.u + cell.width) / ATLAS_SIZE - INSET;
			float top = cell.v / ATLAS_SIZE + INSET;
			float bottom = (cell.v + cell.height) / ATLAS_SIZE - INSET;
			float v0 = Mth.lerp(to, bottom, top);
			float v1 = Mth.lerp(from, bottom, top);
			if (clearEye == null || clearOfEye(a, b, c, d)) {
				corner(a, u0, v1, alpha);
				corner(b, u1, v1, alpha);
				corner(c, u1, v0, alpha);
				corner(d, u0, v0, alpha);
				return;
			}
			int across = cells(Math.max(a.distance(b), d.distance(c)));
			int along = cells(Math.max(a.distance(d), b.distance(c)));
			Vector3f[][] points = new Vector3f[along + 1][across + 1];
			float[][] alphas = new float[along + 1][across + 1];
			for (int j = 0; j <= along; j++) {
				for (int i = 0; i <= across; i++) {
					float s = i / (float) across;
					Vector3f p = new Vector3f(a).lerp(b, s).lerp(new Vector3f(d).lerp(c, s), j / (float) along);
					points[j][i] = p;
					alphas[j][i] = alpha * (float) SoulAscensionMotion.nearEyeFade(p.distance(clearEye));
				}
			}
			for (int j = 0; j < along; j++) {
				float vb = Mth.lerp(j / (float) along, v1, v0);
				float vt = Mth.lerp((j + 1) / (float) along, v1, v0);
				for (int i = 0; i < across; i++) {
					if (Math.max(Math.max(alphas[j][i], alphas[j][i + 1]), Math.max(alphas[j + 1][i], alphas[j + 1][i + 1]))
							<= 0.002F) {
						continue;
					}
					float ul = Mth.lerp(i / (float) across, u0, u1);
					float ur = Mth.lerp((i + 1) / (float) across, u0, u1);
					corner(points[j][i], ul, vb, alphas[j][i]);
					corner(points[j][i + 1], ur, vb, alphas[j][i + 1]);
					corner(points[j + 1][i + 1], ur, vt, alphas[j + 1][i + 1]);
					corner(points[j + 1][i], ul, vt, alphas[j + 1][i]);
				}
			}
		}

		private static int cells(float length) {
			return Mth.clamp(Mth.ceil(length / CLEAR_CELL), 1, MAX_CLEAR_CELLS);
		}

		// no point of the patch nearer to the eye than where all of it shows
		private boolean clearOfEye(Vector3f a, Vector3f b, Vector3f c, Vector3f d) {
			Vector3f middle = new Vector3f(a).add(b).add(c).add(d).mul(0.25F);
			float reach = Math.max(Math.max(middle.distance(a), middle.distance(b)),
					Math.max(middle.distance(c), middle.distance(d)));
			return middle.distance(clearEye) - reach >= SoulAscensionMotion.NEAR_EYE_FULL;
		}

		// The clouds' material is unlit (ModRenderTypes.standEmissiveNoDepthWrite), so they keep the texture's full colour from
		// any side, whatever normal a shader pack writes over this one; up is the normal a lit program draws at full colour too.
		private void corner(Vector3f at, float u, float v, float alpha) {
			float weight = premultiplied ? alpha : 1.0F;
			vertices.addVertex(matrix, at.x, at.y, at.z)
					.setColor(red * weight, green * weight, blue * weight, alpha)
					.setUv(u, v)
					.setOverlay(OverlayTexture.NO_OVERLAY)
					.setLight(ClientUtil.MAX_LIGHT)
					.setNormal(pose, 0.0F, 1.0F, 0.0F);
		}
	}
}
