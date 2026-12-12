package rotp.core.client.ui.hud_layout;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CustomizeGuiOverlayEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import rotp.core.client.ui.hud_power.PowerHud;
import rotp.core.core.JojoMod;

/**
 * The HUD layout's frame: started before any layer draws, so that every element's visibility is this frame's when the
 * stacks are packed; vanilla's column heights and boss bars kept for the next frame; vanilla's experience bar given way
 * to the element that holds its slot; vanilla's boss bars drawn where the layout moved them.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class HudLayoutClient {
	@Nullable private static HudBox bossBarsThisFrame;
	private static boolean bossBarsMoved;

	private HudLayoutClient() {}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void startFrame(RenderGuiEvent.Pre event) {
		Minecraft mc = Minecraft.getInstance();
		LiveHudFrame.bossBars = bossBarsThisFrame;
		bossBarsThisFrame = null;
		PowerHud.prepareFrame();
		HudLayout.beginFrame(LiveHudFrame.capture(mc));
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void endFrame(RenderGuiEvent.Post event) {
		restoreBossBarPose(event.getGuiGraphics());
		Gui gui = Minecraft.getInstance().gui;
		LiveHudFrame.leftHeight = gui.leftHeight;
		LiveHudFrame.rightHeight = gui.rightHeight;
	}

	/** Vanilla's boss bars and their titles move right by the layout's shift; the event still gives where vanilla put them. */
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void moveBossBars(RenderGuiLayerEvent.Pre event) {
		if (!event.getName().equals(VanillaGuiLayers.BOSS_OVERLAY)) {
			return;
		}
		int shift = HudLayout.bossBarShift();
		if (shift != 0) {
			event.getGuiGraphics().pose().pushPose();
			event.getGuiGraphics().pose().translate(shift, 0, 0);
			bossBarsMoved = true;
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void bossBarsDrawn(RenderGuiLayerEvent.Post event) {
		if (event.getName().equals(VanillaGuiLayers.BOSS_OVERLAY)) {
			restoreBossBarPose(event.getGuiGraphics());
		}
	}

	// a listener after ours cancelled the boss bars' layer, so no Post came: the next layer is not drawn moved
	@SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
	public static void beforeLayer(RenderGuiLayerEvent.Pre event) {
		restoreBossBarPose(event.getGuiGraphics());
	}

	private static void restoreBossBarPose(GuiGraphics graphics) {
		if (bossBarsMoved) {
			bossBarsMoved = false;
			graphics.pose().popPose();
		}
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void bossBar(CustomizeGuiOverlayEvent.BossEventProgress event) {
		Minecraft mc = Minecraft.getInstance();
		int nameWidth = mc.font.width(event.getBossEvent().getName());
		int centre = event.getGuiGraphics().guiWidth() / 2;
		HudBox bar = new HudBox(event.getX(), event.getY(), HudRefs.HOTBAR_WIDTH, 5);
		HudBox name = new HudBox(centre - nameWidth / 2, event.getY() - 9, nameWidth, 9);
		HudBox both = bar.union(name);
		bossBarsThisFrame = bossBarsThisFrame == null ? both : bossBarsThisFrame.union(both);
	}

	/** The experience bar, its level and the jump meter give way to a mod element that holds their slot (or was moved). */
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void giveWayToSlotHolder(RenderGuiLayerEvent.Pre event) {
		ResourceLocation layer = event.getName();
		if (layer.equals(VanillaGuiLayers.EXPERIENCE_BAR) || layer.equals(VanillaGuiLayers.EXPERIENCE_LEVEL)) {
			if (HudLayout.hidesVanillaExperience()) {
				event.setCanceled(true);
			}
		}
		else if (layer.equals(VanillaGuiLayers.JUMP_METER) && HudLayout.hidesJumpMeter()) {
			event.setCanceled(true);
		}
	}
}
