package rotp.core.client.standskin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Collections;
import java.util.IllegalFormatException;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.WeakHashMap;
import java.util.function.Function;

import javax.annotation.Nullable;

import rotp.core.client.ResourcePathChecker;
import rotp.core.client.entityanim.AnimationSet;
import rotp.core.client.entityanim.RotpAnimDefinition;
import rotp.core.client.entityrender.stand.StandEntityModel;
import rotp.core.client.entityrender.stand.StandEntityRenderState;
import rotp.core.client.entityrender.stand.StandEntityRenderer;
import rotp.core.client.standskin.sound.CustomPathSound;
import rotp.core.client.ui.utils.GuiIcon;
import rotp.core.client.util.functions.ClientUtil;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.StoryPart;

import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;

public class StandSkin {
	public final ResourceLocation skinId;
	public final ResourceLocation standTypeId;
	protected StandSkin defaultSkin;
	public final boolean isDefault;
	public final Optional<ResourceLocation> nonDefaultId;
	protected final ResourcePathChecker standTexture;
	protected final OptionalInt color;
	protected OptionalInt textOnWhite = OptionalInt.empty();
	protected final Optional<ResourceLocation> storyPart;
	
	protected Map<ResourceLocation, LayerDefinition> models = new HashMap<>();
	protected LayerDefinition standModel;
	// generic models by path and factory class; Stand models by renderer (weak: renderers are rebuilt on every reload)
	protected final Map<ResourceLocation, Map<Class<?>, Optional<Object>>> createdModelsCache = new HashMap<>();
	protected final Map<Object, Optional<Object>> createdStandModels = new WeakHashMap<>();
	
	protected Map<ResourceLocation, AnimationSet> animations = new HashMap<>();
	protected AnimationSet standEntityAnims;
	protected float[] renderScale;
	private boolean surfaceTranslucency = true;
	@Nullable private float[] headLookLimit;
	@Nullable private Float headChestLimit;
	@Nullable private Boolean drawsAura;
	private List<String> authors = List.of();

	protected Map<ResourceLocation, WeighedSoundEvents> soundEvents = new HashMap<>();
	protected Map<ResourceLocation, ResourceLocation> existingSounds = new HashMap<>();
	protected Map<ResourceLocation, Sound> remappedSound = new HashMap<>();
	
	protected Optional<GuiIcon> standIcon;
	protected Map<String, Map<String, String>> translations = Collections.emptyMap();
	protected final Map<ResourceLocation, ResourcePathChecker> remapPathCache = new HashMap<>();
	
	public StandSkin(ResourceLocation skinId, ResourceLocation standId, OptionalInt color, Optional<ResourceLocation> storyPart) {
		this.skinId = skinId;
		this.standTypeId = standId;
		this.standTexture = remapAssetPath(ResourceLocation.fromNamespaceAndPath(
				standId.getNamespace(), 
				"textures/entity/" + standId.getPath() + ".png"));
		this.isDefault = skinId.equals(standId);
		this.nonDefaultId = isDefault ? Optional.empty() : Optional.of(skinId);
		this.color = color;
		this.storyPart = storyPart;
	}
	
	protected void withModels(Map<ResourceLocation, LayerDefinition> models) {
		Objects.requireNonNull(models);
		this.models = models;
		this.standModel = models.get(standTypeId);
	}
	
	protected void withAnimations(Map<ResourceLocation, AnimationSet.Builder> animations) {
		Objects.requireNonNull(animations);
		this.animations = new HashMap<>();
		this.standEntityAnims = null;
		animations.forEach((key, animsBuilder) -> {
			if (!animsBuilder.isEmpty()) {
				AnimationSet anims = animsBuilder.build();
				this.animations.put(key, anims);
				if (key.equals(standTypeId)) {
					this.standEntityAnims = anims;
				}
			}
		});
	}

	protected void withScale(float width, float height) {
		this.renderScale = new float[] {
				ClientUtil.PLAYER_RENDER_SCALE * width / ClientUtil.DEFAULT_STAND_WIDTH,
				ClientUtil.PLAYER_RENDER_SCALE * height / ClientUtil.DEFAULT_STAND_HEIGHT
		};
	}

	protected void withSurfaceTranslucency(boolean enabled) {
		this.surfaceTranslucency = enabled;
	}

