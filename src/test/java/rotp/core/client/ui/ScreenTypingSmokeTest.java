package rotp.core.client.ui;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;

import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWVidMode;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;

import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.ToggleKeyMapping;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.components.DebugScreenOverlay;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.events.AbstractContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.recipebook.RecipeBookComponent;
import net.minecraft.client.gui.screens.recipebook.RecipeUpdateListener;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.Input;
import net.minecraft.client.renderer.debug.DebugRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.BusBuilder;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.settings.IKeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;
import net.neoforged.neoforge.common.NeoForge;
import rotp.core.client.input.InputHandler;
import rotp.core.client.input.VanillaKeybinds;
import rotp.core.client.input.controlscheme.ClientKey;
import rotp.core.client.input.controlscheme.VariationKey;
import rotp.core.core.JojoMod;
import rotp.core.event.client.ModClientEventHooks;
import rotp.core.event.client.PreKeyInputEvent;
import rotp.core.mixin.client.screen.RecipeBookSearchAccessor;
import rotp.core.subsystems.entity_puppetcontrol.StandManualInput;

/**
 * A letter typed into a text field is no game key: neither in a screen that lets the game take its keys (Choose Lifeform
 * and its search), nor for the abilities a container screen lets through (the anvil, the creative search, the recipe
 * book, and any field another mod draws over a container or puts into a container of its own). In a screen that lets the
 * game take its keys, one press of a toggle key is one toggle. And a key pressed with F3 goes to the game's debug screen and
 * to no ability. Key events go to the real handlers and key mappings, over a container through the game's own keyboard
 * handler and event bus; the client behind them is empty, and GLFW, never started, says of a key what the test says. No mixin
 * is applied here: that a client runs those hooks, verifyWiring reads from the mixin config and their annotations.
 */
public final class ScreenTypingSmokeTest {
	private static final int LETTER = GLFW.GLFW_KEY_I;
	private static final Set<Integer> KEYS_DOWN = new HashSet<>();
	private static final Set<Integer> BUTTONS_DOWN = new HashSet<>();
	private static final IEventBus SCREENS = BusBuilder.builder().build();
	private static final String INJECT = "Lorg/spongepowered/asm/mixin/injection/Inject;";
	private static final String WRAP_OPERATION = "Lcom/llamalad7/mixinextras/injector/wrapoperation/WrapOperation;";
	private static int checks;

	private ScreenTypingSmokeTest() {}

	public static void main(String[] args) throws Exception {
		set(FMLLoader.class, null, "dist", Dist.CLIENT);
		answerForGlfw();
		SCREENS.register(ScreenLetsUseWASD.class);
		Client client = client();
		verifyGameKeys(client);
		verifyHeldKeys(client);
		verifyToggleKeys(client);
		Handler handler = new Handler();
		handler.vanillaKeybinds = allocate(Keybinds.class);
		handler.vanillaKeybinds.playerPowerHUD = new KeyMapping("test.power_hud", KeyConflictContext.IN_GAME,
				InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_G, "test");
		Keyboard keyboard = new Keyboard(client, handler);
		verifyFieldsOverContainers(client, keyboard);
		verifyAbilityKeys(client, keyboard);
		verifyFieldsOfTheContainersOwn(client, keyboard);
		verifyVariationKey(client, keyboard);
		verifyKeysHeldAtTheClose(client, keyboard);
		verifyDebugCombinations(client, keyboard);
		verifyWiring();
		System.out.println("Screen typing smoke test passed (" + checks + " checks: the game's keys, keys held as a field "
				+ "takes the focus, toggle keys, ability keys, other mods' fields, the Variation key, keys held as a screen closes, F3 with a key, wiring).");
	}

	private static void verifyGameKeys(Client client) throws Exception {
		List<KeyMapping> keys = List.of(
				new KeyMapping("test.drop", GLFW.GLFW_KEY_Q, "test"),
				new KeyMapping("test.inventory", GLFW.GLFW_KEY_E, "test"),
				new KeyMapping("test.forward", GLFW.GLFW_KEY_W, "test"),
				new KeyMapping("test.hotbar_1", GLFW.GLFW_KEY_1, "test"),
				new KeyMapping("test.jump", GLFW.GLFW_KEY_SPACE, "test"),
				new KeyMapping("test.sneak", GLFW.GLFW_KEY_LEFT_SHIFT, "test"));
		OverGame screen = new OverGame();
		client.screen = screen;
		requireReach(screen, keys, true, "with no field focused");
		screen.setFocused(screen.field);
		requireReach(screen, keys, false, "typed into the focused field");
		screen.field.setEditable(false);
		requireReach(screen, keys, true, "with a focused field that takes no text");
		screen.field.setEditable(true);
		Panel panel = new Panel();
		screen.setFocused(panel);
		requireReach(screen, keys, true, "with a focused part whose field is not focused");
		panel.setFocused(panel.field);
		requireReach(screen, keys, false, "typed into the field of a focused part");
		screen.setFocused(null);
		requireReach(screen, keys, true, "after the field let go of the focus");
		client.screen = new WheelLike();
		requireReach(client.screen, keys, true, "in a screen without a field");
		client.screen = new WithField();
		requireReach(client.screen, keys, false, "in an ordinary screen");
	}

	private static void requireReach(Screen screen, List<KeyMapping> keys, boolean reach, String when) throws Exception {
		for (KeyMapping key : keys) {
			key(key, InputConstants.PRESS);
			require(key.isDown() == reach, key.getName() + (reach ? " is not down " : " is down ") + when);
			require(key.consumeClick() == reach, key.getName() + (reach ? " does not act " : " acts ") + when);
			key(key, InputConstants.RELEASE);
			require(!key.isDown(), key.getName() + " stays down " + when);
		}
		require(ScreenLetsUseWASD.canUseWhenOpen(screen) == reach, "the screen's answer " + when);
	}

