package rotp.core.config.client;

import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.StandardCopyOption;
import java.util.Collection;
import java.util.Map;
import java.util.Map.Entry;
import java.util.TreeMap;
import java.util.function.Consumer;

import org.jetbrains.annotations.ApiStatus;
import org.slf4j.Logger;

import rotp.core.api.phantom.PhantomMoments;
import rotp.core.client.sound.resolvebgm.ResolveBgmChoice;
import rotp.core.mechanics.clothes.ClothesArmorPriority;
import rotp.core.util.functions.FileSystemUtil;
import com.google.common.base.Charsets;
import com.google.common.io.Files;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;

public class ClientModSettings {

	public static class Settings {
		private static final float DEFAULT_STAND_TRANSPARENCY = 25.0F;
		public static final float DEFAULT_HIT_FEEL_STRENGTH = 0.5F;

		public float standStatsTranslucency = 0.75F;
		public boolean standStatsInvertBnW = false;
//		public ChooseLifeformScreen.ViewMode viewModeGE = null;
//
//		public PositionConfig barsPosition = PositionConfig.TOP_LEFT;
//		public PositionConfig hotbarsPosition = PositionConfig.TOP_LEFT;
//		public HudTextRender hudTextRender = HudTextRender.FADE_OUT;
//		public boolean hudHotbarFold = true;
		public boolean showLockedSlots = false;
		public boolean abilitySelectionWheel = true;
		public boolean abilitySelectionScroll = true;
		public boolean releaseToUseAbility = false;
		public boolean compactStandHotbar = false;
		public boolean standExpBar = false;
		/** When the energy and stamina bars show their numbers (HUD-V1 reads it). */
		public HudBarNumbers hudBarNumbers = HudBarNumbers.ON_CHANGE;
		/** The look of the mod's screens: this version's, or the classic one of those it redesigned. */
		public UiStyle uiStyle = UiStyle.NEW;
		public ResolveHudLayout resolveHudLayout = ResolveHudLayout.STRIP;
		public LeapIconMode leapIcon = LeapIconMode.WHILE_RECHARGING;
		public boolean showBreakBlocksToggle = false;
		public boolean showPickUpItemsToggle = false;
		public boolean showBeyondRangeToggle = false;

		public boolean resolveShaders = true;
		public boolean timeStopAnimation = true;
		public boolean standMotionTilt = true;
		public boolean standAimMarker = false;
		public float standTransparency = DEFAULT_STAND_TRANSPARENCY;
		public float standOthersTransparency = DEFAULT_STAND_TRANSPARENCY;
		public StandInView standInView = StandInView.DEFAULT;
		/** With every {@link #standInView}: the body of the Stand fades right at its user's camera (StandViewFade). */
		public boolean standFadeAtCamera = true;
		/** Only with {@link StandInView#TRANSLUCENT}: the Stand fades while it stands in the view (StandViewFade). */
		public boolean standFadeInView = false;
		/** {@link #standInView} as add-ons built before it read it (sanitize); never saved, and what is written here is lost. */
		@Deprecated public transient boolean classicStandObstruction;
		/** As {@link #classicStandObstruction}: whether the outline is drawn. */
		@Deprecated public transient boolean standOutline;
		public BarrageAfterimageStyle barrageAfterimageStyle = BarrageAfterimageStyle.DEFAULT;
		public StandAuraSettings standAura = new StandAuraSettings();

		public boolean menacingParticles = true;
		public boolean ownAfkMenacingFirstPerson = true;
		public boolean characterVoiceLines = true;
		/**
		 * What plays while Resolve lasts (rotp.core.client.sound.resolvebgm.ResolveBgmChoice): the Stand's own OST, none, or
		 * the name of an audio file in the resolve_bgm folder beside this file.
		 */
		public String resolveBgm = ResolveBgmChoice.STAND_OST;
		/** Its volume in percent, on top of the Records slider. */
		public int resolveBgmVolume = ResolveBgmChoice.DEFAULT_VOLUME;
		public boolean screenSplash = false;
		/** Hit feel (rotp.core.client.hitfeel.HitFeel): off by default, as neither 1.16 nor the official port had it. */
		public boolean hitStop = false;
		public float hitStopStrength = DEFAULT_HIT_FEEL_STRENGTH;
		public boolean cameraShake = false;
		public float cameraShakeStrength = DEFAULT_HIT_FEEL_STRENGTH;
		/** How many ticks before a fated moment its gold phantom appears (rotp.core.api.phantom.PhantomMoments). */
		public int phantomMomentLeadTicks = PhantomMoments.DEFAULT_LEAD_TICKS;
		public SoulAscensionStyle soulAscensionStyle = SoulAscensionStyle.DEFAULT;
		public boolean toggleDisableHotbars = false;
		public boolean tutorialEnabled = true;
		/** Where the player moved HUD elements to (the HUD layout editor); an element with no entry sits at its default. */
		public HudLayoutSettings hudLayout = new HudLayoutSettings();
		/** The skin picked ahead for each Stand, put on when it is gained with none chosen (StandSkinPresets). */
		public StandSkinPresets standSkinPresets = new StandSkinPresets();