	public boolean usesSurfaceTranslucency() {
		return surfaceTranslucency;
	}

	/**
	 * A translucent Stand draws only its nearest surface, or its inner faces show through the outer ones.
	 * A skin that needs the layered look says "surface_translucency": false.
	 */
	public static boolean surfaceTranslucencyFrom(com.google.gson.JsonObject skinInfo) {
		return !skinInfo.has("surface_translucency") || skinInfo.get("surface_translucency").getAsBoolean();
	}

	protected void withDrawsAura(@Nullable Boolean drawsAura) {
		this.drawsAura = drawsAura;
	}

	/** False for a skin whose Stand has no visible body: the aura mask would draw its silhouette in solid white for every viewer. A skin that says nothing takes the default skin's. */
	public boolean drawsAura() {
		if (drawsAura != null) {
			return drawsAura;
		}
		return this == defaultSkin || defaultSkin == null || defaultSkin.drawsAura == null || defaultSkin.drawsAura;
	}

	/** "aura": false in skin.json; null when the skin says nothing or says something that is no boolean. */
	@Nullable
	public static Boolean drawsAuraFrom(com.google.gson.JsonObject skinInfo) {
		if (skinInfo.get("aura") instanceof com.google.gson.JsonPrimitive flag && flag.isBoolean()) {
			return flag.getAsBoolean();
		}
		return null;
	}

	protected void withHeadLookLimit(@Nullable float[] limit) {
		this.headLookLimit = limit;
	}

	/** Degrees the head may follow the look, { up and down, sideways }; null for no limit. A skin without its own takes the default skin's, as with the scale. */
	@Nullable
	public float[] getHeadLookLimit() {
		if (headLookLimit != null) {
			return headLookLimit;
		}
		return this != defaultSkin && defaultSkin != null ? defaultSkin.headLookLimit : null;
	}

	/** "head_look_limit": [27.5, 22.5] in skin.json, for a model whose head would go through its body. */
	@Nullable
	public static float[] headLookLimitFrom(com.google.gson.JsonObject skinInfo) {
		if (skinInfo.get("head_look_limit") instanceof com.google.gson.JsonArray limit && limit.size() >= 2) {
			return new float[] { Math.abs(limit.get(0).getAsFloat()), Math.abs(limit.get(1).getAsFloat()) };
		}
		return null;
	}

	protected void withHeadChestLimit(@Nullable Float limit) {
		this.headChestLimit = limit;
	}

	/** Degrees the head may turn away from the chest to either side, the rest turns the body; null for no limit. A skin without its own takes the default skin's. */
	@Nullable
	public Float getHeadChestLimit() {
		if (headChestLimit != null) {
			return headChestLimit;
		}
		return this != defaultSkin && defaultSkin != null ? defaultSkin.headChestLimit : null;
	}

	/** "head_chest_limit": 60 in skin.json, for a model whose clips already twist the head away from the chest. */
	@Nullable
	public static Float headChestLimitFrom(com.google.gson.JsonObject skinInfo) {
		if (skinInfo.get("head_chest_limit") instanceof com.google.gson.JsonPrimitive limit && limit.isNumber()) {
			float degrees = Math.abs(limit.getAsFloat());
			return Float.isFinite(degrees) ? degrees : null;
		}
		return null;
	}

	protected void withAuthors(List<String> authors) {
		this.authors = authors;
	}

	public List<String> getAuthors() {
		return authors;
	}

	/**
	 * The optional "authors" of a skin.json: an array of names, or one string as the official skins write it. Credit is no
	 * reason to refuse a skin: what is no name is left out.
	 */
	public static List<String> authorsFrom(com.google.gson.JsonObject skinInfo) {
		com.google.gson.JsonElement given = skinInfo.get("authors");
		if (given != null && given.isJsonPrimitive() && given.getAsJsonPrimitive().isString()) {
			return given.getAsString().isBlank() ? List.of() : List.of(given.getAsString().trim());
		}
		if (!(given instanceof com.google.gson.JsonArray names)) {
			return List.of();
		}
		List<String> authors = new ArrayList<>(names.size());
		for (com.google.gson.JsonElement name : names) {
			if (name.isJsonPrimitive() && name.getAsJsonPrimitive().isString() && !name.getAsString().isBlank()) {
				authors.add(name.getAsString().trim());
			}
		}
		return List.copyOf(authors);
	}