	private static void verifyHeldKeys(Client client) throws Exception {
		KeyMapping back = new KeyMapping("test.back", GLFW.GLFW_KEY_S, "test");
		KeyMapping left = new KeyMapping("test.left_on_a_mouse_button", InputConstants.Type.MOUSE, 4, "test");
		KeyMapping swap = new KeyMapping("test.swap", GLFW.GLFW_KEY_F, "test");
		OverGame screen = new OverGame();
		client.screen = screen;
		key(back, InputConstants.PRESS);
		key(swap, InputConstants.PRESS);
		KeyMapping.set(left.getKey(), true);
		tick();
		require(back.isDown() && left.isDown(), "a held key goes up although nobody types");
		screen.setFocused(screen.field);
		tick();
		require(!back.isDown() && !left.isDown(), "a key held as the field took the focus stays down");
		screen.setFocused(null);
		require(!swap.consumeClick(), "a key pressed before the field took the focus acts after it let go");
		key(back, InputConstants.PRESS);
		tick();
		require(back.isDown(), "a key pressed after the field let go of the focus goes up");

		KeyMapping other = client.options.keyUp;
		KeyMapping forward = new KeyMapping("test.walk", GLFW.GLFW_KEY_W, "test");
		set(Options.class, client.options, "keyUp", forward);
		press(forward);
		require(movement().up, "he does not walk with the screen open");
		screen.setFocused(screen.field);
		tick();
		Input typing = movement();
		require(!typing.up && typing.forwardImpulse == 0 && !forward.isDown(), "he walks on while he types, the key still held");
		screen.setFocused(null);
		require(movement().up, "the key still held after the field let go of the focus does nothing");
		release(forward);
		set(Options.class, client.options, "keyUp", other);
		client.screen = null;
	}

	private static void verifyToggleKeys(Client client) throws Exception {
		// with Shift or Ctrl down NeoForge lets every GUI key without a modifier rest, so those two are a case of their own
		for (int code : new int[] {GLFW.GLFW_KEY_C, GLFW.GLFW_KEY_LEFT_SHIFT, GLFW.GLFW_KEY_LEFT_CONTROL}) {
			verifyToggleKey(client, "keyShift", client.options.toggleCrouch(), code);
			verifyToggleKey(client, "keySprint", client.options.toggleSprint(), code);
		}
	}

	private static void verifyToggleKey(Client client, String option, OptionInstance<Boolean> toggle, int code) throws Exception {
		KeyMapping other = (KeyMapping) Options.class.getField(option).get(client.options);
		ToggleKey key = new ToggleKey(client, "test." + option + "_" + code, code, toggle);
		set(Options.class, client.options, option, key);
		toggle.set(true);
		client.screen = new WheelLike();
		press(key);
		requireOverTicks(client, key, true, "does not stay on while it is held");
		release(key);
		requireOverTicks(client, key, true, "goes off as it is let go");
		press(key);
		requireOverTicks(client, key, false, "does not go off with the second press");
		release(key);
		requireOverTicks(client, key, false, "comes on again without a press");
		press(key);
		close(client);
		require(key.isDown(), key.getName() + " goes off as the screen closes over the held key");
		release(key);
		client.screen = new WheelLike();
		requireOverTicks(client, key, true, "goes off as a screen opens");

		client.screen = new WithField();
		KEYS_DOWN.add(code);
		close(client);
		require(!key.isDown(), key.getName() + " does not hear a key held as an ordinary screen closes, as the game has it");
		KEYS_DOWN.remove(code);

		toggle.set(false);
		client.screen = new WheelLike();
		KEYS_DOWN.add(code);
		boolean sneaking = movement().shiftKeyDown;
		// held for sprint, Shift and Ctrl rest there as before: only sneaking is read from the keyboard
		require(option.equals("keyShift") ? sneaking : key.isDown() || code != GLFW.GLFW_KEY_C,
				key.getName() + " held since before the screen does nothing");
		release(key);
		requireOverTicks(client, key, false, "stays on after its release although nothing toggles");
		client.screen = null;
		set(Options.class, client.options, option, other);
	}

	private static void press(KeyMapping key) throws Exception {
		KEYS_DOWN.add(key.getKey().getValue());
		key(key, InputConstants.PRESS);
	}

	private static void release(KeyMapping key) throws Exception {
		KEYS_DOWN.remove(key.getKey().getValue());
		key(key, InputConstants.RELEASE);
	}

	private static void requireOverTicks(Client client, KeyMapping key, boolean on, String otherwise) throws Exception {
		for (int tick = 0; tick < 3; tick++) {
			if (KEYS_DOWN.contains(key.getKey().getValue())) {
				key(key, InputConstants.REPEAT);
			}
			Input input = movement();
			require(key.isDown() == on && (key != client.options.keyShift || input.shiftKeyDown == on),
					key.getName() + " " + otherwise);
		}
	}

	private static Input movement() throws Exception {
		Input input = new Input();
		post(new MovementInputUpdateEvent(null, input));
		return input;
	}

	/** What the game does with the keys as its screen closes. */
	private static void close(Client client) {
		Screen closed = client.screen;
		NeoForge.EVENT_BUS.post(new ScreenEvent.Closing(closed));
		client.screen = null;
		ScreenLetsUseWASD.grabMouseAfter(closed, KeyMapping::setAll);
	}

