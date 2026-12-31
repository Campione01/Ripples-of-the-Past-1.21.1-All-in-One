package rotp.core.config.editor.client;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;

import javax.annotation.Nullable;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

import net.minecraft.resources.ResourceLocation;
import rotp.core.JojoModConfig;
import rotp.core.client.sound.resolvebgm.ResolveBgmChoice;
import rotp.core.client.ui.utils.SearchQuery;
import rotp.core.config.client.StandAuraSettings;
import rotp.core.config.client.StandInView;
import rotp.core.config.editor.AddonConfigKeys;
import rotp.core.config.editor.ConfigEntry;
import rotp.core.config.editor.StandConfigKeys;
import rotp.core.config.editor.ConfigEntry.Bounds;
import rotp.core.config.editor.ConfigEntry.Kind;
import rotp.core.config.editor.ConfigEntry.Side;
import rotp.core.impl.stands.goldexperience.returneffect.LifeformReturnConfig;

/**
 * What the settings screen makes of a catalog entry: which widget, which section, which text. It reads only the entry,
 * so a key added to either store gets a working row without code here; the lists below only give known keys a place.
 */
public final class ConfigWidgetRules {
	public enum WidgetKind { TOGGLE, SLIDER, NUMBER, CYCLE, TEXT, LIST, CHECKLIST, COLOR }

	public record Section(String id, List<ConfigEntry> entries) {}

	/** One add-on's settings on one page, its own groups in the order of its file. */
	public record Block(String modId, List<Group> groups) {
		public List<String> keys() {
			return groups.stream().flatMap(group -> group.entries().stream()).map(ConfigEntry::key).toList();
		}
	}

	/** A group's dotted path inside its add-on; empty for the values at the top of the file. */
	public record Group(String path, List<ConfigEntry> entries) {}

	/**
	 * One Stand's card on the Stands page: its groups, named ones ({@link #CARD_GROUPS}) first and then its add-on's own
	 * (a path {@code <modid>/<group>}), and the settings of an add-on of several Stands, which each of them shows.
	 */
	public record StandBlock(ResourceLocation standId, List<Group> groups, @Nullable Block shared, int sharedBy) {
		public List<String> keys() {
			List<String> keys = new ArrayList<>();
			groups.forEach(group -> group.entries().forEach(entry -> keys.add(entry.key())));
			if (shared != null) {
				keys.addAll(shared.keys());
			}
			return keys;
		}

		/** @deprecated kept for add-ons built against the former record; use {@link #shared()}. */
		@Deprecated
		public @Nullable Block addon() {
			return shared;
		}

		/** @deprecated kept for add-ons built against the former record; use {@link #sharedBy()}. */
		@Deprecated
		public int addonStands() {
			return sharedBy;
		}
	}

	/** The groups of a Stand's own rows, in the order of the page. */
	public static final List<String> STAND_GROUPS = List.of("obtaining", "stats", "shares", "blocks", "special");
	/** A card's named groups in the order of the page: the client's own display first, as it is this computer's. */
	public static final List<String> CARD_GROUPS = List.of(StandConfigBindings.CLIENT_DISPLAY, "obtaining", "stats", "shares",
			"blocks", "special", "lifeform_return", "interplay", "spin_compat");

	private record SectionRule(String id, List<String> leaves, @Nullable String prefix) {}

	public static final String OTHER_SECTION = "other";
	public static final String STAND_AURA_SECTION = "stand_aura";
	public static final String SECTION_TEXT = "jojo_ripples.config.section.";
	public static final String OPTION_TEXT = "jojo_ripples.config.option.";
	public static final String CLIENT_TEXT = "jojo_ripples.config.client.";
	// JojoModConfig.BodyScale's section of the COMMON file
	private static final String BODY_SCALE = "standBodyScale.";

	// The HUD layout's version is the file format's, not a setting: the layout itself is edited on its own screen. So is the
	// Stand skin presets' version, the presets being picked on the Stand skins tab.
	private static final Set<String> HIDDEN = Set.of("hudLayout.version", "standSkinPresets.version");

	// A row that a StandConfigBindings rule names a section for goes there: these lists only order rows. A Stand's row is
	// listed where it goes when its Stand is not there (phantomMomentLeadTicks, the world's Stand rules).
	private static final List<SectionRule> CLIENT_SECTIONS = List.of(
			section("effects", "characterVoiceLines", ResolveBgmChoice.KEY, ResolveBgmChoice.VOLUME_KEY, "menacingParticles",
					"ownAfkMenacingFirstPerson", "screenSplash", "hitStop",
					"hitStopStrength", "cameraShake", "cameraShakeStrength", "resolveShaders", "soulAscensionStyle", "phantomMomentLeadTicks"),
			section("hud", "uiStyle", "showLockedSlots", "compactStandHotbar", "standExpBar", "hudBarNumbers", "resolveHudLayout", "leapIcon",
					"showBreakBlocksToggle", "showPickUpItemsToggle", "showBeyondRangeToggle", "standStatsTranslucency", "standStatsInvertBnW"),
			section("controls", "abilitySelectionWheel", "abilitySelectionScroll", "releaseToUseAbility", "toggleDisableHotbars",
					"tutorialEnabled"),
			section("your_stand", "broadcasted.standSide", "broadcasted.noStandAbilityCooldown",
					"broadcasted.standAttackTargetLock", "broadcasted.standAimAssist", "broadcasted.standBreaksBlocks",
					"broadcasted.standPicksUpItems", "broadcasted.standMovesBeyondEffectiveRange"),
			section("stand_display", "standMotionTilt", "standAimMarker", "standTransparency", "standOthersTransparency",
					"standInView", "standFadeInView", "standFadeAtCamera", "barrageAfterimageStyle"),
			section("time_stop_client", "timeStopAnimation", "rotp_time_stop_number/timestop_bar.colorPreset",
					"rotp_time_stop_number/timestop_bar.textColor", "rejojo/Ripples of the Past Reworked.enableNewTSIcons"),
			section("hamon_vampire", "thirdPersonHamonAura", "firstPersonHamonAura", "hamonAuraBlur",
					"broadcasted.vampireGlowingEyes"),
			section("clothes", "clothesArmorPriority"),
			new SectionRule(STAND_AURA_SECTION, List.of("standAura.enabled", "standAura.mode", "standAura.style", "standAura.target",
					"standAura.colorSource", "standAura.customColor", "standAura.flowSpeed", "standAura.reactToMovement"), "standAura."));

	private static final String INTERPLAY = "jojo_ripples/interplay.";

