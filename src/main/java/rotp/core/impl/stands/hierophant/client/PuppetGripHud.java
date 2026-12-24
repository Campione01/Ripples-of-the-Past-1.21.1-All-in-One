package rotp.core.impl.stands.hierophant.client;

import javax.annotation.Nullable;

import rotp.core.client.ui.UiLook;
import rotp.core.client.ui.hud_layout.CoreHudLayout;
import rotp.core.client.ui.hud_layout.HudBox;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_layout.Placement;
import rotp.core.client.ui.hud_misc.LongGauge;
import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.hierophant.HierophantPuppetEffect;
import rotp.core.impl.stands.hierophant.PuppetGrip;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/** How firmly Hierophant Green still sits in a player's body: one bar, for its user and for that player alike. */
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class PuppetGripHud {
	private static final ResourceLocation CLASSIC_BACKGROUND = ResourceLocation.withDefaultNamespace("hud/experience_bar_background");
	private static final ResourceLocation CLASSIC_PROGRESS = ResourceLocation.withDefaultNamespace("hud/experience_bar_progress");
	// factors on vanilla's art, whose main green #719A50 becomes the R775 gauge's #199E2C
	private static final float CLASSIC_RED = 0.22F;
	private static final float CLASSIC_GREEN = 1.03F;
	private static final float CLASSIC_BLUE = 0.55F;

	private PuppetGripHud() {}

	@Nullable
	private static PuppetGrip grip() {
		Minecraft mc = Minecraft.getInstance();
		PuppetGrip inOwnBody = PuppetedSelf.grip();
		return inOwnBody != null || mc.player == null ? inOwnBody : HierophantPuppetEffect.gripOf(mc.player);
	}

	public static boolean isShown() {
		return grip() != null && !Minecraft.getInstance().options.hideGui;
	}

	// in the experience bar's place while the HUD layout gives it the slot; moved, it draws even where another mod took the layer
	@SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
	public static void render(RenderGuiLayerEvent.Pre event) {
		boolean isBar = event.getName().equals(VanillaGuiLayers.EXPERIENCE_BAR);
		if (!isBar && !event.getName().equals(VanillaGuiLayers.EXPERIENCE_LEVEL)) {
			return;
		}
		PuppetGrip grip = grip();
		if (grip == null || !HudLayout.shown(CoreHudLayout.PUPPET_GRIP)
				|| event.isCanceled() && !HudLayout.moved(CoreHudLayout.PUPPET_GRIP)) {
			return;
		}
		event.setCanceled(true);
		if (isBar) {
			HudBox box = CoreHudLayout.puppetGrip(HudLayout.frame(), UiLook.classic());
			try (Placement placement = HudLayout.place(event.getGuiGraphics(), CoreHudLayout.PUPPET_GRIP, box)) {
				if (placement.shown()) {
					renderGauge(event.getGuiGraphics(), box, grip.share());
				}
			}
		}
	}

	/**
	 * The R775 look's gauge; in the classic look vanilla's experience bar in the gauge's green.
	 * @param box {@link CoreHudLayout#puppetGrip} in the look on, in GUI units
	 * @param share how much of the gauge is full, 0 to 1
	 */
	public static void renderGauge(GuiGraphics guiGraphics, HudBox box, float share) {
		int filled = Mth.ceil(share * box.w());
		if (!UiLook.classic()) {
			LongGauge.render(guiGraphics, Minecraft.getInstance(), LongGauge.PUPPET_GRIP, box.x(), box.y(), filled, BlitFloat.NO_TINT);
			return;
		}
		guiGraphics.blitSprite(CLASSIC_BACKGROUND, box.x(), box.y(), box.w(), box.h());
		if (filled > 0) {
			guiGraphics.setColor(CLASSIC_RED, CLASSIC_GREEN, CLASSIC_BLUE, 1);
			try {
				guiGraphics.blitSprite(CLASSIC_PROGRESS, box.w(), box.h(), 0, 0, box.x(), box.y(), filled, box.h());
			}
			finally {
				guiGraphics.setColor(1, 1, 1, 1);
			}
		}
	}
}