	/** The skin's name for the skins tab (StandSkinNames). */
	public Component displayName() {
		String standNameKey = Util.makeDescriptionId("stand", standTypeId);
		return StandSkinNames.displayName(getOwnTranslation(standNameKey), skinId, isDefault,
				() -> Component.translatable(standNameKey));
	}

	/** The line that credits the skin's authors, or empty for a skin with none. */
	public Optional<Component> authorsLine() {
		return authors.isEmpty() ? Optional.empty()
				: Optional.of(Component.translatable("jojo_ripples.stand_skins.authors", String.join(", ", authors)));
	}

	protected void withSoundEvents(Map<ResourceLocation, WeighedSoundEvents> soundEvents) {
		this.soundEvents = soundEvents;
	}
	
	protected void withSounds(Map<ResourceLocation, ResourceLocation> sounds) {
		this.existingSounds = sounds;
	}
	
	protected void withTranslations(Map<String, Map<String, String>> translations) {
		Objects.requireNonNull(translations);
		Map<String, Map<String, String>> copy = new HashMap<>();
		translations.forEach((language, values) -> copy.put(language, Map.copyOf(values)));
		this.translations = copy;
	}

	
	public int getColor() {
		if (this.color.isPresent()) {
			return this.color.getAsInt();
		}
		if (this != defaultSkin && defaultSkin != null && defaultSkin.color.isPresent()) {
			return defaultSkin.color.getAsInt();
		}
		return 0xffffff;
	}

	protected void withTextOnWhite(OptionalInt textOnWhite) {
		this.textOnWhite = textOnWhite;
	}

	/** The skin's colour for its name on the classic skins tab's white paper, as the official skin.json gives it. */
	public int textOnWhite() {
		if (this.textOnWhite.isPresent()) {
			return this.textOnWhite.getAsInt();
		}
		if (this != defaultSkin && defaultSkin != null && defaultSkin.textOnWhite.isPresent()) {
			return defaultSkin.textOnWhite.getAsInt();
		}
		return StandSkinColors.NONE.textOnWhite();
	}

	/** The skin's own "stand_skin.desc" line (official skin language files), or null for a skin that has none. */
	@Nullable
	public Component description() {
		String description = getOwnTranslation("stand_skin.desc");
		return description != null && !description.isBlank()
				? Component.literal(description).withStyle(ChatFormatting.DARK_GRAY) : null;
	}
	
	@Nullable
	public Holder<StoryPart> getStoryPart(HolderLookup.Provider registries) {
		ResourceLocation storyPartId = null;
		if (this.storyPart.isPresent()) {
			storyPartId = this.storyPart.get();
		}
		if (this != defaultSkin && defaultSkin != null && defaultSkin.storyPart.isPresent()) {
			storyPartId = defaultSkin.storyPart.get();
		}
		
		if (storyPartId != null) {
			ResourceLocation id = storyPartId;
			Holder<StoryPart> storyPart = registries.lookup(JojoRegistries.STORY_PARTS_REG_KEY)
					.flatMap(registry -> registry.get(ResourceKey.create(JojoRegistries.STORY_PARTS_REG_KEY, id)))
					.filter(Holder.Reference::isBound)
					.orElse(null);
			return storyPart;
		}
		return null;
	}
	
	public ResourceLocation getTexture(ResourceLocation path) {
		return getTexture(path, path);
	}
	
	public ResourceLocation getTexture(ResourceLocation path, ResourceLocation defaultTex) {
		ResourcePathChecker remapped = remapAssetPath(path);
		if (this != defaultSkin && defaultSkin != null) {
			return remapped.or(() -> defaultSkin.getTexture(path, defaultTex));
		}
		else {
			return remapped.or(defaultTex);
		}
	}
	
	public ResourceLocation getStandTexture(ResourceLocation defaultTex) {
		if (this != defaultSkin && defaultSkin != null) {
			return this.standTexture.or(() -> defaultSkin.getStandTexture(defaultTex));
		}
		else {
			return this.standTexture.or(defaultTex);
		}
	}
	
