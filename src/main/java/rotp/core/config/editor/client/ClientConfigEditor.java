package rotp.core.config.editor.client;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import javax.annotation.Nullable;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonPrimitive;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.HumanoidArm;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import rotp.core.api.phantom.PhantomMoments;
import rotp.core.client.shader.ModShaders;
import rotp.core.client.sound.resolvebgm.ResolveBgmChoice;
import rotp.core.config.client.ClientModSettings;
import rotp.core.mechanics.clothes.ClothesArmorPriority;
import rotp.core.config.client.ClientModSettings.Settings;
import rotp.core.config.client.PlayerClientBroadcastedSettings;
import rotp.core.config.client.BarrageAfterimageStyle;
import rotp.core.config.client.HudBarNumbers;
import rotp.core.config.client.LeapIconMode;
import rotp.core.config.client.ResolveHudLayout;
import rotp.core.config.client.SoulAscensionStyle;
import rotp.core.config.client.StandAuraLook;
import rotp.core.config.client.StandAuraSettings;
import rotp.core.config.client.StandInView;
import rotp.core.config.client.UiStyle;
import rotp.core.config.editor.AddonConfigCatalog;
import rotp.core.config.editor.AddonConfigKeys;
import rotp.core.config.editor.ConfigEditResult;
import rotp.core.config.editor.ConfigEditResult.Change;
import rotp.core.config.editor.ConfigEditResult.Status;
import rotp.core.config.editor.ConfigEntry;
import rotp.core.config.editor.ConfigEntry.Bounds;
import rotp.core.config.editor.ConfigEntry.Kind;
import rotp.core.config.editor.ConfigEntry.Restart;
import rotp.core.config.editor.ConfigEntry.Side;
import rotp.core.config.editor.SpecValues;
import rotp.core.network.c2s.ClBroadcastedModSettingsPacket;

/** Validated access to the client settings' persisted JSON field paths. */
public final class ClientConfigEditor {
	private static final String HUD = "hud";
	private static final String CONTROLS = "controls";
	private static final String DISPLAY = "standDisplay";
	private static final String EFFECTS = "effects";
	private static final String HAMON = "hamonAura";
	private static final String STAND_AURA = "standAura";
	private static final String STAND_AURA_STYLE = "standAura.style";
	private static final String BROADCAST = "broadcasted";
	private static final String CLOTHES = "clothes";
	private static final String HUD_LAYOUT = "hudLayout";
	private static final String STAND_SKIN_PRESETS = "standSkinPresets";
	private static final String CLIENT_LABEL = "jojo_ripples.config.client.";
	private static final String DISPLAY_LABEL = "jojo_ripples.stand_display.";
	private static final String TOGGLE_LABEL = "jojo_ripples.stand_toggles.";
	private static final Settings DEFAULTS = new Settings();
	private static final List<Field> FIELDS = fields();
	private static final Map<String, Field> BY_KEY = FIELDS.stream()
			.collect(Collectors.toUnmodifiableMap(Field::key, Function.identity()));

	private ClientConfigEditor() {}

	public static List<ConfigEntry> entries() {
		if (ClientModSettings.getInstance() == null) {
			return List.of();
		}
		Settings settings = ClientModSettings.getSettingsReadOnly();
		List<ConfigEntry> entries = new ArrayList<>(FIELDS.stream().map(field -> field.entry(settings, true)).toList());
		entries.addAll(AddonConfigCatalog.describe(AddonConfigCatalog.client(), Side.CLIENT, false));
		return entries;
	}

	/**
	 * Every setting at its default, for what must not depend on a loaded settings file: a choice among a folder's files
	 * offers only its fixed choices.
	 */
	public static List<ConfigEntry> catalog() {
		List<ConfigEntry> entries = new ArrayList<>(FIELDS.stream().map(field -> field.entry(DEFAULTS, false)).toList());
		entries.addAll(AddonConfigCatalog.describe(AddonConfigCatalog.client(), Side.CLIENT, true));
		return entries;
	}

