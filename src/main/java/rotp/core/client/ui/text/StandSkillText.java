package rotp.core.client.ui.text;

import java.util.function.Predicate;

import javax.annotation.Nullable;

import rotp.core.client.input.InputHandler;
import rotp.core.client.input.controlscheme.VariationKeyName;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.powersystem.Moveset;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.controls.InputUseVanillaMapping;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.unlockableskill.UnlockableSkill;
import rotp.core.subsystems.entity_useitem.StandItemUse;
import rotp.core.core.JojoMod;

import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;

public final class StandSkillText {
	public static final String STATS = ".stats";
	public static final String STATS_HINT = "jojo_ripples.stand_skills.stats_hint";

	private StandSkillText() {}

	public static Component name(@Nullable StandPower standPower, UnlockableSkill skill) {
		return text(standPower, getSkin(standPower), skill, "");
	}

	public static Component name(@Nullable StandPower standPower, @Nullable StandSkin standSkin, UnlockableSkill skill) {
		return text(standPower, standSkin, skill, "");
	}
	
	public static Component desc(@Nullable StandPower standPower, @Nullable StandSkin standSkin, UnlockableSkill skill) {
		if (StandItemUse.SKILL.equals(skill.skillName)) {
			// the keys that keep the grab, the charged heavy punch and the user's own hand while the Stand holds an item
			return text(standPower, standSkin, skill, ".desc", VariationKeyName.get(), grabChargedHeavyKeyName(), ownHandKeyName());
		}
		return text(standPower, standSkin, skill, ".desc", VariationKeyName.get());
	}
	
	public static Component controls(@Nullable StandPower standPower, @Nullable StandSkin standSkin, UnlockableSkill skill) {
		if ("grab".equals(skill.skillName) || "heavy_charged".equals(skill.skillName)) {
			return text(standPower, standSkin, skill, ".controls", grabChargedHeavyKeyName());
		}
		return text(standPower, standSkin, skill, ".controls", VariationKeyName.get());
	}
	
	// a passive skill's description: its ability's ".desc" key, the skin's first; nothing when neither has it
	public static Component passiveDesc(@Nullable StandPower standPower, @Nullable StandSkin standSkin, Ability passive) {
		return skinFirst(standSkin, passive.getTranslationKey(".desc"));
	}

	/**
	 * A skill's numbers and fine print, shown under its description while Shift is held: the ".stats" key beside the
	 * description that is shown (the skin's, the Stand's own or the shared one), so a Stand never shows another's numbers.
	 * Empty when that description has none.
	 */
	public static Component stats(@Nullable StandPower standPower, @Nullable StandSkin standSkin, UnlockableSkill skill) {
		StatsKey key = statsKey(standSkin != null ? standSkin::hasTranslation : NOWHERE, Language.getInstance()::has,
				standSkillKey(standPower, skill, ".desc"), baseKey(skill, ".desc"));
		return statsText(standSkin, key, VariationKeyName.get());
	}

	public static Component passiveStats(@Nullable StandPower standPower, @Nullable StandSkin standSkin, Ability passive) {
		StatsKey key = statsKey(standSkin != null ? standSkin::hasTranslation : NOWHERE, Language.getInstance()::has,
				null, passive.getTranslationKey(".desc"));
		return statsText(standSkin, key);
	}

	/** Where a skill's stats are read: the key, and whether the skin holds it. */
	public record StatsKey(String key, boolean inSkin) {}

	private static final Predicate<String> NOWHERE = key -> false;

	/**
	 * The ".stats" key beside the description that is shown: the skin's when the skin has the description, else the
	 * Stand's own when the language has its description, else the shared one; null when that description has no stats.
	 */
	@Nullable
	public static StatsKey statsKey(Predicate<String> inSkin, Predicate<String> inLanguage, @Nullable String standDesc, String baseDesc) {
		String baseStats = statsOf(baseDesc);
		if (inSkin.test(baseDesc)) {
			return inSkin.test(baseStats) ? new StatsKey(baseStats, true) : null;
		}
		if (standDesc != null && inLanguage.test(standDesc)) {
			String standStats = statsOf(standDesc);
			return inLanguage.test(standStats) ? new StatsKey(standStats, false) : null;
		}
		return inLanguage.test(baseStats) ? new StatsKey(baseStats, false) : null;
	}

	private static String statsOf(String descKey) {
		return descKey.substring(0, descKey.length() - ".desc".length()) + STATS;
	}

