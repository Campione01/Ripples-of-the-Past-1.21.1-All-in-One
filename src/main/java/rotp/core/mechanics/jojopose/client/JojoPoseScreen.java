package rotp.core.mechanics.jojopose.client;

import java.util.ArrayList;
import java.util.List;

import rotp.core.client.ui.hamonkit.HamonLayout;
import rotp.core.client.ui.hamonkit.HamonLayout.Box;
import rotp.core.client.ui.hamonkit.HamonTheme;
import rotp.core.client.ui.hamonkit.HamonThemes;
import rotp.core.client.ui.hamonkit.HamonWindow;
import rotp.core.client.ui.utils.CjkText;
import rotp.core.client.ui.utils.ScrollGrip;
import rotp.core.core.JojoMod;
import rotp.core.mechanics.jojopose.JojoPoseSets.PoseRef;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;

/**
 * The pose list on its own screen, opened by the pose key: the same poses as beside the chat, in rows, in the Hamon
 * window's 1.16 look (no Stand's colours: anyone may pose). Rows that do not fit scroll by the wheel, the keys and the
 * window's scroll bar at the grid's right.
 */
public class JojoPoseScreen extends Screen {
	private static final int GAP = 2;
	private static final int BAR_WIDTH = HamonLayout.SCROLL_BAR_WIDTH;
	private final List<JojoPoseWidget> widgets = new ArrayList<>();
	private final HamonTheme theme = HamonThemes.neutral();
	private Box window = new Box(0, 0, HamonLayout.WIDTH, HamonLayout.HEIGHT);
	private int columns;
	private int rowsShown;
	private int firstRow;
	private int top;
	private int barX;
	private final ScrollGrip grip = new ScrollGrip(new ScrollGrip.Target() {
		@Override
		public double amount() {
			return firstRow * cell();
		}

		@Override
		public double max() {
			return Math.max(rows() - rowsShown, 0) * cell();
		}

		@Override
		public double viewport() {
			return rowsShown * cell();
		}

		@Override
		public void scrollTo(double amount) {
			int row = Mth.clamp((int) Math.round(amount / cell()), 0, Math.max(rows() - rowsShown, 0));
			if (row != firstRow) {
				firstRow = row;
				layout();
			}
		}
	}, 8);

	public JojoPoseScreen() {
		super(Component.translatable(JojoMod.MOD_ID + ".screen.jojo_poses"));
	}

	@Override
	protected void init() {
		widgets.clear();
		if (minecraft.player != null) {
			for (PoseRef pose : ClientJojoPoseLoader.posesFor(minecraft.player)) {
				widgets.add(addRenderableWidget(new JojoPoseWidget(0, 0, pose, this::onClose)));
			}
		}
		window = HamonLayout.window(width, height);
		Box inside = window.inside();
		int cell = JojoPoseWidget.SIZE + GAP;
		// room kept at the right for the bar
		columns = Mth.clamp((inside.width() - 2 * GAP - BAR_WIDTH - 4) / cell, 1, Math.max(widgets.size(), 1));
		int rows = (widgets.size() + columns - 1) / columns;
		rowsShown = Mth.clamp((inside.height() - 2 * GAP) / cell, 1, Math.max(rows, 1));
		firstRow = Mth.clamp(firstRow, 0, Math.max(rows - rowsShown, 0));
		layout();
	}

	private static int cell() {
		return JojoPoseWidget.SIZE + GAP;
	}

	private int rows() {
		return (widgets.size() + columns - 1) / columns;
	}

	// the grid and its bar in the middle of the inside
	private void layout() {
		int cell = cell();
		Box inside = window.inside();
		int left = inside.x() + (inside.width() - columns * cell - 2 - BAR_WIDTH) / 2;
		top = inside.y() + (inside.height() - rowsShown * cell + GAP) / 2;
		barX = left + columns * cell + 2;
		grip.bar(barX, top, BAR_WIDTH, rowsShown * cell - GAP).area(left, top, barX + BAR_WIDTH, top + rowsShown * cell);
		for (int i = 0; i < widgets.size(); i++) {
			JojoPoseWidget widget = widgets.get(i);
			int row = i / columns - firstRow;
			widget.visible = row >= 0 && row < rowsShown;
			widget.active = widget.visible;
			widget.setPosition(left + (i % columns) * cell, top + Math.max(row, 0) * cell);
		}
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		int rows = (widgets.size() + columns - 1) / columns;
		int moved = Mth.clamp(firstRow - (int) Math.signum(scrollY), 0, Math.max(rows - rowsShown, 0));
		if (moved != firstRow) {
			firstRow = moved;
			layout();
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		return grip.mouseClicked(mouseX, mouseY, button) || super.mouseClicked(mouseX, mouseY, button);
	}

	@Override
	public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
		return grip.mouseDragged(mouseY, button) || super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
	}

	@Override
	public boolean mouseReleased(double mouseX, double mouseY, int button) {
		boolean released = grip.mouseReleased(button);
		return super.mouseReleased(mouseX, mouseY, button) || released;
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (isPoseKey(JojoPoseKey.KEY, keyCode, scanCode)) {
			onClose();
			return true;
		}
		return grip.pageKey(keyCode, true) || super.keyPressed(keyCode, scanCode, modifiers);
	}

	/** The key that opened the screen closes it; its in-game conflict context is not active while a screen is open. */
	static boolean isPoseKey(KeyMapping key, int keyCode, int scanCode) {
		return !key.isUnbound() && key.matches(keyCode, scanCode);
	}

	// the world behind, then the window: its inside, frame and title
	@Override
	public void renderBackground(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
		super.renderBackground(guiGraphics, mouseX, mouseY, partialTick);
		HamonWindow.inside(guiGraphics, theme, window.inside());
		HamonWindow.frame(guiGraphics, theme, window);
		HamonWindow.title(guiGraphics, font, title, window);
	}

	@Override
	public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
		super.render(guiGraphics, mouseX, mouseY, partialTick);
		grip.renderHamon(guiGraphics, theme);
		if (widgets.isEmpty()) {
			renderEmpty(guiGraphics);
		}
	}

	// no poses: the reason in the middle of the inside
	private void renderEmpty(GuiGraphics guiGraphics) {
		Box inside = window.inside();
		List<FormattedCharSequence> lines = CjkText.split(font,
				Component.translatable(JojoMod.MOD_ID + ".screen.jojo_poses.none"), inside.width() - 24);
		int y = inside.y() + (inside.height() - lines.size() * 10) / 2;
		for (FormattedCharSequence line : lines) {
			HamonWindow.text(guiGraphics, font, theme, line, inside.x() + (inside.width() - font.width(line)) / 2, y, theme.soft);
			y += 10;
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
