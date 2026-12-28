package rotp.core.client.standskin.sprites;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.core.JojoMod;
import rotp.core.powersystem.Moveset;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.unlockableskill.UnlockableSkill;

import net.minecraft.Util;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.SpriteLoader;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.renderer.texture.atlas.SpriteResourceLoader;
import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import net.minecraft.client.renderer.texture.atlas.SpriteSourceList;
import net.minecraft.client.renderer.texture.atlas.sources.DirectoryLister;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.metadata.MetadataSectionSerializer;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.ProfilerFiller;

public class AbilityIconSprites implements AutoCloseable {
	public static final String DIR_NAME = "ability";
	private static final Map<String, List<String>> SPRITE_NAME_ALIASES = Map.ofEntries(
			Map.entry("light_attack", List.of("punch")),
			Map.entry("no_rapier_light_attack", List.of("punch")),
			Map.entry("melee_barrage", List.of("barrage")),
			Map.entry("grab", List.of("heavy_punch")),
			Map.entry("grab_punch", List.of("punch")),
			Map.entry("grab_barrage", List.of("barrage")),
			Map.entry("grab_heavy_punch", List.of("heavy_punch")),
			Map.entry("grab_kick", List.of("kick")),
			Map.entry("grab_uppercut", List.of("finisher_uppercut", "uppercut", "heavy_punch")),
			Map.entry("grab_finisher", List.of("finisher", "heavy_punch")),
			Map.entry("grab_throw", List.of("grab", "heavy_punch")),
			Map.entry("heavy_charged", List.of("heavy_punch")),
			Map.entry("bearing_shot", List.of("heavy_punch")),
			Map.entry("uppercut", List.of("finisher_uppercut")),
			Map.entry("finisher_uppercut", List.of("uppercut")),
			Map.entry("enhanced_eyesight", List.of("zoom")),
			Map.entry("time_stop_blink", List.of("time_stop", "ts_blink")),
			Map.entry("time_resume", List.of("time_stop")),
			Map.entry("repair_item", List.of("repair")),
			Map.entry("uncraft", List.of("repair_item", "repair")),
			Map.entry("revert_state", List.of("previous_state")),
			Map.entry("fuse_with_rock", List.of("angelo_rock")),
			Map.entry("block_anchor", List.of("anchor_move")),
			Map.entry("disfiguring_punch", List.of("mishealing_punch")),
			Map.entry("mishealing_punch", List.of("disfiguring_punch")),
			Map.entry("misshape_arms", List.of("misheal_arms")),
			Map.entry("misshape_face", List.of("misheal_face")),
			Map.entry("misshape_legs", List.of("misheal_legs")),
			Map.entry("misheal_arms", List.of("misshape_arms")),
			Map.entry("misheal_face", List.of("misshape_face")),
			Map.entry("misheal_legs", List.of("misshape_legs")),
			Map.entry("crossfire_hurricane_special", List.of("crossfire_hurricane", "ch_special")),
			Map.entry("mr_detector", List.of("detector")),
			Map.entry("emerald_splash_concentrated", List.of("emerald_splash", "es_concentrated")),
			Map.entry("string_attack", List.of("attack")),
			Map.entry("string_bind", List.of("attack_binding")),
			Map.entry("grapple_entity", List.of("grapple")),
			Map.entry("hamon_beat", List.of("hamon_overdrive_beat")),
			Map.entry("sunlight_yellow_overdrive", List.of("hamon_sunlight_yellow_overdrive")),
			Map.entry("rebuff_overdrive", List.of("hamon_rebuff_overdrive")),
			Map.entry("bubble_barrier", List.of("hamon_bubble_barrier")),
			Map.entry("bubble_cutter", List.of("hamon_bubble_cutter")),
			Map.entry("bubble_cutter_gliding", List.of("hamon_bubble_cutter_gliding")),
			Map.entry("bubble_launcher", List.of("hamon_bubble_launcher")),
			Map.entry("hamon_cutter", List.of("hamon_hamon_cutter")),
			Map.entry("hypnosis", List.of("hamon_hypnosis")),
			Map.entry("life_magnetism", List.of("hamon_life_magnetism")),
			Map.entry("metal_silver_overdrive", List.of("hamon_metal_silver_overdrive")),
			Map.entry("metal_silver_overdrive_weapon", List.of("hamon_metal_silver_overdrive_weapon")),
			Map.entry("organism_infusion", List.of("hamon_organism_infusion")),
			Map.entry("overdrive_barrage", List.of("hamon_overdrive_barrage")),
			Map.entry("plant_infusion", List.of("hamon_plant_infusion")),
			Map.entry("projectile_shield", List.of("hamon_projectile_shield")),
			Map.entry("scarlet_overdrive", List.of("hamon_scarlet_overdrive")),
			Map.entry("sendo_overdrive", List.of("hamon_sendo_overdrive")),
			Map.entry("sendo_wave_kick", List.of("hamon_sendo_wave_kick")),
			Map.entry("sunlight_yellow_overdrive_barrage", List.of("hamon_syo_barrage")),
			Map.entry("tornado_overdrive", List.of("hamon_tornado_overdrive")),
			Map.entry("turquoise_blue_overdrive", List.of("hamon_turquoise_blue_overdrive")),
			Map.entry("wall_climbing", List.of("hamon_wall_climbing")),
			Map.entry("zoom_punch", List.of("hamon_zoom_punch")));
	/**
	 * R773: a Cancel shows the resume art, but a skin with its own start art and no resume art keeps its own start art
	 * rather than another skin's resume art.
	 */
	private static final Map<String, String> SKIN_OWN_FALLBACKS = Map.of(
			"time_resume", "time_stop",
			"kingcrimson_timeerase_end", "kingcrimson_timeerase");