	/** Whether a row's files are no longer those of its folder: one came or went while the screen was open. */
	public static boolean choicesChanged(Function<String, ConfigEntry> shown) {
		if (ClientModSettings.getInstance() == null) {
			return false;
		}
		Settings settings = ClientModSettings.getSettingsReadOnly();
		for (Field field : FIELDS) {
			ConfigEntry entry = field.files() == null ? null : shown.apply(field.key());
			if (entry != null && !entry.choices().equals(field.files().choices().apply(settings))) {
				return true;
			}
		}
		return false;
	}

	public static ConfigEditResult set(String key, JsonElement value) {
		if (AddonConfigKeys.isAddonKey(key)) {
			return editAddon(Collections.singletonMap(key, value));
		}
		ClientModSettings store = ClientModSettings.getInstance();
		if (store == null) {
			return ConfigEditResult.error(Status.UNAVAILABLE, key);
		}
		Field field = key == null ? null : BY_KEY.get(key);
		if (field == null) {
			return ConfigEditResult.error(Status.UNKNOWN_KEY, key);
		}
		JsonElement checked = field.validate(value);
		if (checked == null) {
			return ConfigEditResult.error(Status.INVALID_VALUE, key);
		}
		return apply(store, key, List.of(new Assignment(field, checked)));
	}

	public static ConfigEditResult reset(String key) {
		if (AddonConfigKeys.isAddonKey(key)) {
			var target = AddonConfigCatalog.client().get(key);
			return target == null ? ConfigEditResult.error(Status.UNKNOWN_KEY, key)
					: editAddon(Collections.singletonMap(key, SpecValues.json(target.value().getDefault())));
		}
		ClientModSettings store = ClientModSettings.getInstance();
		if (store == null) {
			return ConfigEditResult.error(Status.UNAVAILABLE, key);
		}
		Field field = key == null ? null : BY_KEY.get(key);
		if (field == null) {
			return ConfigEditResult.error(Status.UNKNOWN_KEY, key);
		}
		return apply(store, key, List.of(field.reset(ClientModSettings.getSettingsReadOnly())));
	}

	public static ConfigEditResult resetGroup(String group) {
		if (AddonConfigKeys.isAddonKey(group)) {
			Map<String, JsonElement> defaults = AddonConfigCatalog.groupDefaults(AddonConfigCatalog.client(), group);
			return defaults.isEmpty() ? ConfigEditResult.error(Status.UNKNOWN_GROUP, group) : editAddon(defaults);
		}
		ClientModSettings store = ClientModSettings.getInstance();
		if (store == null) {
			return ConfigEditResult.error(Status.UNAVAILABLE, group);
		}
		// a whole group goes back to what a new file holds, whatever a row's default follows now
		List<Assignment> resets = FIELDS.stream().filter(field -> field.group.equals(group)).map(field -> field.reset(DEFAULTS)).toList();
		if (resets.isEmpty()) {
			return ConfigEditResult.error(Status.UNKNOWN_GROUP, group);
		}
		return apply(store, group, resets);
	}

	/** What the setting holds once all of {@code keys} are reset: a number of the aura's look follows the look, when that goes back too. */
	public static JsonElement afterReset(ConfigEntry entry, List<String> keys) {
		Field field = BY_KEY.get(entry.key());
		return field != null && field.defaults() != null && keys.contains(STAND_AURA_STYLE) ? field.getter().apply(DEFAULTS) : entry.defaultValue();
	}

	private static ConfigEditResult editAddon(Map<String, JsonElement> values) {
		return SpecValues.edit(values, AddonConfigCatalog.client()::get, true);
	}

	private static ConfigEditResult apply(ClientModSettings store, String key, List<Assignment> assignments) {
		Settings settings = ClientModSettings.getSettingsReadOnly();
		List<Assignment> pending = new ArrayList<>();
		List<Change> changes = new ArrayList<>();
		boolean broadcast = false;
		for (Assignment assignment : assignments) {
			Field field = assignment.field;
			JsonElement before = field.getter.apply(settings);
			if (!before.equals(assignment.value)) {
				pending.add(assignment);
				changes.add(new Change(field.key, before, assignment.value, Restart.NONE));
				broadcast |= field.synced();
			}
		}
		if (pending.isEmpty()) {
			return ConfigEditResult.ok(List.of());
		}
		if (!store.tryEditSettings(candidate -> pending.forEach(assignment -> assignment.apply(candidate)))) {
			return ConfigEditResult.error(Status.SAVE_FAILED, key);
		}
		if (broadcast && FMLEnvironment.dist == Dist.CLIENT) {
			ConnectedClient.broadcast(settings.broadcasted);
		}
		if (FMLEnvironment.dist == Dist.CLIENT && !settings.resolveShaders
				&& changes.stream().anyMatch(change -> "resolveShaders".equals(change.key()))) {
			ConnectedClient.stopResolveShader();
		}
		return ConfigEditResult.ok(changes);
	}

