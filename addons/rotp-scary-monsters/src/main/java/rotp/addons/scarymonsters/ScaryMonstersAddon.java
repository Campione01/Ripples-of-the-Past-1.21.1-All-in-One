package rotp.addons.scarymonsters;

import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;

import static rotp.core.init.power.ModStands.SWITCH_SPECIAL;
import static rotp.core.init.power.ModStands.USE_SPECIAL;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

import rotp.core.api.RotpAddonApi;
import rotp.core.api.overwrite.OverwriteProviders;
import rotp.core.core.JojoRegistries;
import rotp.core.impl.stands._entitybase.StandEntityBlockAbility;
import rotp.core.init.ModSoundEvents;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.controls.InputKey;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.StandUnlockableSkill;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.util.sound.OstSoundList;

import rotp.addons.scarymonsters.ability.ScaryMonstersAbility;
import rotp.addons.scarymonsters.ability.ScaryMonstersAbility.Mode;
import rotp.addons.scarymonsters.ability.ScaryMonstersBarrageAbility;
import rotp.addons.scarymonsters.ability.ScaryMonstersHeavyAbility;
import rotp.addons.scarymonsters.ability.ScaryMonstersHeavyAbility.Kind;
import rotp.addons.scarymonsters.ability.ScaryMonstersPunchAbility;
import rotp.addons.scarymonsters.client.ScaryMonstersClientEvents;
import rotp.addons.scarymonsters.effect.BleedingEffect;
import rotp.addons.scarymonsters.effect.DinosaurInfectionEffect;
import rotp.addons.scarymonsters.effect.DinosaurFormEffect;
import rotp.addons.scarymonsters.effect.DragonFormEffect;
import rotp.addons.scarymonsters.entity.AquaticScaryDinosaur;
import rotp.addons.scarymonsters.entity.FlyingScaryDinosaur;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.entity.ScaryMonstersStandEntity;
import rotp.addons.scarymonsters.entity.TemplatePickaxeEntity;
import rotp.addons.scarymonsters.item.CoffeeItem;
import rotp.addons.scarymonsters.kind.ScaryDinosaurLifeformRule;
import rotp.addons.scarymonsters.ability.ScaryChooseDinosaurAbility;
import rotp.addons.scarymonsters.ability.ScaryDinosaurOrdersAbility;
import rotp.addons.scarymonsters.network.ChooseDinosaurPayload;
import rotp.addons.scarymonsters.network.DinosaurChoicesPayload;
import rotp.addons.scarymonsters.command.DinosaurBonds;
import rotp.addons.scarymonsters.command.DinosaurOrders;
import rotp.addons.scarymonsters.command.DinosaurPanels;
import rotp.addons.scarymonsters.network.DinosaurKindsPayload;
import rotp.addons.scarymonsters.network.DinosaurOrderPayload;
import rotp.addons.scarymonsters.network.DinosaurRosterPayload;
import rotp.addons.scarymonsters.network.DinosaurRosterRequestPayload;
import rotp.addons.scarymonsters.network.ChannelPayload;
import rotp.addons.scarymonsters.network.MakeDinosaurCostsPayload;
import rotp.addons.scarymonsters.network.DinosaurToolTuningPayload;
import rotp.addons.scarymonsters.network.DinosaurToolActionPayload;
import rotp.addons.scarymonsters.network.DinosaurToolsPayload;
import rotp.addons.scarymonsters.network.DinosaurToolsRequestPayload;
import rotp.addons.scarymonsters.tool.DinosaurToolRepairRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;
import rotp.addons.scarymonsters.tool.DinosaurizedTool;
import net.minecraft.core.component.DataComponentType;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import rotp.addons.scarymonsters.state.DinosaurChoices;
import rotp.addons.scarymonsters.network.ScaryMonstersStatePayload;
import rotp.addons.scarymonsters.stand.ScaryMonstersStandType;
import rotp.addons.scarymonsters.state.ScaryMonstersState;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.JukeboxSong;
import net.minecraft.world.item.Rarity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

