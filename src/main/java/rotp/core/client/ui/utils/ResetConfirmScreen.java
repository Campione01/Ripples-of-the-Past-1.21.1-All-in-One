package rotp.core.client.ui.utils;

import java.util.function.Consumer;

import it.unimi.dsi.fastutil.booleans.BooleanConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/**
 * The vanilla yes/no screen for a reset, for the screens that draw vanilla widgets. Either button, or Esc, goes back to the
 * screen that asked, and only then reports the answer; Esc is a no.
 */
public class ResetConfirmScreen extends ConfirmScreen {
	/** ConfirmScreen's own distance from the title to the message and from the message to the buttons, in GUI pixels. */
	private static final int GAP = 20;

	private final BooleanConsumer done;
	private final boolean titleAlone;

	public ResetConfirmScreen(Screen back, Component title, Component message, Consumer<Boolean> answer) {
		this(back, title, message, Component.translatable("jojo_ripples.config.screen.confirm_reset"), answer);
	}

	/** The same question for another step that cannot be undone, its yes button named for it. */
	public ResetConfirmScreen(Screen back, Component title, Component message, Component confirmLabel, Consumer<Boolean> answer) {
		this(title, message, confirmLabel, accepted -> {
			Minecraft.getInstance().setScreen(back);
			answer.accept(accepted);
		});
	}

	private ResetConfirmScreen(Component title, Component message, Component confirmLabel, BooleanConsumer done) {
		super(done, title, message, confirmLabel, CommonComponents.GUI_CANCEL);
		this.done = done;
		this.titleAlone = message.getString().isEmpty();
	}

	/**
	 * With no message the buttons stand as far under the title as vanilla sets them under the message. Vanilla itself never
	 * sets them higher than 96 and a sixth of the screen's height, which would leave the message's place empty.
	 */
	@Override
	protected void addButtons(int y) {
		super.addButtons(titleAlone ? Math.min(titleTop() + font.lineHeight + GAP, y) : y);
	}

	// where ConfirmScreen draws the title when the message has no line; its own titleTop is private
	private int titleTop() {
		return Mth.clamp(height / 2 - GAP - font.lineHeight, 10, 80);
	}

	@Override
	public boolean shouldCloseOnEsc() {
		return true;
	}

	@Override
	public void onClose() {
		done.accept(false);
	}
}
