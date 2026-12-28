package rotp.core.client.ui.text;

import javax.annotation.Nullable;

import rotp.core.client.input.InputHandler;
import rotp.core.client.input.controlscheme.VariationKeyName;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.impl.stands.StandInitCrazyDiamond;
import rotp.core.powersystem.Moveset;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.controls.InputUseVanillaMapping;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.unlockableskill.UnlockableSkill;
import rotp.core.subsystems.entity_useitem.StandItemUse;
import rotp.core.core.JojoMod;

import net.minecraft.client.KeyMapping;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;

public final class StandSkillText {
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
		if (MovesetBuilder.MANUAL_CONTROL.equals(skill.skillName)) {
			return text(standPower, standSkin, skill, ".controls", Component.keybind(MovesetBuilder.MANUAL_CONTROL_KEY_NAME));
		}
		if (StandInitCrazyDiamond.UNCRAFT.equals(skill.skillName)) {
			return text(standPower, standSkin, skill, ".controls", Component.keybind(StandInitCrazyDiamond.UNCRAFT_KEY_NAME));
		}
		if ("choose_lifeform".equals(skill.skillName)) {
			return text(standPower, standSkin, skill, ".controls", Component.keybind(JojoMod.MOD_ID + ".key.ability_hotbar"));
		}
		return text(standPower, standSkin, skill, ".controls", VariationKeyName.get());
	}
	
	// a passive skill's description: its ability's ".desc" key, the skin's first; nothing when neither has it
	public static Component passiveDesc(@Nullable StandPower standPower, @Nullable StandSkin standSkin, Ability passive) {
		return skinFirst(standSkin, passive.getTranslationKey(".desc"));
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
