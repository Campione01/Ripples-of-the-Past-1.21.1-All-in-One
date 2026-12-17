package rotp.core.subsystems.soul.client;

import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;

import rotp.core.client.rendertype.ModRenderTypes;
import rotp.core.subsystems.soul.SoulAscensionLook;
import rotp.core.subsystems.soul.SoulAscensionLook.Cell;
import rotp.core.subsystems.soul.SoulAscensionLook.Layout;
import rotp.core.subsystems.soul.SoulAscensionLook.Lod;
import rotp.core.subsystems.soul.SoulAscensionLook.Mode;
import rotp.core.subsystems.soul.SoulAscensionLook.Site;
import rotp.core.subsystems.soul.SoulAscensionLook.Tint;
import rotp.core.subsystems.soul.SoulDescentLook;
import rotp.core.subsystems.soul.descent.SoulDescentViews;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Draws one soul's golden descent onto its body in the pixel look (SoulDescentLook), with the ascension's parts
 * (SoulAscensionFx): the soul's still translucent form coming down the light and the body coming through it as it lands;
 * then the light screened on: the warm light behind the opening, the veil and the filaments, the soul's glow and the
 * landing's flash; then the light of the clouds as they open and thin out; then the clouds blended over. Positions from
 * the body's feet. Each part is drawn for every descent before the next part starts, so that each batch is drawn once
 * and in that order. A descent the realistic pass draws (SoulRealFx) takes only its forms from here.
 */
public final class SoulDescentFx {
	private static final int SITE_REFRESH_TICKS = 20;
	// an ascension of this length hangs its crown at the open sky's 10.5 blocks
	private static final int CROWN_LIFE_SPAN = 200;
	// the ascension's values at rest, for the parts whose strength the descent's timeline then scales
	private static final float STEADY_AGE = 100.0F;
	private static final float STEADY_LEFT = 100.0F;
	private static final float OWN_VIEW_FORM_HEIGHT = 2.5F;
	private static final float FLASH_HALF_WIDTH = 1.1F;
	private static final float FLASH_HALF_HEIGHT = 1.5F;

	private static final Map<LivingEntity, Site> SITES = new WeakHashMap<>();
	private static final Map<LivingEntity, Long> SITE_TICKS = new WeakHashMap<>();

	private SoulDescentFx() {}

	/** One descent at one frame. */
	record Shot(LivingEntity body, float tick, int ticks, PoseStack pose, SoulAscensionFx.Scene scene, double soulHeight,
			float middle, boolean ownView) {}

	@Nullable
	static Shot shot(LivingEntity body, SoulDescentViews.View view, float partialTick, Camera camera) {
		float tick = view.tick(SoulDescentViews.clock(), partialTick);
		int ticks = view.ticks();
		if (SoulDescentLook.over(tick, ticks)) {
			return null;
		}
		Vec3 eye = camera.getPosition();
		double x = Mth.lerp(partialTick, body.xo, body.getX());
		double y = Mth.lerp(partialTick, body.yo, body.getY());
		double z = Mth.lerp(partialTick, body.zo, body.getZ());
		PoseStack pose = new PoseStack();
		pose.translate(x - eye.x, y - eye.y, z - eye.z);
		Site site = site(body);
		Vector3f toEye = new Vector3f((float) (eye.x - x), (float) (eye.y - y), (float) (eye.z - z));
		Minecraft minecraft = Minecraft.getInstance();
		boolean ownView = minecraft.getCameraEntity() == body && !camera.isDetached();
		Layout layout = SoulAscensionLook.layout(ownView ? Lod.NEAR : Lod.of(toEye.length()), site.mode() == Mode.LOW_CEILING);
		float axisDistance = Mth.sqrt(toEye.x * toEye.x + toEye.z * toEye.z);
		SoulAscensionFx.Frame frame = frame(tick, ticks, site, axisDistance);
		SoulAscensionFx.Scene scene = SoulAscensionFx.Scene.of(frame, site, layout, 0.0F, (float) site.cloudHeight(),
				toEye, ownView, camera);
		double height = SoulDescentLook.soulHeight(tick, ticks, site.cloudHeight());
		return new Shot(body, tick, ticks, pose, scene, height, body.getBbHeight() * 0.5F, ownView);
	}

