package rotp.core.client.ui.utils;

import java.util.function.Consumer;

import it.unimi.dsi.fastutil.booleans.BooleanConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/**
 * The vanilla yes/no screen for a reset, for the screens that draw vanilla widgets. Either button, or Esc, goes back to the
 * screen that asked, and only then reports the answer; Esc is a no.
 */
public class ResetConfirmScreen extends ConfirmScreen {
	private final BooleanConsumer done;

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
