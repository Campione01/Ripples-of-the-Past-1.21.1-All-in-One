package rotp.core.client.ui.hamonkit;

import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import rotp.core.core.JojoMod;

/**
 * The Hamon window's search box, as Choose Lifeform's: vanilla's text field sprite drawn whole (lit while typing), the
 * field without its border inside it, the hint in dark grey, and 1.16's red cross at its end while it holds text, which
 * empties it. A screen places it each time it lays itself out ({@link #place}).
 */
public class HamonSearchField extends EditBox {
	public static final ResourceLocation TEXT_FIELD = ResourceLocation.withDefaultNamespace("widget/text_field");
	public static final ResourceLocation TEXT_FIELD_FOCUSED = ResourceLocation.withDefaultNamespace("widget/text_field_highlighted");
	public static final ResourceLocation CLEAR = JojoMod.resLoc("jojo_ripples/lifeform/clear");
	public static final ResourceLocation CLEAR_HIGHLIGHTED = JojoMod.resLoc("jojo_ripples/lifeform/clear_highlighted");
	/** The box's height the screens use, as Choose Lifeform's controls. */
	public static final int HEIGHT = 20;
	private static final int PAD = 4;
	/** The cross: 8 x 7, its left 12 from the box's right edge. */
	private static final int CLEAR_FROM_RIGHT = 12;

	private int boxX;
	private int boxY;
	private int boxWidth;
	private int boxHeight;

	public HamonSearchField(Font font, Component name) {
		super(font, 0, 0, 72, 9, name);
		setBordered(false);
		setMaxLength(80);
	}

	/** The whole box at x, y; the text inside it, clear of the cross. */
	public HamonSearchField place(int x, int y, int width, int height) {
		boxX = x;
		boxY = y;
		boxWidth = width;
		boxHeight = height;
		setPosition(x + PAD, y + (height - 8) / 2);
		setWidth(textWidth(width));
		return this;
	}

	/** The text's room in a box this wide: from its padding to 2 short of the cross. */
	public static int textWidth(int boxWidth) {
		return Math.max(1, boxWidth - PAD - CLEAR_FROM_RIGHT - 2);
	}

	/** Whether a point is on the cross of a box there: 8 x 7, 12 in from its right edge, centred on its height. */
	public static boolean onClear(int boxX, int boxY, int boxWidth, int boxHeight, double mouseX, double mouseY) {
		int x = boxX + boxWidth - CLEAR_FROM_RIGHT;
		int y = boxY + (boxHeight - 7) / 2;
		return mouseX >= x && mouseX < x + 8 && mouseY >= y && mouseY < y + 7;
	}

	@Override
	public void setHint(Component hint) {
		super.setHint(hint.copy().withStyle(ChatFormatting.DARK_GRAY));
	}

	public int boxX() {
		return boxX;
	}

	public int boxY() {
		return boxY;
	}

	public int boxWidth() {
		return boxWidth;
	}

	public int boxHeight() {
		return boxHeight;
	}

	/** Whether the pointer is on the cross, which shows only while there is text to clear. */
	public boolean overClear(double mouseX, double mouseY) {
		return isVisible() && !getValue().isEmpty() && onClear(boxX, boxY, boxWidth, boxHeight, mouseX, mouseY);
	}

	@Override
	public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		if (!isVisible()) {
			return;
		}
		RenderSystem.enableBlend();
		graphics.blitSprite(isFocused() ? TEXT_FIELD_FOCUSED : TEXT_FIELD, boxX, boxY, boxWidth, boxHeight);
		RenderSystem.disableBlend();
		super.renderWidget(graphics, mouseX, mouseY, partialTick);
		if (!getValue().isEmpty()) {
			RenderSystem.enableBlend();
			graphics.blitSprite(overClear(mouseX, mouseY) ? CLEAR_HIGHLIGHTED : CLEAR, boxX + boxWidth - CLEAR_FROM_RIGHT,
					boxY + (boxHeight - 7) / 2, 8, 7);
			RenderSystem.disableBlend();
		}
	}

	@Override
	public boolean isMouseOver(double mouseX, double mouseY) {
		return clicked(mouseX, mouseY);
	}

	@Override
	protected boolean clicked(double mouseX, double mouseY) {
		return active && isVisible() && mouseX >= boxX && mouseX < boxX + boxWidth && mouseY >= boxY
				&& mouseY < boxY + boxHeight;
	}

	@Override
	public void onClick(double mouseX, double mouseY) {
		if (overClear(mouseX, mouseY)) {
			setValue("");
			Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
			return;
		}
		super.onClick(mouseX, mouseY);
	}
}
