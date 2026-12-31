package rotp.core.client.input.controlscheme;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

import rotp.core.client.ClientPowerCache;
import rotp.core.client.input.controlscheme.ClientControlScheme.AbilityControlsEntry;
import rotp.core.client.input.controlscheme.ClientControlScheme.Bind;
import rotp.core.client.input.controlscheme.ClientControlScheme.Hotbar;
import rotp.core.client.input.controlscheme.ClientControlScheme.HotbarSlot;
import rotp.core.client.input.controlscheme.ClientControlScheme.MoveGroup;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.PowerType;
import rotp.core.powersystem.ability.controls.ControlSchemeSettings;
import rotp.core.powersystem.ability.controls.ControlSchemeTemplate;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.datapack.UsualControls;
import rotp.core.powersystem.standpower.type.StandCreationSource;
import rotp.core.powersystem.standpower.type.StandType;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.settings.KeyModifier;

@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public class AllControlSchemes {
	public static Map<ResourceLocation, ClientControlScheme> controls = new HashMap<>();
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static KeyModifier declaredControlFollowed = VariationKey.declaredControlModifier();

	public static ClientControlScheme getForPowerType(PowerType powerType) {
		ClientControlScheme scheme = controls.get(powerType.getId());
		if (scheme == null && isFromDatapack(powerType)) {
			add(powerType);
			scheme = controls.get(powerType.getId());
		}
		return scheme;
	}

	/** The Stands of data packs come with the world, and again with each reload: their controls are made when first asked for. */
	public static void forgetDatapackStands() {
		controls.values().removeIf(scheme -> isFromDatapack(scheme.powerType));
	}

	private static boolean isFromDatapack(@Nullable PowerType powerType) {
		return powerType instanceof StandType stand && stand.createdIn == StandCreationSource.DATAPACK;
	}

	@SubscribeEvent(priority = EventPriority.LOW)
	public static void createPowerControlSchemes(FMLClientSetupEvent event) {
		declaredControlFollowed = VariationKey.declaredControlModifier();
		for (var playerPowerEntry : JojoRegistries.PLAYER_POWER_TYPES_REG.entrySet()) {
			add(playerPowerEntry.getValue());
		}

		for (var playerPowerEntry : JojoRegistries.DEFAULT_STANDS_REG.entrySet()) {
			add(playerPowerEntry.getValue());
		}
	}

	/** The key binds screen changes the key at any time, a saved one is read after the schemes exist: no restart needed. */
	public static void followVariationKey() {
		KeyModifier modifier = VariationKey.declaredControlModifier();
		if (modifier != declaredControlFollowed) {
			declaredControlFollowed = modifier;
			controls.values().forEach(AllControlSchemes::applyVariationKey);
		}
	}

	static void applyVariationKey(ClientControlScheme scheme) {
		for (MoveGroup group : scheme.moveGroups.values()) {
			for (Hotbar hotbar : group.hotbars) {
				for (HotbarSlot slot : hotbar.layout) {
					slot.binds.applyDeclaredMoves();
				}
			}
		}
	}

	private static void add(PowerType powerType) {
		ClientControlScheme scheme = createDefault(powerType);
		ControlSchemeSettings settings = load(powerType);
		if (settings != null) {
			applySettings(scheme, settings);
		}
		controls.put(powerType.getId(), scheme);
	}

	private static ClientControlScheme createDefault(PowerType powerType) {
		ControlSchemeTemplate defaultCtrlScheme =
				powerType.makeDefaultControlSchemeTemplate();
		if (isFromDatapack(powerType)) {
			UsualControls.addMissing(defaultCtrlScheme, (StandType) powerType);
		}
		return ClientControlScheme.create(defaultCtrlScheme, powerType);
	}


	// Player customisation (1.16 HudControlSettings: one JSON file per power type)

	public static Path settingsFile(PowerType powerType) {
		ResourceLocation id = powerType.getId();
		Path file = FMLPaths.CONFIGDIR.get().resolve(JojoMod.MOD_ID).resolve("controls");
		// The id of a data pack's Stand comes from the server: neither ".." nor a slash in front leads out of the folder.
		for (String part : (id.getNamespace() + "/" + id.getPath() + ".json").split("/")) {
			file = file.resolve(part.replace("..", "__"));
		}
		return file;
	}

	@Nullable
	private static ControlSchemeSettings load(PowerType powerType) {
		Path file = settingsFile(powerType);
		if (!Files.isRegularFile(file)) {
			return null;
		}
		try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
			return ControlSchemeSettings.fromJson(JsonParser.parseReader(reader).getAsJsonObject());
		}
		catch (Exception e) {
			JojoMod.getLogger().warn("Could not read controls settings {}", file, e);
			return null;
		}
	}

	public static void save(ClientControlScheme scheme) {
		if (scheme.powerType == null) return;
		Path file = settingsFile(scheme.powerType);
		try {
			Files.createDirectories(file.getParent());
			try (BufferedWriter writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
				GSON.toJson(toSettings(scheme).toJson(), writer);
			}
		}
		catch (IOException e) {
			JojoMod.getLogger().warn("Could not save controls settings {}", file, e);
		}
	}

	/** Deletes the player's changes for the power type and rebuilds its default controls. */
	public static ClientControlScheme reset(PowerType powerType) {
		Path file = settingsFile(powerType);
		try {
			Files.deleteIfExists(file);
		}
		catch (IOException e) {
			JojoMod.getLogger().warn("Could not delete controls settings {}", file, e);
		}
		ClientControlScheme scheme = createDefault(powerType);
		controls.put(powerType.getId(), scheme);
		return scheme;
	}

	static ControlSchemeSettings toSettings(ClientControlScheme scheme) {
		ControlSchemeSettings settings = new ControlSchemeSettings();
		settings.hotbarsEnabled = scheme.hotbarsEnabled;
		for (MoveGroup group : scheme.moveGroups.values()) {
			ControlSchemeSettings.GroupSettings groupSettings = new ControlSchemeSettings.GroupSettings();
			for (Hotbar hotbar : group.hotbars) {
				ControlSchemeSettings.HotbarLayout hotbarLayout = new ControlSchemeSettings.HotbarLayout();
				for (HotbarSlot slot : hotbar.layout) {
					String key = slot.layoutKey();
					if (key == null) continue;
					hotbarLayout.order.add(key);
					if (slot.hidden) {
						hotbarLayout.hidden.add(key);
					}
				}
				groupSettings.hotbars.add(hotbarLayout);
			}
			for (Bind bind : group.binds) {
				if (!bind.custom) continue;
				ControlSchemeSettings.Keybind keybind = new ControlSchemeSettings.Keybind();
				keybind.ability = bind.ability.abilityName();
				ClientKey key = bind.input != null ? bind.input.getKey() : null;
				InputConstants.Key vanillaKey = key != null ? key.getVanillaKey() : null;
				keybind.key = vanillaKey != null ? vanillaKey.getName() : ControlSchemeSettings.UNBOUND_KEY;
				keybind.modifier = bind.input != null ? bind.input.getKeyModifier().name() : KeyModifier.NONE.name();
				keybind.inputMethod = bind.inputMethod;
				keybind.onKeyPress = bind.onKeyPress;
				keybind.activeType = bind.activeType;
				keybind.visibleInHud = bind.visibleInHud;
				groupSettings.keybinds.add(keybind);
			}
			settings.groups.put(group.internalName, groupSettings);
		}
		return settings;
	}

	static void applySettings(ClientControlScheme scheme, ControlSchemeSettings settings) {
		scheme.hotbarsEnabled = settings.hotbarsEnabled;
		for (Map.Entry<String, ControlSchemeSettings.GroupSettings> groupEntry : settings.groups.entrySet()) {
			MoveGroup group = scheme.moveGroups.get(groupEntry.getKey());
			if (group == null) continue;
			ControlSchemeSettings.GroupSettings groupSettings = groupEntry.getValue();
			for (int i = 0; i < group.hotbars.size() && i < groupSettings.hotbars.size(); i++) {
				applyHotbarLayout(group.hotbars.get(i), groupSettings.hotbars.get(i));
			}
			for (ControlSchemeSettings.Keybind keybind : groupSettings.keybinds) {
				Bind bind = new Bind(toInput(keybind.key, keybind.modifier), keybind.inputMethod,
						scheme.entry(keybind.ability));
				bind.custom = true;
				bind.onKeyPress = keybind.onKeyPress;
				bind.activeType = keybind.activeType;
				bind.visibleInHud = keybind.visibleInHud;
				group.binds.add(bind);
			}
		}
		applyLayouts(scheme);
	}

	/** Refreshes every HUD hotbar from its edited layout. */
	public static void applyLayouts(ClientControlScheme scheme) {
		for (MoveGroup group : scheme.moveGroups.values()) {
			// Hotbars OFF also drops the template LMB/RMB binds (MoveGroup#getBinds)
			group.hotbarsEnabled = scheme.hotbarsEnabled;
			for (Hotbar hotbar : group.hotbars) {
				hotbar.applyLayout(scheme.hotbarsEnabled);
			}
		}
	}

	private static void applyHotbarLayout(Hotbar hotbar, ControlSchemeSettings.HotbarLayout saved) {
		Map<String, HotbarSlot> byKey = new LinkedHashMap<>();
		List<HotbarSlot> unnamed = new ArrayList<>();
		for (HotbarSlot slot : hotbar.layout) {
			String key = slot.layoutKey();
			if (key == null || byKey.putIfAbsent(key, slot) != null) {
				unnamed.add(slot);
			}
		}
		List<String> order = ControlSchemeSettings.mergeOrder(new ArrayList<>(byKey.keySet()), saved.order);
		hotbar.layout.clear();
		for (String key : order) {
			HotbarSlot slot = byKey.get(key);
			slot.hidden = saved.hidden.contains(key);
			hotbar.layout.add(slot);
		}
		hotbar.layout.addAll(unnamed);
	}

	/** A new unbound player key for the ability, using the input method its template controls use. */
	public static Bind addCustomBind(ClientControlScheme scheme, MoveGroup group, String abilityName) {
		Bind bind = new Bind(new ClientInputBind((ClientKey) null), templateInputMethod(group, abilityName),
				scheme.entry(abilityName));
		bind.custom = true;
		group.binds.add(bind);
		return bind;
	}

	private static InputMethod templateInputMethod(MoveGroup group, String abilityName) {
		for (Hotbar hotbar : group.hotbars) {
			for (HotbarSlot slot : hotbar.layout) {
				for (KeyModifier modifier : KeyModifier.values()) {
					var byModifier = slot.binds.layoutMoves(modifier);
					if (byModifier == null) continue;
					for (var byInputMethod : byModifier.entrySet()) {
						for (AbilityControlsEntry entry : byInputMethod.getValue()) {
							if (entry.abilityName().equals(abilityName)) return byInputMethod.getKey();
						}
					}
				}
			}
		}
		for (Bind bind : group.binds) {
			if (!bind.custom && bind.ability.abilityName().equals(abilityName)) return bind.inputMethod;
		}
		return InputMethod.CLICK;
	}

	/** An unknown key name is no key, an unknown modifier name no modifier; null counts as unknown. */
	public static ClientInputBind toInput(@Nullable String keyName, @Nullable String modifierName) {
		InputConstants.Key key;
		try {
			key = keyName != null ? InputConstants.getKey(keyName) : InputConstants.UNKNOWN;
		}
		// a name cut off after its prefix ("key.keyboard") ends in the second
		catch (IllegalArgumentException | StringIndexOutOfBoundsException e) {
			key = InputConstants.UNKNOWN;
		}
		KeyModifier modifier;
		try {
			modifier = modifierName != null ? KeyModifier.valueOf(modifierName) : KeyModifier.NONE;
		}
		catch (IllegalArgumentException e) {
			modifier = KeyModifier.NONE;
		}
		return toInput(key, modifier);
	}

	public static ClientInputBind toInput(@Nullable InputConstants.Key key, KeyModifier modifier) {
		if (key == null || VariationKey.isUnknown(key)) {
			return new ClientInputBind((ClientKey) null);
		}
		return new ClientInputBind(ClientKey.make(key.getType(), key.getValue()), modifier);
	}

	/**
	 * 1.16 custom keys with KeyActiveType ALWAYS / OUTSIDE_HUD also work while another power's HUD, or none, is open.
	 * The open HUD keeps a key it has its own custom bind on.
	 */
	@Nullable
	public static ClientControlScheme getCustomKeyScheme(ClientKey key, KeyModifier keyModifier, @Nullable ClientControlScheme activeScheme) {
		if (activeScheme != null && activeScheme.hasCustomBindFor(key, keyModifier, true)) {
			return activeScheme;
		}
		for (ClientControlScheme scheme : ofHeldPowers()) {
			if (scheme != activeScheme && scheme.hasCustomBindFor(key, keyModifier, false)) {
				return scheme;
			}
		}
		return null;
	}

	/** The controls of all powers the player holds, in the order in which they get a key: the Stand's, the chosen power's, the others'. */
	static Collection<ClientControlScheme> ofHeldPowers() {
		Set<ClientControlScheme> schemes = new LinkedHashSet<>();
		for (PowerClass<?> powerClass : PowerClass.values()) {
			Power<?> power = ClientPowerCache.getPower(powerClass);
			if (power != null && power.hasPower()) {
				schemes.add(getForPowerType(power.getPowerType()));
				if (power instanceof PlayerPower several) {
					several.heldTypes().forEach(type -> schemes.add(getForPowerType(type)));
				}
			}
		}
		schemes.remove(null);
		return schemes;
	}

}
