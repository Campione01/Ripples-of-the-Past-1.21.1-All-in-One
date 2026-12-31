package rotp.core.powersystem.standpower.type;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.lwjgl.glfw.GLFW;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.SharedConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.fml.loading.LoadingModList;
import net.neoforged.neoforge.client.settings.KeyModifier;
import rotp.core.client.ClientPowerCache;
import rotp.core.client.input.InputHandler;
import rotp.core.client.input.VanillaKeybinds;
import rotp.core.client.input.controlscheme.AllControlSchemes;
import rotp.core.client.input.controlscheme.ClientControlScheme;
import rotp.core.client.input.controlscheme.ClientInputBind;
import rotp.core.client.input.controlscheme.ClientKey;
import rotp.core.config.client.ClientModSettings;
import rotp.core.powersystem.Moveset;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.condition.AvailableAbilities;
import rotp.core.powersystem.ability.controls.ControlSchemeSettings.KeyActiveType;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.standpower.StandPower;

/**
 * The owner's rulings on a Stand that is not out (R773 pass 4f for the right button, D5 「yes,all」 for the left): both mouse
 * buttons are the player's own until the Stand is out, its arms alone too; a Stand that never comes out keeps them; other
 * powers' moves are not touched. Their client wiring is read from the sources. The bar's own keys go through
 * {@link InputHandler#input}: with the Stand away they are the core's only while its bar is open, as in 1.16. A respawn keeps
 * the bar for the Stand it was opened for.
 */
public final class StandAwayMouseButtonsSmokeTest {
	private static final ResourceLocation STAND = ResourceLocation.fromNamespaceAndPath("test", "stand");
	private static final int DIRECT_KEY = GLFW.GLFW_KEY_K;
	// a mouse button: without a window all keyboard keys have one scan code, by which the key list tells them apart
	private static final int DEAD_KEY = GLFW.GLFW_MOUSE_BUTTON_5;

	private StandAwayMouseButtonsSmokeTest() {}

	public static void main(String[] args) throws Exception {
		verifyMouseButtons(Path.of(args[0]));
		verifyBarKeys();
		System.out.println("StandAwayMouseButtonsSmokeTest passed");
	}

	private static void verifyMouseButtons(Path project) {
		for (boolean left : new boolean[] { false, true }) {
			for (boolean right : new boolean[] { false, true }) {
				require(StandAwayMouseButtons.isMouseButton(left, right) == (left || right),
						"the rulings cover the left button " + left + " / the right button " + right + " wrongly");
			}
		}
		for (boolean mouseButton : new boolean[] { false, true }) {
			for (boolean standControls : new boolean[] { false, true }) {
				for (boolean standOut : new boolean[] { false, true }) {
					require(StandAwayMouseButtons.staysVanilla(mouseButton, standControls, standOut)
							== (mouseButton && standControls && !standOut),
							"a press (mouse button " + mouseButton + ", Stand controls " + standControls + ", Stand out "
									+ standOut + ") went the wrong way");
				}
			}
		}
		for (boolean hasStand : new boolean[] { false, true }) {
			for (boolean neverSummons : new boolean[] { false, true }) {
				for (boolean summoned : new boolean[] { false, true }) {
					for (boolean recalling : new boolean[] { false, true }) {
						require(StandAwayMouseButtons.standOut(hasStand, neverSummons, summoned, recalling)
								== (hasStand && (neverSummons || summoned && !recalling)),
								"the Stand counted as out wrongly (Stand " + hasStand + ", never summons " + neverSummons
										+ ", summoned " + summoned + ", recalling " + recalling + ")");
					}
				}
			}
		}
		require(StandAwayMouseButtons.staysVanilla(StandAwayMouseButtons.isMouseButton(true, false), true,
				StandAwayMouseButtons.standOut(true, false, false, false)), "a left click with the Stand recalled is not vanilla");
		require(!StandAwayMouseButtons.staysVanilla(StandAwayMouseButtons.isMouseButton(true, false), true,
				StandAwayMouseButtons.standOut(true, true, false, false)), "a Stand that never comes out lost its left button");

		String input = compact(source(project, "src/main/java/rotp/core/client/input/InputHandler.java"));
		require(input.contains("publicstaticbooleanisMouseButton(@NullableClientKeykey){"
				+ "returnStandAwayMouseButtons.isMouseButton(LMB.equals(key),RMB.equals(key));}"),
				"InputHandler.isMouseButton does not give the rule both buttons");
		require(input.contains("StandAwayMouseButtons.staysVanilla(isMouseButton(key),"
				+ "controlScheme.powerClassCosmetic==PowerClass.STAND,isOwnStandOutForMouseButtons())?null:controlScheme;"),
				"a press's control scheme does not pass the rulings for both buttons");
		require(input.contains("StandAwayMouseButtons.staysVanilla(isMouseButton(ClientKey.fromVanillaKeybind(keyMapping)),"),
				"a Stand key mapping on a mouse button stays active with the Stand away");
		String hud = compact(source(project, "src/main/java/rotp/core/client/ui/hud_power/PowerHudControlsElement.java"));
		require(hud.contains("if(InputHandler.isMouseButton(key)&&controlScheme.powerClassCosmetic==PowerClass.STAND"
				+ "&&!modInput.standTakesMouseButtons()){continue;}"), "the HUD still shows a mouse-button row with the Stand away");
	}