	/**
	 * The model at {@code modelPath} as {@code newModelFactory} builds it. Each kind of factory (its class: one per
	 * lambda or method-reference call site) gets its own model, also for a model this skin takes from its default skin:
	 * a skin shown by a foreign Stand (StandSkinOverrides) must not hand a model made for one renderer to another. The
	 * class, not the factory object, is the key, so a caller that writes {@code renderer::createModel} anew for every
	 * draw still gets the model it built the first time.
	 */
	@SuppressWarnings("unchecked")
	public <M extends Model> M getModel(ResourceLocation modelPath, Function<LayerDefinition, M> newModelFactory) {
		Class<?> factoryKind = newModelFactory.getClass();
		Map<Class<?>, Optional<Object>> byFactory = createdModelsCache.get(modelPath);
		Optional<Object> cached = byFactory != null ? byFactory.get(factoryKind) : null;
		if (cached != null) {
			return (M) cached.orElse(null);
		}
		LayerDefinition modelDefinition = models.get(modelPath);
		if (modelDefinition != null) {
			M model = newModelFactory.apply(modelDefinition);
			createdModelsCache.computeIfAbsent(modelPath, __ -> new HashMap<>())
					.put(factoryKind, Optional.ofNullable(model));
			return model;
		}

		if (this != defaultSkin && defaultSkin != null) {
			return defaultSkin.getModel(modelPath, newModelFactory);
		}

		return null;
	}

	/**
	 * This skin's Stand model as {@code renderer} builds it, or its default skin's, or null (the renderer then draws its
	 * missing-skin model). Each renderer gets its own model: a skin may be shown by a foreign Stand's renderer
	 * (StandSkinOverrides), whose model class and render state differ.
	 */
	@SuppressWarnings("unchecked")
	public
		<T extends StandEntity,
		S extends StandEntityRenderState,
		M extends StandEntityModel<T, S>>
	M getStandModel(StandEntityRenderer<T, S, M> renderer) {
		Optional<Object> cached = createdStandModels.get(renderer);
		if (cached != null) {
			return (M) cached.orElse(null);
		}
		return standModelFor(renderer, renderer::createStandModel);
	}

	/** {@link #getStandModel}'s cache and fallback, with the renderer as {@code owner} and its model factory. */
	@SuppressWarnings("unchecked")
	<M> M standModelFor(Object owner, Function<LayerDefinition, ? extends M> factory) {
		Optional<Object> cached = createdStandModels.get(owner);
		if (cached != null) {
			return (M) cached.orElse(null);
		}
		if (this.standModel != null) {
			M model = factory.apply(this.standModel);
			createdStandModels.put(owner, Optional.ofNullable(model));
			return model;
		}

		if (this != defaultSkin && defaultSkin != null) {
			return defaultSkin.standModelFor(owner, factory);
		}

		return null;
	}
	
	public LayerDefinition getModelDef(ResourceLocation modelId) {
		LayerDefinition model = models.get(modelId);
		if (model != null || this == defaultSkin) {
			return model;
		}
		
		if (defaultSkin != null) {
			return defaultSkin.getModelDef(modelId);
		}
		return null;
	}
	
	public LayerDefinition getStandModelDef() {
		if (standModel != null) {
			return standModel;
		}

		if (defaultSkin != null) {
			return defaultSkin.standModel;
		}
		return null;
	}
	
	public RotpAnimDefinition getAnimation(ResourceLocation modelId, Function<AnimationSet, RotpAnimDefinition> getAnim) {
		AnimationSet anims = this.animations.get(modelId);
		if (anims != null || this == defaultSkin) {
			RotpAnimDefinition anim = getAnim.apply(anims);
			if (anim != null) {
				return anim;
			}
		}
		
		if (defaultSkin != null) {
			return defaultSkin.getAnimation(modelId, getAnim);
		}
		return null;
	}
	
	public RotpAnimDefinition getStandAnimation(Function<AnimationSet, RotpAnimDefinition> getAnim) {
		if (this.standEntityAnims != null) {
			RotpAnimDefinition anim = getAnim.apply(this.standEntityAnims);
			if (anim != null) {
				return anim;
			}
		}
		
		if (defaultSkin != null && defaultSkin.standEntityAnims != null) {
			return getAnim.apply(defaultSkin.standEntityAnims);
		}
		return null;
	}
	
	public AnimationSet getAnimations() {
		return standEntityAnims;
	}

	public boolean hasModelScale() {
		if (renderScale != null) {
			return true;
		}
		return this != defaultSkin && defaultSkin != null && defaultSkin.renderScale != null;
	}

