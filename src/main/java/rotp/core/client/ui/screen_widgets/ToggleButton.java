package rotp.core.client.ui.screen_widgets;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import rotp.core.client.ui.utils.GuiIcon;
import rotp.core.core.JojoMod;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.CommonComponents;

/** The official 0.4 two-state icon button (its ToggleButton), here the eye that keeps a toggle on the HUD. */
public class ToggleButton extends AbstractButton {
	public static final int SIZE = 10;
	public static final GuiIcon VISIBILITY_ON = sprite("visibility_toggle_on");
	public static final GuiIcon VISIBILITY_OFF = sprite("visibility_toggle_off");
	public static final GuiIcon VISIBILITY_ON_HOVERED = sprite("visibility_toggle_on_hovered");
	public static final GuiIcon VISIBILITY_OFF_HOVERED = sprite("visibility_toggle_off_hovered");

	private final BooleanSupplier state;
	private final Consumer<Boolean> setState;

	public ToggleButton(int x, int y, BooleanSupplier state, Consumer<Boolean> setState) {
		super(x, y, SIZE, SIZE, CommonComponents.EMPTY);
		this.state = state;
		this.setState = setState;
	}

	private static GuiIcon sprite(String name) {
		return new GuiIcon(JojoMod.resLoc("textures/gui/classic/sprites/widget/" + name + ".png"), SIZE, SIZE);
	}

	public static GuiIcon getSprite(boolean hovered, boolean state) {
		if (hovered) {
			return state ? VISIBILITY_ON_HOVERED : VISIBILITY_OFF_HOVERED;
		}
		return state ? VISIBILITY_ON : VISIBILITY_OFF;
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
		getSprite(isActive() && isHovered(), getState()).render(guiGraphics.pose(), getX(), getY());
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		defaultButtonNarrationText(output);
	}
}