	private static final List<SectionRule> SERVER_SECTIONS = List.of(
			section("stand", "skipStandProgression", "standExpMultiplier", "resolveLvlPoints", "standPowerMultiplier",
					"standResistanceMultiplier", "standStamina", "standBodyThroughWalls", "strictMeleeStandDistance",
					"limitMeleeStandReach", "puppetOnPlayers", "soulAscension", "soulAscensionSkip",
					"rotp_nextalbum/Stand Settings.unyieldingForSoulUsers", "standOxygenTankTicks", "standAbilityFatigueOverrides",
					"powerAbilityGuards"),
			section("keep_on_death", "keepStandOnDeath", "keepVampirismOnDeath", "keepHamonOnDeath", "dropStandDisc",
					"playersCanEjectStandDisc"),
			section("arrows", "standArrowMode", "bannedStands", "playerArrowPoolBlacklist", "standXpCostInitial", "standXpCostIncrease",
					"arrowDurability", "arrowDurabilityBeetle"),
			section("uniqueness", "uniquePlayerStands", "mobsAvoidPlayerStands", "excludeDiscStands", "discRecords", "appearedStands",
					"multiplayerMode", "standIdentity",
					"offlinePlayersHold", "offlineHoldExpiryDays", "reservationsCountAsHeld", "mobRuleScope",
					"fixedStandMobsWhenBlocked", "revealHolderToPlayers", "operatorOverride", "refundArrowLevelsOnRefusal"),
			section("time_stop", "timeStopRangeChunks", "timeStopChargeSeconds", "timeStopWindupPush", "timeStopDamageMultiplier",
					"ownerMovementMode", "ownerVehicleMode", "frozenEntityContact",
					"frozenPlayersCanSee", "endermenBeyondTimeSpace", "maxSuspensions", "tempCancelOpenerTicks",
					"holdWindowSeconds", "extraCooldownSeconds"),
			section("interplay", INTERPLAY + "disabledRules", INTERPLAY + "fire_light", INTERPLAY + "fire_melt",
					INTERPLAY + "fire_prime_tnt", INTERPLAY + "fire_stand_furnace", INTERPLAY + "cold_freeze", INTERPLAY + "cold_douse",
					INTERPLAY + "water_douse", INTERPLAY + "water_hydrate", INTERPLAY + "water_soak", INTERPLAY + "water_fill",
					INTERPLAY + "sun_weakness", INTERPLAY + "barrage_creeper_daze", INTERPLAY + "wall_slam", INTERPLAY + "stand_redstone",
					INTERPLAY + "beyond_calamity"),
			section("hamon", "hamonPointsMultiplier", "hamonDamageMultiplier", "breathingTrainingMultiplier",
					"breathingTrainingDeterioration", "breathingHamonStatGap", "hamonEnergyTicksDown", "mixHamonTechniques",
					"techniqueSkillRequirements"),
			section("vampirism", "maxBloodMultiplier", "bloodDrainMultiplier", "bloodTickDown", "bloodHealCost",
					"vampiresAggroMobs", "undeadMobsSunDamage", "vampirismCuringDuration"),
			new SectionRule("world", List.of("hamonTempleSpawn", "hamonTempleSpacingChunks", "hamonTempleSeparationChunks",
					"meteoriteSpawn", "meteoriteSpacingChunks", "meteoriteSeparationChunks",
					"pillarManTempleSpawn", "pillarManTempleSpacingChunks", "pillarManTempleSeparationChunks", "lifeClassifierExceptions",
					"saveDestroyedBlocks", "spawnCocoJumboTurtle", "cocoJumboTurtleChance", "goldExperienceLifeformExceptions",
					"goldExperience.lifeformAllowUndead", "plantSpread", "plantSpreadRate"), LifeformReturnConfig.SECTION + "."),
			section("loot", "suspiciousBlockFirstArrowChance", "suspiciousBlockArrowChance", "suspiciousBlockBeetleArrowChance",
					"desertPyramidBeetleArrowChance", "jungleTempleStoneMaskChance", "redstoneOreAjaStoneChance", "redstoneOreSuperAjaChance",
					"weaponsmithTommyGunChance", "fishingRedCoffinChance"),
			new SectionRule("body_scale", List.of("enableBodyScale", "scaleBodyBaseAttributes", "scaleIncomingDamage",
					"enlargementSymmetricDamageTaken", "scaleNonStandPowers", "scaleNonStandSkillDamage", "speciesScalesStandSize",
					"speciesScalesStandStats", "largeSpeciesThreshold", "vanillaBabyStatScale", "vanillaBabyVisualScale",
					"maidMarriageStageStatScales", "maidMarriageStageVisualScales", "statShrinkFloor", "growthSoftCap",
					"growthSoftOverflow", "incomingDamageMaxMultiplier", "momentumDamageMaxMultiplier", "attackSpeedFloor",
					"smallBodyBlockBreaking", "smallBodyFullBlockRank", "smallBodyHalfBlockRank", "smallBodyDecorationRank",
					"smallBodyHumanBaselinePower", "smallBodyHumanBaselineSpeed", "smallBodyBreakSpeedA", "smallBodyBreakSpeedB",
					"smallBodyBreakSpeedC", "smallBodyBreakSpeedD", "smallBodyBreakSpeedE",
					"meleeImpulse", "standScaleMin", "standScaleMax", "reachAndMoveScaleMin", "reachAndMoveScaleMax",
					"reachAndMoveExponent", "projectileScaleMin", "projectileScaleMax", "projectileExponent", "fxScaleMin",
					"fxScaleMax", "rangeScaleMin", "rangeScaleMax", "rangeExponent", "standSpeedScaleMin", "standSpeedScaleMax",
					"standSpeedExponent", "giantClearance", "approachDistanceMin", "approachDistanceMax", "mobTargetScaleMin",
					"mobTargetScaleMax", "comboScaleMin", "comboScaleMax", "bodyScaleExemptStands"), BODY_SCALE),
			section("history", "wholeWorldEnabled", "maxMemoryMiB", "maxEntitiesAtMark", "maxSessions", "chainMaxMemoryMiB",
					"pendingMaxMiB", "rewindSavedData", "savedDataDenyList", "fateMaxMemoryMiB", "fateModDataDenyList"),
			// add-on rows of rules that no single Stand owns: whole add-ons' worth, in their own groups
			section("spin"),
			section("sbr_world"));

	private static final Set<String> LISTS_OF_IDS = Set.of("bannedStands", "playerArrowPoolBlacklist");
	// One value per difficulty, in the order the game reads them: VampirismUtil.difficultyValue.
	private static final Set<String> BY_DIFFICULTY = Set.of("maxBloodMultiplier", "bloodDrainMultiplier", "bloodTickDown", "bloodHealCost");
	private static final List<String> DIFFICULTY_LABELS = List.of("options.difficulty.peaceful", "options.difficulty.easy",
			"options.difficulty.normal", "options.difficulty.hard");