		public boolean thirdPersonHamonAura = true;
		public boolean firstPersonHamonAura = true;
		public boolean hamonAuraBlur = false;

		public ClothesArmorPriority clothesArmorPriority = ClothesArmorPriority.CLOTHES;

		public final PlayerClientBroadcastedSettings broadcasted = new PlayerClientBroadcastedSettings();

		private void sanitize() {
			standTransparency = clampTransparency(standTransparency);
			standOthersTransparency = clampTransparency(standOthersTransparency);
			hitStopStrength = clampUnit(hitStopStrength);
			cameraShakeStrength = clampUnit(cameraShakeStrength);
			if (standAura == null) {
				standAura = new StandAuraSettings();
			}
			standAura.sanitize();
			if (clothesArmorPriority == null) {
				clothesArmorPriority = ClothesArmorPriority.CLOTHES;
			}
			if (resolveHudLayout == null) {
				resolveHudLayout = ResolveHudLayout.STRIP;
			}
			if (leapIcon == null) {
				leapIcon = LeapIconMode.WHILE_RECHARGING;
			}
			// a name this version does not know reads as null
			if (hudBarNumbers == null) {
				hudBarNumbers = HudBarNumbers.ON_CHANGE;
			}
			if (uiStyle == null) {
				uiStyle = UiStyle.NEW;
			}
			// a saved name that is not a file of the folder itself (a path, an unknown kind of file) plays the Stand's OST
			if (!ResolveBgmChoice.isValid(resolveBgm)) {
				resolveBgm = ResolveBgmChoice.STAND_OST;
			}
			resolveBgmVolume = Math.max(0, Math.min(100, resolveBgmVolume));
			if (standInView == null) {
				standInView = StandInView.DEFAULT;
			}
			classicStandObstruction = standInView != StandInView.TRANSLUCENT;
			standOutline = standInView == StandInView.OUTLINE;
			if (barrageAfterimageStyle == null) {
				barrageAfterimageStyle = BarrageAfterimageStyle.DEFAULT;
			}
			phantomMomentLeadTicks = Math.max(PhantomMoments.MIN_LEAD_TICKS,
					Math.min(PhantomMoments.MAX_LEAD_TICKS, phantomMomentLeadTicks));
			if (soulAscensionStyle == null) {
				soulAscensionStyle = SoulAscensionStyle.DEFAULT;
			}
			if (hudLayout == null) {
				hudLayout = new HudLayoutSettings();
			}
			hudLayout.sanitize();
			if (standSkinPresets == null) {
				standSkinPresets = new StandSkinPresets();
			}
			standSkinPresets.sanitize();
		}

		/** Turned back on, the tutorial shows all its tips again (TutorialProgress): the official version's "Reset Tutorial". */
		public void setTutorialEnabled(boolean enabled) {
			if (enabled && !tutorialEnabled) {
				TutorialProgress.resetCurrent();
			}
			tutorialEnabled = enabled;
		}

		private static float clampTransparency(float transparency) {
			if (!Float.isFinite(transparency)) {
				return DEFAULT_STAND_TRANSPARENCY;
			}
			return Math.max(0.0F, Math.min(100.0F, transparency));
		}

		private static float clampUnit(float strength) {
			return Float.isFinite(strength) ? Math.max(0.0F, Math.min(1.0F, strength)) : DEFAULT_HIT_FEEL_STRENGTH;
		}
	}

