package rotp.core.impl.powers.hamon.client;

import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import rotp.core.client.ui.UiLook;
import rotp.core.client.ui.hud_layout.CoreHudLayout;
import rotp.core.client.ui.hud_layout.HudBox;
import rotp.core.client.ui.hud_layout.HudFrame;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_layout.Placement;
import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.client.ui.utils.ElementTransparency;
import rotp.core.client.ui.utils.FontUtil;
import rotp.core.core.JojoMod;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.hamon.HamonData.Exercise;
import rotp.core.impl.powers.hamon.HamonStatFeedbackPacket.Stat;
import rotp.core.compat.v1_21_4.missingmethods.ARGB;
import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.ResourceLocation;

public final class HamonTrainingHudFeedback {
	private static final ResourceLocation HAMON_WINDOW = JojoMod.resLoc("textures/gui/hamon_window.png");
	private static final int HUD_X = 10;
	private static final int BOTTOM_MARGIN = 5;
	private static final int STAT_LINE_HEIGHT = 6;
	private static final int EXERCISE_BAR_WIDTH = 92;
	private static final int EXERCISE_BAR_HEIGHT = 7;
	// the R775 look: the empty bar at v 0 and its fill at v 7, whose 88 x 3 inside starts at (2, 2)
	private static final ResourceLocation EXERCISE_GAUGE = JojoMod.resLoc("textures/hud/v1/gauges/hamon_exercise.png");
	private static final int EXERCISE_FILL_WIDTH = 88;
	// the classic look: 1.16's strip in its Hamon window sheet, the frame at (0, 249), its fill at (93, 250)
	private static final int CLASSIC_FILL_WIDTH = 90;
	private static final int EXERCISE_LINE_HEIGHT = 9;
	private static final int CENTER_LINE_STEP = 13;

	private static final Map<Exercise, ElementTransparency> EXERCISE_BARS = new EnumMap<>(Exercise.class);
	private static final Map<Stat, ElementTransparency> STAT_INCREASES = new EnumMap<>(Stat.class);
	private static final ElementTransparency CENTER_OVERLAY = timer(60, 20);
	private static List<Component> centerOverlayLines = List.of();

	static {
		for (Exercise exercise : Exercise.values()) {
			EXERCISE_BARS.put(exercise, timer(40, 10));
		}
		for (Stat stat : Stat.values()) {
			STAT_INCREASES.put(stat, timer(100, 20));
		}
	}

	private HamonTrainingHudFeedback() {}

	private static ElementTransparency timer(int duration, int fadeOutTicks) {
		ElementTransparency timer = new ElementTransparency(duration, fadeOutTicks);
		timer.ticks = 0;
		return timer;
	}

	public static void onExerciseValueChanged(Exercise exercise) {
		ElementTransparency timer = EXERCISE_BARS.get(exercise);
		if (timer != null) {
			timer.reset();
		}
	}

	public static void onStatIncreased(Stat stat) {
		ElementTransparency timer = STAT_INCREASES.get(stat);
		if (timer != null) {
			timer.reset();
		}
	}

	public static void showExerciseCompletionOverlay(Component firstLine, Component secondLine) {
		centerOverlayLines = List.of(firstLine, secondLine);
		CENTER_OVERLAY.reset();
	}