	protected final TextureAtlas textureAtlas;
	protected final Set<MetadataSectionSerializer<?>> metadataSections;

	public AbilityIconSprites(TextureManager textureManager) {
		this(textureManager, JojoMod.resLoc("abilities"), SpriteLoader.DEFAULT_METADATA_SECTIONS);
	}

	public AbilityIconSprites(TextureManager textureManager, ResourceLocation atlasId) {
		this(textureManager, atlasId, SpriteLoader.DEFAULT_METADATA_SECTIONS);
	}

	public AbilityIconSprites(TextureManager textureManager, ResourceLocation atlasId, Set<MetadataSectionSerializer<?>> metadataSections) {
		this.textureAtlas = new TextureAtlas(atlasId);
		textureManager.register(this.textureAtlas.location(), this.textureAtlas);
		this.metadataSections = metadataSections;
	}


	public TextureAtlasSprite getAbilityIcon(Ability ability, Power<?> context, @Nullable StandSkin curStandSkin) {
		ResourceLocation borrowedFrom = ability.getBorrowedFromStand();
		if (borrowedFrom != null && StandSkinsLoader.getInstance() != null) {
			StandSkin ownSkin = StandSkinsLoader.getInstance().getDefaultSkin(borrowedFrom);
			if (ownSkin != null) {
				curStandSkin = ownSkin;
			}
		}
		StandSkin skin = skinOfPower(ability.abilityId.powerClass(), PowerClass.STAND, curStandSkin);
		return iconOrBase(ability.getSpriteId(context), ability.getBaseSpriteId(),
				spriteId -> getAbilityIcon(spriteId, skin), textureAtlas.missingSprite, AbilityIconSprites::reportMissingIcon);
	}

	/** Whether this is the atlas's missing texture (the magenta and black squares). */
	public boolean isMissing(TextureAtlasSprite sprite) {
		return sprite == textureAtlas.missingSprite;
	}

	/**
	 * The icon of the moment (an add-on's variant or back-shot icon may not exist), else the ability's own, rather than
	 * the missing texture; {@code onMiss} hears of the icon that was not found.
	 */
	static <S> S iconOrBase(ResourceLocation shown, ResourceLocation base, Function<ResourceLocation, S> icons, S missing,
			Consumer<ResourceLocation> onMiss) {
		S icon = icons.apply(shown);
		if (icon != missing || shown.equals(base)) {
			return icon;
		}
		onMiss.accept(shown);
		return icons.apply(base);
	}

	private static final Set<ResourceLocation> REPORTED_MISSES = ConcurrentHashMap.newKeySet();