	/**
	 * The HUD layout: per element id ({@code namespace:path}) the offset of its pivot from its anchor in GUI pixels and its
	 * scale. Ids of modules not loaded now are kept as they are, for when the module comes back.
	 */
	public static class HudLayoutSettings {
		public static final int VERSION = 1;
		public static final float MIN_SCALE = 0.5F;
		public static final float MAX_SCALE = 2.0F;
		public static final int MAX_OFFSET = 4096;
		private static final Logger LOGGER = LogUtils.getLogger();
		private static boolean newerVersionLogged;

		public int version = VERSION;
		public Map<String, HudPlacement> elements = new TreeMap<>();

		void sanitize() {
			if (version > VERSION && !newerVersionLogged) {
				newerVersionLogged = true;
				LOGGER.warn("The HUD layout was saved by a newer version ({}); its entries are kept as they are", version);
			}
			if (version < 1) {
				version = VERSION;
			}
			Map<String, HudPlacement> kept = new TreeMap<>();
			if (elements != null) {
				for (Map.Entry<String, HudPlacement> entry : elements.entrySet()) {
					HudPlacement placement = entry.getValue();
					if (isValidKey(entry.getKey()) && placement != null && Float.isFinite(placement.scale)) {
						placement.scale = Math.max(MIN_SCALE, Math.min(MAX_SCALE, placement.scale));
						placement.scale = Math.round(placement.scale * 10000) / 10000.0F;
						placement.dx = Math.max(-MAX_OFFSET, Math.min(MAX_OFFSET, placement.dx));
						placement.dy = Math.max(-MAX_OFFSET, Math.min(MAX_OFFSET, placement.dy));
						kept.put(entry.getKey(), placement);
					}
				}
			}
			elements = kept;
		}

		/** An element back at its default place: no entry under its id, nor under an id it was saved under before. */
		public static void reset(Map<String, HudPlacement> elements, String id, Collection<String> aliases) {
			elements.remove(id);
			aliases.forEach(elements::remove);
		}

		/** Every element back at its default place, those of modules not loaded now too. */
		public void resetAll() {
			elements.clear();
		}

		/** A deep copy, for an editor's draft. */
		public Map<String, HudPlacement> copyElements() {
			Map<String, HudPlacement> copy = new TreeMap<>();
			if (elements != null) {
				elements.forEach((id, placement) -> copy.put(id, placement.copy()));
			}
			return copy;
		}

		/** Lowercase {@code namespace:path}, the characters of a resource location. */
		public static boolean isValidKey(String key) {
			return key != null && key.matches("[a-z0-9_.-]+:[a-z0-9_./-]+");
		}
	}

	public static class HudPlacement {
		public int dx;
		public int dy;
		public float scale = 1.0F;

		public HudPlacement() {}

		public HudPlacement(int dx, int dy, float scale) {
			this.dx = dx;
			this.dy = dy;
			this.scale = scale;
		}

		public HudPlacement copy() {
			return new HudPlacement(dx, dy, scale);
		}

		@Override
		public boolean equals(Object other) {
			return other instanceof HudPlacement placement && placement.dx == dx && placement.dy == dy
					&& Float.compare(placement.scale, scale) == 0;
		}

		@Override
		public int hashCode() {
			return (dx * 31 + dy) * 31 + Float.hashCode(scale);
		}

		@Override
		public String toString() {
			return "HudPlacement[dx=" + dx + ", dy=" + dy + ", scale=" + scale + "]";
		}
	}



	public static void edit(Consumer<Settings> edit, boolean broadcast) {
		getInstance().editSettings(edit, broadcast);
	}

	@Deprecated
	public void editSettings(Consumer<Settings> edit) {
		editSettings(edit, false);
	}

	public void editSettings(Consumer<Settings> edit, boolean broadcast) {
		edit.accept(settings);
		settings.sanitize();
		if (broadcast) {
			settings.broadcasted.broadcastToServer();
		}
		save();
	}

	public static Settings getSettingsReadOnly() {
		return getInstance().settings;
	}



