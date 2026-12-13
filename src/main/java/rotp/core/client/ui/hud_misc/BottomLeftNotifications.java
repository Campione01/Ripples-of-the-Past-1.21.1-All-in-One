package rotp.core.client.ui.hud_misc;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.List;

import rotp.core.client.ui.hud_layout.CoreHudLayout;
import rotp.core.client.ui.hud_layout.HudBox;
import rotp.core.client.ui.hud_layout.HudFrame;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_layout.Placement;
import rotp.core.client.ui.utils.ElementTransparency;
import rotp.core.client.ui.utils.FontUtil;
import rotp.core.compat.v1_21_4.missingmethods.ARGB;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

// appear at the bottom and get pushed to the top
public class BottomLeftNotifications {
	public static Deque<NotificationLine> _lines = new ArrayDeque<>();

	public static void add(Component text) {
		NotificationLine line = new NotificationLine(text, new ElementTransparency(100, 25));
		_lines.add(line);
	}
	
	public static void _tick() {
		var iter = _lines.iterator();
		while (iter.hasNext()) {
			NotificationLine line = iter.next();
			if (!line.fadeOut().shouldRender()) {
				iter.remove();
			}
		}
	}
	
	static final int LINE_HEIGHT = 6;
	public static void render(GuiGraphics guiGraphics, float partialTick) {
		if (!_lines.isEmpty()) {
			try (Placement placement = HudLayout.place(guiGraphics, CoreHudLayout.NOTIFICATIONS, box(HudLayout.frame()))) {
				if (placement.shown()) {
					renderLines(guiGraphics, _lines, partialTick);
				}
			}
		}
	}

	public static boolean isShown() {
		return !_lines.isEmpty() && !Minecraft.getInstance().options.hideGui;
	}

	/** The lines shown now, at half size in the bottom left corner. */
	public static HudBox box(HudFrame frame) {
		return box(frame, _lines);
	}

	private static HudBox box(HudFrame frame, Collection<NotificationLine> lines) {
		int widest = 0;
		for (NotificationLine line : lines) {
			widest = Math.max(widest, frame.textWidth(line.text()));
		}
		return CoreHudLayout.notifications(frame, lines.size(), widest);
	}

	private static void renderLines(GuiGraphics guiGraphics, Collection<NotificationLine> lines, float partialTick) {
		PoseStack poseStack = guiGraphics.pose();
		Font font = Minecraft.getInstance().font;
		poseStack.pushPose();
		poseStack.scale(0.5f, 0.5f, 1);
		int x = 10;
		int y = guiGraphics.guiHeight() - 5 - lines.size() * LINE_HEIGHT;
		for (NotificationLine line : lines) {
			float alpha = line.fadeOut.getAlpha(partialTick);
			if (alpha > 0) {
				FontUtil.drawWithBackdrop(guiGraphics, font, line.text, x * 2, y * 2, ARGB.white(alpha));
			}
			y += LINE_HEIGHT;
		}
		poseStack.popPose();
	}

	private static final List<NotificationLine> PREVIEW = List.of(
			new NotificationLine(Component.translatable("jojo_ripples.notification.stand_skill"), new ElementTransparency(100, 25)),
			new NotificationLine(Component.translatable("jojo_ripples.list.entry.no_newline",
					Component.translatable("jojo_ripples.skill.barrage")), new ElementTransparency(100, 25)));

	public static HudBox previewBox(HudFrame frame) {
		return box(frame, PREVIEW);
	}

	public static void renderPreview(GuiGraphics guiGraphics) {
		renderLines(guiGraphics, PREVIEW, 0);
	}

	public static record NotificationLine(Component text, ElementTransparency fadeOut) {}
}
