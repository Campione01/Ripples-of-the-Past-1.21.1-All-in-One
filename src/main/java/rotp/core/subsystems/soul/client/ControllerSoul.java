package rotp.core.subsystems.soul.client;

import java.lang.reflect.Field;

import javax.annotation.Nullable;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import rotp.core.JojoModConfig;
import rotp.core.api.gravity.DirectionalGravityApi;
import rotp.core.api.gravity.DirectionalGravityTransforms;
import rotp.core.client.ClientPowerCache;
import rotp.core.client.ClientProxy;
import rotp.core.client.ui.UiLook;
import rotp.core.client.ui.hud_layout.CoreHudLayout;
import rotp.core.client.ui.hud_layout.HudBox;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_layout.Placement;
import rotp.core.client.ui.hud_misc.LongGauge;
import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.client.util.functions.ClientUtil;
import rotp.core.compat.v1_21_4.renderstate.LivingEntityRenderState;
import rotp.core.core.JojoMod;
import rotp.core.network.c2s.ClRemovePlayerSoulEntityPacket;
import rotp.core.network.c2s.ClSoulRotationPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.soul.SoulAscensionClientState;
import rotp.core.subsystems.soul.SoulEntity;
import rotp.core.util.reflection.ReflectionUtil;

import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent.InteractionKeyMappingTriggered;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class ControllerSoul {
	private static final float HEAD_HALF_SIZE_PIXELS = 4.0F;
	private static final float HEAD_OUTER_LAYER_PIXELS = 0.5F;
	/** A head's breadth: nearer than that, the head of the falling body brushes past the side of the view for a frame. */
	private static final float HEAD_CLEARANCE_PIXELS = 8.0F;

	// 1.16's sheet: the soul's empty strip at v 208, its fill at v 213
	private static final ResourceLocation CLASSIC_SOUL_BAR = JojoMod.resLoc("textures/gui/additional.png");
	private static final Component SKIP_LINE = Component.translatable(
			"jojo_ripples.message.skip_soul_ascension", Component.keybind("key.jump"));
	// 1.16 took the line off the action bar through reflection, and only while it was still the message there
	private static final Field GUI_OVERLAY_MESSAGE = ObfuscationReflectionHelper.findField(Gui.class, "overlayMessageString");
	private static final Field GUI_OVERLAY_MESSAGE_TIME = ObfuscationReflectionHelper.findField(Gui.class, "overlayMessageTime");
	private static SoulEntity playerSoulEntity;
	private static final SoulAscensionClientState STATE = new SoulAscensionClientState();
	private static final SoulFirstPerson VIEW = new SoulFirstPerson();
	private static boolean skipLineShown;

	private ControllerSoul() {}

	@SubscribeEvent
	public static void tick(ClientTickEvent.Post event) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			playerSoulEntity = null;
			STATE.reset();
			skipLineShown = false;
			setView(mc);
			return;
		}

		boolean playerDead = mc.player.isDeadOrDying();
		updatePlayerSoul(mc, playerDead);
		SoulEntity soulOnCamera = ownSoulOnCamera(mc);
		if (soulOnCamera != null) {
			// the soul took its player's look in its tick
			PacketDistributor.sendToServer(new ClSoulRotationPacket(
					soulOnCamera.getId(), soulOnCamera.getYRot(), soulOnCamera.getXRot()));
		}
		boolean canSkip = soulOnCamera != null && soulOnCamera.getLifeSpan() > 0
				&& JojoModConfig.getCommonConfigInstance(true).soulAscensionSkip.get();
		boolean jumpClicked = false;
		// a tap between two ticks; vanilla never takes this key's clicks, so those of the whole life are there at first
		while (canSkip && mc.options.keyJump.consumeClick()) {
			jumpClicked = true;
		}
		if (STATE.asksToSkip(canSkip, mc.options.keyJump.isDown(), jumpClicked,
				mc.screen != null || mc.getOverlay() != null)) {
			PacketDistributor.sendToServer(new ClRemovePlayerSoulEntityPacket(soulOnCamera.getId()));
		}
		mc.player.deathTime = STATE.keptDeathTime(playerDead, mc.player.deathTime);
		setView(mc);
		updateSkipLine(mc, STATE.showsSkipLine(canSkip));
	}

	private static void updateSkipLine(Minecraft mc, boolean show) {
		if (show) {
			ClientProxy.setOverlayMessage(SKIP_LINE, false);
		}
		else if (skipLineShown && SKIP_LINE.equals(ReflectionUtil.getFieldValue(GUI_OVERLAY_MESSAGE, mc.gui))) {
			ReflectionUtil.setFieldValue(GUI_OVERLAY_MESSAGE, mc.gui, null);
			ReflectionUtil.setIntFieldValue(GUI_OVERLAY_MESSAGE_TIME, mc.gui, 0);
		}
		skipLineShown = show;
	}

	// a frame may come between the soul's camera and the next tick
	@SubscribeEvent
	public static void setViewForFrame(RenderFrameEvent.Pre event) {
		setView(Minecraft.getInstance());
	}

	private static void setView(Minecraft mc) {
		CameraType current = mc.options.getCameraType();
		CameraType view = VIEW.view(seesFromSoul(mc), current);
		if (view != current) {
			mc.options.setCameraType(view);
		}
	}

	/**
	 * The perspective key does nothing while its player sees from the soul's eyes: vanilla reads it after this event.
	 */
	@SubscribeEvent
	public static void dropPerspectiveKey(ClientTickEvent.Pre event) {
		Minecraft mc = Minecraft.getInstance();
		if (seesFromSoul(mc)) {
			while (mc.options.keyTogglePerspective.consumeClick()) {}
		}
	}

	private static boolean seesFromSoul(Minecraft mc) {
		return mc.player != null && (STATE.followsSoul() || ownSoulOnCamera(mc) != null);
	}

	private static void updatePlayerSoul(Minecraft mc, boolean playerDead) {
		// the client ticks on in a paused game, the soul's life does not
		if (mc.isPaused()) {
			return;
		}
		SoulEntity ownSoul = ownSoulOnCamera(mc);
		// the server's camera packet is lost on a client that does not know the soul yet
		if (ownSoul == null && playerSoulEntity == null && STATE.awaitsSoul()) {
			ownSoul = ownSoulInLevel(mc);
		}
		if (ownSoul != null) {
			playerSoulEntity = ownSoul;
		}

		boolean ownSoulLives = playerSoulEntity != null && playerSoulEntity.isAlive()
				&& playerSoulEntity.getOriginEntity() == mc.player;
		STATE.tick(ownSoulLives, ownSoulLives ? playerSoulEntity.getLifeSpan() : 0, playerDead,
				mc.player.isSpectator());
		if (playerSoulEntity == null) {
			return;
		}
		Entity cameraEntity = mc.getCameraEntity();
		if (!STATE.followsSoul()) {
			if (cameraEntity == playerSoulEntity) {
				ClientUtil.setCameraEntityPreventShaderSwitch(mc.player);
			}
			playerSoulEntity = null;
		}
		else if (cameraEntity != playerSoulEntity) {
			ClientUtil.setCameraEntityPreventShaderSwitch(playerSoulEntity);
		}
	}

	/** The camera is on the player's live soul, also before a client tick has taken the soul up. */
	@Nullable
	private static SoulEntity ownSoulOnCamera(Minecraft mc) {
		return mc.player != null && !mc.player.isSpectator()
				&& mc.getCameraEntity() instanceof SoulEntity soulEntity
				&& soulEntity.isAlive() && soulEntity.getOriginEntity() == mc.player ? soulEntity : null;
	}

	@Nullable
	private static SoulEntity ownSoulInLevel(Minecraft mc) {
		if (mc.level == null) {
			return null;
		}
		for (Entity entity : mc.level.entitiesForRendering()) {
			if (entity instanceof SoulEntity soul && soul.isAlive() && soul.getOriginEntity() == mc.player) {
				return soul;
			}
		}
		return null;
	}

	public static boolean isCameraEntityPlayerSoul() {
		return ownSoulOnCamera(Minecraft.getInstance()) != null;
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void hideBodyAtHead(RenderPlayerEvent.Pre event) {
		Minecraft mc = Minecraft.getInstance();
		if (event.getEntity() != mc.player || !mc.options.getCameraType().isFirstPerson()) {
			return;
		}
		SoulEntity soul = ownSoulOnCamera(mc);
		Camera camera = mc.gameRenderer.getMainCamera();
		if (soul != null && camera.getEntity() == soul && !camera.isDetached()
				&& mc.getEntityRenderDispatcher().camera == camera && eyeAtHead(event)) {
			event.setCanceled(true);
		}
	}

	private static boolean eyeAtHead(RenderPlayerEvent.Pre event) {
		Player player = event.getEntity();
		float partial = event.getPartialTick();
		// The dispatcher has already placed the interpolated feet, including the render offset, relative to the camera.
		Vector3f fromFeet = new Matrix4f(event.getPoseStack().last().pose()).invert().getTranslation(new Vector3f());
		Vector3f eye = DirectionalGravityTransforms.toLocal(DirectionalGravityApi.getEffectiveDirection(player),
				new Vec3(fromFeet)).toVector3f();
		float headYaw = Mth.rotLerp(partial, player.yHeadRotO, player.yHeadRot);
		float bodyYaw = LivingEntityRenderState.solveBodyRot(player, headYaw, partial);
		float pitch = Mth.lerp(partial, player.xRotO, player.getXRot());
		eye.rotateY((bodyYaw - 180.0F) * Mth.DEG_TO_RAD);
		if (player.deathTime > 0) {
			float fall = Mth.sqrt((player.deathTime + partial - 1.0F) / 20.0F * 1.6F);
			eye.rotateZ(-Mth.HALF_PI * Math.min(fall, 1.0F));
		}
		// Undo the player model's flip and scale, then the neck pivot and head turns, in model pixels.
		float pixelsPerBlock = 16.0F / (player.getScale() * ClientUtil.PLAYER_RENDER_SCALE);
		eye.mul(-1.0F, -1.0F, 1.0F).mul(pixelsPerBlock)
				.add(0.0F, 1.501F * 16.0F - (player.isCrouching() ? 4.2F : 0.0F), 0.0F)
				.rotateY((bodyYaw - headYaw) * Mth.DEG_TO_RAD).rotateX(-pitch * Mth.DEG_TO_RAD);
		float nearPlanePixels = GameRenderer.PROJECTION_Z_NEAR * pixelsPerBlock;
		float extent = HEAD_HALF_SIZE_PIXELS + HEAD_OUTER_LAYER_PIXELS + nearPlanePixels + HEAD_CLEARANCE_PIXELS;
		return Math.abs(eye.x) < extent && Math.abs(eye.y + HEAD_HALF_SIZE_PIXELS) < extent && Math.abs(eye.z) < extent;
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void cancelHandsRender(RenderHandEvent event) {
		if (isCameraEntityPlayerSoul()) {
			event.setCanceled(true);
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void cancelAttackOrInteraction(InteractionKeyMappingTriggered event) {
		if ((event.isAttack() || event.isUseItem()) && isCameraEntityPlayerSoul()) {
			event.setCanceled(true);
			event.setSwingHand(false);
		}
	}

	// in the experience bar's place when the HUD layout gives it the slot; moved, it draws even where another mod took the layer
	@SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
	public static void renderSoulTimer(RenderGuiLayerEvent.Pre event) {
		Minecraft mc = Minecraft.getInstance();
		SoulEntity soulOnCamera = ownSoulOnCamera(mc);
		// the layer events come with the HUD hidden too; 1.16's experience bar event did not
		if (soulOnCamera == null || mc.options.hideGui || !HudLayout.shown(CoreHudLayout.SOUL_TIMER)
				|| event.isCanceled() && !HudLayout.moved(CoreHudLayout.SOUL_TIMER)) {
			return;
		}
		ResourceLocation layerName = event.getName();
		if (layerName.equals(VanillaGuiLayers.EXPERIENCE_LEVEL)) {
			event.setCanceled(true);
			return;
		}
		if (layerName.equals(VanillaGuiLayers.EXPERIENCE_BAR)) {
			event.setCanceled(true);
			GuiGraphics guiGraphics = event.getGuiGraphics();
			HudBox box = CoreHudLayout.soulTimer(HudLayout.frame(), UiLook.classic());
			try (Placement placement = HudLayout.place(guiGraphics, CoreHudLayout.SOUL_TIMER, box)) {
				if (placement.shown()) {
					renderSoulBar(guiGraphics, box, (float) soulOnCamera.getLifeSpan() / (float) soulOnCamera.getInitialLifeSpan());
				}
			}
		}
	}

	/** Whether the soul's time left shows: the camera is on the player's soul. */
	public static boolean showsSoulTimer() {
		Minecraft mc = Minecraft.getInstance();
		return ownSoulOnCamera(mc) != null && !mc.options.hideGui;
	}

	/**
	 * The soul's time left in the experience bar's place: the R775 look's gauge, in the classic look 1.16's strip.
	 * @param box {@link CoreHudLayout#soulTimer(rotp.core.client.ui.hud_layout.HudFrame, boolean)} in the look on, in GUI units
	 * @param left the share of the soul's life span left, 0 to 1
	 */
	public static void renderSoulBar(GuiGraphics guiGraphics, HudBox box, float left) {
		int fill = Mth.clamp((int) (left * (box.w() + 1)), 0, box.w());
		if (!UiLook.classic()) {
			LongGauge.render(guiGraphics, Minecraft.getInstance(), LongGauge.SOUL, box.x(), box.y(), fill, BlitFloat.NO_TINT);
			return;
		}
		guiGraphics.blit(CLASSIC_SOUL_BAR, box.x(), box.y(), 0, 208, box.w(), box.h(), 256, 256);
		if (fill > 0) {
			guiGraphics.blit(CLASSIC_SOUL_BAR, box.x(), box.y(), 0, 213, fill, box.h(), 256, 256);
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void cancelRespawnScreen(ScreenEvent.Opening event) {
		if (event.getNewScreen() instanceof DeathScreen) {
			Minecraft mc = Minecraft.getInstance();
			StandPower standPower = ClientPowerCache.getPower(PowerClass.STAND);
			if (standPower == null && mc.player != null) {
				standPower = StandPower.get(mc.player);
			}
			if (STATE.holdsDeathScreen(isCameraEntityPlayerSoul(), standPower != null && standPower.willSoulSpawn())) {
				event.setNewScreen(null);
			}
		}
	}

	public static void onSoulFailedSpawn() {
		STATE.stopWaiting();
	}

	/**
	 * To a dead player the word that a soul will spawn is the server's answer to a respawn it refused: the soul still
	 * rises. The death screen, whose button is used up by then, closes, and another opens once the soul is gone.
	 */
	public static void onSoulWillSpawn() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null && mc.player.isDeadOrDying() && !mc.player.isSpectator()) {
			STATE.soulStillRises();
			ClientProxy.closeDeathScreen();
		}
	}
}