	private static final Logger LOGGER = LogUtils.getLogger();
	public void load() {
		File path = optionsFile;
		if (!path.exists()) {
			LOGGER.info("Client settings file is missing; writing defaults to {}", path);
			save();
			return;
		}
		if (path.length() == 0) {
			LOGGER.warn("Client settings file is empty; recreating defaults at {}", path);
			backupInvalidSettings(path, "empty file");
			save();
			return;
		}

		String text;
		try {
			text = new String(java.nio.file.Files.readAllBytes(path.toPath()), Charsets.UTF_8);
		}
		catch (IOException unreadable) {
			// the file may be sound and only unreadable now (another program's lock, its permissions): kept as it is
			keepUnreadFile = true;
			LOGGER.error("Could not read mod client settings; using defaults and leaving {} as it is", path, unreadable);
			return;
		}
		try {
			JsonElement element = gson.fromJson(text, JsonElement.class);
			if (element == null || !element.isJsonObject()) {
				backupInvalidSettings(path, "not a JSON object");
				save();
				return;
			}
			Settings deserialized = gson.fromJson(mergeSettingsWithDefaults(element.getAsJsonObject()), settings.getClass());
			if (deserialized != null) {
				deserialized.sanitize();
				this.settings = deserialized;
			}
		}
		catch (Exception exception) {
			backupInvalidSettings(path, exception.getClass().getSimpleName());
			LOGGER.error("Failed to load mod client settings", (Throwable) exception);
			save();
		}
	}

	private JsonObject mergeSettingsWithDefaults(JsonObject loadedSettings) {
		JsonObject mergedSettings = gson.toJsonTree(new Settings()).getAsJsonObject();
		mergeJsonObjects(mergedSettings, normalizeStandDisplaySettings(migrateLegacyStandDisplaySettings(loadedSettings)));
		return mergedSettings;
	}

	private JsonObject migrateLegacyStandDisplaySettings(JsonObject loaded) {
		JsonObject migrated = loaded.deepCopy();
		migrateInversePercentage(migrated, "standOpacity", "standTransparency");
		migrateInversePercentage(migrated, "standOthersOpacity", "standOthersTransparency");
		// standInView replaced these three; everybody starts with its default (the owner, 12-23)
		migrated.remove("standObstructionMode");
		migrated.remove("classicStandObstruction");
		migrated.remove("standOutline");
		migrated.remove("standOpacity");
		migrated.remove("standOthersOpacity");
		migrateSoulAscensionStyle(migrated);
		return migrated;
	}

	// A file without standFadeAtCamera is of a version whose default was the pixel look and stood in every file: it gives way
	// to the new default once (the owner, 12-31). A file saved since then keeps the look it names.
	private static void migrateSoulAscensionStyle(JsonObject migrated) {
		JsonElement style = migrated.get("soulAscensionStyle");
		if (!migrated.has("standFadeAtCamera") && style != null && style.isJsonPrimitive()
				&& SoulAscensionStyle.PIXEL.name().equals(style.getAsString())) {
			migrated.remove("soulAscensionStyle");
		}
	}

	private JsonObject normalizeStandDisplaySettings(JsonObject settings) {
		normalizeTransparencyField(settings, "standTransparency");
		normalizeTransparencyField(settings, "standOthersTransparency");
		// a value of the wrong kind is dropped alone, as Gson would refuse the whole file over it; an unknown name reads as null
		JsonElement inView = settings.get("standInView");
		if (inView != null && !(inView.isJsonPrimitive() && inView.getAsJsonPrimitive().isString())) {
			settings.remove("standInView");
		}
		normalizeBooleanField(settings, "standFadeAtCamera");
		normalizeBooleanField(settings, "standFadeInView");
		normalizeBooleanField(settings, "compactStandHotbar");
		if (settings.has("broadcasted") && settings.get("broadcasted").isJsonObject()) {
			normalizeBooleanField(settings.getAsJsonObject("broadcasted"), "standAttackTargetLock");
			normalizeBooleanField(settings.getAsJsonObject("broadcasted"), "standAimAssist");
			normalizeBooleanField(settings.getAsJsonObject("broadcasted"), "standBreaksBlocks");
			normalizeBooleanField(settings.getAsJsonObject("broadcasted"), "standPicksUpItems");
			normalizeBooleanField(settings.getAsJsonObject("broadcasted"), "standMovesBeyondEffectiveRange");
		}
		StandAuraSettings.normalize(settings);
		normalizeHudLayout(settings);
		normalizeResolveBgm(settings);
		StandSkinPresets.normalize(settings);
		return settings;
	}

