package rotp.core.client.input;

import rotp.core.client.input.clickhold.AmbiguousKeyPress;
import rotp.core.client.input.clickhold.TapOrHold;
import rotp.core.client.input.controlscheme.ClientKey;
import rotp.core.client.ui.BarSelectionWheel;
import rotp.core.core.JojoMod;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

/**
 * The key of the bars ({@link VanillaKeybinds#playerPowerHUD}): held it opens the wheel of the bars, which takes what is lit as
 * the key is let go; tapped it does what it did before there was a wheel ({@link VanillaKeybinds#cyclePlayerPowerHud}). With
 * fewer than two bars there is nothing to choose, and the press acts at once.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class BarWheelKey {
	private static final TapOrHold<ClientKey> KEY = new TapOrHold<>(AmbiguousKeyPress.timeIsHold);
	private static final int BARS_FOR_A_CHOICE = 2;

	private BarWheelKey() {}

	/** An event of a key or a mouse button, before the game has it; gives whether it was this key's and is used up. */
	static boolean onInput(InputHandler input, ClientKey key, int action) {
		switch (action) {
			case InputConstants.PRESS -> {
				InputConstants.Key vanillaKey = key.getVanillaKey();
				if (vanillaKey == null || !input.vanillaKeybinds.playerPowerHUD.isActiveAndMatches(vanillaKey)
						|| input.isDebugCombination(key)) {
					return false;
				}
				// one of the choices is no bar
				act(input, KEY.press(key, SkillBarChoices.all().size() - 1 >= BARS_FOR_A_CHOICE));
				return true;
			}
			case InputConstants.RELEASE -> {
				if (!KEY.isDown(key)) {
					return false;
				}
				// GLFW lets go of every key as the window loses the keyboard
				act(input, Minecraft.getInstance().isWindowActive() ? KEY.release() : KEY.giveUp());
				// a screen that closed meanwhile has marked every mapping on this key as down (KeyMapping.setAll)
				return false;
			}
			default -> {
				return KEY.isDown(key);
			}
		}
	}

	@SubscribeEvent
	public static void onFrame(RenderFrameEvent.Pre event) {
		Minecraft mc = Minecraft.getInstance();
		InputHandler input = InputHandler.getInstance();
		if (input == null) {
			return;
		}
		boolean lost = mc.player == null || !mc.isWindowActive();
		act(input, lost ? KEY.giveUp() : KEY.pass(mc.getTimer().getRealtimeDeltaTicks()));
	}

	private static void act(InputHandler input, TapOrHold.Result result) {
		Minecraft mc = Minecraft.getInstance();
		switch (result) {
			case TAP -> input.vanillaKeybinds.cyclePlayerPowerHud();
			case HOLD -> {
				if (mc.screen == null) {
					mc.setScreen(new BarSelectionWheel());
				}
			}
			case LET_GO -> {
				if (mc.screen instanceof BarSelectionWheel wheel) {
					wheel.takeLit();
				}
			}
			case GIVEN_UP -> {
				if (mc.screen instanceof BarSelectionWheel wheel) {
					wheel.onClose();
				}
			}
			case NOTHING -> {}
		}
	}
}