	// the fade and the aura's own colour work with one choice of the row above them (ENABLED_BY_CHOICE):
	// StandDisplaySettingsScreen.updateControls, StandAuraColors.own. These
	// body size rows do nothing with the switch above them off: EntityBodyScaleApplier, StandUserSize.power. Nor do the hit feel
	// strengths (HitFeel.Options), nor how rare a structure or Coco Jumbo is with its generation or his spawning off.
	private static final Map<String, String> ENABLED_BY = Map.ofEntries(Map.entry("standFadeInView", "standInView"),
			Map.entry("standAura.customColor", "standAura.colorSource"),
			Map.entry("hitStopStrength", "hitStop"), Map.entry("cameraShakeStrength", "cameraShake"),
			Map.entry(BODY_SCALE + "enlargementSymmetricDamageTaken", BODY_SCALE + "scaleIncomingDamage"),
			Map.entry(BODY_SCALE + "incomingDamageMaxMultiplier", BODY_SCALE + "scaleIncomingDamage"),
			Map.entry(BODY_SCALE + "momentumDamageMaxMultiplier", BODY_SCALE + "scaleIncomingDamage"),
			Map.entry(BODY_SCALE + "attackSpeedFloor", BODY_SCALE + "scaleBodyBaseAttributes"),
			Map.entry(BODY_SCALE + "meleeImpulse", BODY_SCALE + "scaleBodyBaseAttributes"),
			Map.entry(BODY_SCALE + "scaleNonStandSkillDamage", BODY_SCALE + "scaleNonStandPowers"),
			Map.entry("cocoJumboTurtleChance", "spawnCocoJumboTurtle"),
			Map.entry("plantSpreadRate", "plantSpread"),
			Map.entry("Structures Spawn.hamonTempleSpacingChunks", "Structures Spawn.hamonTempleSpawn"),
			Map.entry("Structures Spawn.hamonTempleSeparationChunks", "Structures Spawn.hamonTempleSpawn"),
			Map.entry("Structures Spawn.meteoriteSpacingChunks", "Structures Spawn.meteoriteSpawn"),
			Map.entry("Structures Spawn.meteoriteSeparationChunks", "Structures Spawn.meteoriteSpawn"),
			Map.entry("Structures Spawn.pillarManTempleSpacingChunks", "Structures Spawn.pillarManTempleSpawn"),
			Map.entry("Structures Spawn.pillarManTempleSeparationChunks", "Structures Spawn.pillarManTempleSpawn"),
			Map.entry("rotp_sp/Structures Spawn.instructorsHouseSpacingChunks", "rotp_sp/Structures Spawn.instructorsHouseSpawn"),
			Map.entry("rotp_sp/Structures Spawn.instructorsHouseSeparationChunks", "rotp_sp/Structures Spawn.instructorsHouseSpawn"),
			Map.entry("rotp_sbr_extras/camps.campSpacingChunks", "rotp_sbr_extras/camps.campSpawn"),
			Map.entry("rotp_sbr_extras/camps.campSeparationChunks", "rotp_sbr_extras/camps.campSpawn"),
			Map.entry("rotp_sbr_extras/camps.villagerCampWeight", "rotp_sbr_extras/camps.campSpawn"),
			Map.entry("rotp_sbr_extras/camps.banditCampWeight", "rotp_sbr_extras/camps.campSpawn"),
			Map.entry("rotp_sbr_extras/camps.abandonedVillagerCampWeight", "rotp_sbr_extras/camps.campSpawn"),
			Map.entry("rotp_sbr_extras/camps.abandonedBanditCampWeight", "rotp_sbr_extras/camps.campSpawn"));

	private static final Map<String, String> ENABLED_BY_CHOICE = Map.of("standFadeInView", StandInView.TRANSLUCENT.name(),
			"standAura.customColor", StandAuraSettings.ColorSource.CUSTOM.name());

	// the official screen's icons before a few rows' names, for both looks: a client row's by its key, a server row's by its
	// leaf, as the sections place it
	private static final Map<String, String> ICONS = Map.of("abilitySelectionWheel", "ability_selection_wheel",
			"standAimMarker", "stand_aim_marker", "broadcasted.vampireGlowingEyes", "vampire_glowing_eyes",
			"broadcasted.standBreaksBlocks", "stands_break_blocks", "dropStandDisc", "stand_disc", "standStamina", "stand_stamina");

	// What add-on titles wrap their name in, in the languages they ship. A list of names has no use for "... Configuration" on every line.
	private static final Pattern TITLE_BEFORE = Pattern.compile("^(?:Configuraci[oó]n|Configura[cç][aã]o|Настройки|Налаштування)\\s+(?:de\\s+|do\\s+|da\\s+)?");
	private static final Pattern TITLE_AFTER = Pattern.compile("\\s*(?:Configuration|附属配置|配置|设置|設定|设定|之設)$");
	private static final Pattern TITLE_MOD = Pattern.compile("^(?:RotP|PotP)\\s*[-:：]?\\s*");
	private static final Pattern DISPLAY_NAME_AFTER = Pattern.compile("\\s+(?:RotP\\s+)?(?:Addon|Stand)$");

	private ConfigWidgetRules() {}

	private static SectionRule section(String id, String... leaves) {
		return new SectionRule(id, List.of(leaves), null);
	}

	public static boolean isShown(ConfigEntry entry) {
		return !HIDDEN.contains(entry.key()) && !AddonConfigKeys.isHidden(entry.key());
	}

	public static Set<String> hiddenKeys() {
		return HIDDEN;
	}

	public static WidgetKind widgetKind(ConfigEntry entry) {
		return switch (entry.kind()) {
			case BOOLEAN -> WidgetKind.TOGGLE;
			case ENUM -> WidgetKind.CYCLE;
			case LIST -> isChecklist(entry) ? WidgetKind.CHECKLIST : WidgetKind.LIST;
			case STRING -> entry.choices().isEmpty() ? WidgetKind.TEXT : WidgetKind.CYCLE;
			case INTEGER, DECIMAL -> isColor(entry) ? WidgetKind.COLOR : sliderFits(entry) ? WidgetKind.SLIDER : WidgetKind.NUMBER;
		};
	}

	// a decimal slider gives a hand at least this many places, and its step is made finer for its default only up to ten
	// times as many: past that a hand cannot tell the places apart, so the slider holds the default instead
	private static final int SLIDER_PLACES = 50;
	private static final int FINEST_SLIDER_PLACES = 500;

	// A slider needs a range a hand can place a value in. A multiplier of 0 to 5000 whose useful values are 1 and 1.5 does not.
	private static boolean sliderFits(ConfigEntry entry) {
		Bounds bounds = entry.bounds();
		if (bounds == null || bounds.maximum() <= bounds.minimum()) {
			return false;
		}
		double range = bounds.maximum() - bounds.minimum();
		if (isPercent(entry)) {
			return true;
		}
		// the client's own wide sliders are percentages this file knows; an add-on's wide range is a rule like the server's
		return entry.kind() == Kind.INTEGER ? range <= 200 : range <= 10 || entry.side() == Side.CLIENT && !isAddon(entry);
	}

	/**
	 * A slider's step in its stored unit. A whole number steps by one and a Stand's share by five. A decimal steps by a round
	 * number (1, 2 or 5 times a power of ten) in the unit the player reads: the widest that gives a hand 50 places or more
	 * and that the default is a multiple of. When only a step for more than 500 places would be, the widest is kept and the
	 * slider stops on the default ({@link #sliderValue}).
	 */
	public static BigDecimal sliderStep(ConfigEntry entry) {
		// a Stand's share reads in fives: 0 to 500 is a hundred steps under a hand
		if (isPercent(entry)) {
			return BigDecimal.valueOf(5);
		}
		if (entry.kind() == Kind.INTEGER) {
			return BigDecimal.ONE;
		}
		ConfigUnits.Unit unit = ConfigUnits.of(entry);
		BigDecimal minimum = ConfigUnits.shown(unit, entry.bounds().minimum());
		BigDecimal maximum = ConfigUnits.shown(unit, entry.bounds().maximum());
		BigDecimal range = maximum.subtract(minimum).abs();
		BigDecimal widest = BigDecimal.ONE.scaleByPowerOfTen((int) Math.ceil(Math.log10(range.doubleValue())) + 1);
		while (steps(range, widest) < SLIDER_PLACES) {
			widest = finerStep(widest);
		}
		BigDecimal byDefault = ConfigUnits.shown(unit, entry.defaultValue());
		if (byDefault.compareTo(minimum) != 0 && byDefault.compareTo(maximum) != 0) {
			for (BigDecimal step = widest; steps(range, step) <= FINEST_SLIDER_PLACES; step = finerStep(step)) {
				if (byDefault.remainder(step).signum() == 0) {
					return ConfigUnits.stored(unit, step).stripTrailingZeros();
				}
			}
		}
		return ConfigUnits.stored(unit, widest).stripTrailingZeros();
	}

