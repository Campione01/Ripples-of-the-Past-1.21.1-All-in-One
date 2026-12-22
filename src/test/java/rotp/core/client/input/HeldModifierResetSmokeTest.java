package rotp.core.client.input;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import com.mojang.blaze3d.platform.InputConstants;

import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;
import rotp.core.client.input.controlscheme.VariationKey;

/**
 * A held modifier whose release never arrives (the window lost its focus with Ctrl down, a screen opened or closed
 * while it changed) must not stay held: it made every key bound without it miss, so the wheel stopped opening after an
 * Alt-Tab with Ctrl held. All held modifiers go when the window loses its focus; as a screen opens or closes, those no
 * longer down go, the way vanilla's KeyMapping.releaseAll and setAll follow a screen.
 */
public final class HeldModifierResetSmokeTest {
	private static int checks;

	private HeldModifierResetSmokeTest() {}

	public static void main(String[] args) throws Exception {
		verifyFocusLoss();
		verifyDropReleased();
		verifyWiring();
		System.out.println("Held modifier reset smoke test passed (" + checks + " checks: focus loss, keys no longer "
				+ "down at a screen change, the handler's wiring).");
	}

	private static void verifyFocusLoss() {
		InputHandler.FocusLoss focus = new InputHandler.FocusLoss();
		require(!focus.lost(true), "a focused window lost its focus");
		require(focus.lost(false), "the moment the window loses its focus was missed");
		require(!focus.lost(false), "a window still without focus lost it again");
		require(!focus.lost(true) && !focus.lost(true), "getting the focus back counts as losing it");
		require(focus.lost(false), "the second loss was missed");
	}

	private static void verifyDropReleased() {
		var ctrl = InputConstants.Type.KEYSYM.getOrCreate(341);
		var shift = InputConstants.Type.KEYSYM.getOrCreate(340);
		var alt = InputConstants.Type.KEYSYM.getOrCreate(342);
		var mouse5 = InputConstants.Type.MOUSE.getOrCreate(4);
		var scancode = InputConstants.Type.SCANCODE.getOrCreate(300);
		var binding = new VanillaKeybinds.SingleKeyMapping("test.held_modifier_reset", KeyConflictContext.IN_GAME,
				InputConstants.Type.MOUSE, mouse5.getValue(), "test.controls");
		VariationKey.useMapping(binding);
		try {
			// what GLFW says is down: Shift on the keyboard, no mouse button
			Set<Integer> keysDown = Set.of(shift.getValue());
			Set<Integer> buttonsDown = Set.of();
			require(InputHandler.isDown(shift, keysDown::contains, buttonsDown::contains)
					&& !InputHandler.isDown(ctrl, keysDown::contains, buttonsDown::contains)
					&& !InputHandler.isDown(mouse5, keysDown::contains, buttonsDown::contains)
					&& InputHandler.isDown(mouse5, keysDown::contains, Set.of(4)::contains)
					&& !InputHandler.isDown(InputConstants.Type.MOUSE.getOrCreate(shift.getValue()), keysDown::contains,
							buttonsDown::contains),
					"a key is asked of the keyboard and a button of the mouse");
			require(InputHandler.isDown(scancode, code -> false, button -> false),
					"a key GLFW cannot be asked about was dropped");

			// Ctrl and Mouse 5 (the Variation key) went up while the window had no focus; Shift is still held
			List<InputConstants.Key> held = new ArrayList<>(List.of(ctrl, mouse5, shift, scancode));
			require(InputHandler.getHeldModifiers(held).physical() == KeyModifier.SHIFT
					&& InputHandler.isVariationKeyHeld(held), "the stale state to start from");
			require(InputHandler.dropReleasedModifiers(held, key -> InputHandler.isDown(key, keysDown::contains,
					buttonsDown::contains)), "keys no longer down were not dropped");
			require(held.equals(List.of(shift, scancode)), "held after the screen change: " + held);
			require(!InputHandler.isVariationKeyHeld(held), "the Variation key stays held after its release was lost");
			require(!InputHandler.dropReleasedModifiers(held, key -> true), "keys still down were dropped");
			require(held.equals(List.of(shift, scancode)), "keys still down changed: " + held);

			// the stale Ctrl alone made every press read as Ctrl + key
			List<InputConstants.Key> stale = new ArrayList<>(List.of(alt, ctrl));
			require(InputHandler.getHeldModifiers(stale).physical() == KeyModifier.CONTROL, "the stale Ctrl to start from");
			InputHandler.dropReleasedModifiers(stale, key -> false);
			require(stale.isEmpty() && InputHandler.getHeldModifiers(stale).physical() == KeyModifier.NONE
					&& !InputHandler.getHeldModifiers(stale).variationHeld(), "a press still reads a modifier: " + stale);
		}
		finally {
			VariationKey.useMapping(null);
		}
	}

	private static void verifyWiring() throws Exception {
		String handler = compact(java.nio.file.Files.readString(java.nio.file.Path.of(System.getProperty("user.dir"))
				.resolve("src/main/java/rotp/core/client/input/InputHandler.java")));
		String focus = section(handler, "privatevoidforgetModifiersOnFocusLoss(){", "@SubscribeEvent");
		require(focus.contains("if(focusLoss.lost(mc.isWindowActive())&&!modifiersQueue.isEmpty()){modifiersQueue.clear();"
				+ "syncVariationKey(false);}"), "losing the window's focus does not drop every held modifier");
		String frame = section(handler, "publicvoidonFrameUpdate(RenderFrameEvent.Preevent){", "}");
		String tick = section(handler, "publicvoidhandleKeyBindingsPost(ClientTickEvent.Postevent){", "}");
		require(frame.startsWith("forgetModifiersOnFocusLoss();") && tick.startsWith("forgetModifiersOnFocusLoss();"),
				"the focus is not looked at every frame and tick");
		require(handler.contains("@SubscribeEventpublicvoidonScreenOpening(ScreenEvent.Openingevent){"
						+ "dropReleasedModifiers();}")
				&& handler.contains("@SubscribeEventpublicvoidonScreenClosing(ScreenEvent.Closingevent){"
						+ "dropReleasedModifiers();addHeldModifiers();}"),
				"a screen opening or closing does not drop the modifiers no longer down, or its closing leaves out those still held");
		String drop = section(handler, "privatevoiddropReleasedModifiers(){", "@ApiStatus.Internal");
		require(drop.contains("longwindow=mc.getWindow().getWindow();")
				&& drop.contains("code->InputConstants.isKeyDown(window,code)")
				&& drop.contains("button->GLFW.glfwGetMouseButton(window,button)==GLFW.GLFW_PRESS")
				&& drop.contains("syncVariationKey(false);"),
				"the screen change does not ask GLFW which keys are down, or keeps the server's Variation state");
	}

	private static String section(String text, String start, String end) {
		int from = text.indexOf(start);
		require(from >= 0, "missing " + start);
		from += start.length();
		int to = text.indexOf(end, from);
		return text.substring(from, to < 0 ? text.length() : to);
	}

	private static String compact(String text) {
		return text.replaceAll("(?m)//.*$", "").replaceAll("\\s+", "");
	}

	private static void require(boolean condition, String message) {
		checks++;
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