	private static List<Field> fields() {
		List<Field> fields = new ArrayList<>(List.of(
				enumeration("uiStyle", HUD, CLIENT_LABEL + "uiStyle", UiStyle.class, s -> s.uiStyle, (s, v) -> s.uiStyle = v),
				decimal("standStatsTranslucency", HUD, null, 0.1, 1.0,
						s -> s.standStatsTranslucency, (s, v) -> s.standStatsTranslucency = v),
				bool("standStatsInvertBnW", HUD, null, s -> s.standStatsInvertBnW, (s, v) -> s.standStatsInvertBnW = v),
				bool("showLockedSlots", HUD, CLIENT_LABEL + "showLockedSlots", s -> s.showLockedSlots, (s, v) -> s.showLockedSlots = v),
				bool("compactStandHotbar", HUD, DISPLAY_LABEL + "compact_hotbar", s -> s.compactStandHotbar, (s, v) -> s.compactStandHotbar = v),
				bool("standExpBar", HUD, CLIENT_LABEL + "standExpBar", s -> s.standExpBar, (s, v) -> s.standExpBar = v),
				enumeration("hudBarNumbers", HUD, CLIENT_LABEL + "hudBarNumbers", HudBarNumbers.class,
						s -> s.hudBarNumbers, (s, v) -> s.hudBarNumbers = v),
				enumeration("resolveHudLayout", HUD, CLIENT_LABEL + "resolveHudLayout", ResolveHudLayout.class,
						s -> s.resolveHudLayout, (s, v) -> s.resolveHudLayout = v),
				enumeration("leapIcon", HUD, CLIENT_LABEL + "leapIcon", LeapIconMode.class,
						s -> s.leapIcon, (s, v) -> s.leapIcon = v),
				bool("showBreakBlocksToggle", HUD, CLIENT_LABEL + "showBreakBlocksToggle", s -> s.showBreakBlocksToggle, (s, v) -> s.showBreakBlocksToggle = v),
				bool("showPickUpItemsToggle", HUD, CLIENT_LABEL + "showPickUpItemsToggle", s -> s.showPickUpItemsToggle, (s, v) -> s.showPickUpItemsToggle = v),
				bool("showBeyondRangeToggle", HUD, CLIENT_LABEL + "showBeyondRangeToggle", s -> s.showBeyondRangeToggle, (s, v) -> s.showBeyondRangeToggle = v),

				bool("abilitySelectionWheel", CONTROLS, CLIENT_LABEL + "abilitySelectionWheel", s -> s.abilitySelectionWheel, (s, v) -> s.abilitySelectionWheel = v),
				bool("abilitySelectionScroll", CONTROLS, CLIENT_LABEL + "abilitySelectionScroll", s -> s.abilitySelectionScroll, (s, v) -> s.abilitySelectionScroll = v),
				bool("releaseToUseAbility", CONTROLS, CLIENT_LABEL + "releaseToUseAbility", s -> s.releaseToUseAbility, (s, v) -> s.releaseToUseAbility = v),
				bool("toggleDisableHotbars", CONTROLS, null, s -> s.toggleDisableHotbars, (s, v) -> s.toggleDisableHotbars = v),
				bool("tutorialEnabled", CONTROLS, CLIENT_LABEL + "tutorialEnabled", s -> s.tutorialEnabled, Settings::setTutorialEnabled),

				bool("standMotionTilt", DISPLAY, CLIENT_LABEL + "standMotionTilt", s -> s.standMotionTilt, (s, v) -> s.standMotionTilt = v),
				bool("standAimMarker", DISPLAY, CLIENT_LABEL + "standAimMarker", s -> s.standAimMarker, (s, v) -> s.standAimMarker = v),
				decimal("standTransparency", DISPLAY, DISPLAY_LABEL + "own_transparency", 0, 100,
						s -> s.standTransparency, (s, v) -> s.standTransparency = v),
				decimal("standOthersTransparency", DISPLAY, DISPLAY_LABEL + "other_transparency", 0, 100,
						s -> s.standOthersTransparency, (s, v) -> s.standOthersTransparency = v),
				enumeration("standInView", DISPLAY, DISPLAY_LABEL + "stand_in_view", StandInView.class,
						s -> s.standInView, (s, v) -> s.standInView = v),
				bool("standFadeInView", DISPLAY, DISPLAY_LABEL + "fade_in_view", s -> s.standFadeInView, (s, v) -> s.standFadeInView = v),
				bool("standFadeAtCamera", DISPLAY, DISPLAY_LABEL + "fade_at_camera", s -> s.standFadeAtCamera, (s, v) -> s.standFadeAtCamera = v),
				enumeration("barrageAfterimageStyle", DISPLAY, CLIENT_LABEL + "barrageAfterimageStyle", BarrageAfterimageStyle.class,
						s -> s.barrageAfterimageStyle, (s, v) -> s.barrageAfterimageStyle = v),

				bool("resolveShaders", EFFECTS, CLIENT_LABEL + "resolveShaders", s -> s.resolveShaders, (s, v) -> s.resolveShaders = v),
				bool("timeStopAnimation", EFFECTS, CLIENT_LABEL + "timeStopAnimation", s -> s.timeStopAnimation, (s, v) -> s.timeStopAnimation = v),
				bool("menacingParticles", EFFECTS, CLIENT_LABEL + "menacingParticles", s -> s.menacingParticles, (s, v) -> s.menacingParticles = v),
				bool("ownAfkMenacingFirstPerson", EFFECTS, CLIENT_LABEL + "ownAfkMenacingFirstPerson", s -> s.ownAfkMenacingFirstPerson, (s, v) -> s.ownAfkMenacingFirstPerson = v),
				bool("characterVoiceLines", EFFECTS, CLIENT_LABEL + "characterVoiceLines", s -> s.characterVoiceLines, (s, v) -> s.characterVoiceLines = v),
				fileChoice(ResolveBgmChoice.KEY, EFFECTS, CLIENT_LABEL + ResolveBgmChoice.KEY, ResolveBgmChoice.FIXED,
						new FileChoice(s -> ResolveBgmChoice.choices(ResolveBgmChoice.files(ResolveBgmChoice.gameFolder()), s.resolveBgm),
								ResolveBgmChoice::isValid),
						s -> s.resolveBgm, (s, v) -> s.resolveBgm = v),
				integer(ResolveBgmChoice.VOLUME_KEY, EFFECTS, CLIENT_LABEL + ResolveBgmChoice.VOLUME_KEY, 0, 100,
						s -> s.resolveBgmVolume, (s, v) -> s.resolveBgmVolume = v),
				bool("screenSplash", EFFECTS, CLIENT_LABEL + "screenSplash", s -> s.screenSplash, (s, v) -> s.screenSplash = v),
				bool("hitStop", EFFECTS, CLIENT_LABEL + "hitStop", s -> s.hitStop, (s, v) -> s.hitStop = v),
				decimal("hitStopStrength", EFFECTS, CLIENT_LABEL + "hitStopStrength", 0.0, 1.0,
						s -> s.hitStopStrength, (s, v) -> s.hitStopStrength = v),
				bool("cameraShake", EFFECTS, CLIENT_LABEL + "cameraShake", s -> s.cameraShake, (s, v) -> s.cameraShake = v),
				decimal("cameraShakeStrength", EFFECTS, CLIENT_LABEL + "cameraShakeStrength", 0.0, 1.0,
						s -> s.cameraShakeStrength, (s, v) -> s.cameraShakeStrength = v),
				integer("phantomMomentLeadTicks", EFFECTS, CLIENT_LABEL + "phantomMomentLeadTicks", PhantomMoments.MIN_LEAD_TICKS,
						PhantomMoments.MAX_LEAD_TICKS, s -> s.phantomMomentLeadTicks, (s, v) -> s.phantomMomentLeadTicks = v),
				enumeration("soulAscensionStyle", EFFECTS, CLIENT_LABEL + "soulAscensionStyle", SoulAscensionStyle.class,
						s -> s.soulAscensionStyle, (s, v) -> s.soulAscensionStyle = v),

				bool("thirdPersonHamonAura", HAMON, CLIENT_LABEL + "thirdPersonHamonAura", s -> s.thirdPersonHamonAura, (s, v) -> s.thirdPersonHamonAura = v),
				bool("firstPersonHamonAura", HAMON, CLIENT_LABEL + "firstPersonHamonAura", s -> s.firstPersonHamonAura, (s, v) -> s.firstPersonHamonAura = v),
				bool("hamonAuraBlur", HAMON, CLIENT_LABEL + "hamonAuraBlur", s -> s.hamonAuraBlur, (s, v) -> s.hamonAuraBlur = v),

				enumeration("clothesArmorPriority", CLOTHES, CLIENT_LABEL + "clothesArmorPriority", ClothesArmorPriority.class,
						s -> s.clothesArmorPriority, (s, v) -> s.clothesArmorPriority = v),

				// the layout's own format version, as the loader keeps it (a newer one too); the placements are edited on the
				// HUD layout screen, and this row is hidden there (ConfigWidgetRules), in a group of its own so no reset moves it
				integer("hudLayout.version", HUD_LAYOUT, null, 1, Integer.MAX_VALUE,
						s -> s.hudLayout.version, (s, v) -> s.hudLayout.version = v),
				// the same for the skins picked ahead for Stands (StandSkinPresets), picked on the Stand skins tab
				integer("standSkinPresets.version", STAND_SKIN_PRESETS, null, 1, Integer.MAX_VALUE,
						s -> s.standSkinPresets.version, (s, v) -> s.standSkinPresets.version = v),

				bool("standAura.enabled", STAND_AURA, DISPLAY_LABEL + "aura_enabled", s -> s.standAura.enabled, (s, v) -> s.standAura.enabled = v),
				enumeration("standAura.mode", STAND_AURA, DISPLAY_LABEL + "aura_mode", StandAuraSettings.Mode.class,
						s -> s.standAura.mode, (s, v) -> s.standAura.mode = v),
				enumeration(STAND_AURA_STYLE, STAND_AURA, DISPLAY_LABEL + "aura_style", StandAuraLook.class,
						s -> s.standAura.style, (s, v) -> s.standAura.choose(v)),
				enumeration("standAura.target", STAND_AURA, DISPLAY_LABEL + "aura_target", StandAuraSettings.Target.class,
						s -> s.standAura.target, (s, v) -> s.standAura.target = v),
				enumeration("standAura.colorSource", STAND_AURA, DISPLAY_LABEL + "aura_color_source", StandAuraSettings.ColorSource.class,
						s -> s.standAura.colorSource, (s, v) -> s.standAura.colorSource = v),
				integer("standAura.customColor", STAND_AURA, DISPLAY_LABEL + "aura_custom_color", 0, StandAuraSettings.MAX_COLOR,
						s -> s.standAura.customColor, (s, v) -> s.standAura.customColor = v),
				decimal("standAura.flowSpeed", STAND_AURA, DISPLAY_LABEL + "aura_flow_speed",
						decimalBound(StandAuraSettings.MIN_FLOW_SPEED), decimalBound(StandAuraSettings.MAX_FLOW_SPEED),
						s -> s.standAura.flowSpeed, (s, v) -> s.standAura.flowSpeed = v),
				bool("standAura.reactToMovement", STAND_AURA, DISPLAY_LABEL + "aura_react_to_movement",
						s -> s.standAura.reactToMovement, (s, v) -> s.standAura.reactToMovement = v)));
		for (StandAuraSettings.Parameter parameter : StandAuraSettings.PARAMETERS) {
			String name = parameter.name();
			fields.add(decimal("standAura." + name, STAND_AURA, "jojo_ripples.stand_aura.parameter." + name,
					decimalBound(parameter.minimum()), decimalBound(parameter.maximum()),
					s -> parameter.get(s.standAura), (s, v) -> parameter.set(s.standAura, v))
					.withDefaults(s -> new JsonPrimitive(parameter.defaultIn(s.standAura))));
		}
		fields.addAll(List.of(
				enumeration("broadcasted.standSide", BROADCAST, CLIENT_LABEL + "standSide", HumanoidArm.class,
						s -> s.broadcasted.standSide, (s, v) -> s.broadcasted.standSide = v),
				bool("broadcasted.vampireGlowingEyes", BROADCAST, CLIENT_LABEL + "vampireGlowingEyes", s -> s.broadcasted.vampireGlowingEyes, (s, v) -> s.broadcasted.vampireGlowingEyes = v),
				bool("broadcasted.noStandAbilityCooldown", BROADCAST, CLIENT_LABEL + "noStandAbilityCooldown", s -> s.broadcasted.noStandAbilityCooldown, (s, v) -> s.broadcasted.noStandAbilityCooldown = v),
				bool("broadcasted.standAttackTargetLock", BROADCAST, DISPLAY_LABEL + "attack_target_lock", s -> s.broadcasted.standAttackTargetLock, (s, v) -> s.broadcasted.standAttackTargetLock = v),
				bool("broadcasted.standAimAssist", BROADCAST, DISPLAY_LABEL + "aim_assist", s -> s.broadcasted.standAimAssist, (s, v) -> s.broadcasted.standAimAssist = v),
				bool("broadcasted.standBreaksBlocks", BROADCAST, TOGGLE_LABEL + "break_blocks", s -> s.broadcasted.standBreaksBlocks, (s, v) -> s.broadcasted.standBreaksBlocks = v),
				bool("broadcasted.standPicksUpItems", BROADCAST, TOGGLE_LABEL + "pick_up_items", s -> s.broadcasted.standPicksUpItems, (s, v) -> s.broadcasted.standPicksUpItems = v),
				bool("broadcasted.standMovesBeyondEffectiveRange", BROADCAST, TOGGLE_LABEL + "beyond_effective_range", s -> s.broadcasted.standMovesBeyondEffectiveRange, (s, v) -> s.broadcasted.standMovesBeyondEffectiveRange = v)));
		return List.copyOf(fields);
	}