	private static void verifyBarKeys() throws Exception {
		LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		client();

		InputHandler input = new InputHandler();
		set(InputHandler.class, null, "instance", input);
		input.vanillaKeybinds = allocate(VanillaKeybinds.class);
		KeyMapping use = input.vanillaKeybinds.useAbility = key("use", GLFW.GLFW_KEY_X);
		KeyMapping change = input.vanillaKeybinds.switchSpecial = key("switch", GLFW.GLFW_KEY_C);
		input.vanillaKeybinds.hotbarSlot10 = key("slot_10", GLFW.GLFW_KEY_0);
		FixturePower power = power();
		ClientControlScheme.Hotbar bar = new ClientControlScheme.Hotbar(new ClientInputBind(use), new ClientInputBind(change));
		ClientControlScheme.MoveGroup group = scheme(bar);
		// the switch key was still held when the bar went: the number keys are the bar's as long as it is
		input.hotbarsSelection.put(bar, ClientKey.fromVanillaKeybind(change));

		requireBarKeys(input, false, "with the Stand away and no bar open");
		input.curPowerClassToggle = PowerClass.STAND;
		requireBarKeys(input, true, "with the Stand away and its bar open");
		input.curPowerClassToggle = null;
		power.summoned = true;
		requireBarKeys(input, true, "with the Stand out");

		power.summoned = false;
		require(!isTaken(input, DIRECT_KEY), "a key nobody bound is taken");
		ClientControlScheme.Bind direct = new ClientControlScheme.Bind(
				new ClientInputBind(ClientKey.make(InputConstants.Type.KEYSYM, DIRECT_KEY), KeyModifier.NONE),
				InputMethod.CLICK, new ClientControlScheme.AbilityControlsEntry(PowerClass.STAND, "test"));
		direct.custom = true;
		direct.activeType = KeyActiveType.ALWAYS;
		group.binds.add(direct);
		require(isTaken(input, DIRECT_KEY), "the player's own direct key does nothing with the Stand away and no bar open");
		requireBarKeys(input, false, "with a direct key, the Stand away and no bar open");
		verifyKeysOfMissingMoves(input, group);
		verifyBarAfterRespawn(input, power.type);
	}