	/** The descent's look at {@code tick}, in the ascension's terms. */
	static SoulAscensionFx.Frame frame(float tick, int ticks, Site site, float axisDistance) {
		int count = SoulDescentLook.filaments();
		float[] reach = new float[count];
		float[] alpha = new float[count];
		int[] frames = new int[count];
		float after = SoulDescentLook.afterFade(tick, ticks);
		for (int i = 0; i < count; i++) {
			reach[i] = SoulDescentLook.filamentReach(tick, ticks, i);
			alpha[i] = SoulAscensionLook.filamentAlpha(site, false, tick, STEADY_LEFT, i, axisDistance) * after;
			// the resolve-up's quicker pulse, for the quicker look
			frames[i] = SoulAscensionLook.filamentFrame(tick, i, true);
		}
		float veil = SoulAscensionLook.veilAlpha(site, false, STEADY_AGE, STEADY_LEFT, axisDistance)
				* SoulDescentLook.veilFade(tick, ticks);
		boolean bright = SoulDescentLook.brightClouds(tick, ticks);
		return new SoulAscensionFx.Frame(tick, false, SoulDescentLook.domeFade(tick, ticks),
				SoulDescentLook.domeScale(tick, ticks), 1.0F + (SoulAscensionLook.DISSOLVE_SPREAD - 1.0F) * (1.0F - after),
				SoulDescentLook.curtainFade(tick, ticks), SoulDescentLook.wispAlpha(tick, ticks),
				SoulDescentLook.wispRise(tick, ticks), SoulDescentLook.sourceFade(tick, ticks), 1.0F, veil, reach, alpha,
				frames, SoulAscensionLook.cloudTint(site), SoulAscensionLook.beamTint(site), (cloud, inner) -> bright);
	}

	/** The soul's form, lit as the air it comes through, and as it lands the body coming through; into {@code used}. */
	static void drawForms(Shot shot, float partialTick, MultiBufferSource buffers, Set<RenderType> used) {
		LivingEntity body = shot.body();
		float yBody = Mth.rotLerp(partialTick, body.yBodyRotO, body.yBodyRot);
		float yHead = Mth.rotLerp(partialTick, body.yHeadRotO, body.yHeadRot);
		float xRot = Mth.lerp(partialTick, body.xRotO, body.getXRot());
		float soulAlpha = SoulDescentLook.soulAlpha(shot.tick(), shot.ticks());
		if (soulAlpha > 0.004F && (!shot.ownView() || shot.soulHeight() > OWN_VIEW_FORM_HEIGHT)) {
			Vec3 at = body.getPosition(partialTick).add(0.0D, shot.soulHeight() + shot.middle(), 0.0D);
			int light = LevelRenderer.getLightColor(body.level(), BlockPos.containing(at));
			shot.pose().pushPose();
			shot.pose().translate(0.0D, shot.soulHeight(), 0.0D);
			add(used, SoulForm.draw(body, yBody, yHead, xRot, partialTick, shot.pose(), buffers, light,
					SoulForm.SOUL_OVERLAY, SoulDescentLook.soulTint(shot.tick(), shot.ticks()), soulAlpha));
			shot.pose().popPose();
		}
		float bodyAlpha = SoulDescentLook.bodyAlpha(shot.tick(), shot.ticks());
		if (!SoulDescentLook.landed(shot.tick(), shot.ticks()) && bodyAlpha > 0.004F && !shot.ownView()) {
			int light = Minecraft.getInstance().getEntityRenderDispatcher().getPackedLightCoords(body, partialTick);
			add(used, SoulForm.draw(body, yBody, yHead, xRot, partialTick, shot.pose(), buffers, light,
					LivingEntityRenderer.getOverlayCoords(body, 0.0F), 0xFFFFFF, bodyAlpha));
		}
	}

