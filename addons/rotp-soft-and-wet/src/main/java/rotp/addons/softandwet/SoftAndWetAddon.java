package rotp.addons.softandwet;

import static rotp.core.init.power.ModStands.SWITCH_SPECIAL;
import static rotp.core.init.power.ModStands.USE_SPECIAL;

import com.mojang.serialization.Codec;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.softandwet.ability.BubbleActionAbility;
import rotp.addons.softandwet.ability.BubbleActionAbility.Move;
import rotp.addons.softandwet.ability.RemoteBubbleAbility;
import rotp.addons.softandwet.ability.SoftAndWetFinisherAbility;
import rotp.addons.softandwet.ability.SoftAndWetHeavyPunchAbility;
import rotp.addons.softandwet.entity.CombatBubbleEntity;
import rotp.addons.softandwet.entity.EncasementBubbleEntity;
import rotp.addons.softandwet.entity.GoBeyondEntity;
import rotp.addons.softandwet.entity.PlunderBubbleEntity;
import rotp.addons.softandwet.entity.SoftAndWetBubbleEntity;
import rotp.addons.softandwet.ladder.BubbleScaffoldBlock;
import rotp.addons.softandwet.ladder.BubbleScaffoldBlockEntity;
import rotp.addons.softandwet.plunder.PlunderedState;
import rotp.addons.softandwet.shooting.Shooting;
import rotp.core.api.RotpAddonApi;
import rotp.core.core.JojoRegistries;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.controls.ControlSchemeTemplate;
import rotp.core.powersystem.ability.controls.InputKey;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.StandUnlockableSkill;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.entity.StandControlType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.util.sound.OstSoundList;

