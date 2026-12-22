package rotp.core.client.ui;

import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.lwjgl.glfw.GLFW;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;

import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.events.AbstractContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.recipebook.RecipeBookComponent;
import net.minecraft.client.gui.screens.recipebook.RecipeUpdateListener;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.neoforged.bus.api.BusBuilder;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.common.NeoForge;
import rotp.core.client.input.InputHandler;
import rotp.core.client.input.VanillaKeybinds;
import rotp.core.client.input.controlscheme.ClientKey;
import rotp.core.client.input.controlscheme.VariationKey;
import rotp.core.event.client.ModClientEventHooks;
import rotp.core.event.client.PreKeyInputEvent;
import rotp.core.mixin.client.screen.RecipeBookSearchAccessor;

/**
 * A letter typed into a text field is no game key: neither in a screen that lets the game take its keys (Choose Lifeform
 * and its search), nor for the abilities a container screen lets through (the anvil, the creative search, the recipe
 * book, and any field another mod draws over a container or puts into a container of its own). Key events go to the real
 * handlers and key mappings, over a container through the game's own keyboard handler and event bus; the client behind
 * them is empty, and GLFW, never started, says that no key is down.
 */
public final class ScreenTypingSmokeTest {
	private static final int LETTER = GLFW.GLFW_KEY_I;
	private static int checks;

	private ScreenTypingSmokeTest() {}

	public static void main(String[] args) throws Exception {
		Client client = client();
		verifyGameKeys(client);
		verifyHeldKeys(client);
		Handler handler = new Handler();
		handler.vanillaKeybinds = allocate(VanillaKeybinds.class);
		handler.vanillaKeybinds.playerPowerHUD = new KeyMapping("test.power_hud", KeyConflictContext.IN_GAME,
				InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_G, "test");
		Keyboard keyboard = new Keyboard(client, handler);
		verifyFieldsOverContainers(client, keyboard);
		verifyAbilityKeys(client, keyboard);
		verifyFieldsOfTheContainersOwn(client, keyboard);
		verifyVariationKey(client, keyboard);
		verifyWiring();
		System.out.println("Screen typing smoke test passed (" + checks + " checks: the game's keys, keys held as a field "
				+ "takes the focus, ability keys, other mods' fields, the Variation key, wiring).");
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
		client.screen = null;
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
		screen.takesPress = true;
		requireTyped(keyboard, "typed into the container's own field, which takes the press");
		screen.takesCharacter = false;
		require(!keyboard.types(LETTER), "a key the container used itself presses an ability key with its character");
		require(!keyboard.presses(LETTER, GLFW.GLFW_MOD_CONTROL), "Ctrl+A in the container's own field presses an ability key");
		screen.takesPress = false;
		require(keyboard.presses(LETTER, GLFW.GLFW_MOD_CONTROL), "a key without a character waits for one");
		require(keyboard.presses(GLFW.GLFW_KEY_F6, 0), "a key that types nothing waits for a character");
		keyboard.fieldPriority = EventPriority.NORMAL;
		requireTyped(keyboard, "typed into another mod's field over a container with text of its own");
		keyboard.fieldPriority = null;

		Container wrapped = container(Container.class);
		OwnField part = wrapped.add(new OwnField());
		client.screen = wrapped;
		part.typing = true;
		require(keyboard.types(LETTER), "a part of a container that is not in focus holds an ability key back");
		wrapped.setFocused(part);
		requireTyped(keyboard, "typed into a mod's own part of the container");
		part.typing = false;
		require(keyboard.types(LETTER), "a mod's own part of the container holds an ability key back although nobody types");
		client.screen = null;
	}

	private static void verifyVariationKey(Client client, Keyboard keyboard) throws Exception {
		Handler handler = keyboard.abilities;
		VariationKey.useMapping(new VanillaKeybinds.SingleKeyMapping("test.variation", KeyConflictContext.IN_GAME,
				InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_CONTROL, "test"));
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
			require(handler.isVariationKeyHeld(), "the Variation key changed in an ordinary screen");
			keyboard.release(GLFW.GLFW_KEY_LEFT_CONTROL);
			require(!handler.isVariationKeyHeld(), "the Variation key stays held after its release");

			client.screen = container(Container.class);
			keyboard.press(GLFW.GLFW_KEY_LEFT_CONTROL, 0);
			require(handler.isVariationKeyHeld(), "the Variation key does nothing over a container");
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

	private static void verifyWiring() throws Exception {
		String screens = "rotp/core/client/ui/ScreenLetsUseWASD";
		String mixins = "rotp/core/mixin/client/screen/";
		require(calls(mixins + "MinecraftMixin", "jojo_ripples$handleKeybinds", screens, "canUseWhenOpen")
				&& calls(mixins + "KeyMappingMixin", "jojo_ripples$cancelKeyReleaseOnOpen", screens, "canUseWhenOpen")
				&& calls(mixins + "KeyMappingMixin", "jojo_ripples$spoofConflictContext", screens, "canUseWhenOpen"),
				"the client's own key handling does not ask the rule");
		String input = "rotp/core/client/input/InputHandler";
		require(calls(input, "handleKeyBindingsPost", input, "syncVariationKey"),
				"the server does not hear that a text field took or let go of the Variation key");
		BusBuilder.builder().build().register(new InputHandler()); // throws at a listener the bus cannot take
		try (InputStream config = ScreenTypingSmokeTest.class.getResourceAsStream("/jojo_ripples.mixins.json")) {
			require(new String(config.readAllBytes(), StandardCharsets.UTF_8).contains("\"client.screen.RecipeBookSearchAccessor\"")
					&& RecipeBookComponent.class.getDeclaredField("searchBox").getType() == EditBox.class,
					"the recipe book's search is out of reach");
		}
	}

	private static boolean calls(String owner, String method, String target, String called) throws Exception {
		ClassNode node = new ClassNode();
		try (InputStream bytes = ScreenTypingSmokeTest.class.getResourceAsStream("/" + owner + ".class")) {
			new ClassReader(bytes).accept(node, 0);
		}
		for (MethodNode candidate : node.methods) {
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

	private static void key(KeyMapping key, int action) throws Exception {
		post(new InputEvent.Key(key.getKey().getValue(), 0, action, 0));
	}

	private static void tick() throws Exception {
		post(new ClientTickEvent.Pre());
		post(new ClientTickEvent.Post());
	}

	private static void post(Event event) throws Exception {
		for (Method handler : ScreenLetsUseWASD.class.getDeclaredMethods()) {
			if (handler.isAnnotationPresent(SubscribeEvent.class) && handler.getParameterTypes()[0] == event.getClass()) {
				handler.invoke(null, event);
			}
		}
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
		private ClientPacketListener connection;

		private Client() {
			super(null);
		}

		@Override
		public ClientPacketListener getConnection() {
			return connection;
		}
	}

	/** Never constructed, only allocated. */
	private static final class Connection extends ClientPacketListener {
		private Connection() {
			super(null, null, null);
		}

		@Override
		public boolean hasChannel(ResourceLocation payloadId) {
			return false;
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
						|| ScreenEvent.CharacterTyped.class.isAssignableFrom(event)) {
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