	private static void verifyAbilityKeys(Client client, Keyboard keyboard) throws Exception {
		Handler handler = keyboard.abilities;
		Container anvil = container(Container.class);
		EditBox name = anvil.add(field());
		client.screen = anvil;
		require(keyboard.types(LETTER), "an ability key does nothing over a container screen");
		require(anvil.presses == 0, "a container screen acts on a key an ability took");
		handler.takes = false;
		require(keyboard.types(LETTER) && anvil.presses == 1, "a container screen misses a key no ability took");
		handler.takes = true;
		anvil.setFocused(name);
		requireTyped(keyboard, "typed into the anvil's field");
		InputEvent.MouseButton.Pre click = new InputEvent.MouseButton.Pre(InputConstants.MOUSE_BUTTON_MIDDLE, InputConstants.PRESS, 0);
		handler.presses = 0;
		handler.handleMouseInput(click);
		require(handler.presses == 1 && click.isCanceled(), "a mouse button does nothing while a field has the focus");
		name.setEditable(false);
		require(keyboard.types(LETTER), "the empty anvil's field, which takes no text, holds an ability key back");

		// its field has the focus and the screen names no focused element
		Container creativeSearch = container(Container.class);
		EditBox search = creativeSearch.add(field());
		search.setFocused(true);
		client.screen = creativeSearch;
		requireTyped(keyboard, "typed into the creative search");
		search.setVisible(false);
		require(keyboard.types(LETTER), "the creative search holds an ability key back in another tab");

		WithBook inventory = container(WithBook.class);
		inventory.book = new Book();
		client.screen = inventory;
		require(keyboard.types(LETTER), "a recipe book never opened holds an ability key back");
		inventory.book.search = field();
		inventory.book.open = true;
		require(keyboard.types(LETTER), "an open recipe book holds an ability key back although nobody types");
		inventory.book.search.setFocused(true);
		requireTyped(keyboard, "typed into the recipe book's search");
		inventory.book.open = false;
		require(keyboard.types(LETTER), "a closed recipe book holds an ability key back");

		Container letters = container(Container.class);
		Font font = allocate(Font.class);
		set(Font.class, font, "splitter", new StringSplitter((character, style) -> 6.0F));
		MultiLineEditBox lines = letters.add(new MultiLineEditBox(font, 0, 0, 80, 40, Component.empty(), Component.empty()));
		client.screen = letters;
		require(keyboard.types(LETTER), "a field of several lines holds an ability key back although nobody types");
		lines.setFocused(true);
		letters.setFocused(lines);
		requireTyped(keyboard, "typed into a field of several lines");
		client.screen = null;
		require(keyboard.types(LETTER), "an ability key does nothing without a screen");
	}

	private static void requireTyped(Keyboard keyboard, String where) throws Exception {
		require(!keyboard.types(LETTER), "a letter " + where + " presses an ability key");
		require(keyboard.abilities.releases == 1, "the release of an ability key is lost while text is " + where);
	}

	// a search field beside the container: the screen knows nothing of it, the mod takes its keys itself
	private static void verifyFieldsOverContainers(Client client, Keyboard keyboard) throws Exception {
		Container chest = container(Container.class);
		client.screen = chest;
		for (EventPriority priority : List.of(EventPriority.HIGH, EventPriority.NORMAL, EventPriority.LOW)) {
			keyboard.fieldPriority = priority;
			requireTyped(keyboard, "typed into another mod's field that cancels the press at " + priority);
		}
		keyboard.fieldPriority = null;
		require(keyboard.types(LETTER), "an ability key does nothing after another mod's field let go of the focus");

		keyboard.endsEarly = true;
		requireTyped(keyboard, "typed into another mod's field that ends the press before the screen hears of it");
		keyboard.press(LETTER, 0);
		keyboard.endsEarly = false;
		keyboard.repeat(LETTER);
		require(keyboard.abilities.presses == 0, "a letter typed into another mod's field presses an ability key as it repeats");
		keyboard.press(GLFW.GLFW_KEY_P, 0);
		require(keyboard.abilities.presses == 1 && keyboard.abilities.last == GLFW.GLFW_KEY_P,
				"a letter typed into another mod's field presses its ability key with the next press");
		client.screen = null;
	}

	// a field in a mod container's own code: nobody outside can ask it, only what the screen takes shows it
	private static void verifyFieldsOfTheContainersOwn(Client client, Keyboard keyboard) throws Exception {
		OwnText screen = container(OwnText.class);
		client.screen = screen;
		require(keyboard.types(LETTER), "an ability key does nothing over a container with text of its own");
		require(screen.presses == 1, "a container with text of its own is not asked before an ability key acts");
		screen.takesCharacter = true;
		requireTyped(keyboard, "typed into the container's own field, which lets the press pass");
		require(!keyboard.types(GLFW.GLFW_KEY_WORLD_2), "a letter of another keyboard typed into the container's own field presses an ability key");
		require(!keyboard.types(GLFW.GLFW_KEY_Q, GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_ALT),
				"an AltGr letter typed into the container's own field presses an ability key");
		for (int key = GLFW.GLFW_KEY_KP_0; key <= GLFW.GLFW_KEY_KP_EQUAL; key++) {
			require(key == GLFW.GLFW_KEY_KP_ENTER || !keyboard.types(key),
					InputConstants.getKey(key, 0) + " typed into the container's own field presses an ability key");
		}
		screen.takesPress = true;
		requireTyped(keyboard, "typed into the container's own field, which takes the press");
		screen.takesCharacter = false;
		require(!keyboard.types(LETTER), "a key the container used itself presses an ability key with its character");
		require(!keyboard.presses(LETTER, GLFW.GLFW_MOD_CONTROL), "Ctrl+A in the container's own field presses an ability key");
		screen.takesPress = false;
		require(keyboard.presses(LETTER, GLFW.GLFW_MOD_CONTROL), "a key without a character waits for one");
		require(keyboard.presses(GLFW.GLFW_KEY_F6, 0), "a key that types nothing waits for a character");
		require(keyboard.presses(GLFW.GLFW_KEY_KP_ENTER, 0), "the keypad's Enter, which types nothing, waits for a character");
		require(keyboard.types(GLFW.GLFW_KEY_KP_5), "a digit of the keypad that nobody took as text presses no ability key");
		require(keyboard.presses(GLFW.GLFW_KEY_KP_5, GLFW.GLFW_MOD_CONTROL), "Ctrl with a digit of the keypad, which types nothing, waits for a character");
		keyboard.fieldPriority = EventPriority.NORMAL;
		requireTyped(keyboard, "typed into another mod's field over a container with text of its own");
		keyboard.fieldPriority = null;

		Container wrapped = container(Container.class);
		OwnField part = wrapped.add(new OwnField());
		client.screen = wrapped;
		part.typing = true;
		require(keyboard.types(LETTER), "a part of a container that is not in focus holds an ability key back");
		require(keyboard.presses(GLFW.GLFW_KEY_KP_5, 0), "a digit of the keypad waits for a character where nobody can take it as text");
		wrapped.setFocused(part);
		requireTyped(keyboard, "typed into a mod's own part of the container");
		part.typing = false;
		require(keyboard.types(LETTER), "a mod's own part of the container holds an ability key back although nobody types");
		client.screen = null;
	}