	public static void render(GuiGraphics guiGraphics, float partialTick) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			return;
		}

		PlayerPower.getPowerData(mc.player, ModPlayerPowers.HAMON)
				.ifPresent(hamon -> renderBottomLeft(guiGraphics, mc, hamon, partialTick));
		renderCenterOverlay(guiGraphics, mc, partialTick);
	}

	private static int shownStats() {
		int shown = 0;
		for (ElementTransparency timer : STAT_INCREASES.values()) {
			if (timer.shouldRender()) {
				shown++;
			}
		}
		return shown;
	}

	private static int shownExercises() {
		int shown = 0;
		for (ElementTransparency timer : EXERCISE_BARS.values()) {
			if (timer.shouldRender()) {
				shown++;
			}
		}
		return shown;
	}

	private static Component statMessage(HamonData hamon, Stat stat) {
		MutableComponent statName = Component.translatable("hamon.stat_lvl_increase." + stat.name().toLowerCase(Locale.ROOT))
				.withStyle(Style.EMPTY.withColor(TextColor.fromRgb(statColor(stat))));
		int value = switch (stat) {
		case STRENGTH -> hamon.getStatLevel(HamonData.HamonStat.STRENGTH);
		case CONTROL -> hamon.getStatLevel(HamonData.HamonStat.CONTROL);
		case BREATHING -> (int) hamon.getBreathingLevel();
		};
		return Component.translatable("hamon.stat_lvl_increase", statName, value);
	}

	/** Whether the stat lines or exercise bars show in the bottom left corner now. */
	public static boolean showsBottomLeft() {
		Minecraft mc = Minecraft.getInstance();
		return mc.player != null && !mc.options.hideGui && PlayerPower.getPowerData(mc.player, ModPlayerPowers.HAMON).isPresent()
				&& shownStats() + shownExercises() > 0;
	}

	/** The stat lines and exercise bars shown now, above the bottom margin. */
	public static HudBox bottomLeftBox(HudFrame frame) {
		Minecraft mc = Minecraft.getInstance();
		HamonData hamon = mc.player != null ? PlayerPower.getPowerData(mc.player, ModPlayerPowers.HAMON).orElse(null) : null;
		int widest = 0;
		if (hamon != null) {
			for (Stat stat : Stat.values()) {
				if (STAT_INCREASES.get(stat).shouldRender()) {
					widest = Math.max(widest, frame.textWidth(statMessage(hamon, stat)));
				}
			}
		}
		return CoreHudLayout.hamonTraining(frame, shownStats(), shownExercises(), widest);
	}

	private static void renderBottomLeft(GuiGraphics guiGraphics, Minecraft mc, HamonData hamon, float partialTick) {
		if (shownStats() + shownExercises() == 0) {
			return;
		}
		try (Placement placement = HudLayout.place(guiGraphics, CoreHudLayout.HAMON_TRAINING, bottomLeftBox(HudLayout.frame()))) {
			if (!placement.shown()) {
				return;
			}
			int y = guiGraphics.guiHeight() - BOTTOM_MARGIN - EXERCISE_LINE_HEIGHT * shownExercises() - STAT_LINE_HEIGHT * shownStats();
			for (Stat stat : Stat.values()) {
				ElementTransparency timer = STAT_INCREASES.get(stat);
				if (timer.shouldRender()) {
					renderStatIncrease(guiGraphics, mc.font, statMessage(hamon, stat), HUD_X, y, timer.getAlpha(partialTick));
					y += STAT_LINE_HEIGHT;
				}
			}

			for (Exercise exercise : Exercise.values()) {
				ElementTransparency timer = EXERCISE_BARS.get(exercise);
				if (timer.shouldRender()) {
					renderExerciseBar(guiGraphics, mc, hamon.getExerciseTicks(exercise), Math.max(exercise.getMaxTicks(hamon), 1),
							exercise, HUD_X, y, timer.getAlpha(partialTick));
					y += EXERCISE_LINE_HEIGHT;
				}
			}
		}
	}

	private static final Component PREVIEW_STAT = Component.translatable("hamon.stat_lvl_increase",
			Component.translatable("hamon.stat_lvl_increase.breathing").withStyle(Style.EMPTY.withColor(TextColor.fromRgb(0x0070D8))), 12);

	public static HudBox bottomLeftPreviewBox(HudFrame frame) {
		return CoreHudLayout.hamonTraining(frame, 1, 1, frame.textWidth(PREVIEW_STAT));
	}

	/** A stat line and a half-done exercise bar, for the layout editor. */
	public static void renderBottomLeftPreview(GuiGraphics guiGraphics) {
		Minecraft mc = Minecraft.getInstance();
		int y = guiGraphics.guiHeight() - BOTTOM_MARGIN - EXERCISE_LINE_HEIGHT - STAT_LINE_HEIGHT;
		renderStatIncrease(guiGraphics, mc.font, PREVIEW_STAT, HUD_X, y, 1);
		renderExerciseBar(guiGraphics, mc, 1, 2, Exercise.values()[0], HUD_X, y + STAT_LINE_HEIGHT, 1);
	}

	private static void renderStatIncrease(GuiGraphics guiGraphics, Font font, Component message, int x, int y, float alpha) {
		guiGraphics.pose().pushPose();
		guiGraphics.pose().scale(0.5F, 0.5F, 1.0F);
		FontUtil.drawWithBackdrop(guiGraphics, font, message, x * 2, y * 2, ARGB.white(alpha));
		guiGraphics.pose().popPose();
	}

	private static int statColor(Stat stat) {
		return switch (stat) {
		case STRENGTH -> 0xE21100;
		case CONTROL -> 0x15AF00;
		case BREATHING -> 0x0070D8;
		};
	}

	private static void renderExerciseBar(GuiGraphics guiGraphics, Minecraft mc, int ticks, int maxTicks,
			Exercise exercise, int x, int y, float alpha) {
		int tint = ARGB.white(alpha);
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		if (UiLook.classic()) {
			// 1.16's strip, its frame over its fill
			int fillWidth = Math.min(CLASSIC_FILL_WIDTH, CLASSIC_FILL_WIDTH * ticks / maxTicks);
			if (fillWidth > 0) {
				blit(guiGraphics, mc, x + 1, y + 1, fillWidth, 5, 93, 250, fillWidth, 5, tint);
			}
			blit(guiGraphics, mc, x, y, EXERCISE_BAR_WIDTH, EXERCISE_BAR_HEIGHT,
					0, 249, EXERCISE_BAR_WIDTH, EXERCISE_BAR_HEIGHT, tint);
		}
		else {
			int fillWidth = Math.min(EXERCISE_FILL_WIDTH, EXERCISE_FILL_WIDTH * ticks / maxTicks);
			BlitFloat.blit(guiGraphics.pose(), mc, EXERCISE_GAUGE, x, y, EXERCISE_BAR_WIDTH, EXERCISE_BAR_HEIGHT, 1,
					0, 0, EXERCISE_BAR_WIDTH, EXERCISE_BAR_HEIGHT, EXERCISE_BAR_WIDTH, 2 * EXERCISE_BAR_HEIGHT, tint);
			if (fillWidth > 0) {
				BlitFloat.blit(guiGraphics.pose(), mc, EXERCISE_GAUGE, x + 2, y + 2, fillWidth, 3, 1,
						2, EXERCISE_BAR_HEIGHT + 2, fillWidth, 3, EXERCISE_BAR_WIDTH, 2 * EXERCISE_BAR_HEIGHT, tint);
			}
		}
		// 1.16's exercise icons, from its Hamon window sheet
		blit(guiGraphics, mc, x - 3, y - 1, 8, 8,
				230, 92 + exercise.ordinal() * 16, 16, 16, tint);
		if (ticks >= maxTicks) {
			blit(guiGraphics, mc, x + 85, y - 1, 8, 8, 230, 188, 16, 16, tint);
		}
		RenderSystem.disableBlend();
	}

	private static void blit(GuiGraphics guiGraphics, Minecraft mc, int x, int y, int width, int height,
			int u, int v, int uWidth, int vHeight, int tint) {
		BlitFloat.blit(guiGraphics.pose(), mc, HAMON_WINDOW,
				x, y, width, height, 1,
				u, v, uWidth, vHeight, 256, 256, tint);
	}

	// over the action bar, clear of it: the first line above the second
	private static void renderCenterOverlay(GuiGraphics guiGraphics, Minecraft mc, float partialTick) {
		if (!CENTER_OVERLAY.shouldRender() || centerOverlayLines.isEmpty()) {
			return;
		}
		int color = ARGB.white(CENTER_OVERLAY.getAlpha(partialTick));
		if (color >>> 24 <= 8) {
			return;
		}
		HudBox box = centerOverlayBox(HudLayout.frame(), centerOverlayLines);
		try (Placement placement = HudLayout.place(guiGraphics, CoreHudLayout.HAMON_EXERCISE_DONE, box)) {
			if (placement.shown()) {
				renderCenterLines(guiGraphics, mc.font, centerOverlayLines, box, color);
			}
		}
	}

	private static void renderCenterLines(GuiGraphics guiGraphics, Font font, List<Component> lines, HudBox box, int color) {
		int centre = guiGraphics.guiWidth() / 2;
		int y = box.bottom() - font.lineHeight;
		for (int i = lines.size() - 1; i >= 0; i--) {
			Component line = lines.get(i);
			int width = font.width(line);
			guiGraphics.drawStringWithBackdrop(font, line, centre - width / 2, y, width, color);
			y -= CENTER_LINE_STEP;
		}
	}

	private static HudBox centerOverlayBox(HudFrame frame, List<Component> lines) {
		int widest = 0;
		for (Component line : lines) {
			widest = Math.max(widest, frame.textWidth(line));
		}
		return CoreHudLayout.hamonExerciseDone(frame, widest);
	}

	public static boolean showsCenterOverlay() {
		return CENTER_OVERLAY.shouldRender() && !centerOverlayLines.isEmpty() && !Minecraft.getInstance().options.hideGui;
	}

	public static HudBox centerOverlayBox(HudFrame frame) {
		return centerOverlayBox(frame, centerOverlayLines.isEmpty() ? PREVIEW_DONE : centerOverlayLines);
	}

	private static final List<Component> PREVIEW_DONE = List.of(
			Component.translatable("hamon.exercise.all.count.message", 3, HamonData.MAX_EXERCISES_NEEDED),
			Component.translatable("hamon.exercise.all.count.message2.3", 1));

	public static HudBox centerOverlayPreviewBox(HudFrame frame) {
		return centerOverlayBox(frame, PREVIEW_DONE);
	}

	public static void renderCenterOverlayPreview(GuiGraphics guiGraphics, HudFrame frame) {
		renderCenterLines(guiGraphics, Minecraft.getInstance().font, PREVIEW_DONE, centerOverlayPreviewBox(frame), 0xFFFFFFFF);
	}
}