	private static double steps(BigDecimal range, BigDecimal step) {
		return range.divide(step, MathContext.DECIMAL64).doubleValue();
	}

	// the next round step down: 1, 0.5, 0.2, 0.1, 0.05...
	private static BigDecimal finerStep(BigDecimal step) {
		BigDecimal plain = step.stripTrailingZeros();
		return switch (plain.unscaledValue().intValueExact()) {
			case 1 -> new BigDecimal(BigInteger.valueOf(5), plain.scale() + 1);
			case 5 -> new BigDecimal(BigInteger.valueOf(2), plain.scale());
			default -> new BigDecimal(BigInteger.ONE, plain.scale());
		};
	}

	public static double sliderFraction(ConfigEntry entry, JsonElement value) {
		Bounds bounds = entry.bounds();
		double raw = new BigDecimal(value.getAsString()).doubleValue();
		return (raw - bounds.minimum()) / (bounds.maximum() - bounds.minimum());
	}

	/**
	 * The value under a hand at this place: the ends are the bounds, and the default stops the hand within half a step, or
	 * within half of one of the fewest places a slider gives when its steps are finer.
	 */
	public static JsonElement sliderValue(ConfigEntry entry, double fraction) {
		Bounds bounds = entry.bounds();
		BigDecimal minimum = BigDecimal.valueOf(bounds.minimum());
		BigDecimal maximum = BigDecimal.valueOf(bounds.maximum());
		BigDecimal snapped;
		if (fraction <= 0) {
			snapped = minimum;
		}
		else if (fraction >= 1) {
			snapped = maximum;
		}
		else {
			BigDecimal raw = BigDecimal.valueOf(bounds.minimum() + fraction * (bounds.maximum() - bounds.minimum()));
			BigDecimal step = sliderStep(entry);
			snapped = raw.divide(step, 0, RoundingMode.HALF_UP).multiply(step).max(minimum).min(maximum);
			BigDecimal byDefault = new BigDecimal(entry.defaultValue().getAsString());
			// a hand moves a pixel at a time and the narrowest row's slider runs 58 (ConfigRowList): a fiftieth is never stepped over
			BigDecimal hold = step.max(maximum.subtract(minimum).divide(BigDecimal.valueOf(SLIDER_PLACES), MathContext.DECIMAL64));
			if (raw.subtract(byDefault).abs().multiply(BigDecimal.TWO).compareTo(hold) < 0 && bounds.contains(byDefault.doubleValue())) {
				snapped = byDefault;
			}
		}
		return entry.kind() == Kind.INTEGER ? new JsonPrimitive(snapped.intValue()) : new JsonPrimitive(snapped.doubleValue());
	}

	/**
	 * The value an arrow key moves a slider to: the next of its steps that way, or the default when it lies between, or the
	 * bound at an end. A value between two steps goes to the nearer one that way.
	 */
	public static JsonElement sliderStepped(ConfigEntry entry, JsonElement value, boolean up) {
		Bounds bounds = entry.bounds();
		BigDecimal current = new BigDecimal(value.getAsString());
		BigDecimal step = sliderStep(entry);
		int way = up ? 1 : -1;
		// a stored 0.30000000000000004 is on the step 0.3
		BigDecimal places = current.divide(step, 9, RoundingMode.HALF_UP).setScale(0, up ? RoundingMode.FLOOR : RoundingMode.CEILING);
		BigDecimal next = places.add(BigDecimal.valueOf(way)).multiply(step);
		BigDecimal byDefault = new BigDecimal(entry.defaultValue().getAsString());
		if (byDefault.compareTo(current) * way > 0 && byDefault.compareTo(next) * way < 0 && bounds.contains(byDefault.doubleValue())) {
			next = byDefault;
		}
		next = next.max(BigDecimal.valueOf(bounds.minimum())).min(BigDecimal.valueOf(bounds.maximum()));
		return entry.kind() == Kind.INTEGER ? new JsonPrimitive(next.intValue()) : new JsonPrimitive(next.doubleValue());
	}

	// past a hundred million a maximum is there so a sum or a conversion cannot overflow (Integer.MAX_VALUE / 2, / 20)
	private static final double NO_LIMIT_FROM = 1e8;

	/** Whether a number's maximum is none a player would set, so its range reads "or more" rather than print it. */
	public static boolean noUpperLimit(ConfigEntry entry) {
		return entry.bounds() != null && entry.bounds().maximum() >= NO_LIMIT_FROM;
	}

	/** Whether a value stands for no limit: a hundred million or more where the maximum is none ({@link #noUpperLimit}). */
	public static boolean noLimitValue(ConfigEntry entry, JsonElement value) {
		return noUpperLimit(entry) && value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()
				&& value.getAsDouble() >= NO_LIMIT_FROM;
	}

	/**
	 * A number as its box holds it: as {@link #fieldNumber} reads it, but none for no limit, which the box says in its hint.
	 * A box left empty then keeps the value.
	 */
	public static String boxNumber(ConfigEntry entry, Kind kind, JsonElement value) {
		return noLimitValue(entry, value) ? "" : fieldNumber(entry, kind, value);
	}

	/**
	 * The value a number box's text stands for when each key takes at once (the classic look): an empty box that stood for no
	 * limit keeps it ({@code noLimit}, the value it stood for), else the number typed as {@link #parseNumber} takes it; null
	 * for none.
	 */
	public static @Nullable JsonElement boxValue(ConfigEntry entry, String typed, @Nullable JsonElement noLimit) {
		return typed.isEmpty() && noLimit != null ? noLimit : parseNumber(entry, entry.kind(), typed);
	}

	/** A slider's number: as fine as its steps, so a percentage reads 25 and not 25.0; a time in ticks in seconds. */
	public static String sliderText(ConfigEntry entry, JsonElement value) {
		ConfigUnits.Unit unit = ConfigUnits.of(entry);
		if (unit != ConfigUnits.Unit.NONE) {
			return ConfigUnits.format(unit, value);
		}
		if (isPercent(entry)) {
			return valueNumber(entry, value);
		}
		BigDecimal number = new BigDecimal(value.getAsString());
		// a default between whole steps reads as it is
		if (sliderStep(entry).compareTo(BigDecimal.ONE) >= 0 && number.stripTrailingZeros().scale() <= 0) {
			return number.setScale(0, RoundingMode.HALF_UP).toPlainString();
		}
		return formatNumber(entry.kind(), value);
	}

	/**
	 * A number as its row shows it, a Stand's share with its percent sign, a colour as #RRGGBB, a time in ticks in seconds
	 * (the screen adds the unit's word).
	 */
	public static String valueNumber(ConfigEntry entry, JsonElement value) {
		if (isColor(entry)) {
			return formatColor(value);
		}
		String number = fieldNumber(entry, entry.kind(), value);
		return isPercent(entry) ? number + "%" : number;
	}

