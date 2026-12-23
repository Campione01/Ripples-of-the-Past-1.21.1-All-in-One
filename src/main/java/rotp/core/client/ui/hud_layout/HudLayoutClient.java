package rotp.core.client.ui.hud_layout;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.Gui;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CustomizeGuiOverlayEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import rotp.core.api.client.hud.HidesModHud;
import rotp.core.api.client.hud.HotbarLine;
import rotp.core.client.ui.hud_power.PowerHud;
import rotp.core.core.JojoMod;

/**
 * The HUD layout's frame: started before any layer draws, so that every element's visibility is this frame's when the
 * stacks are packed; vanilla's column heights and boss bars kept for the next frame; vanilla's experience bar given way
 * to the element that holds its slot.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class HudLayoutClient {
	private static final List<CustomizeGuiOverlayEvent.BossEventProgress> BOSS_BARS = new ArrayList<>();

	private HudLayoutClient() {}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void startFrame(RenderGuiEvent.Pre event) {
		Minecraft mc = Minecraft.getInstance();
		LiveHudFrame.bossBars = lastFramesBossBars(mc.font);
		PowerHud.prepareFrame();
		HudLayout.beginFrame(LiveHudFrame.capture(mc), mc.screen instanceof HidesModHud);
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void endFrame(RenderGuiEvent.Post event) {
		Gui gui = Minecraft.getInstance().gui;
		LiveHudFrame.leftHeight = gui.leftHeight;
		LiveHudFrame.rightHeight = gui.rightHeight;
	}

	/**
	 * The boss bars stay where they are drawn; the layout keeps off that place in the next frame. The event is only kept here:
	 * whether a mod draws the bar itself, and how high, may be settled after this listener, by another one of its priority or
	 * where vanilla reads the answer.
	 */
	@SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
	public static void bossBar(CustomizeGuiOverlayEvent.BossEventProgress event) {
		BOSS_BARS.add(event);
	}

	@Nullable
	private static HudBox lastFramesBossBars(Font font) {
		HudBox all = null;
		for (CustomizeGuiOverlayEvent.BossEventProgress event : BOSS_BARS) {
			HudBox bar = HudRefs.bossBar(event.getX(), event.getY(), font.width(event.getBossEvent().getName()), event.isCanceled(),
					event.getIncrement());
			if (bar != null) {
				all = all == null ? bar : all.union(bar);
			}
		}
		BOSS_BARS.clear();
		return all;
	}

	/**
	 * The experience bar, its level and the jump meter give way to a mod element that holds their slot (or was moved), the name
	 * of the item in hand to the line that stands there.
	 */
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
		else if (layer.equals(VanillaGuiLayers.SELECTED_ITEM_NAME) && HotbarLine.hidesItemName()) {
			event.setCanceled(true);
		}
	}
}