@Mod(ScaryMonstersAddon.MOD_ID)
public final class ScaryMonstersAddon {
    public static final String MOD_ID = "scary_monsters";
    public static final String NETWORK_PROTOCOL_VERSION = "11";
    public static final double EFFECTIVE_RANGE = 4.0D;
    public static final double MAX_RANGE = 4.0D;
    public static final double DRAGON_FORM_DAMAGE_REDUCTION = 0.5D;

    public static final DeferredRegister<AbilityType<?>> ABILITY_TYPES =
            DeferredRegister.create(JojoRegistries.ABILITY_TYPES_REG, MOD_ID);
    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES =
            DeferredRegister.create(Registries.ENTITY_TYPE, MOD_ID);
    public static final DeferredRegister<StandType> STAND_TYPES =
            DeferredRegister.create(JojoRegistries.DEFAULT_STANDS_REG, MOD_ID);
    public static final DeferredRegister<MobEffect> EFFECTS =
            DeferredRegister.create(Registries.MOB_EFFECT, MOD_ID);
    public static final DeferredRegister.Items ITEMS =
            DeferredRegister.createItems(MOD_ID);
    public static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(Registries.SOUND_EVENT, MOD_ID);
    private static final DeferredRegister<DataComponentType<?>> DATA_COMPONENTS =
            DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, MOD_ID);
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<DinosaurizedTool>> DINOSAURIZED_TOOL =
            DATA_COMPONENTS.register("dinosaurized_tool", () -> DataComponentType.<DinosaurizedTool>builder()
                    .persistent(DinosaurizedTool.CODEC).networkSynchronized(DinosaurizedTool.STREAM_CODEC).build());

    private static final DeferredRegister<RecipeSerializer<?>> TOOL_RECIPES =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, MOD_ID);
    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<DinosaurToolRepairRecipe>> DINOSAUR_TOOL_REPAIR =
            TOOL_RECIPES.register("repair_item", () -> new SimpleCraftingRecipeSerializer<>(DinosaurToolRepairRecipe::new));

    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MOD_ID);

    public static final Supplier<AttachmentType<DinosaurParts>> PARTS = ATTACHMENTS.register(
            "dinosaur_parts", () -> AttachmentType.builder(() -> DinosaurParts.RAPTOR)
                    .serialize(DinosaurParts.CODEC).copyOnDeath()
                    .sync((holder, player) -> holder == player, DinosaurParts.STREAM_CODEC).build());
    // Keep the record IDs and clocks on the server. Trackers receive just the current form.
    static final Supplier<AttachmentType<MorphOverlays>> MORPH_OVERLAYS = ATTACHMENTS.register(
            "morph_overlays", () -> AttachmentType.builder(MorphOverlays::new).serialize(MorphOverlays.CODEC).build());
    public static final Supplier<AttachmentType<DinosaurParts>> EFFECTIVE_PARTS = ATTACHMENTS.register(
            "effective_parts", () -> AttachmentType.builder(() -> DinosaurParts.RAPTOR)
                    .sync(DinosaurParts.STREAM_CODEC).build());

    /** Make Dinosaur's kind per list and size class; kept through death. */
    public static final Supplier<AttachmentType<DinosaurChoices>> CHOICES = ATTACHMENTS.register(
            "dinosaur_choices", () -> AttachmentType.serializable(DinosaurChoices::new).copyOnDeath().build());
    public static final Supplier<AttachmentType<ScaryMonstersState>> STATE =
            ATTACHMENTS.register(
                    "state",
                    () -> AttachmentType.serializable(
                                    holder -> holder instanceof LivingEntity
                                            ? new ScaryMonstersState() : null)
                            .build());

    public static final DeferredHolder<MobEffect, DragonFormEffect> DRAGON_FORM =
            EFFECTS.register("dragon_form", DragonFormEffect::new);
    public static final DeferredHolder<MobEffect, DinosaurFormEffect> DINOSAUR_FORM =
            EFFECTS.register("dinosaur_form", DinosaurFormEffect::new);
    public static final DeferredHolder<MobEffect, BleedingEffect> BLEEDING =
            EFFECTS.register("bleeding", BleedingEffect::new);
    public static final DeferredHolder<MobEffect, DinosaurInfectionEffect> DINOSAUR_INFECTION =
            EFFECTS.register("dinosaur_infection", DinosaurInfectionEffect::new);

    public static final ResourceKey<JukeboxSong> DIEGO_SONG = ResourceKey.create(
            Registries.JUKEBOX_SONG, id("diego_music"));
    public static final DeferredItem<Item> COFFEE_FULL = ITEMS.register(
            "coffee_full", () -> new CoffeeItem(new Item.Properties().stacksTo(1)));
    public static final DeferredItem<Item> COFFEE_EMPTY = ITEMS.register(
            "coffee_empty", () -> new Item(new Item.Properties().stacksTo(16)));
    public static final DeferredItem<Item> DIEGO_MUSIC_ITEM = ITEMS.register(
            "diego_music",
            () -> new Item(new Item.Properties()
                    .jukeboxPlayable(DIEGO_SONG)
                    .rarity(Rarity.RARE)
                    .stacksTo(1)));

    public static final DeferredHolder<SoundEvent, SoundEvent> SUMMON_VOICE = sound("summon_voice_1");
    public static final DeferredHolder<SoundEvent, SoundEvent> HEAVY_VOICE = sound("heavy_voice_1");
    public static final DeferredHolder<SoundEvent, SoundEvent> FINISHER_VOICE = sound("finisher_voice_1");
    public static final DeferredHolder<SoundEvent, SoundEvent> BARRAGE_VOICE = sound("barrage_voice_1");
    public static final DeferredHolder<SoundEvent, SoundEvent> DYNAMIC_VISION_SOUND = sound("dynamic_vision_activate");
    public static final DeferredHolder<SoundEvent, SoundEvent> SLASH_SOUND = sound("slash_sound");
    public static final DeferredHolder<SoundEvent, SoundEvent> DINOSAURIFY_VOICE = sound("dinosaurify_voice");
    public static final DeferredHolder<SoundEvent, SoundEvent> COFFEE_SOUND = sound("coffee");
    public static final DeferredHolder<SoundEvent, SoundEvent> BARRAGE_SWING = sound("barrage_swing");
    public static final DeferredHolder<SoundEvent, SoundEvent> DRAGON_TRANSFORM = sound("jiao");
    public static final DeferredHolder<SoundEvent, SoundEvent> DIEGO_MUSIC = sound("diego_music");
    public static final OstSoundList OST = new OstSoundList(id("diego_bgm"), SOUNDS);

    public static final DeferredHolder<EntityType<?>, EntityType<ScaryMonstersStandEntity>> STAND_ENTITY =
            ENTITY_TYPES.register("example_stand", key -> EntityType.Builder
                    .<ScaryMonstersStandEntity>of(ScaryMonstersStandEntity::new, MobCategory.MISC)
                    .noSave().noSummon().sized(0.7F, 2.1F)
                    .clientTrackingRange(16).updateInterval(2)
                    .build(key.toString()));
    public static final DeferredHolder<EntityType<?>, EntityType<ScaryDinosaurEntity>> DINOSAUR =
            ENTITY_TYPES.register("dinosaur", key -> EntityType.Builder
                    .<ScaryDinosaurEntity>of(ScaryDinosaurEntity::new, MobCategory.MONSTER)
                    .sized(0.5F, 1.2F).clientTrackingRange(80).updateInterval(1)
                    .build(key.toString()));
    /** The pterosaur and swimming bodies: navigation and movement cannot be swapped on a living mob. */
    public static final DeferredHolder<EntityType<?>, EntityType<FlyingScaryDinosaur>> FLYING_DINOSAUR =
            ENTITY_TYPES.register("flying_dinosaur", key -> EntityType.Builder
                    .<FlyingScaryDinosaur>of(FlyingScaryDinosaur::new, MobCategory.MONSTER)
                    .sized(0.5F, 1.2F).clientTrackingRange(80).updateInterval(1)
                    .build(key.toString()));
    public static final DeferredHolder<EntityType<?>, EntityType<AquaticScaryDinosaur>> AQUATIC_DINOSAUR =
            ENTITY_TYPES.register("aquatic_dinosaur", key -> EntityType.Builder
                    .<AquaticScaryDinosaur>of(AquaticScaryDinosaur::new, MobCategory.MONSTER)
                    .sized(0.5F, 1.2F).clientTrackingRange(80).updateInterval(1)
                    .build(key.toString()));
    public static final DeferredHolder<EntityType<?>, EntityType<TemplatePickaxeEntity>> TEMPLATE_PICKAXE =
            ENTITY_TYPES.register("example_pickaxe", key -> EntityType.Builder
                    .<TemplatePickaxeEntity>of(TemplatePickaxeEntity::new, MobCategory.MISC)
                    .noSave().noSummon().sized(1.0F, 1.0F)
                    .clientTrackingRange(32).updateInterval(2)
                    .build(key.toString()));

    public static final DeferredHolder<StandType, ScaryMonstersStandType> SCARY_MONSTERS =
            STAND_TYPES.register("example_stand", ScaryMonstersAddon::createStand);

    private static final Map<String, DeferredHolder<AbilityType<?>, ? extends AbilityType<?>>> ABILITIES =
            abilities();
    // 1.16 registered example_stand_block as a plain StandEntityBlock, so the core treats it as the Stand's guard.
    private static final String BLOCK = "example_stand_block";
    private static final DeferredHolder<AbilityType<?>, AbilityType<StandEntityBlockAbility>> BLOCK_ABILITY =
            ABILITY_TYPES.register(BLOCK, key -> new AbilityType<>(key, StandEntityBlockAbility::new));

    public static final ResourceLocation DINOSAUR_FORM_SOURCE = id("dinosaur_form");

    public ScaryMonstersAddon(IEventBus bus, ModContainer modContainer) {
        if (!RotpAddonApi.supportsAbi(1)
                // stopsOnHeavyAttack and the auto-guard opt-out (R146 core)
                || !RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_ENTITY_ACTION_HOOKS_V1)
                // StandUserGuard#blockedWhole for the Dynamic Vision counter (R147 core)
                || !RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_STAND_USER_GUARD_V1)) {
            throw new IllegalStateException("Scary Monsters requires ROTP addon ABI 1 with entity action hooks"
                    + " (a core from the same release).");
        }
        if (!RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_STAND_NULLIFICATION_V1)) {
            throw new IllegalStateException("Scary Monsters requires the core's Stand nullification event (stand_nullification_v1).");
        }
        if (!RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_OVERWRITE_PROVIDERS_V1)) {
            throw new IllegalStateException("Scary Monsters requires the core's overwrite_providers_v1 feature.");
        }
        // the shared creature layer: bonds, orders, the disguise order, outlines, one boss set (CREATURE-AI)
        for (String feature : new String[]{RotpAddonApi.FEATURE_CREATURE_BONDS_V1, RotpAddonApi.FEATURE_CREATURE_ORDERS_V1,
                RotpAddonApi.FEATURE_MOB_CONTROL_V1, RotpAddonApi.FEATURE_CREATURE_DISGUISE_V1,
                RotpAddonApi.FEATURE_CREATURE_OUTLINES_V1, RotpAddonApi.FEATURE_BOSS_LIKE_ENTITIES_V1}) {
            if (!RotpAddonApi.supportsFeature(feature)) {
                throw new IllegalStateException("Scary Monsters requires the core's creature layer (" + feature + ").");
            }
        }
        ABILITY_TYPES.register(bus);
        ENTITY_TYPES.register(bus);
        STAND_TYPES.register(bus);
        EFFECTS.register(bus);
        ITEMS.register(bus);
        SOUNDS.register(bus);
        ATTACHMENTS.register(bus);
        DATA_COMPONENTS.register(bus);
        TOOL_RECIPES.register(bus);
        bus.addListener(ModConfigEvent.Reloading.class, ScaryMonstersEvents::onToolConfigReload);
        bus.addListener(ScaryMonstersEvents::registerAttributes);
        bus.addListener(ScaryDinosaurLifeformRule::register);
        bus.addListener(ScaryMonstersAddon::registerPayloads);
        bus.addListener(ScaryMonstersAddon::registerOverwrites);
        if (net.neoforged.fml.ModList.get().isLoaded("rotp_anubis")) {
            bus.addListener((FMLCommonSetupEvent event) -> event.enqueueWork(AnubisBond::register));
        }
        bus.addListener(ScaryMonstersAddon::addCreativeTabItems);
        modContainer.registerConfig(
                ModConfig.Type.COMMON, ScaryMonstersConfig.SPEC);
        // a dedicated server tracks but never loads a CLIENT config, and the spec class is common
        modContainer.registerConfig(ModConfig.Type.CLIENT, ScaryMonstersClientConfig.SPEC);
        DinosaurOrders.TYPES.register(bus);
        DinosaurBonds.register();
        DinosaurOrders.register();
        DinosaurPanels.register();
        rotp.core.api.entity.PlayerVessels.registerLethalHitHandler(ScaryPossessions.SOURCE, ScaryInfections::possessOnLethalHit);
        if (FMLEnvironment.dist.isClient()) {
            ScaryMonstersClientEvents.registerConfigScreen(modContainer);
        }
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    private static void registerOverwrites(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> OverwriteProviders.register(MOD_ID, MorphPartProvider.HANDLER, new MorphPartProvider()));
    }

    private static void addCreativeTabItems(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == rotp.core.init.ModItems.MAIN_TAB.getKey()) {
            event.accept(DIEGO_MUSIC_ITEM.get());
            event.accept(COFFEE_EMPTY.get());
            event.accept(COFFEE_FULL.get());
        }
    }
    public static ScaryMonstersState state(LivingEntity entity) { return entity.getData(STATE); }
    public static boolean isUser(LivingEntity entity) {
        var power = rotp.core.powersystem.standpower.StandPower.get(entity);
        return power != null && power.getPowerType() == SCARY_MONSTERS.get();
    }

    private static DeferredHolder<AbilityType<?>, AbilityType<ScaryMonstersAbility>> ability(String id, Mode mode) {
        return ABILITY_TYPES.register(id, key -> new AbilityType<>(key,
                (type, abilityId) -> new ScaryMonstersAbility(type, abilityId, mode)));
    }
    // 1.16 PunchLeftAction and BarrageAction were a StandEntityLightAttack and a StandEntityMeleeBarrage.
    private static DeferredHolder<AbilityType<?>, AbilityType<ScaryMonstersPunchAbility>> punch(String id) {
        return ABILITY_TYPES.register(id, key -> new AbilityType<>(key, ScaryMonstersPunchAbility::new));
    }
    private static DeferredHolder<AbilityType<?>, AbilityType<ScaryMonstersBarrageAbility>> barrage(String id) {
        return ABILITY_TYPES.register(id, key -> new AbilityType<>(key, ScaryMonstersBarrageAbility::new));
    }
    // 1.16 registered these four as StandEntityHeavyAttacks.
    private static DeferredHolder<AbilityType<?>, AbilityType<ScaryMonstersHeavyAbility>> heavy(String id, Kind kind) {
        return ABILITY_TYPES.register(id, key -> new AbilityType<>(key,
                (type, abilityId) -> new ScaryMonstersHeavyAbility(type, abilityId, kind)));
    }
    private static DeferredHolder<SoundEvent, SoundEvent> sound(String id) {
        return SOUNDS.register(id, () -> SoundEvent.createVariableRangeEvent(ScaryMonstersAddon.id(id)));
    }
    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar(NETWORK_PROTOCOL_VERSION);
        registrar.playToClient(
                ScaryMonstersStatePayload.TYPE,
                ScaryMonstersStatePayload.STREAM_CODEC,
                ScaryMonstersStatePayload::handle)
                .playToClient(DinosaurKindsPayload.TYPE, DinosaurKindsPayload.STREAM_CODEC,
                        DinosaurKindsPayload::handle)
                .playToClient(DinosaurChoicesPayload.TYPE, DinosaurChoicesPayload.STREAM_CODEC,
                        DinosaurChoicesPayload::handle)
                .playToServer(ChooseDinosaurPayload.TYPE, ChooseDinosaurPayload.STREAM_CODEC,
                        ChooseDinosaurPayload::handle)
                .playToServer(ChoosePartPayload.TYPE, ChoosePartPayload.STREAM_CODEC, ChoosePartPayload::handle)
                .playToClient(DinosaurRosterPayload.TYPE, DinosaurRosterPayload.STREAM_CODEC,
                        DinosaurRosterPayload::handle)
                .playToServer(DinosaurOrderPayload.TYPE, DinosaurOrderPayload.STREAM_CODEC,
                        DinosaurOrderPayload::handle)
                .playToServer(DinosaurRosterRequestPayload.TYPE, DinosaurRosterRequestPayload.STREAM_CODEC,
                        DinosaurRosterRequestPayload::handle)
                .playToClient(ChannelPayload.TYPE, ChannelPayload.STREAM_CODEC, ChannelPayload::handle)
                .playToClient(MakeDinosaurCostsPayload.TYPE, MakeDinosaurCostsPayload.STREAM_CODEC,
                        MakeDinosaurCostsPayload::handle)
                .playToClient(DinosaurToolTuningPayload.TYPE, DinosaurToolTuningPayload.STREAM_CODEC,
                        DinosaurToolTuningPayload::handle)
                .playToServer(DinosaurToolsRequestPayload.TYPE, DinosaurToolsRequestPayload.STREAM_CODEC, DinosaurToolsRequestPayload::handle)
                .playToServer(DinosaurToolActionPayload.TYPE, DinosaurToolActionPayload.STREAM_CODEC, DinosaurToolActionPayload::handle);
        registrar.versioned(DinosaurToolsPayload.NETWORK_VERSION)
                .playToClient(DinosaurToolsPayload.TYPE, DinosaurToolsPayload.STREAM_CODEC, DinosaurToolsPayload::handle);
    }

    private static ScaryMonstersStandType createStand(ResourceLocation id) {
        MovesetBuilder moveset = new MovesetBuilder();
        ABILITIES.forEach((name, type) -> moveset.addAbility(name, (AbilityType<?>) type.get()));
        moveset.addAbility(BLOCK, BLOCK_ABILITY);
        moveset.makeControlScheme("hotbar")
                .bind("example_stand_punch", InputMethod.CLICK, InputKey.LMB)
                .bind("example_stand_barrage", InputMethod.HOLD, InputKey.LMB)
                .bind("example_stand_heavy_punch", InputMethod.CLICK, InputKey.RMB)
                .bind("example_stand_block", InputMethod.HOLD, InputKey.RMB)
                .makeHotbar(0, USE_SPECIAL, SWITCH_SPECIAL)
                .addToHotbar("example_stand_finisher_punchs_wish_its_tail", 0, InputMethod.CLICK)
                .addToHotbar("slash", 0, InputMethod.CLICK)
                .addToHotbar("dynamic_vision", 0, InputMethod.CLICK)
                .addHotbarSlotVariation(
                        "dynamic_vision_close",
                        "dynamic_vision",
                        InputKey.Modifier.SHIFT,
                        InputMethod.CLICK)
                .addToHotbar("dragon", 0, InputMethod.HOLD)
                .addHotbarSlotVariation(
                        "dragon_close",
                        "dragon",
                        InputKey.Modifier.SHIFT,
                        InputMethod.CLICK)
                .addToHotbar("dinosaurify", 0, InputMethod.HOLD)
                .addHotbarSlotVariation(
                        "dinosaurify_revert",
                        "dinosaurify",
                        InputKey.Modifier.SHIFT,
                        InputMethod.HOLD)
                .addToHotbar("make_dinosaur", 0, InputMethod.HOLD)
                .addHotbarSlotVariation(
                        "choose_dinosaur",
                        "make_dinosaur",
                        InputKey.Modifier.SHIFT,
                        InputMethod.CLICK)
                .addToHotbar("dinosaurize_tool", 0, InputMethod.HOLD)
                .addHotbarSlotVariation(
                        "dinosaurize_tool_revert",
                        "dinosaurize_tool",
                        InputKey.Modifier.SHIFT,
                        InputMethod.CLICK)
                .addToHotbar("block_to_dinosaur", 0, InputMethod.HOLD)
                .addHotbarSlotVariation(
                        "revert_block_to_dinosaur",
                        "block_to_dinosaur",
                        InputKey.Modifier.SHIFT,
                        InputMethod.HOLD)
                .addToHotbar("dinosaur_orders", 0, InputMethod.CLICK)
                .addToHotbar("dinosaur_form", 0, InputMethod.HOLD)
                .addHotbarSlotVariation(
                        "dinosaur_form_close",
                        "dinosaur_form",
                        InputKey.Modifier.SHIFT,
                        InputMethod.HOLD)
                .finalizeControlScheme();
        moveset.makeControlScheme("keybinds")
                .bind("example_stand_punch", InputMethod.CLICK, InputKey.LMB)
                .bind("example_stand_barrage", InputMethod.HOLD, InputKey.LMB)
                .bind("example_stand_heavy_punch", InputMethod.CLICK, InputKey.RMB)
                .bind("example_stand_block", InputMethod.HOLD, InputKey.RMB)
                .finalizeControlScheme();
        for (String action : ABILITIES.keySet()) {
            if (!action.equals("example_stand_finisher_punch")) {
                moveset.addSkill(StandUnlockableSkill.startingAbility(action));
            }
        }
        moveset.addSkill(StandUnlockableSkill.startingAbility(BLOCK));
        ScaryMonstersStandType stand = new ScaryMonstersStandType(
                new StandStats.Builder().power(13.0D).speed(13.0D)
                        .range(EFFECTIVE_RANGE, MAX_RANGE)
                        .durability(14.0D).precision(8.0D)
                        .randomWeight(2.0D).build(),
                moveset, STAND_ENTITY.get(), id);
        stand.standDimensions(0.7F, 2.1F);
        stand.summonShout(() -> SUMMON_VOICE);
        stand.summonSound(() -> ModSoundEvents.STAND_SUMMON);
        stand.unsummonSound(() -> ModSoundEvents.STAND_UNSUMMON);
        stand.ost(() -> OST);
        return stand;
    }

    private static Map<String, DeferredHolder<AbilityType<?>, ? extends AbilityType<?>>> abilities() {
        Map<String, DeferredHolder<AbilityType<?>, ? extends AbilityType<?>>> map = new LinkedHashMap<>();
        map.put("example_stand_punch", punch("example_stand_punch"));
        map.put("example_stand_barrage", barrage("example_stand_barrage"));
        map.put("example_stand_finisher_punch", heavy("example_stand_finisher_punch", Kind.FINISHER));
        map.put("example_stand_heavy_punch", heavy("example_stand_heavy_punch", Kind.HEAVY));
        map.put("example_stand_finisher_punchs_wish_its_tail", heavy("example_stand_finisher_punchs_wish_its_tail", Kind.TAIL_SWEEP));
        map.put("dynamic_vision", ability("dynamic_vision", Mode.DYNAMIC_VISION));
        map.put("dynamic_vision_close", ability("dynamic_vision_close", Mode.DYNAMIC_VISION_CLOSE));
        map.put("slash", heavy("slash", Kind.SLASH));
        map.put("dinosaurify", ability("dinosaurify", Mode.DINOSAURIFY));
        map.put("dinosaurify_revert", ability("dinosaurify_revert", Mode.DINOSAURIFY_REVERT));
        map.put("dragon", ability("dragon", Mode.DRAGON));
        map.put("dragon_close", ability("dragon_close", Mode.DRAGON_CLOSE));
        map.put("block_to_dinosaur", ability("block_to_dinosaur", Mode.BLOCK_TO_DINOSAUR));
        map.put("revert_block_to_dinosaur", ability("revert_block_to_dinosaur", Mode.REVERT_BLOCK_TO_DINOSAUR));
        map.put("dinosaur_form", ability("dinosaur_form", Mode.DINOSAUR_FORM));
        map.put("dinosaur_form_close", ability("dinosaur_form_close", Mode.DINOSAUR_FORM_CLOSE));
        map.put("make_dinosaur", ability("make_dinosaur", Mode.MAKE_DINOSAUR));
        map.put("dinosaurize_tool", ability("dinosaurize_tool", Mode.DINOSAURIZE_TOOL));
        map.put("dinosaurize_tool_revert", ability("dinosaurize_tool_revert", Mode.DINOSAURIZE_TOOL_REVERT));
        map.put("choose_dinosaur", ABILITY_TYPES.register("choose_dinosaur",
                key -> new AbilityType<>(key, ScaryChooseDinosaurAbility::new)));
        map.put("dinosaur_orders", ABILITY_TYPES.register("dinosaur_orders",
                key -> new AbilityType<>(key, ScaryDinosaurOrdersAbility::new)));
        return java.util.Collections.unmodifiableMap(map);
    }
}
