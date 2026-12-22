package rotp.core.client.ui;

import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.lwjgl.glfw.GLFW;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.AbstractContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.recipebook.RecipeBookComponent;
import net.minecraft.client.gui.screens.recipebook.RecipeUpdateListener;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import rotp.core.client.input.InputHandler;
import rotp.core.client.input.VanillaKeybinds;
import rotp.core.client.input.controlscheme.ClientKey;
import rotp.core.client.input.controlscheme.VariationKey;
import rotp.core.event.client.PreKeyInputEvent;
import rotp.core.mixin.client.screen.RecipeBookSearchAccessor;

/**
 * A letter typed into a text field is no game key: neither in a screen that lets the game take its keys (Choose Lifeform
 * and its search), nor for the abilities a container screen lets through (the anvil, the creative search, the recipe
 * book). Key events go to the real handlers and key mappings; the client behind them is empty, and GLFW, never started,
 * says that no key is down.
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
		verifyAbilityKeys(client, handler);
		verifyVariationKey(client, handler);
		verifyWiring();
		System.out.println("Screen typing smoke test passed (" + checks + " checks: the game's keys, keys held as a field "
				+ "takes the focus, ability keys, the Variation key, wiring).");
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

	private static void verifyAbilityKeys(Client client, Handler handler) {
		WithField anvil = new WithField();
		client.screen = anvil;
		require(handler.takes(LETTER, InputConstants.PRESS), "an ability key does nothing over a container screen");
		anvil.setFocused(anvil.field);
		requireTyped(handler, "typed into the anvil's field");
		InputEvent.MouseButton.Pre click = new InputEvent.MouseButton.Pre(InputConstants.MOUSE_BUTTON_MIDDLE, InputConstants.PRESS, 0);
		handler.asked = false;
		handler.handleMouseInput(click);
		require(handler.asked && click.isCanceled(), "a mouse button does nothing while a field has the focus");
		anvil.field.setEditable(false);
		require(handler.takes(LETTER, InputConstants.PRESS), "the empty anvil's field, which takes no text, holds an ability key back");

		// its field has the focus and the screen names no focused element
		WithField creativeSearch = new WithField();
		creativeSearch.field.setFocused(true);
		client.screen = creativeSearch;
		requireTyped(handler, "typed into the creative search");
		creativeSearch.field.setVisible(false);
		require(handler.takes(LETTER, InputConstants.PRESS), "the creative search holds an ability key back in another tab");

		WithBook inventory = new WithBook();
		client.screen = inventory;
		require(handler.takes(LETTER, InputConstants.PRESS), "a recipe book never opened holds an ability key back");
		inventory.book.search = field();
		inventory.book.open = true;
		require(handler.takes(LETTER, InputConstants.PRESS), "an open recipe book holds an ability key back although nobody types");
		inventory.book.search.setFocused(true);
		requireTyped(handler, "typed into the recipe book's search");
		inventory.book.open = false;
		require(handler.takes(LETTER, InputConstants.PRESS), "a closed recipe book holds an ability key back");
		client.screen = null;
		require(handler.takes(LETTER, InputConstants.PRESS), "an ability key does nothing without a screen");
	}

	private static void requireTyped(Handler handler, String where) {
		require(!handler.takes(LETTER, InputConstants.PRESS), "a letter " + where + " presses an ability key");
		require(handler.takes(LETTER, InputConstants.RELEASE), "the release of an ability key is lost while text is " + where);
	}

	private static void verifyVariationKey(Client client, Handler handler) {
		VariationKey.useMapping(new VanillaKeybinds.SingleKeyMapping("test.variation", KeyConflictContext.IN_GAME,
				InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_CONTROL, "test"));
		try {
			OverGame screen = new OverGame();
			screen.setFocused(screen.field);
			client.screen = screen;
			handler.takes(GLFW.GLFW_KEY_LEFT_CONTROL, InputConstants.PRESS);
			require(!handler.isVariationKeyHeld(), "Ctrl pressed for the text (Ctrl+A) is the Variation key");
			screen.setFocused(null);
			require(handler.isVariationKeyHeld(), "Ctrl still down after the field let go of the focus is no Variation key");
			WithField chat = new WithField();
			chat.setFocused(chat.field);
			client.screen = chat;
			require(handler.isVariationKeyHeld(), "the Variation key changed in an ordinary screen");
			handler.takes(GLFW.GLFW_KEY_LEFT_CONTROL, InputConstants.RELEASE);
			require(!handler.isVariationKeyHeld(), "the Variation key stays held after its release");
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
		Client client = allocate(Client.class);
		client.connection = allocate(Connection.class);
		set(Minecraft.class, client, "window", window);
		set(Minecraft.class, null, "instance", client);
		return client;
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
		private boolean asked;

		@Override
		public boolean input(ClientKey key, int inputType, int modifiers) {
			asked = true;
			return true;
		}

		private boolean takes(int key, int action) {
			asked = false;
			PreKeyInputEvent event = new PreKeyInputEvent(key, 0, action, 0);
			handleKeyInput(event);
			require(event.isCanceled() == asked, "a key the abilities did not take is kept from the screen, or the other way round");
			return asked;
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

	private static final class WithBook extends Screen implements RecipeUpdateListener {
		private final Book book = new Book();

		private WithBook() {
			super(Component.empty());
		}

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