	private static void add(Set<RenderType> used, @Nullable RenderType type) {
		if (type != null) {
			used.add(type);
		}
	}

	/** The light: the opening's light, the veil and the filaments, the soul's glow and the landing's flash. */
	static void drawLight(Shot shot, MultiBufferSource buffers, Camera camera) {
		SoulAscensionFx.Quads light = new SoulAscensionFx.Quads(
				buffers.getBuffer(SoulLightRenderType.of(SoulAscensionFx.ATLAS)), shot.pose().last(), camera, true);
		SoulAscensionFx.Scene scene = shot.scene();
		SoulAscensionFx.drawLight(light, scene);
		if (!shot.ownView()) {
			float soulAlpha = SoulDescentLook.soulAlpha(shot.tick(), shot.ticks());
			SoulAscensionFx.drawGlow(light, scene, (float) shot.soulHeight() + shot.middle(),
					SoulAscensionLook.glowAlpha(soulAlpha, scene.site()));
		}
		float flash = SoulDescentLook.flash(shot.tick(), shot.ticks());
		if (flash > 0.004F) {
			Vector3f behind = new Vector3f(0.0F, shot.middle(), 0.0F).sub(scene.view());
			if (behind.lengthSquared() > 1.0E-6F) {
				behind.normalize(0.25F);
			}
			float grow = 1.0F + 0.5F * flash;
			light.color(Tint.WHITE);
			light.facing(behind.x, shot.middle() + behind.y, behind.z, FLASH_HALF_WIDTH * grow, FLASH_HALF_HEIGHT * grow,
					Cell.GLOW_RESOLVE_UP, flash);
		}
	}

	/** The light the clouds give off as they open and as they thin out after the landing. */
	static void drawCloudGlow(Shot shot, MultiBufferSource buffers, Camera camera) {
		SoulAscensionFx.drawCloudGlow(new SoulAscensionFx.Quads(
				buffers.getBuffer(SoulLightRenderType.of(SoulAscensionFx.GLOW_ATLAS)), shot.pose().last(), camera, true),
				shot.scene());
	}

	/** The clouds: the strands coming down, the curtains and the crown; their render type. */
	static RenderType drawClouds(Shot shot, MultiBufferSource buffers, Camera camera) {
		RenderType clouds = ModRenderTypes.standTranslucentNoDepthWrite(SoulAscensionFx.ATLAS);
		SoulAscensionFx.drawClouds(new SoulAscensionFx.Quads(buffers.getBuffer(clouds), shot.pose().last(), camera, false),
				shot.scene());
		return clouds;
	}

	/** Where the crown hangs over the body, looked up again once a second. */
	public static Site site(LivingEntity body) {
		Site site = SITES.get(body);
		Long checked = SITE_TICKS.get(body);
		long now = SoulDescentViews.clock();
		if (site == null || checked == null || now - checked >= SITE_REFRESH_TICKS || now < checked) {
			double ceiling = SoulAscensionLook.ceilingHeight(body.level(), body.getX(), body.getY(), body.getZ(),
					SoulAscensionLook.cloudHeight(CROWN_LIFE_SPAN) + 1.0D);
			boolean skyless = !body.level().dimensionType().hasSkyLight();
			float daylight = body.level() instanceof ClientLevel level ? (level.getSkyDarken(1.0F) - 0.2F) / 0.8F : 1.0F;
			site = SoulAscensionLook.site(ceiling, CROWN_LIFE_SPAN, skyless, daylight);
			SITES.put(body, site);
			SITE_TICKS.put(body, now);
		}
		return site;
	}
}
