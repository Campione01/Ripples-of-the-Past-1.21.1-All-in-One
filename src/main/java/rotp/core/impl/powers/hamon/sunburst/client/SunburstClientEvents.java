package rotp.core.impl.powers.hamon.sunburst.client;

import javax.annotation.Nullable;

import org.joml.Matrix4f;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;

import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.client.render.EntityMaskPostEffect;
import rotp.core.client.firstperson.FirstPersonRender;
import rotp.core.core.JojoMod;
import rotp.core.impl.powers.hamon.sunburst.SunburstState;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ComputeFovModifierEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;

/** When the client's picture of a body burnt open by its own Hamon is ticked and drawn, and what it takes the place of. */
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class SunburstClientEvents {
	private static final ResourceLocation EDGE = JojoMod.resLoc("textures/entity/sunburst/edge_view.png");
	private static final ResourceLocation FLASH = JojoMod.resLoc("textures/entity/sunburst/flash_view.png");
	/** How deep the pictures over the view lie, as the game's own. */
	private static final int OVERLAY_DEPTH = -90;

	private static long frame;
	private static boolean drawingLevel;
	/** What the game last made of the field of view for whoever the camera is with, while his body had not burst. */
	private static float fovModifierBeforeBurst = 1.0F;
	/** Leads out of the place the game draws the hands in, while we have them drawn. */
	@Nullable
	private static Matrix4f outOfHandSpace;

	private SunburstClientEvents() {}

	/** Counts the pictures drawn. */
	static long frame() {
		return frame;
	}

	/** Whether the level is being drawn from the camera's place. */
	static boolean isDrawingLevel() {
		return drawingLevel;
	}

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Post event) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level != null && !minecraft.isPaused()) {
			SunburstVisual.tickAll();
		}
	}

	@SubscribeEvent
	public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
		SunburstVisual.clear();
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onFrameStart(RenderFrameEvent.Pre event) {
		frame++;
		drawingLevel = false;
		LocalPlayer player = Minecraft.getInstance().player;
		SunburstVisual own = player != null ? SunburstVisual.of(player) : null;
		if (own != null && own.isBurning()) {
			// the client takes every loss of its own player's health for a blow and turns it red; it burns from within
			player.hurtTime = 0;
		}
		SunburstVisual.all().forEach(SunburstVisual::updateSheets);
	}

	// ------------------------------------------------------------------------------------------------ the body

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
		beforeBody(event.getEntity(), event.getPartialTick(), event);
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onRenderLiving(RenderLivingEvent.Pre<?, ?> event) {
		beforeBody(event.getEntity(), event.getPartialTick(), event);
	}

	private static void beforeBody(LivingEntity entity, float partialTick, ICancellableEvent event) {
		SunburstVisual visual = SunburstVisual.of(entity);
		if (visual == null) {
			return;
		}
		if (drawingLevel && !ClientRenderCompatibility.isIrisShadowPass() && !EntityMaskPostEffect.isCapturePass()) {
			visual.bodyInView();
		}
		if (visual.isBroken(visual.steady(partialTick))) {
			event.setCanceled(true);
		}
	}

	/** Whether nothing of the entity is to be seen on the ground either. */
	public static boolean hidesShadow(Entity entity, float partialTick) {
		SunburstVisual visual = entity instanceof LivingEntity living ? SunburstVisual.of(living) : null;
		return visual != null && visual.isBroken(visual.steady(partialTick));
	}

	@SubscribeEvent
	public static void onLevelStage(RenderLevelStageEvent event) {
		RenderLevelStageEvent.Stage stage = event.getStage();
		if (stage == RenderLevelStageEvent.Stage.AFTER_SKY) {
			drawingLevel = true;
		}
		else if (stage == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
			drawingLevel = false;
		}
		boolean pieces = stage == RenderLevelStageEvent.Stage.AFTER_ENTITIES;
		if (!pieces && stage != RenderLevelStageEvent.Stage.AFTER_PARTICLES || !SunburstVisual.isAnyLit()
				|| EntityMaskPostEffect.isCapturePass() || ClientRenderCompatibility.isIrisShadowPass()) {
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		RenderTarget particles = minecraft.levelRenderer.getParticlesTarget();
		boolean fabulous = !pieces && Minecraft.useShaderTransparency() && particles != null;
		if (fabulous) {
			// that graphics mode draws particles into a picture of their own, where light without a surface is lost
			minecraft.getMainRenderTarget().bindWrite(false);
		}
		Vec3 eye = event.getCamera().getPosition();
		MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
		LightBrush brush = LightBrush.inScene();
		for (SunburstVisual visual : SunburstVisual.all()) {
			if (!visual.isLit() || visual.entity().isInvisible()) {
				continue;
			}
			float partialTick = visual.steady(event.getPartialTick().getGameTimeDeltaPartialTick(true));
			if (pieces) {
				visual.drawPieces(buffers, brush, eye, partialTick);
			}
			else {
				visual.drawLight(brush, eye, partialTick);
			}
		}
		LightBrush.flush();
		if (fabulous) {
			particles.bindWrite(false);
		}
	}

	// ------------------------------------------------------------------------------------------------ the user's own view

	/**
	 * The view stays as wide as it was before the burst: whoever is locked has no walking speed, by which the game reckons it,
	 * and would seem to be looked at from close by all at once.
	 */
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onFovModifier(ComputeFovModifierEvent event) {
		if (SunburstState.hasBurst(event.getPlayer())) {
			event.setNewFovModifier(fovModifierBeforeBurst);
		}
		else {
			fovModifierBeforeBurst = event.getNewFovModifier();
		}
	}

	/** The user's own body where his hands are drawn as the game draws them, null otherwise: then they are not ours to crack. */
	@Nullable
	private static SunburstVisual ownHands() {
		LocalPlayer player = Minecraft.getInstance().player;
		SunburstVisual own = player != null && !player.isInvisible() && !player.isScoping() ? SunburstVisual.of(player) : null;
		// where something draws his whole body in his own view, his hands are that body's
		return own != null && (own.isOpen() || own.isCracked()) && own.isOwnView() && !own.isOwnBodyInView() ? own : null;
	}

	/** Whether the user's other arm is drawn by us beside whatever the game draws. */
	public static boolean drawsOffHand() {
		return ownHands() != null && Minecraft.getInstance().player.getOffhandItem().isEmpty();
	}

	/** Both hands crack, but what one holds stays in it as in every Hamon breath, until the body breaks and nothing is left. */
	@SubscribeEvent(priority = EventPriority.LOW)
	public static void onRenderHand(RenderHandEvent event) {
		SunburstVisual own = ownHands();
		if (own == null) {
			return;
		}
		LocalPlayer player = Minecraft.getInstance().player;
		float partialTick = own.steady(event.getPartialTick());
		boolean broken = own.isBroken(partialTick);
		boolean mainHand = broken || player.getMainHandItem().isEmpty();
		// a map that takes both hands is drawn with both by the game
		boolean offHand = broken || player.getOffhandItem().isEmpty() && !FirstPersonRender.vanillaRendersBothMapArms(event);
		if (event.getHand() == InteractionHand.OFF_HAND) {
			event.setCanceled(offHand);
			return;
		}
		event.setCanceled(mainHand);
		Matrix4f view = new Matrix4f(event.getPoseStack().last().pose());
		if (!broken) {
			own.forgetHands();
			outOfHandSpace = new Matrix4f(view).invert();
			try {
				if (mainHand) {
					FirstPersonRender.renderExtraPlayerArm(event, player, InteractionHand.MAIN_HAND);
				}
				if (offHand) {
					FirstPersonRender.renderExtraPlayerArm(event, player, InteractionHand.OFF_HAND);
				}
			}
			finally {
				outOfHandSpace = null;
			}
		}
		own.drawHands(event.getMultiBufferSource(), LightBrush.inScene(), view, partialTick, event.getPackedLight());
		if (event.getMultiBufferSource() instanceof MultiBufferSource.BufferSource buffers && !SunburstLightLate.takes()) {
			// the light lies over the hands: they have to be there first
			buffers.endBatch();
		}
		LightBrush.flush();
	}

	static void keepHand(SunburstVisual visual, HumanoidArm side, PoseStack poseStack, ModelPart arm) {
		if (outOfHandSpace != null) {
			visual.keepHand(side, outOfHandSpace, poseStack, arm);
		}
	}

	@SubscribeEvent
	public static void onRenderGui(RenderGuiEvent.Pre event) {
		SunburstVisual own = Minecraft.getInstance().getCameraEntity() instanceof LivingEntity seeing ? SunburstVisual.of(seeing) : null;
		if (own == null || !own.isOpen() || !own.isOwnView()) {
			return;
		}
		float partialTick = own.steady(event.getPartialTick().getGameTimeDeltaPartialTick(true));
		GuiGraphics graphics = event.getGuiGraphics();
		float edge = own.edgeOfView(partialTick);
		if (edge > 0.0F) {
			// the gold creeps in from the edge: the picture shrinks to the screen as it grows stronger
			picture(graphics, EDGE, 1.0F + 0.5F * (1.0F - edge), 0.35F + 0.65F * edge, GlStateManager.DestFactor.ONE_MINUS_SRC_COLOR);
		}
		float flash = own.flashOfView(partialTick);
		if (flash > 0.0F) {
			picture(graphics, FLASH, 1.0F, flash, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
		}
	}

	/** Lays a picture with premultiplied colours over the view, under all of the HUD. */
	private static void picture(GuiGraphics graphics, ResourceLocation picture, float size, float strength, GlStateManager.DestFactor behind) {
		int width = Math.round(graphics.guiWidth() * size);
		int height = Math.round(graphics.guiHeight() * size);
		RenderSystem.disableDepthTest();
		RenderSystem.depthMask(false);
		RenderSystem.enableBlend();
		RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE, behind, GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE);
		graphics.setColor(strength, strength, strength, strength);
		graphics.blit(picture, (graphics.guiWidth() - width) / 2, (graphics.guiHeight() - height) / 2, OVERLAY_DEPTH, 0.0F, 0.0F,
				width, height, width, height);
		graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
		RenderSystem.defaultBlendFunc();
		RenderSystem.disableBlend();
		RenderSystem.depthMask(true);
		RenderSystem.enableDepthTest();
	}
}