	private static void verifyVariationKey(Client client, Keyboard keyboard) throws Exception {
		Handler handler = keyboard.abilities;
		useVariationKey(handler, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_CONTROL);
		try {
			OverGame screen = new OverGame();
			screen.setFocused(screen.field);
			client.screen = screen;
			keyboard.press(GLFW.GLFW_KEY_LEFT_CONTROL, 0);
			require(!handler.isVariationKeyHeld(), "Ctrl pressed for the text (Ctrl+A) is the Variation key");
			screen.setFocused(null);
			require(handler.isVariationKeyHeld(), "Ctrl still down after the field let go of the focus is no Variation key");
			WithField chat = new WithField();
			chat.setFocused(chat.field);
			client.screen = chat;
			require(!handler.isVariationKeyHeld(), "Ctrl still down as the chat opens is the Variation key");
			require(handler.getShownModifiers().equals(VariationKey.HeldModifiers.NONE), "the skill bar shows its Variation row in the chat");
			keyboard.release(GLFW.GLFW_KEY_LEFT_CONTROL);
			for (Screen texts : List.of(chat, new Sign())) {
				client.screen = texts;
				keyboard.press(GLFW.GLFW_KEY_LEFT_CONTROL, 0);
				require(!handler.isVariationKeyHeld(), "Ctrl pressed for the text of a " + texts.getClass().getSimpleName()
						+ " (Ctrl+A) is the Variation key");
				client.screen = null;
				require(handler.isVariationKeyHeld(), "Ctrl still down after the screen closed is no Variation key");
				require(handler.getShownModifiers().variationHeld(), "the skill bar shows no Variation row once the screen is closed");
				keyboard.release(GLFW.GLFW_KEY_LEFT_CONTROL);
				require(!handler.isVariationKeyHeld(), "the Variation key stays held after its release");
			}

			Container anvil = container(Container.class);
			EditBox name = anvil.add(field());
			client.screen = anvil;
			keyboard.press(GLFW.GLFW_KEY_LEFT_CONTROL, 0);
			require(handler.isVariationKeyHeld() && handler.getShownModifiers().variationHeld(), "the Variation key does nothing over a container");
			anvil.setFocused(name);
			require(!handler.isVariationKeyHeld(), "Ctrl held for the text of a container's field is the Variation key");
			anvil.setFocused(null);
			keyboard.release(GLFW.GLFW_KEY_LEFT_CONTROL);
			keyboard.fieldPriority = EventPriority.NORMAL;
			keyboard.press(GLFW.GLFW_KEY_LEFT_CONTROL, 0);
			require(!handler.isVariationKeyHeld(), "Ctrl pressed for the text of another mod's field is the Variation key");
			keyboard.release(GLFW.GLFW_KEY_LEFT_CONTROL);
			keyboard.fieldPriority = null;
		}
		finally {
			VariationKey.useMapping(null);
			client.screen = null;
		}
	}

	private static void useVariationKey(Handler handler, InputConstants.Type type, int key) {
		handler.vanillaKeybinds.variationKey = new VanillaKeybinds.SingleKeyMapping("test.variation", KeyConflictContext.IN_GAME,
				type, key, "test");
		VariationKey.useMapping(handler.vanillaKeybinds.variationKey);
	}

	// held since another mod's field had their press for itself: that the screen closes is the first the game hears of them
	private static void verifyKeysHeldAtTheClose(Client client, Keyboard keyboard) throws Exception {
		Handler handler = keyboard.abilities;
		client.connection.sent = new ArrayList<>();
		try {
			useVariationKey(handler, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_V);
			for (KeyModifier modifier : KeyModifier.MODIFIER_VALUES) {
				for (InputConstants.Key key : modifier.codes()) {
					holdForAnotherField(client, keyboard, key.getValue());
					require(handler.getHeldModifiers().physical() == KeyModifier.NONE, key + " held for another mod's field is a modifier");
					close(client);
					require(handler.getHeldModifiers().physical() == modifier, key + " still held after the screen closed is no modifier");
					letGo(keyboard, key.getValue());
					require(handler.getHeldModifiers().physical() == KeyModifier.NONE, key + " stays a modifier after its release");
				}
			}
			holdForAnotherField(client, keyboard, GLFW.GLFW_KEY_V);
			require(!handler.isVariationKeyHeld() && client.connection.sent.isEmpty(), "a V typed into another mod's field is the Variation key");
			close(client);
			require(handler.isVariationKeyHeld(), "the Variation key still held after the screen closed does nothing");
			require(client.connection.sent.equals(List.of(new StandManualInput.VariationKeyPacket(true))),
					"the server does not hear of the Variation key still held after the screen closed: " + client.connection.sent);
			letGo(keyboard, GLFW.GLFW_KEY_V);
			require(!handler.isVariationKeyHeld(), "the Variation key stays held after its release");
			holdForAnotherField(client, keyboard, GLFW.GLFW_KEY_V, GLFW.GLFW_KEY_LEFT_SHIFT);
			letGo(keyboard, GLFW.GLFW_KEY_V);
			letGo(keyboard, GLFW.GLFW_KEY_LEFT_SHIFT);
			close(client);
			require(handler.getHeldModifiers().equals(new VariationKey.HeldModifiers(KeyModifier.NONE, false, false)),
					"keys let go before the screen closed are held after it: " + handler.getHeldModifiers());

			useVariationKey(handler, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_CONTROL);
			holdForAnotherField(client, keyboard, GLFW.GLFW_KEY_LEFT_SHIFT, GLFW.GLFW_KEY_LEFT_CONTROL);
			close(client);
			VariationKey.HeldModifiers both = handler.getHeldModifiers();
			require(both.physical() == KeyModifier.SHIFT && both.variationHeld(), "Shift and the Variation key still held after the screen closed: " + both);
			letGo(keyboard, GLFW.GLFW_KEY_LEFT_SHIFT);
			letGo(keyboard, GLFW.GLFW_KEY_LEFT_CONTROL);

			useVariationKey(handler, InputConstants.Type.MOUSE, 4);
			BUTTONS_DOWN.add(4);
			client.screen = container(Container.class);
			close(client);
			require(handler.isVariationKeyHeld(), "a mouse button that is the Variation key, still held after the screen closed, does nothing");
			BUTTONS_DOWN.clear();
			client.screen = container(Container.class);
			close(client);
			require(!handler.isVariationKeyHeld(), "a mouse button that is the Variation key stays held after its release");

			// GLFW knows nothing of the first and logs an error for the second (stateOf)
			useVariationKey(handler, InputConstants.Type.SCANCODE, 300);
			client.screen = container(Container.class);
			close(client);
			require(!handler.isVariationKeyHeld(), "a Variation key nobody can ask about counts as held after a screen closed");
			useVariationKey(handler, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN);
			client.screen = container(Container.class);
			close(client);
			require(!handler.isVariationKeyHeld(), "a Variation key set to no key counts as held after a screen closed");
		}
		finally {
			client.connection.sent = null;
			VariationKey.useMapping(null);
			client.screen = null;
		}
	}