	/** Logs a missing icon the first time only: the HUD asks for it every frame. */
	public static boolean reportMissingIcon(ResourceLocation spriteId) {
		if (!REPORTED_MISSES.add(spriteId)) {
			return false;
		}
		JojoMod.getLogger().debug("No ability icon {}: showing the base ability's icon instead", spriteId);
		return true;
	}

	/** A Stand skin's icons are its Stand's: a move of another power with the same name keeps its own icon. */
	static <S> S skinOfPower(@Nullable Object power, Object standPower, @Nullable S standSkin) {
		return power == null || power == standPower ? standSkin : null;
	}

	public TextureAtlasSprite getAbilityIcon(String abilitySpriteName, @Nullable StandSkin curStandSkin) {
		return getAbilityIcon(JojoMod.resLoc(abilitySpriteName), curStandSkin);
	}

	/**
	 * A marker's icon by its plain name (MarkerRenderer): in the current Stand's own namespace first, where an add-on
	 * keeps its icons, then the core's, as a skill's icon is looked up.
	 */
	public TextureAtlasSprite getMarkerIcon(String iconName, @Nullable StandSkin curStandSkin) {
		return resolveMarkerIcon(iconName, curStandSkin != null ? curStandSkin.standTypeId : null,
				spriteId -> getAbilityIcon(spriteId, curStandSkin), textureAtlas.missingSprite);
	}

	static <S> S resolveMarkerIcon(String iconName, @Nullable ResourceLocation standTypeId,
			Function<ResourceLocation, S> icons, S missing) {
		if (standTypeId != null && !JojoMod.MOD_ID.equals(standTypeId.getNamespace())) {
			S icon = icons.apply(ResourceLocation.fromNamespaceAndPath(standTypeId.getNamespace(), iconName));
			if (icon != missing) {
				return icon;
			}
		}
		return icons.apply(JojoMod.resLoc(iconName));
	}

	/**
	 * A skill's icon on the skills screen: what the HUD shows for the ability of that name, else the skill's name in
	 * its Stand's namespace, else what the HUD shows for the abilities it unlocks, else the core's icon of that name.
	 */
	public TextureAtlasSprite getSkillIcon(UnlockableSkill skill, @Nullable Power<?> power, @Nullable StandSkin curStandSkin) {
		boolean hasPower = power != null && power.hasPower();
		return resolveSkillIcon(skill,
				hasPower ? power.getMoveset() : null,
				hasPower ? power.getPowerType().getId() : null,
				power,
				spriteId -> getAbilityIcon(spriteId, skinOfPower(power != null ? power.getPowerClass() : null, PowerClass.STAND, curStandSkin)),
				textureAtlas.missingSprite);
	}

	static <S> S resolveSkillIcon(UnlockableSkill skill, @Nullable Moveset moveset, @Nullable ResourceLocation powerTypeId,
			@Nullable Power<?> context, Function<ResourceLocation, S> icons, S missing) {
		Ability namedAbility = moveset != null ? moveset.getAbility(skill.skillName) : null;
		if (namedAbility != null) {
			S icon = icons.apply(namedAbility.getSpriteId(context));
			if (icon != missing) {
				return icon;
			}
		}
		if (powerTypeId != null) {
			S icon = icons.apply(ResourceLocation.fromNamespaceAndPath(powerTypeId.getNamespace(), skill.skillName));
			if (icon != missing) {
				return icon;
			}
		}
		if (moveset != null) {
			for (String abilityName : skill.unlocksAbilities) {
				Ability ability = moveset.getAbility(abilityName);
				if (ability != null) {
					S icon = icons.apply(ability.getSpriteId(context));
					if (icon != missing) {
						return icon;
					}
				}
			}
		}
		return icons.apply(JojoMod.resLoc(skill.skillName));
	}

