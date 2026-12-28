package rotp.core.config.client.screen;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import rotp.core.config.editor.client.ConfigStore;

/** The settings screen under a paper dialog, in either look: it keeps its stores running and is drawn behind the card. */
interface ConfigDialogParent {
	Screen screen();

	void resize(Minecraft minecraft, int width, int height);

	boolean isPauseScreen();

	void stepStores(long now);

	void renderBehindDialog(GuiGraphics graphics, float partialTick);

	ConfigStore store();

	void setStatus(Component text, boolean error);

	/** A write was taken: the line of an earlier refusal goes. The classic look has no such line, its toasts go by themselves. */
	default void clearStatus() {}
}