	private static void verifyDebugCombinations(Client client, Keyboard keyboard) throws Exception {
		Handler handler = keyboard.abilities;
		DebugRenderer chunkBorders = allocate(DebugRenderer.class);
		DebugScreenOverlay debugScreen = allocate(DebugScreenOverlay.class);
		set(DebugScreenOverlay.class, debugScreen, "minecraft", client);
		Gui gui = allocate(Gui.class);
		set(Gui.class, gui, "debugOverlay", debugScreen);
		set(Gui.class, gui, "chat", allocate(Chat.class));
		set(Minecraft.class, client, "gui", gui);
		set(Minecraft.class, client, "debugRenderer", chunkBorders);
		Keybinds keybinds = (Keybinds) handler.vanillaKeybinds;
		client.screen = null;

		keyboard.press(LETTER, 0);
		KEYS_DOWN.add(GLFW.GLFW_KEY_F3);
		keyboard.press(GLFW.GLFW_KEY_F3, 0);
		require(handler.presses == 1, "F3 itself is no ability key");
		keyboard.release(LETTER);
		require(handler.releases == 1, "an ability key held since before F3 is not let go");
		handler.takes = false;
		keyboard.press(GLFW.GLFW_KEY_G, 0);
		keyboard.release(GLFW.GLFW_KEY_G);
		handler.takes = true;
		require(!chunkBorders.switchRenderChunkborder(), "F3+G shows no chunk borders");
		require(keybinds.barTurns == 0, "F3+G turns to the bar of the other power");
		for (int key : "ABCDGHILNPQST123".chars().toArray()) {
			handler.presses = 0;
			require(!ModClientEventHooks.onKeyboardInputPre(key, 0, InputConstants.PRESS, 0) && handler.presses == 0,
					"F3+" + (char) key + " presses an ability key");
		}
		keyboard.press(GLFW.GLFW_KEY_LEFT_SHIFT, 0);
		require(handler.getHeldModifiers().physical() == KeyModifier.SHIFT, "Shift pressed with F3 is no modifier");
		keyboard.release(GLFW.GLFW_KEY_LEFT_SHIFT);
		client.screen = container(Container.class);
		require(keyboard.types(LETTER), "F3 holds an ability key back over a container, where the game has no combination");
		client.screen = null;
		letGo(keyboard, GLFW.GLFW_KEY_F3);
		require(!debugScreen.showDebugScreen(), "the debug screen opens after F3+G");

		require(keyboard.presses(LETTER, 0), "an ability key does nothing after F3 was let go");
		keyboard.press(GLFW.GLFW_KEY_G, 0);
		require(keybinds.barTurns == 1, "G alone does not turn to the bar of the other power");
		keyboard.repeat(GLFW.GLFW_KEY_G);
		keyboard.repeat(GLFW.GLFW_KEY_G);
		require(keybinds.barTurns == 1 && !keybinds.playerPowerHUD.consumeClick(), "G held down turns the bars on and on");
		keyboard.release(GLFW.GLFW_KEY_G);
		require(keybinds.barTurns == 1, "letting go of G turns the bar a second time");
		keyboard.press(GLFW.GLFW_KEY_G, 0);
		require(keybinds.barTurns == 2, "G pressed again does nothing");
		keyboard.release(GLFW.GLFW_KEY_G);
	}

	private static void holdForAnotherField(Client client, Keyboard keyboard, int... keys) throws Exception {
		client.screen = container(Container.class);
		keyboard.fieldPriority = EventPriority.NORMAL;
		for (int key : keys) {
			KEYS_DOWN.add(key);
			keyboard.press(key, 0);
		}
		keyboard.fieldPriority = null;
	}

	private static void letGo(Keyboard keyboard, int key) {
		KEYS_DOWN.remove(key);
		keyboard.release(key);
	}