	/** The player's own key for a move that is gone has no row in the controls editor: it must not act where nobody finds it. */
	private static void verifyKeysOfMissingMoves(InputHandler input, ClientControlScheme.MoveGroup group) {
		ClientKey deadKey = ClientKey.make(InputConstants.Type.MOUSE, DEAD_KEY);
		for (KeyModifier modifier : new KeyModifier[] { KeyModifier.NONE, KeyModifier.CONTROL }) {
			ClientControlScheme.Bind dead = new ClientControlScheme.Bind(new ClientInputBind(deadKey, modifier),
					InputMethod.CLICK, new ClientControlScheme.AbilityControlsEntry(PowerClass.STAND, "move_that_is_gone"));
			dead.custom = true;
			dead.activeType = KeyActiveType.ALWAYS;
			group.binds.add(dead);
		}
		List<String> wrong = new ArrayList<>();
		if (isTaken(input, deadKey)) {
			wrong.add("it takes the press");
		}

		ClientControlScheme.AbilityControlsEntry other = new ClientControlScheme.AbilityControlsEntry(PowerClass.PLAYER_POWER, "other");
		ClientControlScheme.MoveGroup openBar = new ClientControlScheme.MoveGroup("open", Component.empty(), null);
		openBar.binds.add(new ClientControlScheme.Bind(new ClientInputBind(deadKey), InputMethod.CLICK, other));
		var shown = openBar.getBinds();
		var onDeadKey = shown.get(deadKey).movesByModifier;
		if (!onDeadKey.equals(Map.of(KeyModifier.NONE, Map.of(InputMethod.CLICK, List.of(other))))) {
			wrong.add("the open bar of another power shows " + onDeadKey + " on its key");
		}
		require(shown.containsKey(ClientKey.make(InputConstants.Type.KEYSYM, DIRECT_KEY)),
				"the player's key for a move the Stand has is missing in the open bar of another power");

		if (group.getBinds(true).containsKey(deadKey)) {
			wrong.add("its own power's bar still routes presses to it");
		}
		require(wrong.isEmpty(), "a key whose move is gone still acts: " + wrong);
	}

	/** A rewind loads its player by a respawn: the new player holds no Stand until the server tells of the one of then. */
	private static void verifyBarAfterRespawn(InputHandler input, StandType stand) throws ReflectiveOperationException {
		StandType bodiless = allocate(NoSummonStandType.class);
		NoSummonStandType.StandHud chosenAway = NoSummonStandType.standHudAfterModeKey(NoSummonStandType.StandHud.NONE, false);

		input.onOwnStandChanged(stand);
		input.setStandHud(chosenAway);
		input.onPlayerClone(null);
		input.onOwnStandChanged(stand);
		require(NoSummonStandType.standBarUp(input.getStandHud(), false), "a respawn closed the bar chosen with the Stand away");

		input.onPlayerClone(null);
		input.onOwnStandChanged(bodiless);
		require(!NoSummonStandType.standBarUp(input.getStandHud(), false),
				"a rewind to a Stand that never comes out left the bar open, and the first summon key press only closes it");

		input.setStandHud(chosenAway);
		input.onPlayerClone(null);
		input.onOwnStandChanged(bodiless);
		require(NoSummonStandType.standBarUp(input.getStandHud(), false), "a respawn closed the bar of a Stand that never comes out");

		input.onPlayerClone(null);
		input.onOwnStandChanged(null);
		require(!NoSummonStandType.standBarUp(input.getStandHud(), false), "a rewind to no Stand left its bar open");
	}

	private static void requireBarKeys(InputHandler input, boolean taken, String when) {
		for (int key : new int[] { GLFW.GLFW_KEY_X, GLFW.GLFW_KEY_C, GLFW.GLFW_KEY_1, GLFW.GLFW_KEY_0 }) {
			require(isTaken(input, key) == taken, "key " + (char) key + (taken ? " does nothing " : " is taken ") + when);
		}
		require(input.isSelectingAnyHotbar() == taken, "the tenth key's mapping is active wrongly " + when);
	}

	/** A press the core has for itself leaves the key held; one it has not leaves nothing and goes on to the game. */
	private static boolean isTaken(InputHandler input, int keyCode) {
		return isTaken(input, ClientKey.make(InputConstants.Type.KEYSYM, keyCode));
	}