	public TextureAtlasSprite getAbilityIcon(ResourceLocation abilitySpriteId, @Nullable StandSkin curStandSkin) {
		String ownFallback = skinOwnFallback(abilitySpriteId.getPath());
		if (ownFallback != null && curStandSkin != null) {
			TextureAtlasSprite own = skinOwnIcon(abilitySpriteId.getPath(), ownFallback,
					skinLevels(curStandSkin.skinId, curStandSkin.standTypeId, curStandSkin.isDefault),
					path -> textureAtlas.texturesByName.getOrDefault(path, textureAtlas.missingSprite),
					textureAtlas.missingSprite);
			if (own != textureAtlas.missingSprite) {
				return own;
			}
		}
		TextureAtlasSprite exactSprite = getAbilityIconExact(abilitySpriteId, curStandSkin);
		if (exactSprite != textureAtlas.missingSprite) {
			return exactSprite;
		}
		
		for (String alias : SPRITE_NAME_ALIASES.getOrDefault(abilitySpriteId.getPath(), List.of())) {
			ResourceLocation aliasId = ResourceLocation.fromNamespaceAndPath(
					abilitySpriteId.getNamespace(), alias);
			TextureAtlasSprite aliasSprite = getAbilityIconExact(aliasId, curStandSkin);
			if (aliasSprite != textureAtlas.missingSprite) {
				return aliasSprite;
			}
		}
		
		return textureAtlas.missingSprite;
	}

	@Nullable
	static String skinOwnFallback(String spriteName) {
		return SKIN_OWN_FALLBACKS.get(spriteName);
	}

	/** The skins asked in turn: the skin itself, then, for another skin, its Stand's default skin. */
	static List<ResourceLocation> skinLevels(ResourceLocation skinId, ResourceLocation standTypeId, boolean isDefault) {
		return isDefault ? List.of(skinId) : List.of(skinId, standTypeId);
	}

	/** Each skin in turn: its sprite of the name, else its own of the fallback; missing when no skin has either. */
	static <S> S skinOwnIcon(String spriteName, String fallback, List<ResourceLocation> skinLevels,
			Function<ResourceLocation, S> sprites, S missing) {
		for (ResourceLocation skin : skinLevels) {
			for (String name : List.of(spriteName, fallback)) {
				S sprite = sprites.apply(skinSpritePath(skin, name));
				if (sprite != missing) {
					return sprite;
				}
			}
		}
		return missing;
	}

	private TextureAtlasSprite getAbilityIconExact(ResourceLocation abilitySpriteId, @Nullable StandSkin curStandSkin) {
		return exactIcon(abilitySpriteId, curStandSkin != null
				? skinLevels(curStandSkin.skinId, curStandSkin.standTypeId, curStandSkin.isDefault) : List.of(),
				this::atlasSprite, textureAtlas.missingSprite);
	}

	private TextureAtlasSprite atlasSprite(ResourceLocation path) {
		return textureAtlas.texturesByName.getOrDefault(path, textureAtlas.missingSprite);
	}

	/** The sprite of the name on each skin in turn ({@link #skinLevels}), else the ability's own in its namespace. */
	static <S> S exactIcon(ResourceLocation abilitySpriteId, List<ResourceLocation> skinLevels,
			Function<ResourceLocation, S> sprites, S missing) {
		for (ResourceLocation skin : skinLevels) {
			S sprite = sprites.apply(skinSpritePath(skin, abilitySpriteId.getPath()));
			if (sprite != missing) {
				return sprite;
			}
		}
		return sprites.apply(defaultSpritePath(abilitySpriteId));
	}

	/**
	 * The icon a screen shows for the ability of this name of the Stand that opened it, found as the HUD finds that
	 * ability's icon on its user's skin; where that Stand ships none, the one {@code fallbackStand}'s default skin ships.
	 * Gold Experience's lifeform screen opened by Gold Experience Requiem shows Requiem's gene icon.
	 */
	public TextureAtlasSprite getStandAbilityIcon(String name, @Nullable Power<?> power, @Nullable StandSkin curStandSkin,
			ResourceLocation fallbackStand) {
		Moveset moveset = power != null && power.hasPower() ? power.getMoveset() : null;
		Ability ability = moveset != null ? moveset.getAbility(name) : null;
		TextureAtlasSprite own = ability != null ? getAbilityIcon(ability, power, curStandSkin) : textureAtlas.missingSprite;
		return ownOrStands(own, name, fallbackStand, this::atlasSprite, textureAtlas.missingSprite);
	}