	private static void verifyWiring() throws Exception {
		String screens = "rotp/core/client/ui/ScreenLetsUseWASD";
		String client = "client.screen.MinecraftMixin";
		String keys = "client.screen.KeyMappingMixin";
		requireHook("client.controls.KeyboardHandlerMixin", "jojo_ripples$onKeyPressPre", INJECT, KeyboardHandler.class, "keyPress",
				"rotp/core/event/client/ModClientEventHooks", "onKeyboardInputPre");
		requireHook(client, "jojo_ripples$handleKeybinds", INJECT, Minecraft.class, "tick", screens, "canUseWhenOpen");
		requireHook(client, "jojo_ripples$rememberClosedScreen", INJECT, Minecraft.class, "setScreen",
				"com/llamalad7/mixinextras/sugar/ref/LocalRef", "set");
		requireHook(client, "jojo_ripples$keepTogglesAsScreenCloses", WRAP_OPERATION, Minecraft.class, "setScreen", screens, "grabMouseAfter");
		requireHook(keys, "jojo_ripples$cancelKeyReleaseOnOpen", INJECT, KeyMapping.class, "releaseAll", screens, "canUseWhenOpen");
		requireHook(keys, "jojo_ripples$spoofConflictContext", INJECT, KeyMapping.class, "getKeyConflictContext", screens, "canUseWhenOpen");
		requireHook(keys, "jojo_ripples$spoofConflictContext", INJECT, KeyMapping.class, "getKeyConflictContext", screens, "keyContext");
		require(calls("net/minecraft/client/MouseHandler", "grabMouse", "net/minecraft/client/KeyMapping", "setAll"),
				"the game no longer presses the keys still down as a screen closes");
		EventBusSubscriber subscribed = ScreenLetsUseWASD.class.getAnnotation(EventBusSubscriber.class);
		require(subscribed != null && subscribed.modid().equals(JojoMod.MOD_ID) && List.of(subscribed.value()).contains(Dist.CLIENT),
				"no event of a client reaches the handlers of the screens that let the game take its keys");
		String input = "rotp/core/client/input/InputHandler";
		require(calls(input, "init", "net/neoforged/bus/api/IEventBus", "register"), "no event of a client reaches the ability keys");
		require(calls(input, "handleKeyBindingsPost", input, "syncVariationKey"),
				"the server does not hear that a text field took or let go of the Variation key");
		BusBuilder.builder().build().register(new InputHandler()); // throws at a listener the bus cannot take
		require(loadedOnAClient("client.screen.RecipeBookSearchAccessor")
				&& RecipeBookComponent.class.getDeclaredField("searchBox").getType() == EditBox.class,
				"the recipe book's search is out of reach");
	}

	/** Whether the game runs this method of a mixin where it should, and the method asks what it is there to ask. */
	private static void requireHook(String mixin, String method, String injector, Class<?> game, String into, String asked, String question)
			throws Exception {
		String hook = mixin + "." + method;
		String owner = "rotp/core/mixin/" + mixin.replace('.', '/');
		require(loadedOnAClient(mixin), "a client does not load " + mixin);
		ClassNode node = read(owner);
		AnnotationNode mixed = annotation(node.visibleAnnotations, node.invisibleAnnotations, "Lorg/spongepowered/asm/mixin/Mixin;");
		require(mixed != null && value(mixed, "value") instanceof List<?> classes && classes.contains(Type.getType(game)),
				mixin + " does not go into " + game.getSimpleName());
		MethodNode handler = method(node, method);
		AnnotationNode injection = handler == null ? null : annotation(handler.visibleAnnotations, handler.invisibleAnnotations, injector);
		MethodNode target = method(read(Type.getInternalName(game)), into);
		require(injection != null && value(injection, "method") instanceof List<?> targets && targets.contains(into) && target != null,
				hook + " does not go into " + game.getSimpleName() + "." + into);
		List<AnnotationNode> places = new ArrayList<>();
		collectPlaces(injection.values, places);
		require(!places.isEmpty() && places.stream().allMatch(place -> isIn(target, place)), hook + " finds no place in " + into);
		String callback = "org/spongepowered/asm/mixin/injection/callback/CallbackInfo";
		require(Boolean.TRUE.equals(value(injection, "cancellable"))
				|| !calls(owner, method, callback, "cancel") && !calls(owner, method, callback + "Returnable", "setReturnValue"),
				hook + " may not end " + into);
		require(calls(owner, method, asked, question), hook + " does not ask " + question);
	}

	private static boolean loadedOnAClient(String mixin) throws Exception {
		try (InputStream config = ScreenTypingSmokeTest.class.getResourceAsStream("/jojo_ripples.mixins.json")) {
			JsonArray client = JsonParser.parseReader(new InputStreamReader(config, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("client");
			return client.contains(new JsonPrimitive(mixin));
		}
	}

	private static AnnotationNode annotation(List<AnnotationNode> visible, List<AnnotationNode> invisible, String type) {
		return Stream.of(visible, invisible).filter(Objects::nonNull).flatMap(List::stream).filter(annotation -> annotation.desc.equals(type))
				.findFirst().orElse(null);
	}

	private static Object value(AnnotationNode annotation, String name) {
		for (int i = 0; annotation.values != null && i < annotation.values.size(); i += 2) {
			if (annotation.values.get(i).equals(name)) {
				return annotation.values.get(i + 1);
			}
		}
		return null;
	}

	private static void collectPlaces(Object value, List<AnnotationNode> places) {
		if (value instanceof List<?> list) {
			list.forEach(part -> collectPlaces(part, places));
		}
		else if (value instanceof AnnotationNode annotation) {
			if (annotation.desc.equals("Lorg/spongepowered/asm/mixin/injection/At;")) {
				places.add(annotation);
			}
			collectPlaces(annotation.values, places);
		}
	}

	private static boolean isIn(MethodNode method, AnnotationNode place) {
		Object target = value(place, "target");
		if (target == null) {
			return "HEAD".equals(value(place, "value"));
		}
		for (AbstractInsnNode instruction : method.instructions) {
			if (instruction instanceof MethodInsnNode call && target.equals("L" + call.owner + ";" + call.name + call.desc)
					|| instruction instanceof FieldInsnNode field
							&& (target.equals(field.name) || target.equals("L" + field.owner + ";" + field.name + ":" + field.desc))) {
				return true;
			}
		}
		return false;
	}

	private static ClassNode read(String owner) throws Exception {
		ClassNode node = new ClassNode();
		try (InputStream bytes = ScreenTypingSmokeTest.class.getResourceAsStream("/" + owner + ".class")) {
			new ClassReader(bytes).accept(node, 0);
		}
		return node;
	}

	private static MethodNode method(ClassNode owner, String name) {
		return owner.methods.stream().filter(method -> method.name.equals(name)).findFirst().orElse(null);
	}

	private static boolean calls(String owner, String method, String target, String called) throws Exception {
		for (MethodNode candidate : read(owner).methods) {
			if (candidate.name.equals(method)) {
				for (AbstractInsnNode instruction : candidate.instructions) {
					if (instruction instanceof MethodInsnNode call && call.owner.equals(target) && call.name.equals(called)) {
						return true;
					}
				}
			}
		}
		return false;
	}

	/** Defines GLFW with two calls answered here: whether a key and a mouse button is down, where every question about a held one ends. */
	private static void answerForGlfw() throws Exception {
		ClassNode glfw = read("org/lwjgl/glfw/GLFW");
		for (MethodNode method : glfw.methods) {
			boolean ofTheMouse = method.name.equals("glfwGetMouseButton");
			if (ofTheMouse || method.name.equals("glfwGetKey")) {
				method.localVariables.clear();
				method.instructions.clear();
				method.instructions.add(new VarInsnNode(Opcodes.ILOAD, 2));
				method.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, Type.getInternalName(ScreenTypingSmokeTest.class),
						ofTheMouse ? "stateOfButton" : "stateOf", "(I)I"));
				method.instructions.add(new InsnNode(Opcodes.IRETURN));
			}
		}
		ClassWriter bytes = new ClassWriter(0);
		glfw.accept(bytes);
		MethodHandles.privateLookupIn(GLFWVidMode.class, MethodHandles.lookup()).defineClass(bytes.toByteArray());
	}

