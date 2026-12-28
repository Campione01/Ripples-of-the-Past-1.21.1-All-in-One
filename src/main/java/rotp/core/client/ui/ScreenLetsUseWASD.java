package rotp.core.client.ui;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.core.JojoMod;
import rotp.core.mixin.client.screen.RecipeBookSearchAccessor;
import rotp.core.subsystems.playersteering.client.HeldPlayerClient;
import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.recipebook.RecipeBookComponent;
import net.minecraft.client.gui.screens.recipebook.RecipeUpdateListener;
import net.minecraft.client.player.Input;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.settings.IKeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.InputEvent;

// FIXME (wasd screen) mouse wheel scroll
// FIXME (wasd screen) when holding Shift/Ctrl, the keys get released and don't work
// fun fact: did you know that if you're holding W/S and X at the same time, you cannot jump?
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public interface ScreenLetsUseWASD {

	/** Whether the game takes its keys while this screen is open: not while they are typed into a text field. */
	public static boolean canUseWhenOpen(Screen screen) {
		return screen instanceof ScreenLetsUseWASD && !isTyping(screen);
	}

	/** Whether this screen would let the game take its keys and a text field has them now. */
	public static boolean isTypingOverGame(@Nullable Screen screen) {
		return screen instanceof ScreenLetsUseWASD && isTyping(screen);
	}

	/** Whether a text field takes the keys now, in any kind of screen. */
	public static boolean isTyping(@Nullable Screen screen) {
		if (takesText(screen)) {
			return true;
		}
		RecipeBookComponent book = screen instanceof RecipeUpdateListener withBook ? withBook.getRecipeBookComponent() : null;
		return book != null && book.isVisible() && takesText(((RecipeBookSearchAccessor) book).jojo_ripples$searchBox());
	}

	/**
	 * Whether this screen may have a text field {@link #isTyping} cannot see: the screen, or its part in focus, reads typed
	 * characters in a mod's own code. Only the key presses and characters it takes tell that somebody types there.
	 */
	public static boolean mayHideTextField(Screen screen) {
		for (GuiEventListener part = screen; part != null;
				part = part instanceof ContainerEventHandler container ? container.getFocused() : null) {
			if (!(part instanceof EditBox) && !readsCharactersAsVanilla(part.getClass())) {
				return true;
			}
		}
		return false;
	}

	private static boolean readsCharactersAsVanilla(Class<?> part) {
		try {
			return part.getMethod("charTyped", char.class, int.class).getDeclaringClass().getName().startsWith("net.minecraft.");
		}
		catch (NoSuchMethodException | LinkageError unreadable) {
			return false;
		}
	}

	private static boolean takesText(@Nullable GuiEventListener part) {
		if (part instanceof EditBox field) {
			return field.canConsumeInput();
		}
		if (part instanceof MultiLineEditBox field) {
			return field.visible && field.isFocused();
		}
		if (!(part instanceof ContainerEventHandler container)) {
			return false;
		}
		if (takesText(container.getFocused())) {
			return true;
		}
		// the creative search has the focus without its screen naming a focused element
		for (GuiEventListener child : container.children()) {
			if (child instanceof EditBox field && field.canConsumeInput()) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Whether the skill bar is not drawn while this screen is open: no wheel shares the screen with it, in either look and at
	 * any size. It is back as soon as the screen closes. A window that is no wheel says no.
	 */
	default boolean hidesSkillBar() {
		return true;
	}

	static boolean skillBarHiddenBy(@Nullable Screen screen) {
		return screen instanceof ScreenLetsUseWASD overHud && overHud.hidesSkillBar();
	}

	@SubscribeEvent
	public static void onKeyEvent(InputEvent.Key event) {
		Minecraft mc = Minecraft.getInstance();
		if (ScreenLetsUseWASD.canUseWhenOpen(mc.screen)) {
			InputConstants.Key key = InputConstants.getKey(event.getKey(), event.getScanCode());
			switch (event.getAction()) {
				case InputConstants.PRESS -> {
					KeyMapping.set(key, true);
					KeyMapping.click(key);
				}
				case InputConstants.RELEASE -> {
					KeyMapping.set(key, false);
				}
			}
		}
	}

	/** Whether one press turns this key on and the next one off (toggle sneak, toggle sprint). */
	private static boolean toggles(KeyMapping key, Options options) {
		return key == options.keyShift && options.toggleCrouch().get()
				|| key == options.keySprint && options.toggleSprint().get();
	}

	/**
	 * What stands in for a key's in-game context while such a screen is open. In the GUI context a key without a modifier
	 * rests while Shift, Ctrl or Alt is down: a toggle key, mostly Shift or Ctrl itself, would never hear its own press.
	 */
	@ApiStatus.Internal
	public static IKeyConflictContext keyContext(KeyMapping key) {
		return toggles(key, Minecraft.getInstance().options) ? KeyConflictContext.UNIVERSAL : KeyConflictContext.GUI;
	}

	/**
	 * As a screen closes and takes the mouse back, the game presses every key still down. A toggle key has had that press
	 * if the screen let it through, and would turn back.
	 */
	@ApiStatus.Internal
	public static void grabMouseAfter(@Nullable Screen closed, Runnable grabMouse) {
		Options options = Minecraft.getInstance().options;
		boolean sneaking = options.keyShift.isDown();
		boolean sprinting = options.keySprint.isDown();
		grabMouse.run();
		if (canUseWhenOpen(closed)) {
			keepToggle(options.keyShift, sneaking, options);
			keepToggle(options.keySprint, sprinting, options);
		}
	}

	private static void keepToggle(KeyMapping key, boolean on, Options options) {
		if (toggles(key, options) && key.isDown() != on) {
			key.setDown(true);
		}
	}

	/** As in any other screen no key stays down while the player types, and no click waits for the field to let go. */
	@SubscribeEvent
	public static void releaseKeysWhileTyping(ClientTickEvent.Pre event) {
		if (isTypingOverGame(Minecraft.getInstance().screen)) {
			KeyMapping.releaseAll();
		}
	}

	@SubscribeEvent
	public static void keepMovementKeysSynced(ClientTickEvent.Post event) {
		Minecraft mc = Minecraft.getInstance();
		syncMovementKeys(mc);
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void keepMovementKeysSynced(MovementInputUpdateEvent event) {
		Minecraft mc = Minecraft.getInstance();
		if (event.getEntity() == mc.player && !HeldPlayerClient.legsAreTaken()) {
			syncMovementKeys(mc, event.getInput());
		}
	}

	public static void syncMovementKeys(Minecraft mc) {
		if (mc.player == null || !ScreenLetsUseWASD.canUseWhenOpen(mc.screen)) {
			return;
		}
		syncMovementKeys(mc, mc.player.input);
	}

	private static void syncMovementKeys(Minecraft mc, Input input) {
		if (!ScreenLetsUseWASD.canUseWhenOpen(mc.screen)) {
			return;
		}
		long window = mc.getWindow().getWindow();
		boolean up = syncKey(mc.options.keyUp, window);
		boolean down = syncKey(mc.options.keyDown, window);
		boolean left = syncKey(mc.options.keyLeft, window);
		boolean right = syncKey(mc.options.keyRight, window);
		boolean jump = syncKey(mc.options.keyJump, window);
		syncToggle(mc.options.keySprint, mc.options, window);
		boolean shift = syncToggle(mc.options.keyShift, mc.options, window);
		applyMovementInput(input, up, down, left, right, jump, shift);
	}

	// every call that says a toggle key is down turns it over: that is left to its key event, one for each press
	private static boolean syncToggle(KeyMapping keyMapping, Options options, long window) {
		return toggles(keyMapping, options) ? keyMapping.isDown() : syncKey(keyMapping, window);
	}

	private static boolean syncKey(KeyMapping keyMapping, long window) {
		InputConstants.Key key = keyMapping.getKey();
		if (key.getType() == InputConstants.Type.KEYSYM) {
			boolean down = InputConstants.isKeyDown(window, key.getValue());
			KeyMapping.set(key, down);
			return down;
		}
		return keyMapping.isDown();
	}

	private static void applyMovementInput(Input input, boolean up, boolean down, boolean left, boolean right, boolean jump, boolean shift) {
		input.up = up;
		input.down = down;
		input.left = left;
		input.right = right;
		input.jumping = jump;
		input.shiftKeyDown = shift;
		input.forwardImpulse = calculateImpulse(up, down);
		input.leftImpulse = calculateImpulse(left, right);
	}

	private static float calculateImpulse(boolean positive, boolean negative) {
		if (positive == negative) {
			return 0.0F;
		}
		return positive ? 1.0F : -1.0F;
	}
}