	protected static final float[] DEFAULT_SCALE = new float[] { 1, 1 };
	public float[] getModelScale() {
		if (renderScale != null) {
			return renderScale;
		}
		if (this != defaultSkin && defaultSkin != null && defaultSkin.renderScale != null) {
			return defaultSkin.renderScale;
		}
		return DEFAULT_SCALE;
	}
	
	public GuiIcon getStandIcon() {
		if (standIcon == null) {
			ResourcePathChecker iconPath = remapAssetPath(standTypeId.withPath("textures/stand_icon.png"));
			boolean createIcon = this == defaultSkin || defaultSkin == null || iconPath.resourceExists();
			this.standIcon = createIcon ? Optional.of(new GuiIcon(iconPath.path, 16, 16)) : null;
		}
		if (standIcon != null) {
			return standIcon.get();
		}
		if (defaultSkin != null && this != defaultSkin) {
			return defaultSkin.getStandIcon();
		}
		throw new IllegalStateException();
	}
	
//	public WeighedSoundEvents getSoundEvent(SoundEvent soundEvent) {
//		return getSoundEvent(soundEvent.location());
//	}
	
	public WeighedSoundEvents getSoundEvent(ResourceLocation soundEventLocation) {
		WeighedSoundEvents sound = this.soundEvents.get(soundEventLocation);
		if (sound != null) {
			return sound;
		}
		
		if (this != defaultSkin && defaultSkin != null) {
			return defaultSkin.getSoundEvent(soundEventLocation);
		}
		return null;
	}
	
	public Sound overrideSound(Sound sound) {
		ResourceLocation key = sound.getLocation();
		Sound cached = remappedSound.get(key);
		if (cached != null) {
			return cached;
		}
		ResourceLocation path = existingSounds.get(key);
		if (path != null) {
			return remappedSound.compute(key, (__, ___) -> new CustomPathSound(sound, path));
		}
		
		if (this != defaultSkin && defaultSkin != null) {
			return defaultSkin.overrideSound(sound);
		}
		return null;
	}
	
	
	public ResourcePathChecker remapAssetPath(ResourceLocation path) {
		return remapPathCache.computeIfAbsent(path, asset -> ResourcePathChecker.getOrCreate(StandSkinPaths.REMAP.apply(asset, skinId)));
	}
	
	
	public MutableComponent translatable(String key) {
		String override = getTranslation(key);
		return override != null ? Component.literal(override) : Component.translatable(key);
	}

	public MutableComponent translatable(String key, Object... args) {
		String override = getTranslation(key);
		return override != null ? Component.literal(formatTranslation(override, args)) : Component.translatable(key, args);
	}

	public boolean hasTranslation(String key) {
		return getTranslation(key) != null;
	}
	
	@Nullable
	protected String getTranslation(String key) {
		String translation = getOwnTranslation(key);
		if (translation != null) {
			return translation;
		}
		if (this != defaultSkin && defaultSkin != null) {
			return defaultSkin.getTranslation(key);
		}
		return null;
	}
	
	@Nullable
	private String getOwnTranslation(String key) {
		if (translations.isEmpty()) {
			return null;
		}
		
		String language = Minecraft.getInstance().getLanguageManager().getSelected();
		String translation = getTranslation(language, key);
		if (translation != null) {
			return translation;
		}
		return getTranslation("en_us", key);
	}
	
	@Nullable
	private String getTranslation(String language, String key) {
		Map<String, String> lang = translations.get(language);
		return lang != null ? lang.get(key) : null;
	}
	
	static String formatTranslation(String translation, Object... args) {
		try {
			return String.format(java.util.Locale.ROOT, translation, formatArgs(args));
		}
		catch (IllegalFormatException e) {
			return translation;
		}
	}
	
	/**
	 * A skin's translation is formatted with {@link String#format}, not by the game's translation lookup, so a
	 * {@link Component} argument (an entity or item name) would print its {@code toString()} -
	 * "translation{key='entity.minecraft.cow', args=[]}". Pass its visible text instead.
	 */
	static Object[] formatArgs(Object[] args) {
		Object[] formatArgs = args.clone();
		for (int i = 0; i < formatArgs.length; i++) {
			if (formatArgs[i] instanceof Component component) {
				formatArgs[i] = component.getString();
			}
		}
		return formatArgs;
	}
	
}