	private static double decimalBound(float value) {
		return Double.parseDouble(Float.toString(value));
	}

	private static Field bool(String key, String group, @Nullable String label,
			Function<Settings, Boolean> getter, BiConsumer<Settings, Boolean> setter) {
		return new Field(key, group, Kind.BOOLEAN, null, List.of(), label,
				s -> new JsonPrimitive(getter.apply(s)), (s, v) -> setter.accept(s, v.getAsBoolean()));
	}

	private static Field decimal(String key, String group, @Nullable String label, double min, double max,
			Function<Settings, Float> getter, BiConsumer<Settings, Float> setter) {
		return new Field(key, group, Kind.DECIMAL, new Bounds(min, max), List.of(), label,
				s -> new JsonPrimitive(getter.apply(s)), (s, v) -> setter.accept(s, v.getAsFloat()));
	}

	private static Field integer(String key, String group, @Nullable String label, int min, int max,
			Function<Settings, Integer> getter, BiConsumer<Settings, Integer> setter) {
		return new Field(key, group, Kind.INTEGER, new Bounds(min, max), List.of(), label,
				s -> new JsonPrimitive(getter.apply(s)), (s, v) -> setter.accept(s, v.getAsInt()));
	}

	private static <E extends Enum<E>> Field enumeration(String key, String group, String label, Class<E> type,
			Function<Settings, E> getter, BiConsumer<Settings, E> setter) {
		List<String> choices = Arrays.stream(type.getEnumConstants()).map(Enum::name).toList();
		return new Field(key, group, Kind.ENUM, null, choices, label, s -> {
			E value = getter.apply(s);
			return value == null ? JsonNull.INSTANCE : new JsonPrimitive(value.name());
		}, (s, v) -> setter.accept(s, Enum.valueOf(type, v.getAsString())));
	}

