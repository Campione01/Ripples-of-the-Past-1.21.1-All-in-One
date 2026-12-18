package rotp.core.client.ui.screen_widgets;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import rotp.core.client.ui.utils.GuiIcon;
import rotp.core.core.JojoMod;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.CommonComponents;

/** The official 0.4 sliding switch (its ToggleSwitch, the horizontal one), for the classic look's Stand toggles. */
public class ToggleSwitch extends AbstractButton {
	public static final int WIDTH = 32;
	public static final int HEIGHT = 16;
	public static final GuiIcon ON = sprite("toggle_switch_h_on");
	public static final GuiIcon OFF = sprite("toggle_switch_h_off");
	public static final GuiIcon ON_HOVERED = sprite("toggle_switch_h_on_hovered");
	public static final GuiIcon OFF_HOVERED = sprite("toggle_switch_h_off_hovered");
	public static final GuiIcon ON_INACTIVE = sprite("toggle_switch_h_on_inactive");
	public static final GuiIcon OFF_INACTIVE = sprite("toggle_switch_h_off_inactive");
	private static final GuiIcon[] SPRITES = { ON, OFF, ON_HOVERED, OFF_HOVERED, ON_INACTIVE, OFF_INACTIVE };

	private final BooleanSupplier state;
	private final Consumer<Boolean> setState;

	public ToggleSwitch(int x, int y, BooleanSupplier state, Consumer<Boolean> setState) {
		super(x, y, WIDTH, HEIGHT, CommonComponents.EMPTY);
		this.state = state;
		this.setState = setState;
	}

	private static GuiIcon sprite(String name) {
		return new GuiIcon(JojoMod.resLoc("textures/gui/classic/sprites/widget/" + name + ".png"), WIDTH, HEIGHT);
	}

	/** The official sprite order: on before off, then hovered, then inactive. */
	public static GuiIcon getSprite(boolean isActive, boolean isHovered, boolean state) {
		int index = 0;
		if (!isActive) index += 4;
		else if (isHovered) index += 2;
		if (!state) index += 1;
		return SPRITES[index];
	}

	public boolean getState() {
		return state.getAsBoolean();
	}

	// a click, or Enter or Space once Tab brought the keys here
	@Override
	public void onPress() {
		setState.accept(!getState());
	}

	@Override
	public void renderWidget(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
		getSprite(isActive(), isHovered(), getState()).render(guiGraphics.pose(), getX(), getY());
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		defaultButtonNarrationText(output);
	}
}
