package rotp.core.client.ui.tutorial_toast;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import rotp.core.client.ui.utils.CjkText;

/**
 * A tip in vanilla's tutorial toast, with the official version's bar showing how long it has left. A tip longer than the
 * toast's width wraps, and the toast grows by whole lines, its frame drawn in rows as vanilla's system toast does.
 */
public class TutorialToast implements Toast {
	private static final ResourceLocation BACKGROUND_SPRITE = ResourceLocation.withDefaultNamespace("toast/tutorial");
	private static final int TEXT_X = 8;
	private static final int BAR_X = 3;
	static final int WIDTH = 160;
	static final int BASE_HEIGHT = 32;
	static final int LINE_HEIGHT = 11;
	static final int MAX_LINES = 4;

	private final Component line1;
	private final @Nullable Component line2;
	private final BooleanSupplier stillShown;
	private final TutorialTips.Schedule schedule;
	private @Nullable List<FormattedCharSequence> rows;

	public TutorialToast(Component line1, @Nullable Component line2, BooleanSupplier stillShown, TutorialTips.Schedule schedule) {
		this.line1 = line1;
		this.line2 = line2;
		this.stillShown = stillShown;
		this.schedule = schedule;
	}

	/** The width the words may take inside the frame. */
	static int textWidth() {
		return WIDTH - TEXT_X - 6;
	}

	/** The toast's height for that many lines: vanilla's 32 for one or two, a line more for each further one. */
	static int heightFor(int lines) {
		return Math.max(BASE_HEIGHT, 10 + lines * LINE_HEIGHT);
	}

	private List<FormattedCharSequence> rows() {
		if (rows == null) {
			Font font = Minecraft.getInstance().font;
			List<FormattedCharSequence> wrapped = new ArrayList<>(CjkText.split(font, line1, textWidth()));
			if (line2 != null) {
				wrapped.addAll(CjkText.split(font, line2, textWidth()));
			}
			rows = wrapped.size() > MAX_LINES ? List.copyOf(wrapped.subList(0, MAX_LINES)) : List.copyOf(wrapped);
		}
		return rows;
	}

	@Override
	public int width() {
		return WIDTH;
	}

	@Override
	public int height() {
		return heightFor(rows().size());
	}

	@Override
	public Toast.Visibility render(GuiGraphics guiGraphics, ToastComponent toastComponent, long timeSinceLastVisible) {
		Minecraft mc = toastComponent.getMinecraft();
		int height = height();
		renderFrame(guiGraphics, height);
		List<FormattedCharSequence> lines = rows();
		if (lines.size() == 1) {
			guiGraphics.drawString(mc.font, lines.get(0), TEXT_X, 12, 0xFF000000, false);
		}
		else {
			int y = 7;
			for (FormattedCharSequence line : lines) {
				guiGraphics.drawString(mc.font, line, TEXT_X, y, 0xFF000000, false);
				y += LINE_HEIGHT;
			}
		}
		boolean shown = stillShown.getAsBoolean();
		if (shown) {
			int barWidth = width() - 2 * BAR_X;
			int barY = height - 4;
			guiGraphics.fill(BAR_X, barY, BAR_X + barWidth, barY + 1, -1);
			guiGraphics.fill(BAR_X, barY, BAR_X + Mth.ceil(barWidth * (1 - schedule.progress())), barY + 1, 0xFF000000);
		}
		return shown ? Toast.Visibility.SHOW : Toast.Visibility.HIDE;
	}

	private static void renderFrame(GuiGraphics guiGraphics, int height) {
		if (height == BASE_HEIGHT) {
			guiGraphics.blitSprite(BACKGROUND_SPRITE, 0, 0, WIDTH, BASE_HEIGHT);
			return;
		}
		// the top half, the plain middle rows as often as needed, then the bottom half: no border is stretched
		guiGraphics.blitSprite(BACKGROUND_SPRITE, WIDTH, BASE_HEIGHT, 0, 0, 0, 0, WIDTH, 16);
		for (int y = 16; y < height - 16; y += 8) {
			guiGraphics.blitSprite(BACKGROUND_SPRITE, WIDTH, BASE_HEIGHT, 0, 12, 0, y, WIDTH, Math.min(8, height - 16 - y));
		}
		guiGraphics.blitSprite(BACKGROUND_SPRITE, WIDTH, BASE_HEIGHT, 0, 16, 0, height - 16, WIDTH, 16);
	}
}
