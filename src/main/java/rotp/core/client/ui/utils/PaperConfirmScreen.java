package rotp.core.client.ui.utils;

import java.util.List;
import java.util.function.Consumer;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import rotp.core.config.client.screen.PaperKit;

/**
 * The yes/no question of a JoJo menu page drawn on paper: a paper card over the dimmed page, as the settings screen's
 * dialogs. Either button, or Esc, goes back to the page and only then reports the answer; Esc is a no.
 */
public class PaperConfirmScreen extends Screen {
	private static final int CARD_WIDTH = 200;
	private static final int PADDING = 10;
	private final Screen back;
	private final Component message;
	private final Component confirmLabel;
	private final Consumer<Boolean> answer;
	private List<FormattedCharSequence> lines = List.of();
	private int cardX;
	private int cardY;
	private int cardWidth;
	private int cardHeight;

	public PaperConfirmScreen(Screen back, Component title, Component message, Component confirmLabel, Consumer<Boolean> answer) {
		super(title);
		this.back = back;
		this.message = message;
		this.confirmLabel = confirmLabel;
		this.answer = answer;
	}

	@Override
	protected void init() {
		back.resize(minecraft, width, height);
		cardWidth = Math.min(CARD_WIDTH, width - 16);
		lines = CjkText.split(font, message, cardWidth - PADDING * 2);
		cardHeight = Math.min(height - 8, PADDING + 12 + lines.size() * 10 + 8 + PaperKit.CONTROL_HEIGHT + PADDING);
		cardX = (width - cardWidth) / 2;
		cardY = (height - cardHeight) / 2;
		int half = (cardWidth - PADDING * 2 - 6) / 2;
		int buttonY = cardY + cardHeight - PADDING - PaperKit.CONTROL_HEIGHT;
		addRenderableWidget(new PaperKit.Action(cardX + PADDING, buttonY, half, PaperKit.CONTROL_HEIGHT, confirmLabel,
				() -> close(true)));
		addRenderableWidget(new PaperKit.Action(cardX + cardWidth - PADDING - half, buttonY, half, PaperKit.CONTROL_HEIGHT,
				CommonComponents.GUI_CANCEL, () -> close(false)));
	}

	private void close(boolean accepted) {
		minecraft.setScreen(back);
		answer.accept(accepted);
	}

	@Override
	public boolean shouldCloseOnEsc() {
		return true;
	}

	@Override
	public void onClose() {
		close(false);
	}

	@Override
	public boolean isPauseScreen() {
		return back.isPauseScreen();
	}

	@Override
	public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		back.render(graphics, -1, -1, partialTick);
		graphics.pose().pushPose();
		graphics.pose().translate(0, 0, 500);
		graphics.fill(0, 0, width, height, 0x66101018);
		graphics.blitSprite(PaperKit.WINDOW, cardX, cardY, cardWidth, cardHeight);
		graphics.pose().popPose();
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		renderBackground(graphics, mouseX, mouseY, partialTick);
		graphics.pose().pushPose();
		graphics.pose().translate(0, 0, 500);
		Component heading = title.copy().withStyle(ChatFormatting.BOLD);
		String shown = PaperKit.oneLine(font, heading.getString(), cardWidth - PADDING * 2);
		Component bold = Component.literal(shown).withStyle(ChatFormatting.BOLD);
		PaperKit.text(graphics, font, bold, cardX + (cardWidth - font.width(bold)) / 2, cardY + PADDING, PaperKit.INK);
		int y = cardY + PADDING + 14;
		for (FormattedCharSequence line : lines) {
			PaperKit.text(graphics, font, line, cardX + (cardWidth - font.width(line)) / 2, y, PaperKit.INK_SOFT);
			y += 10;
		}
		for (var renderable : renderables) {
			renderable.render(graphics, mouseX, mouseY, partialTick);
		}
		graphics.pose().popPose();
	}
}