	/** A number, or a list's item of this kind, in the unit the player reads and types it in (ConfigUnits). */
	public static String fieldNumber(ConfigEntry entry, Kind kind, JsonElement value) {
		ConfigUnits.Unit unit = ConfigUnits.of(entry);
		return unit == ConfigUnits.Unit.NONE ? formatNumber(kind, value) : ConfigUnits.format(unit, value);
	}

	/** The value a number typed in the shown unit stands for, or null when this setting does not take it. */
	public static @Nullable JsonElement parseNumber(ConfigEntry entry, Kind kind, String typed) {
		ConfigUnits.Unit unit = ConfigUnits.of(entry);
		return unit == ConfigUnits.Unit.NONE ? parseScalar(kind, entry.bounds(), typed) : ConfigUnits.parse(unit, kind, entry.bounds(), typed);
	}

	private static final double RGB_MAX = 0xFFFFFF;

	/**
	 * A colour, which an add-on marks with no code for the screen: a whole number from 0 to 16777215 (0xFFFFFF, the
	 * range of an RGB colour) whose name says colour ("textColor", "auraColour").
	 */
	public static boolean isColor(ConfigEntry entry) {
		Bounds bounds = entry.bounds();
		if (entry.kind() != Kind.INTEGER || bounds == null || bounds.minimum() != 0 || bounds.maximum() != RGB_MAX) {
			return false;
		}
		String name = leaf(entry.key()).toLowerCase(Locale.ROOT);
		return name.contains("color") || name.contains("colour");
	}

	/** #RRGGBB, or RRGGBB, in either case; null for anything else. */
	public static @Nullable JsonElement parseColor(String typed) {
		String hex = typed.trim();
		if (hex.startsWith("#")) {
			hex = hex.substring(1);
		}
		return hex.matches("[0-9a-fA-F]{6}") ? new JsonPrimitive(Integer.parseInt(hex, 16)) : null;
	}

	public static String formatColor(JsonElement value) {
		return String.format(Locale.ROOT, "#%06X", value.getAsInt() & 0xFFFFFF);
	}

	/**
	 * A setting's name from a text made for a button that says its value too: "Aim assist: %s" reads "Aim assist". Each
	 * language writes the value's place its own way, so what goes is the placeholder and the punctuation around it.
	 */
	public static String labelWithoutValue(String pattern) {
		return pattern.replaceAll("%(\\d+\\$)?s|%%", "").replaceAll("^[\\s:：]+|[\\s:：]+$", "");
	}

	/** A number as a player reads it: 12, 1.5, 0.75, with at least one decimal on a decimal setting. */
	public static String formatNumber(Kind kind, JsonElement value) {
		BigDecimal number = new BigDecimal(value.getAsString()).stripTrailingZeros();
		if (kind == Kind.INTEGER) {
			return number.setScale(0, RoundingMode.HALF_UP).toPlainString();
		}
		return (number.scale() < 1 ? number.setScale(1, RoundingMode.UNNECESSARY) : number).toPlainString();
	}

	/** The value a typed text stands for, or null when it is not one this setting takes. */
	public static @Nullable JsonElement parseScalar(Kind kind, @Nullable Bounds bounds, String typed) {
		String text = typed.trim();
		if (kind == Kind.STRING) {
			return text.isEmpty() ? null : new JsonPrimitive(text);
		}
		try {
			BigDecimal number = new BigDecimal(text);
			if (kind == Kind.INTEGER) {
				int value = number.intValueExact();
				return bounds == null || bounds.contains(value) ? new JsonPrimitive(value) : null;
			}
			double value = number.doubleValue();
			return Double.isFinite(value) && (bounds == null || bounds.contains(value)) ? new JsonPrimitive(value) : null;
		}
		catch (NumberFormatException | ArithmeticException notANumber) {
			return null;
		}
	}

	public static boolean isModified(ConfigEntry entry) {
		return !entry.value().equals(entry.defaultValue());
	}

	/** The choice this value means. A file from the R770 test builds may still hold their names for the two body modes. */
	public static String shownChoice(ConfigEntry entry, JsonElement value) {
		String text = value.isJsonPrimitive() ? value.getAsString() : "";
		if (!entry.choices().contains(text)) {
			if (JojoModConfig.LEGACY_BODY_MODE_1_16.equals(text) && entry.choices().contains(JojoModConfig.BODY_MODE_STANDARD)) {
				return JojoModConfig.BODY_MODE_STANDARD;
			}
			if (JojoModConfig.LEGACY_BODY_MODE_MANGA.equals(text) && entry.choices().contains(JojoModConfig.BODY_MODE_PHASING)) {
				return JojoModConfig.BODY_MODE_PHASING;
			}
		}
		return text;
	}

	public static String nextChoice(ConfigEntry entry, JsonElement value, int direction) {
		List<String> choices = entry.choices();
		int index = choices.indexOf(shownChoice(entry, value));
		return choices.get(index < 0 ? 0 : Math.floorMod(index + direction, choices.size()));
	}

	/** The page's sections with no Stand to take a row: each Stand's rows stay where they go without it. */
	public static List<Section> sections(Side side, List<ConfigEntry> entries) {
		return sections(side, entries, StandConfigBindings.Stands.NONE);
	}

	/**
	 * The core's rows of a page and the add-on rows a rule gives a section to, less those on these Stands' cards. A row a
	 * rule names a section for is in that one; the others go by the lists, by key or (the server's) by leaf.
	 */
	public static List<Section> sections(Side side, List<ConfigEntry> entries, StandConfigBindings.Stands stands) {
		Map<String, String> ruled = new LinkedHashMap<>();
		List<ConfigEntry> shown = new ArrayList<>();
		for (ConfigEntry entry : entries) {
			if (!isShown(entry) || isStand(entry)) {
				continue;
			}
			StandConfigBindings.Place place = StandConfigBindings.place(entry, stands);
			if (place.onStandsPage() || !isCore(entry) && place.section() == null) {
				continue;
			}
			shown.add(entry);
			if (place.section() != null) {
				ruled.put(entry.key(), place.section());
			}
		}
		Set<String> placed = new LinkedHashSet<>();
		List<Section> sections = new ArrayList<>();
		for (SectionRule rule : side == Side.CLIENT ? CLIENT_SECTIONS : SERVER_SECTIONS) {
			java.util.function.Predicate<ConfigEntry> here = entry -> ruled.getOrDefault(entry.key(), rule.id()).equals(rule.id())
					&& !placed.contains(entry.key());
			List<ConfigEntry> rows = new ArrayList<>();
			for (String leaf : rule.leaves()) {
				shown.stream().filter(here).filter(entry -> entry.key().equals(leaf)
								|| side == Side.SERVER && isCore(entry) && leaf(entry.key()).equals(leaf))
						.findFirst().ifPresent(entry -> {
							rows.add(entry);
							placed.add(entry.key());
						});
			}
			if ("uniqueness".equals(rule.id())) {
				shown.stream().filter(here).filter(entry -> entry.key().startsWith("Stand settings.Stand uniqueness.discRecords#"))
						.forEach(entry -> {
							rows.add(entry);
							placed.add(entry.key());
						});
			}
			if (rule.prefix() != null) {
				shown.stream().filter(here).filter(entry -> isCore(entry) && entry.key().startsWith(rule.prefix())).toList()
						.forEach(entry -> {
							rows.add(entry);
							placed.add(entry.key());
						});
			}
			shown.stream().filter(here).filter(entry -> rule.id().equals(ruled.get(entry.key()))).toList().forEach(entry -> {
				rows.add(entry);
				placed.add(entry.key());
			});
			if (!rows.isEmpty()) {
				sections.add(new Section(rule.id(), List.copyOf(rows)));
			}
		}
		List<ConfigEntry> rest = shown.stream().filter(entry -> !placed.contains(entry.key())).toList();
		if (!rest.isEmpty()) {
			sections.add(new Section(OTHER_SECTION, rest));
		}
		return List.copyOf(sections);
	}