@Mod(SoftAndWetAddon.MOD_ID)
public final class SoftAndWetAddon {
    public static final String MOD_ID = "rotp_sw";
    public static final TagKey<Item> STAND_PROOF =
            TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("jojo_ripples", "stand_proof"));
    private static final int REQUIRED_CORE_ABI = 1;
    private static final InputKey.Modifier VARIATION = InputKey.Modifier.SHIFT;

    public static final DeferredRegister<AbilityType<?>> ABILITY_TYPES =
            DeferredRegister.create(JojoRegistries.ABILITY_TYPES_REG, MOD_ID);
    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES =
            DeferredRegister.create(Registries.ENTITY_TYPE, MOD_ID);
    public static final DeferredRegister<SoundEvent> SOUND_EVENTS =
            DeferredRegister.create(Registries.SOUND_EVENT, MOD_ID);
    public static final DeferredRegister<StandType> STAND_TYPES =
            DeferredRegister.create(JojoRegistries.DEFAULT_STANDS_REG, MOD_ID);
    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, MOD_ID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITY_TYPES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, MOD_ID);
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MOD_ID);

    private static final DeferredHolder<AbilityType<?>, AbilityType<BubbleActionAbility>> PLUNDER_ABILITY =
            action("plunder", Move.PLUNDER);
    private static final DeferredHolder<AbilityType<?>, AbilityType<RemoteBubbleAbility>> PLUNDER_WHEEL_ABILITY =
            remote("plunder_wheel", RemoteBubbleAbility.Move.PLUNDER_WHEEL);
    private static final DeferredHolder<AbilityType<?>, AbilityType<BubbleActionAbility>> PLUNDER_SPREAD_ABILITY =
            action("plunder_spread", Move.PLUNDER_SPREAD);
    private static final DeferredHolder<AbilityType<?>, AbilityType<BubbleActionAbility>> PLUNDER_REDIRECT_ABILITY =
            action("plunder_redirect", Move.PLUNDER_REDIRECT);
    private static final DeferredHolder<AbilityType<?>, AbilityType<RemoteBubbleAbility>> BUBBLE_POP_ABILITY =
            remote("bubble_pop", RemoteBubbleAbility.Move.BUBBLE_POP);
    private static final DeferredHolder<AbilityType<?>, AbilityType<RemoteBubbleAbility>> BUBBLE_POP_ONE_ABILITY =
            remote("bubble_pop_one", RemoteBubbleAbility.Move.BUBBLE_POP_ONE);
    private static final DeferredHolder<AbilityType<?>, AbilityType<RemoteBubbleAbility>> BUBBLE_RECALL_ABILITY =
            remote("bubble_recall", RemoteBubbleAbility.Move.BUBBLE_RECALL);
    private static final DeferredHolder<AbilityType<?>, AbilityType<BubbleActionAbility>> SHOOTING_MODE_ABILITY =
            action("shooting_mode", Move.SHOOTING_MODE);
    private static final DeferredHolder<AbilityType<?>, AbilityType<BubbleActionAbility>> CHARGED_BOMB_ABILITY =
            action("charged_bomb", Move.CHARGED_BOMB);
    private static final DeferredHolder<AbilityType<?>, AbilityType<BubbleActionAbility>> GO_BEYOND_ABILITY =
            action("go_beyond", Move.GO_BEYOND);
    private static final DeferredHolder<AbilityType<?>, AbilityType<BubbleActionAbility>> WATER_SHIELD_ABILITY =
            action("water_shield", Move.WATER_SHIELD);
    private static final DeferredHolder<AbilityType<?>, AbilityType<BubbleActionAbility>> ENCASEMENT_BUBBLE_ABILITY =
            action("encasement_bubble", Move.ENCASEMENT_BUBBLE);
    private static final DeferredHolder<AbilityType<?>, AbilityType<BubbleActionAbility>> ENCASE_FLOAT_ABILITY =
            action("encase_float", Move.ENCASE_FLOAT);
    private static final DeferredHolder<AbilityType<?>, AbilityType<BubbleActionAbility>> ENCASE_SELF_ABILITY =
            action("encase_self", Move.ENCASE_SELF);
    private static final DeferredHolder<AbilityType<?>, AbilityType<BubbleActionAbility>> BUBBLE_LADDER_ABILITY =
            action("bubble_ladder", Move.BUBBLE_LADDER);
    private static final DeferredHolder<AbilityType<?>, AbilityType<RemoteBubbleAbility>> BUBBLE_LADDER_CLEAR_ABILITY =
            remote("bubble_ladder_clear", RemoteBubbleAbility.Move.BUBBLE_LADDER_CLEAR);
    private static final DeferredHolder<AbilityType<?>, AbilityType<BubbleActionAbility>> EXPLOSIVE_BUBBLE_ABILITY =
            action("explosive_bubble", Move.EXPLOSIVE_BUBBLE);
    private static final DeferredHolder<AbilityType<?>, AbilityType<BubbleActionAbility>> RAPID_FIRE_ABILITY =
            action("rapid_fire", Move.RAPID_FIRE);
    private static final DeferredHolder<AbilityType<?>, AbilityType<BubbleActionAbility>> ITEM_BUBBLE_ABILITY =
            action("item_bubble", Move.ITEM_BUBBLE);
    public static final DeferredHolder<AbilityType<?>, AbilityType<SoftAndWetHeavyPunchAbility>> HEAVY_PUNCH =
            ABILITY_TYPES.register("soft_and_wet_heavy_punch",
                    key -> new AbilityType<>(key, SoftAndWetHeavyPunchAbility::new));
    private static final DeferredHolder<AbilityType<?>, AbilityType<SoftAndWetFinisherAbility>> ENCASEMENT_STRIKE =
            ABILITY_TYPES.register("encasement_strike",
                    key -> new AbilityType<>(key, SoftAndWetFinisherAbility::new));

    public static final DeferredHolder<EntityType<?>, EntityType<StandEntity>> SOFT_AND_WET_ENTITY =
            ENTITY_TYPES.register("soft_and_wet",
                    key -> EntityType.Builder.<StandEntity>of(StandEntity::new, MobCategory.MISC)
                            .noSave().noSummon().sized(0.66F, 2.0F)
                            .clientTrackingRange(32).updateInterval(2).build(key.toString()));
    public static final DeferredHolder<EntityType<?>, EntityType<SoftAndWetBubbleEntity>> BUBBLE_ENTITY =
            bubble("soft_and_wet_bubble", SoftAndWetBubbleEntity::new, 0.15F, false);
    public static final DeferredHolder<EntityType<?>, EntityType<PlunderBubbleEntity>> PLUNDER_BUBBLE =
            bubble("plunder_bubble", PlunderBubbleEntity::new, SoftAndWetTuning.PLUNDER_SIZE, true);
    public static final DeferredHolder<EntityType<?>, EntityType<CombatBubbleEntity>> EXPLOSIVE_BUBBLE =
            bubble("explosive_bubble", CombatBubbleEntity::new, 0.4F, false);
    public static final DeferredHolder<EntityType<?>, EntityType<CombatBubbleEntity>> CHARGED_BOMB_BUBBLE =
            bubble("charged_bomb_bubble", CombatBubbleEntity::new, 0.6F, false);
    public static final DeferredHolder<EntityType<?>, EntityType<CombatBubbleEntity>> ITEM_BUBBLE =
            bubble("item_bubble", CombatBubbleEntity::new, 0.45F, true);
    public static final DeferredHolder<EntityType<?>, EntityType<GoBeyondEntity>> GO_BEYOND =
            bubble("go_beyond", GoBeyondEntity::new, 0.3F, false);
    public static final DeferredHolder<EntityType<?>, EntityType<EncasementBubbleEntity>> ENCASING_BUBBLE =
            bubble("encasement_bubble", EncasementBubbleEntity::new, SoftAndWetTuning.ENCASE_PLACED_SIZE, false);

    public static final DeferredHolder<Block, BubbleScaffoldBlock> BUBBLE_SCAFFOLD =
            BLOCKS.register("bubble_scaffold", () -> new BubbleScaffoldBlock(
                    BlockBehaviour.Properties.of().noLootTable().noOcclusion().strength(0.0F)));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<BubbleScaffoldBlockEntity>>
            BUBBLE_SCAFFOLD_DATA = BLOCK_ENTITY_TYPES.register("bubble_scaffold",
                    () -> BlockEntityType.Builder.of(BubbleScaffoldBlockEntity::new, BUBBLE_SCAFFOLD.get()).build(null));

    public static final DeferredHolder<AttachmentType<?>, AttachmentType<Integer>> PLUNDER_SELECTION =
            ATTACHMENTS.register("plunder_selection", () -> AttachmentType
                    .builder(() -> SoftAndWetTuning.DEFAULT_PLUNDER_INDEX).serialize(Codec.INT).copyOnDeath().build());
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<Shooting.State>> SHOOTING =
            ATTACHMENTS.register("shooting", () -> AttachmentType.builder(Shooting.State::new).build());
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<PlunderedState>> PLUNDERED =
            ATTACHMENTS.register("plundered", () -> AttachmentType
                    .builder(() -> PlunderedState.EMPTY).serialize(PlunderedState.CODEC).build());

    public static final DeferredHolder<SoundEvent, SoundEvent> JOSUKE_SOFT_AND_WET = sound("josuke_soft_and_wet");
    public static final DeferredHolder<SoundEvent, SoundEvent> JOSUKE_BUBBLE_SHOOT = sound("josuke_bubble_shoot");
    public static final DeferredHolder<SoundEvent, SoundEvent> JOSUKE_PUNCH_HEAVY = sound("josuke_punch_heavy");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOFT_AND_WET_PUNCH = sound("soft_and_wet_punch");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOFT_AND_WET_BUBBLE_SOUND = sound("soft_and_wet_bubbles");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOFT_AND_WET_SHIELD_UNSUMMON = sound("soft_and_wet_shield_unsummon");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOFT_AND_WET_SHIELD = sound("soft_and_wet_shield");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOFT_AND_WET_BARRAGE = sound("soft_and_wet_barrage");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOFT_AND_WET_PUNCH_HEAVY = sound("soft_and_wet_punch_heavy");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOFT_AND_WET_SUMMON = sound("soft_and_wet_summon");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOFT_AND_WET_UNSUMMON = sound("soft_and_wet_unsummon");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOFT_AND_WET_ORA_ORA_ORA = sound("soft_and_wet_ora_ora_ora");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOFT_AND_WET_ORA = sound("soft_and_wet_ora");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOFT_AND_WET_ORA_LONG = sound("soft_and_wet_ora_long");
    public static final DeferredHolder<SoundEvent, SoundEvent> PLUNDER_TAKE_SOUND = sound("plunder_take");
    public static final DeferredHolder<SoundEvent, SoundEvent> PLUNDER_RELEASE_SOUND = sound("plunder_release");
    public static final DeferredHolder<SoundEvent, SoundEvent> BUBBLE_POP_SOUND = sound("bubble_pop");
    public static final DeferredHolder<SoundEvent, SoundEvent> EXPLOSIVE_SHOT_SOUND = sound("explosive_shot");
    public static final DeferredHolder<SoundEvent, SoundEvent> EXPLOSIVE_POP_SOUND = sound("explosive_pop");
    public static final DeferredHolder<SoundEvent, SoundEvent> OVERHEAT_SOUND = sound("overheat");
    public static final DeferredHolder<SoundEvent, SoundEvent> EXPLOSIVE_SPIN_SOUND = sound("explosive_spin");
    public static final DeferredHolder<SoundEvent, SoundEvent> GO_BEYOND_LAUNCH_SOUND = sound("go_beyond_launch");
    public static final DeferredHolder<SoundEvent, SoundEvent> GO_BEYOND_HIT_SOUND = sound("go_beyond_hit");
    public static final DeferredHolder<SoundEvent, SoundEvent> WATER_SHIELD_SOUND = sound("water_shield");
    public static final DeferredHolder<SoundEvent, SoundEvent> ENCASE_SOUND = sound("encase");
    public static final DeferredHolder<SoundEvent, SoundEvent> BUBBLE_LADDER_SOUND = sound("bubble_ladder");

    public static final OstSoundList SOFT_AND_WET_OST =
            new OstSoundList(id("soft_and_wet_ost"), SOUND_EVENTS);
    public static final DeferredHolder<StandType, EntityStandType> SOFT_AND_WET =
            STAND_TYPES.register("soft_and_wet", SoftAndWetAddon::createStand);

    public SoftAndWetAddon(IEventBus modEventBus, ModContainer container) {
        if (!RotpAddonApi.supportsAbi(REQUIRED_CORE_ABI)
                || !RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_ABILITY_RESOURCE_NAMESPACE_V1)
                || !RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_STAND_VISUAL_CONTEXT_V1)
                || !RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_ABILITY_SHOUTS_V1)
                || !RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_ADDON_STAND_ANIMATIONS_V1)) {
            throw new IllegalStateException("RotP Soft And Wet requires ROTP addon ABI 1 with "
                    + "namespaced ability resources, stand visual contexts, ability shouts and add-on Stand poses.");
        }
        ABILITY_TYPES.register(modEventBus);
        ENTITY_TYPES.register(modEventBus);
        SOUND_EVENTS.register(modEventBus);
        STAND_TYPES.register(modEventBus);
        BLOCKS.register(modEventBus);
        BLOCK_ENTITY_TYPES.register(modEventBus);
        ATTACHMENTS.register(modEventBus);
        modEventBus.addListener(SoftAndWetPayloads::register);
        container.registerConfig(ModConfig.Type.SERVER, SoftAndWetConfig.SPEC);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    public static boolean hasSoftAndWet(LivingEntity user) {
        StandPower power = StandPower.get(user);
        return power != null && power.hasPower() && power.getPowerType() == SOFT_AND_WET.get();
    }

    private static DeferredHolder<SoundEvent, SoundEvent> sound(String name) {
        return SOUND_EVENTS.register(name, SoundEvent::createVariableRangeEvent);
    }

    private static <T extends Entity> DeferredHolder<EntityType<?>, EntityType<T>> bubble(
            String name, EntityType.EntityFactory<T> factory, float size, boolean save) {
        return ENTITY_TYPES.register(name, key -> {
            EntityType.Builder<T> builder = EntityType.Builder.of(factory, MobCategory.MISC)
                    .noSummon().sized(size, size).clientTrackingRange(8).updateInterval(2);
            return (save ? builder : builder.noSave()).build(key.toString());
        });
    }

    private static DeferredHolder<AbilityType<?>, AbilityType<BubbleActionAbility>> action(String id, Move move) {
        return ABILITY_TYPES.register(id, key -> new AbilityType<>(key,
                (type, abilityId) -> new BubbleActionAbility(type, abilityId, move)));
    }

    private static DeferredHolder<AbilityType<?>, AbilityType<RemoteBubbleAbility>> remote(
            String id, RemoteBubbleAbility.Move move) {
        return ABILITY_TYPES.register(id, key -> new AbilityType<>(key,
                (type, abilityId) -> new RemoteBubbleAbility(type, abilityId, move)));
    }

    private static EntityStandType createStand(ResourceLocation id) {
        MovesetBuilder moveset = new MovesetBuilder().addHumanoidStandStuff()
                .addAbility("punch", ModStandAbilities.PUNCH, punch -> {
                    punch.punchImpactSound(SOFT_AND_WET_PUNCH);
                    punch.standCrySound(SOFT_AND_WET_ORA);
                })
                .addAbility("barrage", ModStandAbilities.BARRAGE, barrage -> {
                    barrage.barrageHitSound(SOFT_AND_WET_BARRAGE);
                    barrage.barrageCrySound(SOFT_AND_WET_ORA_ORA_ORA);
                    barrage.barrageCryInArmsOnly();
                })
                .addAbility("heavy_punch", HEAVY_PUNCH,
                        punch -> punch.heavyPunchImpactSound(SOFT_AND_WET_PUNCH_HEAVY))
                .addAbility("heavy_charged", ModStandAbilities.HEAVY_CHARGED)
                .addAbility("encasement_strike", ENCASEMENT_STRIKE, punch -> {
                    punch.heavyPunchImpactSound(SOFT_AND_WET_PUNCH_HEAVY);
                    punch.heavyPunchCrySound(SOFT_AND_WET_ORA_LONG);
                    punch.initIsFinisher("heavy_punch");
                })
                .addAbility("guard", ModStandAbilities.GUARD)
                .addAbility("plunder", PLUNDER_ABILITY)
                .addAbility("plunder_wheel", PLUNDER_WHEEL_ABILITY)
                .addAbility("plunder_spread", PLUNDER_SPREAD_ABILITY)
                .addAbility("plunder_redirect", PLUNDER_REDIRECT_ABILITY)
                .addAbility("bubble_pop", BUBBLE_POP_ABILITY)
                .addAbility("bubble_pop_one", BUBBLE_POP_ONE_ABILITY)
                .addAbility("bubble_recall", BUBBLE_RECALL_ABILITY)
                .addAbility("shooting_mode", SHOOTING_MODE_ABILITY)
                .addAbility("charged_bomb", CHARGED_BOMB_ABILITY)
                .addAbility("go_beyond", GO_BEYOND_ABILITY)
                .addAbility("water_shield", WATER_SHIELD_ABILITY)
                .addAbility("encasement_bubble", ENCASEMENT_BUBBLE_ABILITY)
                .addAbility("encase_float", ENCASE_FLOAT_ABILITY)
                .addAbility("encase_self", ENCASE_SELF_ABILITY)
                .addAbility("bubble_ladder", BUBBLE_LADDER_ABILITY)
                .addAbility("bubble_ladder_clear", BUBBLE_LADDER_CLEAR_ABILITY)
                .addAbility("explosive_bubble", EXPLOSIVE_BUBBLE_ABILITY)
                .addAbility("rapid_fire", RAPID_FIRE_ABILITY)
                .addAbility("item_bubble", ITEM_BUBBLE_ABILITY);
        addHotbarSlots(moveset.makeControlScheme("hotbar")
                .bind("punch", InputMethod.CLICK, InputKey.LMB)
                .bind("barrage", InputMethod.HOLD, InputKey.LMB)
                .bind("heavy_punch", InputMethod.CLICK, InputKey.RMB)
                .bind("heavy_punch", InputMethod.CLICK, MovesetBuilder.DEFAULT_GRAB_INPUT)
                .bind("heavy_charged", InputMethod.HOLD, MovesetBuilder.DEFAULT_CHARGED_HEAVY_INPUT)
                .bind("guard", InputMethod.HOLD, InputKey.RMB)
                .makeHotbar(0, USE_SPECIAL, SWITCH_SPECIAL))
                .finalizeControlScheme();
        // no hotbar here: the HUD shows every scheme's hotbars (PowerType.makeDefaultControlSchemeTemplate), so a second
        // one drew the skill bar twice; the core's own Stands keep their hotbar in "hotbar" alone
        moveset.makeControlScheme("keybinds")
                .bind("punch", InputMethod.CLICK, InputKey.LMB)
                .bind("barrage", InputMethod.HOLD, InputKey.LMB)
                .bind("heavy_punch", InputMethod.CLICK, InputKey.RMB)
                .bind("heavy_punch", InputMethod.CLICK, MovesetBuilder.DEFAULT_GRAB_INPUT)
                .bind("heavy_charged", InputMethod.HOLD, MovesetBuilder.DEFAULT_CHARGED_HEAVY_INPUT)
                .bind("guard", InputMethod.HOLD, InputKey.RMB)
                .finalizeControlScheme();
        for (String ability : new String[] {"punch", "barrage", "heavy_punch", "encasement_strike",
                "plunder", "plunder_wheel", "bubble_pop", "bubble_pop_one", "bubble_recall"}) {
            moveset.addSkill(StandUnlockableSkill.startingAbility(ability));
        }
        moveset.addSkill(StandUnlockableSkill.startingAbility("heavy_charged").prerequisiteSkill("heavy_punch"))
                .addSkill(StandUnlockableSkill.startingAbility("bubble_ladder_clear"))
                .addHumanoidStandSkills();
        for (Move move : Move.values()) {
            if (move.resolve > 0 && move.replaces == null) {
                moveset.addSkill(StandUnlockableSkill.startingAbility(move.id));
            }
        }

        return new EntityStandType(
                new StandStats.Builder().power(10.0).speed(13.0).range(2.5, 5.0)
                        .durability(13.0).precision(10.0).build(),
                moveset, SOFT_AND_WET_ENTITY.get(), id)
                .standControlType(StandControlType.CLOSE_RANGE_DIRECT).manualControl(true)
                .distanceStrengthDecay(true).standDimensions(0.66F, 2.0F)
                .summonShout(() -> JOSUKE_SOFT_AND_WET).summonSound(() -> SOFT_AND_WET_SUMMON)
                .unsummonSound(() -> SOFT_AND_WET_UNSUMMON).ost(() -> SOFT_AND_WET_OST);
    }

    private static ControlSchemeTemplate addHotbarSlots(ControlSchemeTemplate scheme) {
        return scheme.addToHotbar("plunder", 0, InputMethod.CLICK)
                .addHotbarSlotVariation("plunder_wheel", "plunder", null, InputMethod.HOLD)
                .addHotbarSlotVariation("plunder_spread", "plunder", VARIATION, InputMethod.CLICK)
                .addHotbarSlotVariation("plunder_redirect", "plunder", VARIATION, InputMethod.HOLD)
                .addToHotbar("bubble_pop", 0, InputMethod.CLICK)
                .addHotbarSlotVariation("bubble_pop_one", "bubble_pop", null, InputMethod.HOLD)
                .addHotbarSlotVariation("bubble_recall", "bubble_pop", VARIATION, InputMethod.CLICK)
                .addToHotbar("shooting_mode", 0, InputMethod.CLICK)
                .addHotbarSlotVariation("charged_bomb", "shooting_mode", VARIATION, InputMethod.CLICK)
                .addToHotbar("go_beyond", 0, InputMethod.CLICK)
                .addToHotbar("water_shield", 0, InputMethod.CLICK)
                .addToHotbar("encasement_bubble", 0, InputMethod.CLICK)
                .addHotbarSlotVariation("encase_float", "encasement_bubble", null, InputMethod.HOLD)
                .addHotbarSlotVariation("encase_self", "encasement_bubble", VARIATION, InputMethod.CLICK)
                .addToHotbar("bubble_ladder", 0, InputMethod.CLICK)
                .addHotbarSlotVariation("bubble_ladder_clear", "bubble_ladder", VARIATION, InputMethod.CLICK);
    }
}