	// a name among fixed choices and the files of a folder, as the folder is when the entry is made
	private static Field fileChoice(String key, String group, String label, List<String> fixed, FileChoice files,
			Function<Settings, String> getter, BiConsumer<Settings, String> setter) {
		return new Field(key, group, Kind.ENUM, null, fixed, label, s -> new JsonPrimitive(getter.apply(s)),
				(s, v) -> setter.accept(s, v.getAsString()), files, null);
	}

	/** The choices offered now, and the names a setting takes (one whose file is gone keeps playing the fallback). */
	private record FileChoice(Function<Settings, List<String>> choices, Predicate<String> accepts) {}

	private record Assignment(Field field, JsonElement value) {
		void apply(Settings settings) {
			field.setter.accept(settings, value);
		}
	}

	/** {@code defaults}: the default as another setting makes it (a number of the aura's look); null for that of a new file. */
	private record Field(String key, String group, Kind kind, @Nullable Bounds bounds, List<String> choices,
			@Nullable String label, Function<Settings, JsonElement> getter, BiConsumer<Settings, JsonElement> setter,
			@Nullable FileChoice files, @Nullable Function<Settings, JsonElement> defaults) {
		Field(String key, String group, Kind kind, @Nullable Bounds bounds, List<String> choices,
				@Nullable String label, Function<Settings, JsonElement> getter, BiConsumer<Settings, JsonElement> setter) {
			this(key, group, kind, bounds, choices, label, getter, setter, null, null);
		}

		Field withDefaults(Function<Settings, JsonElement> defaults) {
			return new Field(key, group, kind, bounds, choices, label, getter, setter, files, defaults);
		}

		private JsonElement defaultIn(Settings settings) {
			return defaults != null ? defaults.apply(settings) : getter.apply(DEFAULTS);
		}

		boolean synced() {
			return BROADCAST.equals(group);
		}

		/** {@code live}: a choice among files offers the folder's as it is now; else only its fixed choices. */
		ConfigEntry entry(Settings settings, boolean live) {
			List<String> offered = live && files != null ? files.choices().apply(settings) : choices;
			return new ConfigEntry(key, group, Side.CLIENT, kind, null, defaultIn(settings), getter.apply(settings),
					bounds, null, offered, Restart.NONE, synced(), label);
		}

		Assignment reset(Settings settings) {
			return new Assignment(this, defaultIn(settings));
		}

		@Nullable JsonElement validate(@Nullable JsonElement value) {
			if (!(value instanceof JsonPrimitive primitive)) {
				return null;
			}
			return switch (kind) {
				case BOOLEAN -> primitive.isBoolean() ? primitive : null;
				case ENUM -> primitive.isString() && (files != null ? files.accepts().test(primitive.getAsString())
						: choices.contains(primitive.getAsString())) ? primitive : null;
				case DECIMAL -> validateDecimal(primitive);
				case INTEGER -> validateInteger(primitive);
				default -> null;
			};
		}

		private JsonElement validateInteger(JsonPrimitive value) {
			if (!value.isNumber()) {
				return null;
			}
			try {
				BigDecimal number = value.getAsBigDecimal();
				if (number.stripTrailingZeros().scale() <= 0 && number.compareTo(BigDecimal.valueOf(bounds.minimum())) >= 0
						&& number.compareTo(BigDecimal.valueOf(bounds.maximum())) <= 0) {
					return new JsonPrimitive(number.intValueExact());
				}
			}
			catch (NumberFormatException | ArithmeticException ignored) {
				// Not a whole number of ticks.
			}
			return null;
		}

		private JsonElement validateDecimal(JsonPrimitive value) {
			if (!value.isNumber()) {
				return null;
			}
			try {
				BigDecimal number = value.getAsBigDecimal();
				if (number.compareTo(BigDecimal.valueOf(bounds.minimum())) >= 0
						&& number.compareTo(BigDecimal.valueOf(bounds.maximum())) <= 0) {
					return new JsonPrimitive(number.floatValue());
				}
			}
			catch (NumberFormatException ignored) {
				// Non-finite numbers have no JSON decimal representation.
			}
			return null;
		}
	}

	private static class ConnectedClient {
		static void broadcast(PlayerClientBroadcastedSettings settings) {
			Minecraft minecraft = Minecraft.getInstance();
			var connection = minecraft.getConnection();
			if (minecraft.player != null && connection != null
					&& connection.hasChannel(new ClBroadcastedModSettingsPacket(settings).type())) {
				settings.broadcastToServer();
			}
		}

		// the old settings button did this: a shader already running would otherwise stay on until it ended by itself
		static void stopResolveShader() {
			ModShaders shaders = ModShaders.getInstance();
			if (shaders != null && shaders.resolveShaderManager != null) {
				shaders.resolveShaderManager.stopResolveShader();
			}
		}
	}
}