	/** A section's rows: those it shows at once, and its fine tuning, which waits in a folded drawer at its end. */
	public record Drawer(List<ConfigEntry> main, List<ConfigEntry> advanced) {}

	/** The sections with a drawer, by the leaves of the rows they show at once. */
	private static final Map<String, Set<String>> MAIN_ROWS = Map.of(STAND_AURA_SECTION,
			Set.of("enabled", "mode", "style", "target", "colorSource", "customColor", "flowSpeed", "reactToMovement"),
			"body_scale", Set.of("enableBodyScale", "scaleBodyBaseAttributes", "scaleIncomingDamage", "enlargementSymmetricDamageTaken",
					"scaleNonStandPowers", "scaleNonStandSkillDamage", "speciesScalesStandSize", "speciesScalesStandStats"));

	public static Drawer drawer(String sectionId, List<ConfigEntry> rows) {
		Set<String> main = MAIN_ROWS.get(sectionId);
		if (main == null) {
			return new Drawer(rows, List.of());
		}
		List<ConfigEntry> shown = rows.stream().filter(entry -> main.contains(leaf(entry.key()))).toList();
		List<ConfigEntry> advanced = rows.stream().filter(entry -> !main.contains(leaf(entry.key()))).toList();
		return shown.isEmpty() ? new Drawer(advanced, List.of()) : new Drawer(shown, advanced);
	}

	/** The fold of a section's drawer, kept with the sections' own folds. */
	public static String drawerId(String sectionId) {
		return sectionId + "_advanced";
	}

	/** The drawers, which start folded. */
	public static Set<String> drawerIds() {
		Set<String> ids = new LinkedHashSet<>();
		MAIN_ROWS.keySet().forEach(id -> ids.add(drawerId(id)));
		return ids;
	}

	/**
	 * @deprecated the paper classic look of adc7a5ca8 is gone: the classic look is now the official screen
	 *             (ClassicConfigScreen), so the new look alone uses drawers; use {@link #drawer(String, List)}.
	 */
	@Deprecated
	public static Drawer drawer(String sectionId, List<ConfigEntry> rows, boolean classic) {
		return classic ? new Drawer(rows, List.of()) : drawer(sectionId, rows);
	}

	/** @deprecated as {@link #drawer(String, List, boolean)}; use {@link #drawerIds()}. */
	@Deprecated
	public static Set<String> foldedAtStart(boolean classic) {
		return classic ? Set.of("stand_aura") : drawerIds();
	}

	/** @deprecated as {@link #drawer(String, List, boolean)}; use {@code new StandConfigBindings.Stands(server, client)}. */
	@Deprecated
	public static StandConfigBindings.Stands cardStands(Set<ResourceLocation> server, Set<ResourceLocation> client, boolean classic) {
		return new StandConfigBindings.Stands(server, classic ? Set.of() : client);
	}

	/** Past this many rows, a list of an add-on's groups opens with only its first: each other is a line to open. */
	public static final int FOLD_GROUPS_FROM = 40;

	/** Whether an add-on's group starts folded: {@code index} among the add-on groups of a list of {@code rows} rows. */
	public static boolean groupStartsFolded(int index, int rows) {
		return index > 0 && rows > FOLD_GROUPS_FROM;
	}

	/** The add-ons' blocks of these entries, sorted by the name shown. An add-on whose every row is hidden has none. */
	public static List<Block> blocks(List<ConfigEntry> entries, Function<String, String> nameOf) {
		Map<String, Map<String, List<ConfigEntry>>> byMod = new LinkedHashMap<>();
		for (ConfigEntry entry : entries) {
			if (isAddon(entry) && isShown(entry)) {
				byMod.computeIfAbsent(AddonConfigKeys.modId(entry.key()), mod -> new LinkedHashMap<>())
						.computeIfAbsent(AddonConfigKeys.groupPath(entry.key()), path -> new ArrayList<>()).add(entry);
			}
		}
		List<Block> blocks = new ArrayList<>();
		byMod.forEach((modId, groups) -> {
			List<Group> ordered = new ArrayList<>();
			// the values at the top of a file come first, whatever line they are declared on
			if (groups.containsKey("")) {
				ordered.add(new Group("", List.copyOf(groups.get(""))));
			}
			groups.forEach((path, rows) -> {
				if (!path.isEmpty()) {
					ordered.add(new Group(path, List.copyOf(rows)));
				}
			});
			blocks.add(new Block(modId, List.copyOf(ordered)));
		});
		blocks.sort(Comparator.comparing((Block block) -> nameOf.apply(block.modId()), String.CASE_INSENSITIVE_ORDER).thenComparing(Block::modId));
		return List.copyOf(blocks);
	}

	/** An add-on's page title as a name in a list: "RotP King Crimson Configuration" reads King Crimson. */
	public static String blockName(String title) {
		String name = TITLE_AFTER.matcher(TITLE_BEFORE.matcher(title.trim()).replaceFirst("")).replaceFirst("");
		name = TITLE_MOD.matcher(name).replaceFirst("").trim();
		if (name.isEmpty()) {
			return title.trim();
		}
		return name.substring(0, name.offsetByCodePoints(0, 1)).toUpperCase(Locale.ROOT) + name.substring(name.offsetByCodePoints(0, 1));
	}

	/** The same from a mod's display name, for an add-on that has no title yet. */
	public static String blockNameFromDisplayName(String displayName) {
		return blockName(DISPLAY_NAME_AFTER.matcher(displayName.trim()).replaceFirst(""));
	}

	public static boolean isAddon(ConfigEntry entry) {
		return AddonConfigKeys.isAddonKey(entry.key());
	}

	/** A list whose items the server offers: one tick box per item. A list without a source stays the plain list editor. */
	public static boolean isChecklist(ConfigEntry entry) {
		return entry.kind() == Kind.LIST && entry.listChoices() != null;
	}

	public static boolean isStand(ConfigEntry entry) {
		return StandConfigKeys.isStandKey(entry.key());
	}

	/** A row of the core's own sections: neither an add-on's nor a Stand's. */
	public static boolean isCore(ConfigEntry entry) {
		return !isAddon(entry) && !isStand(entry);
	}

	/** The Stands the server listed: the cards its rows can join. */
	public static Set<ResourceLocation> standIds(List<ConfigEntry> entries) {
		Set<ResourceLocation> ids = new LinkedHashSet<>();
		for (ConfigEntry entry : entries) {
			ResourceLocation id = isStand(entry) ? StandConfigKeys.standId(entry.key()) : null;
			if (id != null) {
				ids.add(id);
			}
		}
		return ids;
	}

	/** Whether the Stands page shows this row (StandConfigBindings): every other row is its own page's. */
	public static boolean isOnStandsPage(ConfigEntry entry, StandConfigBindings.Stands stands) {
		return StandConfigBindings.place(entry, stands).onStandsPage();
	}