	/** {@code own} where it was found, else {@code fallbackStand}'s default skin's sprite of the name, else its own. */
	static <S> S ownOrStands(S own, String name, ResourceLocation fallbackStand, Function<ResourceLocation, S> sprites,
			S missing) {
		return own != missing ? own : exactIcon(ResourceLocation.fromNamespaceAndPath(fallbackStand.getNamespace(), name),
				List.of(fallbackStand), sprites, missing);
	}

	protected static ResourceLocation skinSpritePath(ResourceLocation skinId, String abilityName) {
		return memoize1.apply(skinId, abilityName);
	}
	protected static final BiFunction<ResourceLocation, String, ResourceLocation> memoize1 = Util.memoize(
			(ResourceLocation skinId, String abilityName) -> {
				return ResourceLocation.fromNamespaceAndPath(
						skinId.getNamespace(), 
						skinId.getPath() + "/" + abilityName);
			});

	protected static ResourceLocation defaultSpritePath(ResourceLocation abilityId) {
		return memoizeAbilityIds.apply(abilityId);
	}

	protected static ResourceLocation defaultSpritePath(String abilityName) {
		return memoize2.apply(abilityName);
	}

	protected static final Function<String, ResourceLocation> memoize2 = Util.memoize(
			(String abilityName) -> JojoMod.resLoc(DIR_NAME + "/" + abilityName));

	protected static final Function<ResourceLocation, ResourceLocation> memoizeAbilityIds = Util.memoize(
			(ResourceLocation abilityId) -> {
				return ResourceLocation.fromNamespaceAndPath(
						abilityId.getNamespace(), DIR_NAME + "/" + abilityId.getPath());
			});


	@ApiStatus.Internal
	public static class Preps {
		protected AbilityIconSprites atlasHolder;
		protected SpriteLoader.Preparations prepsDone;
		protected Map<ResourceLocation, ResourceLocation> skinSprites = new HashMap<>();

		public Preps(AbilityIconSprites atlasHolder) {
			this.atlasHolder = atlasHolder;
		}

		public void addSkinSprite(ResourceLocation skinId, String spriteName, ResourceLocation filePath) {
			skinSprites.put(skinSpritePath(skinId, spriteName), filePath);
		}

		public CompletableFuture<SpriteLoader.Preparations> stitch(ResourceManager resourceManager, Executor executor) {
			SpriteLoader loader = SpriteLoader.create(atlasHolder.textureAtlas);
			SpriteResourceLoader resourceLoader = SpriteResourceLoader.create(atlasHolder.metadataSections);

			int mipLevel = 0;

			return CompletableFuture.supplyAsync(() -> {
				List<SpriteSource> sources = new ArrayList<>();
				// sprites from all the stand skins
				for (var spriteEntry : skinSprites.entrySet()) {
					ResourceLocation id = spriteEntry.getKey();
					ResourceLocation filePath = spriteEntry.getValue();
					sources.add(new SpriteSourceWithoutFileListerShit(id, filePath));
				}
				// and the default sprites that are not from the stand skins
				sources.add(new DirectoryLister(DIR_NAME, DIR_NAME + "/"));
				return new SpriteSourceList(sources).list(resourceManager);
			}).thenCompose((List<Function<SpriteResourceLoader, SpriteContents>> factories) -> {
				return SpriteLoader.runSpriteSuppliers(resourceLoader, factories, executor);
			}).thenApply((List<SpriteContents> contents) -> {
				return loader.stitch(contents, mipLevel, executor);
			}).thenCompose(preps -> {
				this.prepsDone = preps;
				return preps.waitForUpload();
			});
		}

		public void apply(ResourceManager resourceManager, ProfilerFiller profiler) {
			atlasHolder.apply(prepsDone, resourceManager, profiler);
		}

	}


	@ApiStatus.Internal
	public void apply(SpriteLoader.Preparations preparations, ResourceManager resourceManager, ProfilerFiller profiler) {
		profiler.startTick();
		profiler.push("upload");
		this.textureAtlas.upload(preparations);
		profiler.pop();
		profiler.endTick();
	}


	@Override
	public void close() {
		this.textureAtlas.clearTextureData();
	}
}