	public static int stateOf(int key) {
		if (key == GLFW.GLFW_KEY_UNKNOWN) {
			throw new AssertionError("GLFW is asked about no key at all, which it reports as an error");
		}
		return KEYS_DOWN.contains(key) ? GLFW.GLFW_PRESS : GLFW.GLFW_RELEASE;
	}

	public static int stateOfButton(int button) {
		return BUTTONS_DOWN.contains(button) ? GLFW.GLFW_PRESS : GLFW.GLFW_RELEASE;
	}

	private static void key(KeyMapping key, int action) throws Exception {
		post(new InputEvent.Key(key.getKey().getValue(), 0, action, 0));
	}

	private static void tick() throws Exception {
		post(new ClientTickEvent.Pre());
		post(new ClientTickEvent.Post());
	}

	private static void post(Event event) {
		SCREENS.post(event);
	}

	private static EditBox field() {
		return new EditBox(null, 0, 0, 80, 12, Component.empty());
	}

	private static Client client() throws Exception {
		Window window = allocate(Window.class);
		set(Window.class, window, "window", 1L);
		Options options = allocate(Options.class);
		set(Options.class, options, "keyFullscreen", new KeyMapping("test.fullscreen", GLFW.GLFW_KEY_F11, "test"));
		set(Options.class, options, "keyScreenshot", new KeyMapping("test.screenshot", GLFW.GLFW_KEY_F2, "test"));
		for (String unused : List.of("keyUp", "keyDown", "keyLeft", "keyRight", "keyJump", "keyShift", "keySprint")) {
			set(Options.class, options, unused, new KeyMapping("test." + unused, InputConstants.Type.MOUSE, 7, "test"));
		}
		set(Options.class, options, "toggleCrouch", OptionInstance.createBoolean("test.toggle_sneak", false));
		set(Options.class, options, "toggleSprint", OptionInstance.createBoolean("test.toggle_sprint", false));
		Client client = allocate(Client.class);
		client.connection = allocate(Connection.class);
		set(Minecraft.class, client, "options", options);
		set(Minecraft.class, client, "window", window);
		set(Minecraft.class, null, "instance", client);
		return client;
	}

	/** Allocated, since a container screen's constructor asks the game's registries. */
	private static <T extends Container> T container(Class<T> type) throws ReflectiveOperationException {
		T screen = allocate(type);
		set(Screen.class, screen, "children", new ArrayList<>());
		return screen;
	}

	private static <T> T allocate(Class<T> type) throws ReflectiveOperationException {
		Class<?> unsafe = Class.forName("sun.misc.Unsafe");
		Field instance = unsafe.getDeclaredField("theUnsafe");
		instance.setAccessible(true);
		return type.cast(unsafe.getMethod("allocateInstance", Class.class).invoke(instance.get(null), type));
	}

	private static void set(Class<?> type, Object target, String name, Object value) throws ReflectiveOperationException {
		Field field = type.getDeclaredField(name);
		field.setAccessible(true);
		field.set(target, value);
	}

	private static void require(boolean condition, String message) {
		checks++;
		if (!condition) {
			throw new AssertionError(message);
		}
	}

	/** Never constructed, only allocated. */
	private static final class Client extends Minecraft {
		private Connection connection;

		private Client() {
			super(null);
		}

		@Override
		public ClientPacketListener getConnection() {
			return connection;
		}
	}

	/** Never constructed, only allocated. To a server that hears nothing until a test wants to know what it is sent. */
	private static final class Connection extends ClientPacketListener {
		private List<CustomPacketPayload> sent;

		private Connection() {
			super(null, null, null);
		}

		@Override
		public boolean hasChannel(ResourceLocation payloadId) {
			return sent != null;
		}

		@Override
		public void send(CustomPacketPayload payload) {
			sent.add(payload);
		}
	}

	/** Never constructed, only allocated. Which bar comes next, the powers of a player say: here is none, and the turns are counted. */
	private static final class Keybinds extends VanillaKeybinds {
		private int barTurns;

		@Override
		public void cyclePlayerPowerHud() {
			barTurns++;
		}
	}

	/** Never constructed, only allocated. The game says there what a debug combination did. */
	private static final class Chat extends ChatComponent {
		private Chat() {
			super(null);
		}

		@Override
		public void addMessage(Component message) {}
	}

	/** The game's own toggle key; its context answers as KeyMappingMixin has every in-game key answer. */
	private static final class ToggleKey extends ToggleKeyMapping {
		private final Client client;

		private ToggleKey(Client client, String name, int key, OptionInstance<Boolean> toggle) {
			super(name, key, "test", toggle::get);
			this.client = client;
		}

		@Override
		public IKeyConflictContext getKeyConflictContext() {
			return ScreenLetsUseWASD.canUseWhenOpen(client.screen) ? ScreenLetsUseWASD.keyContext(this) : KeyConflictContext.IN_GAME;
		}
	}

