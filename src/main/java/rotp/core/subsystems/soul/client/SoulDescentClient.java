package rotp.core.subsystems.soul.client;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import rotp.core.api.client.render.WorldRenderBuffers;
import rotp.core.api.client.soul.SoulDescentStyles;
import rotp.core.client.ClientTimeStopHandler;
import rotp.core.client.util.functions.ClientUtil;
import rotp.core.core.JojoMod;
import rotp.core.init.ModParticles;
import rotp.core.subsystems.soul.SoulAscensionLook;
import rotp.core.subsystems.soul.SoulDescentLook;
import rotp.core.subsystems.soul.client.real.SoulRealFx;
import rotp.core.subsystems.soul.descent.SoulDescentViews;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/**
 * A client's side of soul descents (SoulDescentViews): picks each one's presentation (SoulDescentPresentation) from its
 * source's style, hides the body while a look stands in for it, draws the looks after the entities, sheds the motes,
 * and holds the local player still while its own soul comes down (the server holds it too). The realistic look draws
 * the soul's form and the body as the pixel one does and leaves the clouds and the light to the realistic pass
 * (SoulRealFx); a descent that pass does not draw this frame (more than two, no open sky) keeps the pixel clouds. A look
 * that fails falls back and is logged once: the realistic look to the pixel one until the next resource reload, the
 * pixel one to the body until the next login.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class SoulDescentClient {
	private static final double MOTE_RISE = 0.03D;
	private static boolean pixelFailed;
	private static Runnable afterParticles;

	private SoulDescentClient() {}

	/** The look a descent from {@code view}'s source is shown in now. */
	static SoulDescentPresentation presentation(SoulDescentViews.View view) {
		return SoulDescentPresentation.choose(SoulDescentStyles.styleFor(view.source()), realisticReady(), pixelReady());
	}

	/** A descent from {@code view}'s source is shown in the realistic look now. */
	public static boolean realistic(SoulDescentViews.View view) {
		return presentation(view) == SoulDescentPresentation.REALISTIC;
	}

	// the realistic look draws its forms with the pixel look's code
	private static boolean realisticReady() {
		return pixelReady() && SoulRealFx.ready();
	}

	private static boolean pixelReady() {
		return !pixelFailed;
	}

	/** Release any unplayed draw and tell the pack pass whether this frame may need descent light. */
	static boolean beginFrame() {
		afterParticles = null;
		return pixelReady() && !SoulDescentViews.views().isEmpty();
	}

	private static boolean hidden(Entity entity) {
		SoulDescentViews.View view = SoulDescentViews.view(entity.getId());
		return view != null && SoulDescentViews.isDescending(entity) && presentation(view).hidesBody();
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onRenderLiving(RenderLivingEvent.Pre<?, ?> event) {
		if (!SoulDescentViews.views().isEmpty() && hidden(event.getEntity())) {
			event.setCanceled(true);
		}
	}

	@SubscribeEvent
	public static void onRenderHand(RenderHandEvent event) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player != null && minecraft.getCameraEntity() == minecraft.player
				&& !SoulDescentViews.views().isEmpty() && hidden(minecraft.player)) {
			event.setCanceled(true);
		}
	}

	// the local player's own tick moves it: skipped while its soul comes down, as the server skips a mob's, and what it
	// was moving with is dropped as the server drops it, so that it does not carry on after the landing
	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onEntityTick(EntityTickEvent.Pre event) {
		Entity entity = event.getEntity();
		if (entity.level().isClientSide() && !SoulDescentViews.views().isEmpty() && entity == Minecraft.getInstance().player
				&& SoulDescentViews.isDescending(entity)) {
			event.setCanceled(true);
			entity.setDeltaMovement(Vec3.ZERO);
			entity.fallDistance = 0.0F;
		}
	}

	@SubscribeEvent
	public static void onMovementInput(MovementInputUpdateEvent event) {
		if (!SoulDescentViews.views().isEmpty() && SoulDescentViews.isDescending(event.getEntity())) {
			var input = event.getInput();
			input.forwardImpulse = 0.0F;
			input.leftImpulse = 0.0F;
			input.up = false;
			input.down = false;
			input.left = false;
			input.right = false;
			input.jumping = false;
			input.shiftKeyDown = false;
		}
	}

	@SubscribeEvent
	public static void onInteractionKey(InputEvent.InteractionKeyMappingTriggered event) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player != null && !SoulDescentViews.views().isEmpty()
				&& SoulDescentViews.isDescending(minecraft.player)) {
			event.setSwingHand(false);
			event.setCanceled(true);
		}
	}

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Post event) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.gameMode == null || minecraft.level == null || minecraft.player == null) {
			SoulDescentViews.clear();
			return;
		}
		ClientLevel level = minecraft.level;
		if (minecraft.isPaused()) {
			return;
		}
		SoulDescentViews.tick();
		for (Map.Entry<Integer, SoulDescentViews.View> entry : SoulDescentViews.views().entrySet()) {
			if (level.getEntity(entry.getKey()) instanceof LivingEntity body
					&& presentation(entry.getValue()) != SoulDescentPresentation.BODY
					&& !body.isInvisibleTo(minecraft.player)) {
				shedMotes(level, body, entry.getValue());
			}
		}
	}

	private static void shedMotes(ClientLevel level, LivingEntity body, SoulDescentViews.View view) {
		if (ClientTimeStopHandler.shouldFreezeVisualTick()) {
			// the particles neither age nor join while time stands still: the shared count would run ahead of them
			return;
		}
		int tick = (int) view.tick(SoulDescentViews.clock(), 0.0F);
		int motes = SoulDescentLook.motesThisTick(tick, view.ticks());
		if (motes == 0) {
			return;
		}
		boolean landing = SoulDescentLook.landed(tick, view.ticks());
		double height = landing ? 0.0D
				: SoulDescentLook.soulHeight(tick, view.ticks(), SoulDescentFx.site(body).cloudHeight());
		long now = level.getGameTime();
		RandomSource random = body.getRandom();
		for (int i = 0; i < motes && SoulAscensionParticles.takeShared(now, SoulAscensionLook.MOTE_LIFETIME); i++) {
			float angle = random.nextFloat() * Mth.TWO_PI;
			double radius = landing ? 0.4D + random.nextDouble() * 0.8D : 0.3D + random.nextDouble() * 0.6D;
			double out = landing ? 0.02D : 0.0D;
			level.addParticle(ModParticles.SOUL_MOTE.get(),
					body.getX() + Mth.cos(angle) * radius, body.getY() + height + random.nextDouble() * body.getBbHeight(),
					body.getZ() + Mth.sin(angle) * radius, Mth.cos(angle) * out, MOTE_RISE, Mth.sin(angle) * out);
		}
	}

	@SubscribeEvent
	public static void onLeaveLevel(EntityLeaveLevelEvent event) {
		if (event.getLevel().isClientSide()) {
			SoulDescentViews.forget(event.getEntity().getId());
		}
	}

	@SubscribeEvent
	public static void onLoggingIn(ClientPlayerNetworkEvent.LoggingIn event) {
		SoulDescentViews.clear();
		pixelFailed = false;
	}

	@SubscribeEvent
	public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
		SoulDescentViews.clear();
	}

	@SubscribeEvent
	public static void onRenderLevelStage(RenderLevelStageEvent event) {
		var stage = event.getStage();
		boolean play = stage == RenderLevelStageEvent.Stage.AFTER_PARTICLES && afterParticles != null;
		if ((!play && stage != RenderLevelStageEvent.Stage.AFTER_ENTITIES) || SoulDescentViews.views().isEmpty()) {
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		if (level == null || rotp.core.api.client.render.EntityMaskPostEffect.isCapturePass()
				|| rotp.core.api.client.render.ClientRenderCompatibility.isIrisShadowPass()) {
			return;
		}
		if (play) {
			Runnable draw = afterParticles;
			afterParticles = null;
			draw.run();
			return;
		}
		Camera camera = event.getCamera();
		float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
		List<SoulDescentFx.Shot> shots = new ArrayList<>();
		for (Map.Entry<Integer, SoulDescentViews.View> entry : SoulDescentViews.views().entrySet()) {
			if (level.getEntity(entry.getKey()) instanceof LivingEntity body && !body.isInvisibleTo(minecraft.player)
					&& presentation(entry.getValue()) != SoulDescentPresentation.BODY) {
				SoulDescentFx.Shot shot = SoulDescentFx.shot(body, entry.getValue(), partialTick, camera);
				if (shot != null) {
					shots.add(shot);
				}
			}
		}
		if (shots.isEmpty()) {
			return;
		}
		List<SoulDescentFx.Shot> pixel = new ArrayList<>(shots.size());
		for (SoulDescentFx.Shot shot : shots) {
			if (!SoulRealFx.claims(shot.body())) {
				pixel.add(shot);
			}
		}
		MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
		// Keep the entity-stage snapshot. Only the private draw must wait for Iris's opaque entities.
		if (!pixel.isEmpty() && WorldRenderBuffers.batchesWorld(buffers) && !SoulPackLate.takes()) {
			afterParticles = () -> draw(shots, pixel, camera, WorldRenderBuffers.ordered(buffers));
		}
		else {
			draw(shots, pixel, camera, buffers);
		}
	}

	private static void draw(List<SoulDescentFx.Shot> shots, List<SoulDescentFx.Shot> pixel, Camera camera,
			MultiBufferSource.BufferSource buffers) {
		try {
			Set<RenderType> forms = new LinkedHashSet<>();
			for (SoulDescentFx.Shot shot : shots) {
				SoulDescentFx.drawForms(shot, ClientUtil.partialTick(shot.body()), buffers, forms);
			}
			forms.forEach(buffers::endBatch);
			for (SoulDescentFx.Shot shot : pixel) {
				SoulDescentFx.drawLight(shot, buffers, camera);
			}
			buffers.endBatch(SoulLightRenderType.of(SoulAscensionFx.ATLAS));
			for (SoulDescentFx.Shot shot : pixel) {
				SoulDescentFx.drawCloudGlow(shot, buffers, camera);
			}
			buffers.endBatch(SoulLightRenderType.of(SoulAscensionFx.GLOW_ATLAS));
			for (SoulDescentFx.Shot shot : pixel) {
				buffers.endBatch(SoulDescentFx.drawClouds(shot, buffers, camera));
			}
		}
		catch (RuntimeException e) {
			WorldRenderBuffers.discardFailedDraw(buffers);
			pixelFailed = true;
			JojoMod.getLogger().error("The pixel look of soul descents failed; their bodies are shown instead.", e);
		}
	}
}