	// a Resolve music value of the wrong kind is dropped alone, as Gson would refuse the whole file over it
	private void normalizeResolveBgm(JsonObject settings) {
		JsonElement music = settings.get(ResolveBgmChoice.KEY);
		if (music != null && !(music.isJsonPrimitive() && music.getAsJsonPrimitive().isString())) {
			settings.remove(ResolveBgmChoice.KEY);
		}
		if (settings.has(ResolveBgmChoice.VOLUME_KEY)) {
			Float volume = readFiniteFloat(settings.get(ResolveBgmChoice.VOLUME_KEY));
			if (volume == null) {
				settings.remove(ResolveBgmChoice.VOLUME_KEY);
			}
			else {
				settings.addProperty(ResolveBgmChoice.VOLUME_KEY, Math.round(Math.max(0, Math.min(100, volume))));
			}
		}
	}

	// a broken HUD layout entry is dropped alone: it must not cost the player the rest of the file
	private void normalizeHudLayout(JsonObject settings) {
		JsonElement layout = settings.get("hudLayout");
		if (layout == null) {
			return;
		}
		if (!layout.isJsonObject()) {
			settings.remove("hudLayout");
			return;
		}
		JsonObject layoutObject = layout.getAsJsonObject();
		Float version = readFiniteFloat(layoutObject.get("version"));
		if (layoutObject.has("version") && (version == null || version != Math.rint(version))) {
			layoutObject.remove("version");
		}
		JsonElement elements = layoutObject.get("elements");
		if (elements == null) {
			return;
		}
		if (!elements.isJsonObject()) {
			layoutObject.remove("elements");
			return;
		}
		JsonObject kept = new JsonObject();
		for (Entry<String, JsonElement> entry : elements.getAsJsonObject().entrySet()) {
			JsonObject placement = readHudPlacement(entry.getValue());
			if (placement != null) {
				kept.add(entry.getKey(), placement);
			}
		}
		layoutObject.add("elements", kept);
	}

	/** An entry with its offsets whole and in range, or null when a value there is not a finite number. */
	private JsonObject readHudPlacement(JsonElement value) {
		if (value == null || !value.isJsonObject()) {
			return null;
		}
		JsonObject placement = value.getAsJsonObject();
		Float dx = placement.has("dx") ? readFiniteFloat(placement.get("dx")) : Float.valueOf(0);
		Float dy = placement.has("dy") ? readFiniteFloat(placement.get("dy")) : Float.valueOf(0);
		Float scale = placement.has("scale") ? readFiniteFloat(placement.get("scale")) : Float.valueOf(1);
		if (dx == null || dy == null || scale == null) {
			return null;
		}
		JsonObject normalized = new JsonObject();
		normalized.addProperty("dx", clampHudOffset(dx));
		normalized.addProperty("dy", clampHudOffset(dy));
		normalized.addProperty("scale", Math.max(HudLayoutSettings.MIN_SCALE, Math.min(HudLayoutSettings.MAX_SCALE, scale)));
		return normalized;
	}

	private static int clampHudOffset(float offset) {
		return Math.round(Math.max(-HudLayoutSettings.MAX_OFFSET, Math.min(HudLayoutSettings.MAX_OFFSET, offset)));
	}

	private void migrateInversePercentage(JsonObject migrated, String legacyKey, String newKey) {
		if (migrated.has(newKey) || !migrated.has(legacyKey)) {
			return;
		}
		Float legacyValue = readFiniteFloat(migrated.get(legacyKey));
		if (legacyValue != null) {
			migrated.addProperty(newKey, 100.0F - clampPercentage(legacyValue));
		}
	}