	private static final class Handler extends InputHandler {
		private boolean takes = true;
		private int presses;
		private int releases;
		private int last;

		@Override
		public boolean input(ClientKey key, int inputType, int modifiers) {
			if (inputType == InputConstants.PRESS) {
				presses++;
				last = key.getVanillaKey().getValue();
			}
			else if (inputType == InputConstants.RELEASE) {
				releases++;
			}
			return takes && inputType == InputConstants.PRESS;
		}
	}

	/**
	 * The game's own way of a key: the callback of the key, with this mod's hook in front of it, then the callback of its
	 * character. Another mod's field stands in it as its mod would: a listener that cancels the press, or a mixin that
	 * ends the callback.
	 */
	private static final class Keyboard {
		private final KeyboardHandler game;
		private final Method charTyped;
		private final Handler abilities;
		private EventPriority fieldPriority;
		private boolean endsEarly;

		private Keyboard(Client client, Handler abilities) throws Exception {
			game = new KeyboardHandler(client);
			charTyped = KeyboardHandler.class.getDeclaredMethod("charTyped", long.class, int.class, int.class);
			charTyped.setAccessible(true);
			this.abilities = abilities;
			for (Method listener : InputHandler.class.getDeclaredMethods()) {
				SubscribeEvent subscribed = listener.getAnnotation(SubscribeEvent.class);
				Class<?> event = subscribed != null ? listener.getParameterTypes()[0] : Object.class;
				if (event == PreKeyInputEvent.class || ScreenEvent.KeyPressed.class.isAssignableFrom(event)
						|| ScreenEvent.CharacterTyped.class.isAssignableFrom(event) || event == ScreenEvent.Closing.class) {
					listen(subscribed, event.asSubclass(Event.class), listener);
				}
			}
			for (EventPriority priority : EventPriority.values()) {
				NeoForge.EVENT_BUS.addListener(priority, false, ScreenEvent.KeyPressed.Pre.class, event -> {
					if (priority == fieldPriority) {
						event.setCanceled(true);
					}
				});
			}
			NeoForge.EVENT_BUS.start();
		}

		private <E extends Event> void listen(SubscribeEvent subscribed, Class<E> event, Method listener) {
			NeoForge.EVENT_BUS.addListener(subscribed.priority(), subscribed.receiveCanceled(), event, posted -> {
				try {
					listener.invoke(abilities, posted);
				}
				catch (ReflectiveOperationException error) {
					throw new AssertionError(error);
				}
			});
		}

		private boolean types(int key) throws Exception {
			return types(key, 0);
		}

		/** Whether a letter typed there presses its ability key, once. */
		private boolean types(int key, int modifiers) throws Exception {
			press(key, modifiers);
			if (!endsEarly) {
				charTyped.invoke(game, 1L, (int) 'i', modifiers);
			}
			return let(key);
		}

		/** The same for a key that comes without a character. */
		private boolean presses(int key, int modifiers) throws Exception {
			press(key, modifiers);
			return let(key);
		}

		private boolean let(int key) {
			release(key);
			require(abilities.presses <= 1, "one press of a key presses its ability key twice");
			return abilities.presses == 1;
		}

		private void press(int key, int modifiers) {
			abilities.presses = 0;
			abilities.releases = 0;
			call(key, InputConstants.PRESS, modifiers);
		}

		private void repeat(int key) {
			call(key, InputConstants.REPEAT, 0);
		}

		private void release(int key) {
			call(key, InputConstants.RELEASE, 0);
		}

		private void call(int key, int action, int modifiers) {
			if (!ModClientEventHooks.onKeyboardInputPre(key, 0, action, modifiers) && !(endsEarly && action != InputConstants.RELEASE)) {
				game.keyPress(1L, key, 0, action, modifiers);
			}
		}
	}

	private static class WithField extends Screen {
		protected final EditBox field = field();

		private WithField() {
			super(Component.empty());
			addWidget(field);
		}
	}

	private static final class OverGame extends WithField implements ScreenLetsUseWASD {}

	/** Types with no field anybody could ask, as a sign and a book do. */
	private static final class Sign extends Screen {
		private Sign() {
			super(Component.empty());
		}
	}

	private static final class WheelLike extends Screen implements ScreenLetsUseWASD {
		private WheelLike() {
			super(Component.empty());
		}
	}

	private static final class Panel extends AbstractContainerEventHandler {
		private final EditBox field = field();

		@Override
		public List<? extends GuiEventListener> children() {
			return List.of(field);
		}
	}

	private static class Container extends AbstractContainerScreen<AbstractContainerMenu> {
		protected int presses;
		protected boolean takesPress;

		private Container() {
			super(null, null, null);
		}

		private <T extends GuiEventListener> T add(T part) {
			@SuppressWarnings("unchecked")
			List<GuiEventListener> children = (List<GuiEventListener>) children();
			children.add(part);
			return part;
		}

		@Override
		public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
			presses++;
			return takesPress;
		}

		@Override
		protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {}
	}

	private static final class OwnText extends Container {
		private boolean takesCharacter;

		@Override
		public boolean charTyped(char character, int modifiers) {
			return takesCharacter;
		}
	}

	private static final class OwnField implements GuiEventListener {
		private boolean typing;
		private boolean focused;

		@Override
		public boolean charTyped(char character, int modifiers) {
			return focused && typing;
		}

		@Override
		public void setFocused(boolean focused) {
			this.focused = focused;
		}

		@Override
		public boolean isFocused() {
			return focused;
		}
	}

	private static final class WithBook extends Container implements RecipeUpdateListener {
		private Book book;

		@Override
		public void recipesUpdated() {}

		@Override
		public RecipeBookComponent getRecipeBookComponent() {
			return book;
		}
	}

	private static final class Book extends RecipeBookComponent implements RecipeBookSearchAccessor {
		private EditBox search;
		private boolean open;

		@Override
		public boolean isVisible() {
			return open;
		}

		@Override
		public EditBox jojo_ripples$searchBox() {
			return search;
		}
	}
}
