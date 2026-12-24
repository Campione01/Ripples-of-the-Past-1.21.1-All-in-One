package rotp.core.subsystems.soul.client;

import javax.annotation.Nullable;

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
import rotp.core.core.JojoMod;
import rotp.core.network.c2s.ClSoulRotationPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.soul.SoulAscensionClientState;
import rotp.core.subsystems.soul.SoulEntity;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent.InteractionKeyMappingTriggered;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class ControllerSoul {
	// 1.16's sheet: the soul's empty strip at v 208, its fill at v 213
	private static final ResourceLocation CLASSIC_SOUL_BAR = JojoMod.resLoc("textures/gui/additional.png");
	private static SoulEntity playerSoulEntity;
	private static final SoulAscensionClientState STATE = new SoulAscensionClientState();
	private static final SoulFirstPerson VIEW = new SoulFirstPerson();

	private ControllerSoul() {}

	@SubscribeEvent
	public static void tick(ClientTickEvent.Post event) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			playerSoulEntity = null;
			STATE.reset();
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
		mc.player.deathTime = STATE.keptDeathTime(playerDead, mc.player.deathTime);
		setView(mc);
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