	private static boolean isTaken(InputHandler input, ClientKey key) {
		boolean cancelled = input.input(key, InputConstants.PRESS, 0);
		boolean held = input.removeHeldKeyTimer(key) != null;
		require(held || !cancelled, "key " + key + " is kept from the game and does nothing");
		return held;
	}

	private static void client() throws ReflectiveOperationException {
		Options options = allocate(Options.class);
		set(Options.class, options, "keyUse", new KeyMapping("test.use_item", InputConstants.Type.MOUSE, 1, "test"));
		set(Options.class, options, "keyHotbarSlots", new KeyMapping[] { key("hotbar_1", GLFW.GLFW_KEY_1) });
		FixturePlayer player = allocate(FixturePlayer.class);
		player.level = allocate(ClientLevel.class);
		Minecraft mc = allocate(Minecraft.class);
		set(Minecraft.class, null, "instance", mc);
		set(Minecraft.class, mc, "options", options);
		mc.player = player;
		mc.level = player.level;
		mc.gameMode = new MultiPlayerGameMode(mc, null);
		ClientModSettings settings = allocate(ClientModSettings.class);
		set(ClientModSettings.class, settings, "settings", new ClientModSettings.Settings());
		set(ClientModSettings.class, null, "instance", settings);
	}

	private static FixturePower power() throws ReflectiveOperationException {
		FixturePower power = allocate(FixturePower.class);
		power.type = allocate(FixtureStand.class);
		power.moveset = new Moveset(Map.of("test", allocate(Ability.class)), PowerClass.STAND, STAND);
		set(ClientPowerCache.class, null, "powersCache", new Power<?>[] { power, null });
		set(ClientPowerCache.class, null, "availableAbilitiesCache", new AvailableAbilities[] { new AvailableAbilities(), null });
		return power;
	}

	private static ClientControlScheme.MoveGroup scheme(ClientControlScheme.Hotbar bar) {
		ClientControlScheme scheme = new ClientControlScheme();
		scheme.powerClassCosmetic = PowerClass.STAND;
		ClientControlScheme.MoveGroup group = new ClientControlScheme.MoveGroup("", Component.empty(), null);
		group.hotbars.add(bar);
		scheme.moveGroups.put(group.internalName, group);
		AllControlSchemes.controls.put(STAND, scheme);
		return scheme.getCurGroup();
	}

	private static KeyMapping key(String name, int keyCode) {
		return new KeyMapping("test." + name, keyCode, "test");
	}

	private static final class FixturePlayer extends LocalPlayer {
		private ClientLevel level;

		private FixturePlayer() {
			super(null, null, null, null, null, false, false);
		}

		@Override
		public Level level() {
			return level;
		}

		@Override
		public boolean isSpectator() {
			return false;
		}

		@Override
		public ItemStack getItemBySlot(EquipmentSlot slot) {
			return ItemStack.EMPTY;
		}
	}

	private static final class FixturePower extends StandPower {
		private FixtureStand type;
		private Moveset moveset;
		private boolean summoned;

		private FixturePower() {
			super(null);
		}

		@Override
		public StandType getPowerType() {
			return type;
		}

		@Override
		public boolean hasPower() {
			return true;
		}

		@Override
		public boolean canUsePower() {
			return true;
		}

		@Override
		public boolean isSummoned() {
			return summoned;
		}

		@Override
		public Moveset getMoveset() {
			return moveset;
		}
	}

	private static final class FixtureStand extends StandType {
		private FixtureStand() {
			super(null, null, STAND);
		}

		@Override
		public ResourceLocation getId() {
			return STAND;
		}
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

	private static String compact(String text) {
		return text.replaceAll("\\s+", "");
	}

	private static String source(Path project, String file) {
		Path path = project.resolve(file);
		try {
			return Files.readString(path);
		}
		catch (IOException e) {
			throw new IllegalStateException("StandAwayMouseButtonsSmokeTest: cannot read " + path, e);
		}
	}

	private static void require(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError("StandAwayMouseButtonsSmokeTest: " + message);
		}
	}
}
