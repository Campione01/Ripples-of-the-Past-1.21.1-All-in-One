package rotp.core.impl.powers.vampirism.client;

import javax.annotation.Nullable;

import rotp.core.client.ui.hud_layout.CoreHudLayout;
import rotp.core.client.ui.hud_layout.HudBox;
import rotp.core.client.ui.hud_layout.HudFrame;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_layout.Placement;
import rotp.core.core.JojoMod;
import rotp.core.impl.powers.vampirism.SunsetClock;
import rotp.core.mechanics.JojoDefinitions;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.StringUtil;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/** A clock in the hand of someone the sun burns tells the time left to sunset, above the action bar. */
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class SunsetClockHud {
	private static final int COLOR = 0xFFFFB040;

	private SunsetClockHud() {}

	// one line over the action bar, clear of it and of the held item's name under it
	@SubscribeEvent
	public static void renderTimeToSunset(RenderGuiLayerEvent.Post event) {
		if (!event.getName().equals(VanillaGuiLayers.SELECTED_ITEM_NAME)) {
			return;
		}
		Component text = text();
		if (text == null) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		GuiGraphics guiGraphics = event.getGuiGraphics();
		HudBox box = CoreHudLayout.sunsetClock(HudLayout.frame(), mc.font.width(text));
		try (Placement placement = HudLayout.place(guiGraphics, CoreHudLayout.SUNSET_CLOCK, box)) {
			if (placement.shown()) {
				guiGraphics.drawString(mc.font, text, box.x(), box.y(), COLOR);
			}
		}
	}

	/** The time left to sunset while it shows: a clock in the hand of someone the sun burns, in a world with a sun. */
	@Nullable
	public static Component text() {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		ClientLevel level = mc.level;
		if (player == null || level == null || mc.options.hideGui || !level.dimensionType().natural()
				|| !player.isHolding(Items.CLOCK) || !JojoDefinitions.isUndeadOrVampiric(player)) {
			return null;
		}
		int ticks = SunsetClock.ticksToSunset(level.getDayTime());
		return ticks >= 0 ? Component.translatable("jojo_ripples.clock.sunset_in",
				StringUtil.formatTickDuration(ticks, level.tickRateManager().tickrate())) : null;
	}

	/** Whether the player is one the sun burns: the clock tells them the time. */
	public static boolean isRelevant() {
		Player player = Minecraft.getInstance().player;
		return player != null && JojoDefinitions.isUndeadOrVampiric(player);
	}

	public static HudBox previewBox(HudFrame frame) {
		return CoreHudLayout.sunsetClock(frame, Minecraft.getInstance().font.width(PREVIEW));
	}

	public static void renderPreview(GuiGraphics guiGraphics, HudFrame frame) {
		HudBox box = previewBox(frame);
		guiGraphics.drawString(Minecraft.getInstance().font, PREVIEW, box.x(), box.y(), COLOR);
	}

	private static final Component PREVIEW = Component.translatable("jojo_ripples.clock.sunset_in", "5:00");
}
