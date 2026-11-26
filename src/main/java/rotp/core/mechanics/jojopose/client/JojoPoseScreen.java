package rotp.core.mechanics.jojopose.client;

import java.util.ArrayList;
import java.util.List;

import rotp.core.client.ui.utils.ScrollGrip;
import rotp.core.core.JojoMod;
import rotp.core.mechanics.jojopose.JojoPoseSets.PoseRef;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * The pose list on its own screen, opened by the pose key: the same poses as beside the chat, in rows. Rows that do not fit
 * scroll by the wheel, the keys and the vanilla scroller at the grid's right.
 */
public class JojoPoseScreen extends Screen {
	private static final int GAP = 2;
	private static final int TOP = 24;
	private final List<JojoPoseWidget> widgets = new ArrayList<>();
	private int columns;
	private int rowsShown;
	private int firstRow;
	private static final ResourceLocation SCROLLER = ResourceLocation.withDefaultNamespace("widget/scroller");
	private static final ResourceLocation SCROLLER_BACKGROUND = ResourceLocation.withDefaultNamespace("widget/scroller_background");
	private static final int BAR_WIDTH = 6;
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
		int cell = JojoPoseWidget.SIZE + GAP;
		// room kept at the right for the bar
		columns = Mth.clamp((width - 2 * GAP - BAR_WIDTH - 4) / cell, 1, Math.max(widgets.size(), 1));
		int rows = (widgets.size() + columns - 1) / columns;
		rowsShown = Mth.clamp((height - TOP - GAP) / cell, 1, Math.max(rows, 1));
		firstRow = Mth.clamp(firstRow, 0, Math.max(rows - rowsShown, 0));
		layout();
	}

	private static int cell() {
		return JojoPoseWidget.SIZE + GAP;
	}

	private int rows() {
		return (widgets.size() + columns - 1) / columns;
	}

	private void layout() {
		int cell = cell();
		int left = (width - columns * cell + GAP) / 2;
		barX = left + columns * cell + 2;
		grip.bar(barX, TOP, BAR_WIDTH, rowsShown * cell - GAP).area(left, TOP, barX + BAR_WIDTH, TOP + rowsShown * cell);
		for (int i = 0; i < widgets.size(); i++) {
			JojoPoseWidget widget = widgets.get(i);
			int row = i / columns - firstRow;
			widget.visible = row >= 0 && row < rowsShown;
			widget.active = widget.visible;
			widget.setPosition(left + (i % columns) * cell, TOP + Math.max(row, 0) * cell);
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
		return grip.pageKey(keyCode, true) || super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
		super.render(guiGraphics, mouseX, mouseY, partialTick);
		guiGraphics.drawCenteredString(font, title, width / 2, 8, 0xFFFFFF);
		if (grip.scrolls()) {
			guiGraphics.blitSprite(SCROLLER_BACKGROUND, barX, TOP, BAR_WIDTH, rowsShown * cell() - GAP);
			guiGraphics.blitSprite(SCROLLER, barX, grip.thumbY(), BAR_WIDTH, grip.thumb());
		}
		if (widgets.isEmpty()) {
			guiGraphics.drawCenteredString(font, Component.translatable(JojoMod.MOD_ID + ".screen.jojo_poses.none"),
					width / 2, height / 2, 0xA0A0A0);
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