	private Float readFiniteFloat(JsonElement value) {
		if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
			return null;
		}
		float number = value.getAsFloat();
		return Float.isFinite(number) ? number : null;
	}

	private Boolean readBoolean(JsonElement value) {
		if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean()) {
			return null;
		}
		return value.getAsBoolean();
	}

	private float clampPercentage(float value) {
		return Math.max(0.0F, Math.min(100.0F, value));
	}

	private void normalizeTransparencyField(JsonObject settings, String key) {
		if (!settings.has(key)) {
			return;
		}
		Float value = readFiniteFloat(settings.get(key));
		if (value == null) {
			settings.remove(key);
			return;
		}
		settings.addProperty(key, clampPercentage(value));
	}

	private void normalizeBooleanField(JsonObject settings, String key) {
		if (!settings.has(key)) {
			return;
		}
		Boolean value = readBoolean(settings.get(key));
		if (value == null) {
			settings.remove(key);
			return;
		}
		settings.addProperty(key, value);
	}

	private static void mergeJsonObjects(JsonObject target, JsonObject source) {
		for (Entry<String, JsonElement> entry : source.entrySet()) {
			JsonElement current = target.get(entry.getKey());
			JsonElement incoming = entry.getValue();
			if (current != null && current.isJsonObject() && incoming != null && incoming.isJsonObject()) {
				mergeJsonObjects(current.getAsJsonObject(), incoming.getAsJsonObject());
			}
			else {
				target.add(entry.getKey(), incoming);
			}
		}
	}

	private void backupInvalidSettings(File path, String reason) {
		try {
			if (path.exists()) {
				File parent = path.getParentFile() != null ? path.getParentFile() : path.getAbsoluteFile().getParentFile();
				File backup = new File(parent, path.getName() + ".invalid-" + System.currentTimeMillis() + ".bak");
				Files.copy(path, backup);
				LOGGER.warn("Backed up invalid client settings ({}) to {}", reason, backup);
			}
		}
		catch (Exception exception) {
			LOGGER.error("Failed to back up invalid client settings", (Throwable) exception);
		}
	}

	public void save() {
		save(settings);
	}

	/** Applies the same validated field assignments to the live settings only after saving succeeds. */
	public boolean tryEditSettings(Consumer<Settings> assignValues) {
		Settings candidate;
		try {
			candidate = gson.fromJson(gson.toJsonTree(settings), Settings.class);
			assignValues.accept(candidate);
		}
		catch (RuntimeException exception) {
			LOGGER.error("Failed to prepare mod client settings", exception);
			return false;
		}
		if (!save(candidate)) {
			return false;
		}
		assignValues.accept(settings);
		settings.sanitize();
		return true;
	}

	private boolean save(Settings settings) {
		if (keepUnreadFile) {
			LOGGER.warn("Not saving mod client settings over {}, which could not be read", optionsFile);
			return false;
		}
		File tempFile = null;
		try {
			settings.sanitize();
			File parent = optionsFile.getAbsoluteFile().getParentFile();
			if (parent != null && !parent.isDirectory() && !parent.mkdirs() && !parent.isDirectory()) {
				throw new IOException("Failed to create settings directory: " + parent);
			}
			tempFile = File.createTempFile(optionsFile.getName(), ".tmp", parent);
			try (BufferedWriter writer = FileSystemUtil.newWriterMkDir(tempFile, Charsets.UTF_8)) {
				gson.toJson(settings, writer);
			}
			replaceSettingsFile(tempFile, optionsFile);
			tempFile = null;
			return true;
		}
		catch (Exception exception) {
			LOGGER.error("Failed to save mod client settings", (Throwable) exception);
			return false;
		}
		finally {
			if (tempFile != null && tempFile.exists() && !tempFile.delete()) {
				LOGGER.warn("Failed to delete temporary client settings file {}", tempFile);
			}
		}
	}

	private void replaceSettingsFile(File source, File destination) throws IOException {
		try {
			java.nio.file.Files.move(source.toPath(), destination.toPath(),
					StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
		}
		catch (AtomicMoveNotSupportedException exception) {
			java.nio.file.Files.move(source.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING);
		}
	}



	private static ClientModSettings instance;
	private final File optionsFile;
	private final Gson gson;
	private Settings settings = new Settings();
	private boolean keepUnreadFile;

	public static void init(File optionsFile) {
		if (instance == null || !sameOptionsFile(instance.optionsFile, optionsFile)) {
			instance = new ClientModSettings(optionsFile);
		}
	}

	private static boolean sameOptionsFile(File first, File second) {
		try {
			return first.getCanonicalFile().equals(second.getCanonicalFile());
		}
		catch (IOException exception) {
			return first.getAbsoluteFile().equals(second.getAbsoluteFile());
		}
	}

	private ClientModSettings(File optionsFile) {
		this.optionsFile = optionsFile;
		this.gson = new GsonBuilder().setPrettyPrinting().create();
		load();
	}

	public static ClientModSettings getInstance() {
		return instance;
	}

	/** The folder of the settings file, where other client files of the mod sit beside it. */
	public File directory() {
		return optionsFile.getAbsoluteFile().getParentFile();
	}

	/** Loads a settings file as the game would, without making it the game's settings; writes defaults to a missing file. */
	@ApiStatus.Internal
	public static Settings readDetached(File optionsFile) {
		return new ClientModSettings(optionsFile).settings;
	}
}