	private static Component statsText(@Nullable StandSkin standSkin, @Nullable StatsKey key, Object... args) {
		if (key == null) {
			return Component.empty();
		}
		return key.inSkin() && standSkin != null ? standSkin.translatable(key.key(), args) : Component.translatable(key.key(), args);
	}

	public static Component statsHint() {
		return Component.translatable(STATS_HINT).withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC);
	}

	/**
	 * The description with its stats while Shift is held, else the hint. A blank stats line, which a locale that keeps its
	 * numbers in the description has, adds neither.
	 */
	public static Component withStats(Component desc, Component stats, boolean shiftDown, Component hint) {
		if (stats.getString().isBlank()) {
			return desc;
		}
		return desc.copy().append("\n\n").append(shiftDown ? stats : hint);
	}

	private static Component skinFirst(@Nullable StandSkin standSkin, String key) {
		if (standSkin != null && standSkin.hasTranslation(key)) {
			return standSkin.translatable(key);
		}
		return Language.getInstance().has(key) ? Component.translatable(key) : Component.empty();
	}

	public static Component text(@Nullable StandPower standPower, @Nullable StandSkin standSkin, UnlockableSkill skill, String suffix) {
		return text(standPower, standSkin, skill, suffix, new Object[0]);
	}

	public static Component text(@Nullable StandPower standPower, @Nullable StandSkin standSkin,
			UnlockableSkill skill, String suffix, Object... args) {
		String baseKey = baseKey(skill, suffix);
		if (standSkin != null && standSkin.hasTranslation(baseKey)) {
			return standSkin.translatable(baseKey, args);
		}
		String standKey = standSkillKey(standPower, skill, suffix);
		if (standKey != null && Language.getInstance().has(standKey)) {
			return Component.translatable(standKey, args);
		}
		if (!Language.getInstance().has(baseKey)) {
			// Add-on Stands ported from 1.16 have no skill screen texts: name the skill after its ability
			// and leave a missing description or controls line empty instead of showing the raw key.
			if (!suffix.isEmpty()) {
				return Component.empty();
			}
			Ability ability = skillAbility(standPower, skill);
			if (ability != null) {
				return ability.getName(standPower);
			}
		}
		return Component.translatable(baseKey, args);
	}

	@Nullable
	private static Ability skillAbility(@Nullable StandPower standPower, UnlockableSkill skill) {
		if (standPower == null || !standPower.hasPower()) {
			return null;
		}
		Moveset moveset = standPower.getMoveset();
		Ability ability = moveset.getAbility(skill.skillName);
		if (ability == null && !skill.unlocksAbilities.isEmpty()) {
			ability = moveset.getAbility(skill.unlocksAbilities.get(0));
		}
		return ability;
	}

	private static Component grabChargedHeavyKeyName() {
		InputUseVanillaMapping sharedInput =
				(InputUseVanillaMapping) MovesetBuilder.DEFAULT_CHARGED_HEAVY_INPUT;
		KeyMapping keyMapping = sharedInput.toClientKeybind();
		if (keyMapping == null) {
			return Component.translatable(MovesetBuilder.GRAB_CHARGED_HEAVY_KEY_MAPPING_NAME);
		}
		return keyLabel(keyMapping);
	}

	// the key that disables the HUD controls, which gives the user's own hand back
	private static Component ownHandKeyName() {
		InputHandler inputHandler = InputHandler.getInstance();
		KeyMapping keyMapping = inputHandler != null && inputHandler.vanillaKeybinds != null
				? inputHandler.vanillaKeybinds.disableHUDControls : null;
		return keyMapping != null ? keyLabel(keyMapping) : Component.translatable(JojoMod.MOD_ID + ".key.disable_hotbars");
	}

	/** The key of a mapping as a hint names it: NeoForge's name of a mapping already puts its modifier in front. */
	public static Component keyLabel(KeyMapping keyMapping) {
		return keyMapping.getTranslatedKeyMessage();
	}
	
	public static String baseKey(UnlockableSkill skill, String suffix) {
		return "jojo_ripples.skill." + skill.skillName + suffix;
	}
	
	@Nullable
	public static String standSkillKey(@Nullable StandPower standPower, UnlockableSkill skill, String suffix) {
		if (standPower == null || !standPower.hasPower()) {
			return null;
		}
		return "jojo_ripples.skill." + standPower.getPowerType().getId().getPath() + "." + skill.skillName + suffix;
	}
	
	@Nullable
	private static StandSkin getSkin(@Nullable StandPower standPower) {
		StandSkinsLoader loader = StandSkinsLoader.getInstance();
		return loader != null ? loader.getSkin(standPower) : null;
	}
}