	/**
	 * The namespaces of the Stands the server listed: the mod ids whose settings joined their Stands' blocks.
	 *
	 * @deprecated kept for add-ons built against it; the screen places rows by {@link #isOnStandsPage(ConfigEntry,
	 *             StandConfigBindings.Stands)} with {@link #standIds(List)}.
	 */
	@Deprecated
	public static Set<String> standNamespaces(List<ConfigEntry> entries) {
		Set<String> namespaces = new LinkedHashSet<>();
		for (ConfigEntry entry : entries) {
			ResourceLocation id = isStand(entry) ? StandConfigKeys.standId(entry.key()) : null;
			if (id != null) {
				namespaces.add(id.getNamespace());
			}
		}
		return namespaces;
	}

	/**
	 * The former rule of the Stands page: a Stand's own row, or a SERVER row of an add-on that registered Stands.
	 *
	 * @deprecated kept for add-ons built against it; the screen's rule is {@link #isOnStandsPage(ConfigEntry,
	 *             StandConfigBindings.Stands)}, which sends each row to its own Stand's card or page.
	 */
	@Deprecated
	public static boolean isOnStandsPage(ConfigEntry entry, Set<String> standNamespaces) {
		return isStand(entry) || isAddon(entry) && entry.side() == Side.SERVER
				&& standNamespaces.contains(AddonConfigKeys.modId(entry.key()));
	}

	/** Whether the row is in its add-on's block of its own page: neither on a card nor given a section. */
	public static boolean inAddonBlock(ConfigEntry entry, StandConfigBindings.Stands stands) {
		if (!isAddon(entry)) {
			return false;
		}
		StandConfigBindings.Place place = StandConfigBindings.place(entry, stands);
		return !place.onStandsPage() && place.section() == null;
	}

	/** The group of the Stands page a Stand's own row goes in. */
	public static String standGroup(ConfigEntry entry) {
		String field = StandConfigKeys.field(entry.key());
		if (field.startsWith(StandConfigKeys.SPECIAL)) {
			return "special";
		}
		return switch (field) {
			case "obtainable", "randomWeight" -> "obtaining";
			case "damageVsPlayers", "damageVsMobs", "cooldowns", "staminaCosts" -> "shares";
			case "miningTier", "miningStrength" -> "blocks";
			default -> "stats";
		};
	}

	public static boolean isPercent(ConfigEntry entry) {
		if (entry.side() == Side.CLIENT && entry.key().equals(ResolveBgmChoice.VOLUME_KEY)) {
			return true;
		}
		if (!isStand(entry)) {
			return false;
		}
		return switch (StandConfigKeys.field(entry.key())) {
			case "damageVsPlayers", "damageVsMobs", "cooldowns", "staminaCosts", "miningStrength" -> true;
			default -> false;
		};
	}

	/** The Resolve music row, under which its folder and preview sit. */
	public static boolean isResolveBgm(ConfigEntry entry) {
		return entry.side() == Side.CLIENT && entry.key().equals(ResolveBgmChoice.KEY);
	}

	/** A choice that is a file of the player's own, shown by its own name rather than a translation. */
	public static boolean isFileChoice(ConfigEntry entry, String choice) {
		return isResolveBgm(entry) && !ResolveBgmChoice.FIXED.contains(choice);
	}

	/** The cards of the Stands these rows name, with no client rows: what the server's store alone holds. */
	public static List<StandBlock> standBlocks(List<ConfigEntry> entries) {
		return standBlocks(entries, new StandConfigBindings.Stands(standIds(entries), Set.of()));
	}

	/**
	 * One card per Stand with rows: each row where StandConfigBindings places it, the named groups in the page's order and
	 * then the add-on's own in the order of its file; an add-on of several Stands' rules on each of its cards. The order of
	 * the cards is the rows' (the server's, by id): the screen sorts by part and name.
	 */
	public static List<StandBlock> standBlocks(List<ConfigEntry> entries, StandConfigBindings.Stands stands) {
		Map<ResourceLocation, Map<String, List<ConfigEntry>>> byStand = new LinkedHashMap<>();
		Map<ResourceLocation, List<ConfigEntry>> sharedRows = new LinkedHashMap<>();
		Map<ResourceLocation, Integer> sharedBy = new LinkedHashMap<>();
		for (ConfigEntry entry : entries) {
			if (!isShown(entry)) {
				continue;
			}
			StandConfigBindings.Place place = StandConfigBindings.place(entry, stands);
			if (place.onCard()) {
				byStand.computeIfAbsent(place.stand(), stand -> new LinkedHashMap<>())
						.computeIfAbsent(place.group(), group -> new ArrayList<>()).add(entry);
			}
			else if (place.shared()) {
				for (ResourceLocation stand : place.sharedBy()) {
					byStand.computeIfAbsent(stand, id -> new LinkedHashMap<>());
					sharedRows.computeIfAbsent(stand, id -> new ArrayList<>()).add(entry);
					sharedBy.put(stand, place.sharedBy().size());
				}
			}
		}
		List<StandBlock> cards = new ArrayList<>();
		byStand.forEach((id, groups) -> {
			List<Group> ordered = new ArrayList<>();
			CARD_GROUPS.forEach(name -> {
				if (groups.containsKey(name)) {
					ordered.add(new Group(name, List.copyOf(groups.get(name))));
				}
			});
			groups.forEach((name, rows) -> {
				if (!CARD_GROUPS.contains(name) && name.indexOf('/') < 0) {
					ordered.add(new Group(name, List.copyOf(rows)));
				}
			});
			groups.forEach((name, rows) -> {
				if (name.indexOf('/') >= 0) {
					ordered.add(new Group(name, List.copyOf(rows)));
				}
			});
			List<Block> shared = blocks(sharedRows.getOrDefault(id, List.of()), mod -> mod);
			cards.add(new StandBlock(id, List.copyOf(ordered), shared.isEmpty() ? null : shared.getFirst(), sharedBy.getOrDefault(id, 0)));
		});
		return List.copyOf(cards);
	}

	/** A card's group that is its add-on's own: the add-on's id, else null for a group the page names. */
	public static @Nullable String groupModId(String group) {
		int slash = group.indexOf('/');
		return slash < 0 ? null : group.substring(0, slash);
	}

	/** The path of a card's add-on group inside its add-on. */
	public static String groupPathInMod(String group) {
		return group.substring(group.indexOf('/') + 1);
	}

	/**
	 * What a search ({@link SearchQuery}) finds in a Stand's block: the name words in its shown name, its id or the name of
	 * its add-on; {@code mod:} in its id's namespace or its add-on's name.
	 */
	public static boolean matchesSearch(String query, String standName, ResourceLocation standId, @Nullable String addonName) {
		SearchQuery search = SearchQuery.parse(query);
		if (search.isEmpty()) {
			return true;
		}
		List<String> names = new ArrayList<>(List.of(standName, standId.toString()));
		List<String> mods = new ArrayList<>(List.of(standId.getNamespace()));
		if (addonName != null) {
			names.add(addonName);
			mods.add(addonName);
		}
		return search.matches(names, mods);
	}

	/** A Stand's rows a search on another page finds: the Client or the Gameplay page lists them under the Stand's name. */
	public record CardFind(ResourceLocation standId, List<ConfigEntry> entries) {}

	/**
	 * What a search on the Client or the Gameplay page finds among the rows that live on Stands' cards: each Stand ({@code
	 * order} theirs) with its rows the search finds, or all of them when it finds the Stand. A row several Stands share is
	 * listed once, under the first.
	 */
	public static List<CardFind> cardFinds(List<ConfigEntry> entries, StandConfigBindings.Stands stands, Comparator<ResourceLocation> order,
			java.util.function.Predicate<ConfigEntry> rowFound, java.util.function.Predicate<ResourceLocation> standFound) {
		List<StandBlock> cards = new ArrayList<>(standBlocks(entries.stream().filter(entry -> isOnStandsPage(entry, stands)).toList(), stands));
		cards.sort(Comparator.comparing(StandBlock::standId, order));
		Set<String> listed = new java.util.HashSet<>();
		List<CardFind> finds = new ArrayList<>();
		for (StandBlock card : cards) {
			boolean whole = standFound.test(card.standId());
			List<ConfigEntry> rows = new ArrayList<>();
			List<Group> groups = new ArrayList<>(card.groups());
			if (card.shared() != null) {
				groups.addAll(card.shared().groups());
			}
			for (Group group : groups) {
				for (ConfigEntry entry : group.entries()) {
					if ((whole || rowFound.test(entry)) && listed.add(entry.key())) {
						rows.add(entry);
					}
				}
			}
			if (!rows.isEmpty()) {
				finds.add(new CardFind(card.standId(), List.copyOf(rows)));
			}
		}
		return List.copyOf(finds);
	}

	/** A card's groups as the Stands page's search shows them: all when it finds the Stand, else only the rows it finds. */
	public static List<Group> foundGroups(List<Group> groups, boolean standFound, java.util.function.Predicate<ConfigEntry> rowFound) {
		if (standFound) {
			return groups;
		}
		return groups.stream().map(group -> new Group(group.path(), group.entries().stream().filter(rowFound).toList()))
				.filter(group -> !group.entries().isEmpty()).toList();
	}

	/** Whether a search on a settings page finds the HUD layout page, by its title or its id. */
	public static boolean findsHudLayout(String search, String title) {
		SearchQuery query = SearchQuery.parse(search);
		return !query.name().isEmpty() && query.matches(List.of(title, "hud_layout", "hud layout"), List.of(rotp.core.core.JojoMod.MOD_ID));
	}

	public static String leaf(String key) {
		int cut = Math.max(key.lastIndexOf('.'), key.indexOf('/'));
		return cut < 0 ? key : key.substring(cut + 1);
	}

	/** The entry's own key, or the screen's when the store names none. */
	public static String labelKey(ConfigEntry entry) {
		return entry.translationKey() != null ? entry.translationKey() : CLIENT_TEXT + entry.key();
	}

	/** The row's small text under its name: what the setting does, in one line. */
	public static String tooltipKey(ConfigEntry entry) {
		return labelKey(entry) + ".tooltip";
	}

	/** A readable name for a key that has no text yet: timeStopRangeChunks reads Time Stop Range Chunks. */
	public static String fallbackName(String key) {
		String leaf = leaf(key);
		StringBuilder name = new StringBuilder();
		for (int i = 0; i < leaf.length(); i++) {
			char c = leaf.charAt(i);
			if (i == 0) {
				name.append(Character.toUpperCase(c));
			}
			else if (c == '_') {
				name.append(' ');
			}
			else {
				// "King Crimson" keeps its one space and "maxHP" its letters together
				boolean startsWord = Character.isUpperCase(c) && leaf.charAt(i - 1) != ' ' && leaf.charAt(i - 1) != '_'
						&& (!Character.isUpperCase(leaf.charAt(i - 1)) || i + 1 < leaf.length() && Character.isLowerCase(leaf.charAt(i + 1)));
				if (startsWord) {
					name.append(' ');
				}
				name.append(c);
			}
		}
		return name.toString();
	}

	/** A readable name for a choice that has no text: TICK_RATE reads Tick rate. */
	public static String fallbackChoice(String choice) {
		String words = choice.replace('_', ' ').toLowerCase(Locale.ROOT);
		return words.isEmpty() ? words : Character.toUpperCase(words.charAt(0)) + words.substring(1);
	}

	public static String optionKey(ConfigEntry entry, String choice) {
		String lower = choice.toLowerCase(Locale.ROOT);
		if (isAddon(entry)) {
			return entry.translationKey() != null && entry.translationKey().endsWith("." + leaf(entry.key()))
					? entry.translationKey() + "." + lower
					: AddonConfigKeys.modId(entry.key()) + ".configuration." + leaf(entry.key()) + "." + lower;
		}
		return switch (entry.key()) {
			case "broadcasted.standSide" -> "jojo_ripples.config.client.option.stand_" + lower;
			case "standAura.mode" -> "jojo_ripples.stand_display.aura_mode." + lower;
			case "standAura.style" -> "jojo_ripples.stand_display.aura_style." + lower;
			case "standAura.target" -> "jojo_ripples.stand_display.aura_target." + lower;
			case "standAura.colorSource" -> "jojo_ripples.stand_display.aura_color_source." + lower;
			case "standInView" -> "jojo_ripples.stand_display.stand_in_view." + lower;
			default -> OPTION_TEXT + leaf(entry.key()) + "." + lower;
		};
	}

	public static boolean isByDifficulty(ConfigEntry entry) {
		return !isAddon(entry) && BY_DIFFICULTY.contains(leaf(entry.key()));
	}

	public static boolean listItemsAreIds(ConfigEntry entry) {
		return !isAddon(entry) && LISTS_OF_IDS.contains(leaf(entry.key()));
	}

	public static @Nullable String listRowLabel(ConfigEntry entry, int index) {
		return isByDifficulty(entry) && index < DIFFICULTY_LABELS.size() ? DIFFICULTY_LABELS.get(index) : null;
	}

	public static @Nullable String enabledBy(String key) {
		if (key.startsWith(BODY_SCALE + "smallBody") && !key.equals(BODY_SCALE + "smallBodyBlockBreaking")) {
			return BODY_SCALE + "smallBodyBlockBreaking";
		}
		return ENABLED_BY.get(key);
	}

	/** Whether {@code needed}, the entry {@link #enabledBy} names for this key, lets it work: a switch by being on, a choice by its value. */
	public static boolean isEnabledBy(String key, ConfigEntry needed) {
		String choice = ENABLED_BY_CHOICE.get(key);
		return choice != null ? choice.equals(needed.value().getAsString()) : needed.value().getAsBoolean();
	}

	public static @Nullable String iconName(String key) {
		return ICONS.get(key);
	}

	/** The icon before a core row's name in either look (textures/gui/sprites/settings), null for none. */
	public static @Nullable String iconName(ConfigEntry entry) {
		if (!isCore(entry)) {
			return null;
		}
		return entry.side() == Side.SERVER ? ICONS.get(leaf(entry.key())) : ICONS.get(entry.key());
	}

	/** Whether the settings hold exactly these values right now; no preset is ever stored as chosen. */
	public static boolean holdsValues(Map<String, JsonElement> values, List<ConfigEntry> entries) {
		for (var value : values.entrySet()) {
			ConfigEntry entry = entries.stream().filter(candidate -> candidate.key().equals(value.getKey())).findFirst().orElse(null);
			if (entry == null || !entry.value().equals(value.getValue())) {
				return false;
			}
		}
		return !values.isEmpty();
	}
}
