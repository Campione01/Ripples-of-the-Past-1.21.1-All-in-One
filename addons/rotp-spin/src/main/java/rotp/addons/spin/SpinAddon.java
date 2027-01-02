package rotp.addons.spin;

import static rotp.core.init.power.ModStands.SWITCH_SPECIAL;
import static rotp.core.init.power.ModStands.USE_SPECIAL;

import java.util.function.BiFunction;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.world.BiomeModifier;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.spin.ability.SpinBallChargeAbility;
import rotp.addons.spin.ability.SpinBallCreation;
import rotp.addons.spin.ability.SpinBallSteerAbility;
import rotp.addons.spin.ability.SpinBallStrikeAbility;
import rotp.addons.spin.ability.SpinBallThrowAbility;
import rotp.addons.spin.ability.SpinBlockHandThrowAbility;
import rotp.addons.spin.ability.SpinBlockThrowAbility;
import rotp.addons.spin.ability.SpinBodyCharge;
import rotp.addons.spin.ability.SpinItemThrowAbility;
import rotp.addons.spin.ability.SpinLessonAbilities;
import rotp.addons.spin.ability.SpinMountDash;
import rotp.addons.spin.ability.SpinOpticalIllusion;
import rotp.addons.spin.ability.SpinScan;
import rotp.addons.spin.ability.SpinTechniqueEffects;
import rotp.addons.spin.ability.SpinTechniques;
import rotp.addons.spin.ability.SpinTechniques.BallTechnique;
import rotp.addons.spin.breaker.BallBreakerAddon;
import rotp.addons.spin.cholla.ChollaContent;
import rotp.addons.spin.client.SpinClient;
import rotp.addons.spin.compat.tusk.SpinTuskCompat;
import rotp.addons.spin.config.SpinConfig;
import rotp.addons.spin.config.SpinMasterOldSettings;
import rotp.addons.spin.effect.DesiccationEffect;
import rotp.addons.spin.effect.HemispatialNeglectEffect;
import rotp.addons.spin.effect.SenescenceEffect;
import rotp.addons.spin.entity.SpinMasterEntity;
import rotp.addons.spin.entity.SpinIllusionEntity;
import rotp.addons.spin.entity.SpunBlockEntity;
import rotp.addons.spin.entity.SpunItemEntity;
import rotp.addons.spin.entity.SteelBallEntity;
import rotp.addons.spin.equipment.GyrosCloakItem;
import rotp.addons.spin.equipment.GyrosHolsterItem;
import rotp.addons.spin.equipment.SpinEquipment;
import rotp.addons.spin.item.SteelBallDyeRecipe;
import rotp.addons.spin.item.SteelBallItem;
import rotp.addons.spin.item.StoneSphereItem;
import rotp.addons.spin.item.WreckingBallItem;
import rotp.addons.spin.power.SpinEnergy;
import rotp.addons.spin.power.SpinPowerType;
import rotp.addons.spin.world.SpinMasterSpawns;
import rotp.core.api.RotpAddonApi;
import rotp.core.api.damage.LateDefences;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.controls.InputKey;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.controls.InputUseVanillaMapping;
import rotp.core.powersystem.playerpower.PlayerPowerType;
import rotp.core.powersystem.unlockableskill.UnlockableSkill;

@Mod(SpinAddon.MOD_ID)
public final class SpinAddon {
    public static final String MOD_ID = "rotp_spin";
    public static final String BALL_THROW_NAME = "spin_ball_throw";
    public static final String BALL_STRIKE_NAME = "spin_ball_strike";
    public static final String BALL_STEER_NAME = "spin_ball_steer";
    public static final String BALL_CHARGE_NAME = "spin_ball_charge";
    public static final String HIJACK_NAME = "spin_muscle_hijack";
    public static final String MEDICINE_NAME = "spin_healing";
    public static final String FRAME_NAME = "spin_golden_frame";
    public static final String BRACE_NAME = "spin_body_brace";
    public static final String ITEM_THROW_NAME = "spin_item_throw";
    public static final String BLOCK_THROW_NAME = "spin_block_throw";
    public static final String HAND_BLOCK_THROW_NAME = "spin_block_hand_throw";
    public static final String BODY_CHARGE_NAME = "body_spin_charge";
    public static final String PUSH_NAME = "spin_push";
    public static final String TIGHTEN_SKIN_NAME = "tighten_skin";
    public static final String DISARM_NAME = "throw_disarming_ball";
    public static final String REDIRECT_NAME = "throw_redirecting_ball";
    public static final String SCAN_NAME = "throw_scanning_ball";
    public static final String VIBRATION_NAME = "vibration_sense";
    public static final String CREATION_NAME = "ball_creation";
    public static final String BARRAGE_NAME = "ball_barrage";
    public static final String SHARD_DROP_NAME = "drop_shard_shooting_ball";
    public static final String ILLUSION_NAME = "optical_illusions";
    public static final String MOUNT_DASH_NAME = "mount_dash";

    public static final DeferredRegister<AbilityType<?>> ABILITIES =
            DeferredRegister.create(JojoRegistries.ABILITY_TYPES_REG, MOD_ID);
    public static final DeferredRegister<PlayerPowerType<?>> POWERS =
            DeferredRegister.create(JojoRegistries.PLAYER_POWER_TYPES_REG, MOD_ID);
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MOD_ID);
    public static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, MOD_ID);
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, MOD_ID);
    public static final DeferredRegister<MobEffect> EFFECTS = DeferredRegister.create(Registries.MOB_EFFECT, MOD_ID);
    private static final DeferredRegister<RecipeSerializer<?>> RECIPES =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, MOD_ID);
    public static final DeferredRegister<MapCodec<? extends BiomeModifier>> BIOME_MODIFIERS =
            DeferredRegister.create(NeoForgeRegistries.Keys.BIOME_MODIFIER_SERIALIZERS, MOD_ID);
    public static final DeferredHolder<MapCodec<? extends BiomeModifier>, MapCodec<SpinMasterSpawns.Natural>> SPIN_MASTER_SPAWNS =
            BIOME_MODIFIERS.register("spin_master_spawns", () -> SpinMasterSpawns.Natural.CODEC);

    public static final DeferredHolder<AttachmentType<?>, AttachmentType<SpinEnergy>> ENERGY =
            ATTACHMENTS.register("spin_power", () -> AttachmentType.serializable(SpinEnergy::new).copyOnDeath().build());
    public static final DeferredHolder<MobEffect, SenescenceEffect> SENESCENCE =
            EFFECTS.register("senescence", SenescenceEffect::new);
    public static final DeferredHolder<MobEffect, HemispatialNeglectEffect> NEGLECT =
            EFFECTS.register("hemispatial_neglect", HemispatialNeglectEffect::new);
    public static final DeferredHolder<MobEffect, DesiccationEffect> DESICCATION =
            EFFECTS.register("desiccation", DesiccationEffect::new);
    public static final DeferredHolder<MobEffect, SpinMountDash.Burst> MOUNT_DASH_BURST =
            EFFECTS.register("mount_dash", SpinMountDash.Burst::new);
    public static final DeferredHolder<RecipeSerializer<?>, SimpleCraftingRecipeSerializer<SteelBallDyeRecipe>> STEEL_BALL_DYE =
            RECIPES.register("steel_ball_dye", () -> new SimpleCraftingRecipeSerializer<>(SteelBallDyeRecipe::new));

    public static final DeferredHolder<AbilityType<?>, AbilityType<SpinBallThrowAbility>> BALL_THROW =
            ability(BALL_THROW_NAME, SpinBallThrowAbility::new);
    public static final DeferredHolder<AbilityType<?>, AbilityType<SpinBallStrikeAbility>> BALL_STRIKE =
            ability(BALL_STRIKE_NAME, SpinBallStrikeAbility::new);
    public static final DeferredHolder<AbilityType<?>, AbilityType<SpinBallSteerAbility>> BALL_STEER =
            ability(BALL_STEER_NAME, SpinBallSteerAbility::new);
    public static final DeferredHolder<AbilityType<?>, AbilityType<SpinBallChargeAbility>> BALL_CHARGE =
            ability(BALL_CHARGE_NAME, SpinBallChargeAbility::new);
    public static final DeferredHolder<AbilityType<?>, AbilityType<SpinLessonAbilities.Hijack>> HIJACK =
            ability(HIJACK_NAME, SpinLessonAbilities.Hijack::new);
    public static final DeferredHolder<AbilityType<?>, AbilityType<SpinLessonAbilities.Medicine>> MEDICINE =
            ability(MEDICINE_NAME, SpinLessonAbilities.Medicine::new);
    public static final DeferredHolder<AbilityType<?>, AbilityType<SpinLessonAbilities.GoldenFrame>> FRAME =
            ability(FRAME_NAME, SpinLessonAbilities.GoldenFrame::new);
    public static final DeferredHolder<AbilityType<?>, AbilityType<SpinLessonAbilities.Brace>> BRACE =
            ability(BRACE_NAME, SpinLessonAbilities.Brace::new);
    public static final DeferredHolder<AbilityType<?>, AbilityType<SpinItemThrowAbility>> ITEM_THROW =
            ability(ITEM_THROW_NAME, SpinItemThrowAbility::new);
    public static final DeferredHolder<AbilityType<?>, AbilityType<SpinBlockThrowAbility>> BLOCK_THROW =
            ability(BLOCK_THROW_NAME, SpinBlockThrowAbility::new);
    public static final DeferredHolder<AbilityType<?>, AbilityType<SpinBlockHandThrowAbility>> HAND_BLOCK_THROW =
            ability(HAND_BLOCK_THROW_NAME, SpinBlockHandThrowAbility::new);
    public static final DeferredHolder<AbilityType<?>, AbilityType<SpinBodyCharge>> BODY_CHARGE =
            ability(BODY_CHARGE_NAME, SpinBodyCharge::new);
    public static final DeferredHolder<AbilityType<?>, AbilityType<SpinTechniques.Push>> PUSH =
            ability(PUSH_NAME, SpinTechniques.Push::new);
    public static final DeferredHolder<AbilityType<?>, AbilityType<SpinTechniques.TightenSkin>> TIGHTEN_SKIN =
            ability(TIGHTEN_SKIN_NAME, SpinTechniques.TightenSkin::new);
    public static final DeferredHolder<AbilityType<?>, AbilityType<SpinTechniques.SpecialThrow>> DISARM =
            specialThrow(DISARM_NAME, BallTechnique.DISARM);
    public static final DeferredHolder<AbilityType<?>, AbilityType<SpinTechniques.SpecialThrow>> REDIRECT =
            specialThrow(REDIRECT_NAME, BallTechnique.REDIRECT);
    public static final DeferredHolder<AbilityType<?>, AbilityType<SpinTechniques.SpecialThrow>> SCAN =
            specialThrow(SCAN_NAME, BallTechnique.SCAN);
    public static final DeferredHolder<AbilityType<?>, AbilityType<SpinTechniques.SpecialThrow>> VIBRATION =
            specialThrow(VIBRATION_NAME, BallTechnique.VIBRATION);
    public static final DeferredHolder<AbilityType<?>, AbilityType<SpinBallCreation>> CREATION =
            ability(CREATION_NAME, SpinBallCreation::new);
    public static final DeferredHolder<AbilityType<?>, AbilityType<SpinBallCreation.BallBarrage>> BARRAGE =
            ability(BARRAGE_NAME, SpinBallCreation.BallBarrage::new);
    public static final DeferredHolder<AbilityType<?>, AbilityType<SpinBallCreation.DropShardShooting>> SHARD_DROP =
            ability(SHARD_DROP_NAME, SpinBallCreation.DropShardShooting::new);
    public static final DeferredHolder<AbilityType<?>, AbilityType<SpinOpticalIllusion>> OPTICAL_ILLUSION =
            ability(ILLUSION_NAME, SpinOpticalIllusion::new);
    public static final DeferredHolder<AbilityType<?>, AbilityType<SpinMountDash>> MOUNT_DASH =
            ability(MOUNT_DASH_NAME, SpinMountDash::new);
    public static final DeferredHolder<PlayerPowerType<?>, SpinPowerType> SPIN =
            POWERS.register("spin", key -> new SpinPowerType(key, moveset()));

    public static final DeferredHolder<EntityType<?>, EntityType<SteelBallEntity>> STEEL_BALL_ENTITY =
            ENTITIES.register("steel_ball", key -> EntityType.Builder.<SteelBallEntity>of(SteelBallEntity::new, MobCategory.MISC)
                    .sized(0.25F, 0.25F).clientTrackingRange(4).updateInterval(20).build(key.toString()));
    public static final DeferredHolder<EntityType<?>, EntityType<SpinMasterEntity>> SPIN_MASTER =
            ENTITIES.register("spin_master", key -> EntityType.Builder.<SpinMasterEntity>of(SpinMasterEntity::new, MobCategory.CREATURE)
                    .sized(0.6F, 1.95F).clientTrackingRange(8).updateInterval(3).build(key.toString()));
    public static final DeferredHolder<EntityType<?>, EntityType<SpunItemEntity>> SPUN_ITEM =
            ENTITIES.register("spun_item", key -> EntityType.Builder.<SpunItemEntity>of(SpunItemEntity::new, MobCategory.MISC)
                    .sized(0.25F, 0.25F).clientTrackingRange(4).updateInterval(20).build(key.toString()));
    public static final DeferredHolder<EntityType<?>, EntityType<SpunBlockEntity>> SPUN_BLOCK =
            ENTITIES.register("spun_block", key -> EntityType.Builder.<SpunBlockEntity>of(SpunBlockEntity::new, MobCategory.MISC)
                    .sized(0.98F, 0.98F).clientTrackingRange(4).updateInterval(20).build(key.toString()));

    public static final DeferredHolder<EntityType<?>, EntityType<SpinIllusionEntity>> ILLUSION =
            ENTITIES.register("spin_illusion", key -> EntityType.Builder.<SpinIllusionEntity>of(SpinIllusionEntity::new, MobCategory.MISC)
                    .sized(0.6F, 1.8F).noSave().noSummon().clientTrackingRange(8).build(key.toString()));

    public static final DeferredHolder<Item, SteelBallItem> STEEL_BALL =
            ITEMS.register("steel_ball", () -> new SteelBallItem(new Item.Properties().stacksTo(1)));
    public static final DeferredHolder<Item, WreckingBallItem> WRECKING_BALL =
            ITEMS.register("wrecking_ball", () -> new WreckingBallItem(new Item.Properties().stacksTo(1)));
    public static final DeferredHolder<Item, StoneSphereItem> STONE_SPHERE =
            ITEMS.register("stone_sphere", () -> new StoneSphereItem(new Item.Properties().stacksTo(16)));
    public static final DeferredHolder<Item, Item> CALIBRATION_BUCKLE =
            ITEMS.register("calibration_buckle", () -> new Item(new Item.Properties().stacksTo(1)));
    public static final DeferredHolder<Item, GyrosHolsterItem> GYROS_HOLSTER =
            ITEMS.register("gyros_holster", () -> new GyrosHolsterItem(new Item.Properties().stacksTo(1)));
    public static final DeferredHolder<Item, GyrosCloakItem> GYROS_CLOAK =
            ITEMS.register("gyros_cloak", () -> new GyrosCloakItem(new Item.Properties().stacksTo(1)));
    public static final DeferredHolder<Item, SpawnEggItem> SPIN_MASTER_EGG =
            ITEMS.register("spin_master_egg", () -> new SpawnEggItem(SPIN_MASTER.get(), 0x20585B, 0xEAB455, new Item.Properties()));

    public SpinAddon(IEventBus bus, ModContainer container) {
        if (!RotpAddonApi.supportsAbi(1)
                || !RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_ABILITY_RESOURCE_NAMESPACE_V1)) {
            throw new IllegalStateException("RotP Spin requires ROTP ABI 1 with namespaced ability resources");
        }
        if (!RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_STAND_NULLIFICATION_V1)) {
            throw new IllegalStateException("RotP Spin requires the core's Stand nullification event (stand_nullification_v1).");
        }
        ChollaContent.register(bus);
        ABILITIES.register(bus);
        POWERS.register(bus);
        ATTACHMENTS.register(bus);
        ENTITIES.register(bus);
        ITEMS.register(bus);
        // Worlds from before the Spin Master rename hold Gyro teachers and their eggs.
        ENTITIES.addAlias(id("gyro_teacher"), id("spin_master"));
        ITEMS.addAlias(id("gyro_teacher_egg"), id("spin_master_egg"));
        EFFECTS.register(bus);
        RECIPES.register(bus);
        BIOME_MODIFIERS.register(bus);
        BallBreakerAddon.register(bus);
        SpinEquipment.register(bus);
        SpinScan.register(bus);
        rotp.addons.spin.cholla.ChollaHarvestRules.register(bus);
        SpinTuskCompat.register(bus);
        LateDefences.register(id("techniques"), SpinTechniqueEffects::pastTechniques);
        bus.addListener((FMLConstructModEvent event) ->
                event.enqueueWork(() -> SteelBallEntity.setImpactHooks(BallBreakerAddon.impactHooks())));
        bus.addListener(SpinModEvents::registerAttributes);
        bus.addListener(SpinModEvents::creativeTab);
        bus.addListener(SpinModEvents::spawnPlacement);
        SpinMasterOldSettings.migrate(FMLPaths.CONFIGDIR.get());
        container.registerConfig(ModConfig.Type.COMMON, SpinConfig.SPEC);
        if (FMLEnvironment.dist.isClient()) SpinClient.register(bus, container);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    private static MovesetBuilder moveset() {
        MovesetBuilder moves = new MovesetBuilder()
                .addAbility(BALL_THROW_NAME, BALL_THROW)
                .addAbility(BALL_STRIKE_NAME, BALL_STRIKE)
                .addAbility(HIJACK_NAME, HIJACK)
                .addAbility(BALL_STEER_NAME, BALL_STEER)
                .addAbility(MEDICINE_NAME, MEDICINE)
                .addAbility(FRAME_NAME, FRAME)
                .addAbility(BRACE_NAME, BRACE)
                .addAbility(BALL_CHARGE_NAME, BALL_CHARGE)
                .addAbility(ITEM_THROW_NAME, ITEM_THROW)
                .addAbility(BLOCK_THROW_NAME, BLOCK_THROW)
                .addAbility(HAND_BLOCK_THROW_NAME, HAND_BLOCK_THROW)
                .addAbility(BODY_CHARGE_NAME, BODY_CHARGE)
                .addAbility(PUSH_NAME, PUSH)
                .addAbility(TIGHTEN_SKIN_NAME, TIGHTEN_SKIN)
                .addAbility(DISARM_NAME, DISARM)
                .addAbility(REDIRECT_NAME, REDIRECT)
                .addAbility(SCAN_NAME, SCAN)
                .addAbility(VIBRATION_NAME, VIBRATION)
                .addAbility(CREATION_NAME, CREATION)
                .addAbility(BARRAGE_NAME, BARRAGE)
                .addAbility(SHARD_DROP_NAME, SHARD_DROP)
                .addAbility(ILLUSION_NAME, OPTICAL_ILLUSION)
                .addAbility(MOUNT_DASH_NAME, MOUNT_DASH);
        for (String action : new String[]{BALL_THROW_NAME, BALL_STRIKE_NAME, HIJACK_NAME, BALL_STEER_NAME,
                MEDICINE_NAME, FRAME_NAME, BRACE_NAME, BALL_CHARGE_NAME,
                ITEM_THROW_NAME, BLOCK_THROW_NAME, HAND_BLOCK_THROW_NAME, BODY_CHARGE_NAME, PUSH_NAME,
                TIGHTEN_SKIN_NAME, DISARM_NAME, REDIRECT_NAME, SCAN_NAME, VIBRATION_NAME, CREATION_NAME,
                BARRAGE_NAME, SHARD_DROP_NAME, ILLUSION_NAME, MOUNT_DASH_NAME}) {
            moves.addSkill(new SpinSkill(action).setIsStartingSkill().withAbility(action).setHidden());
        }
        return moves.makeControlScheme("default")
                .makeMovesetGroup("moveset_default_group", new InputUseVanillaMapping("jojo_ripples.key.non_stand_mode"))
                .bind(BALL_THROW_NAME, InputMethod.CLICK, InputKey.LMB)
                .bind(BALL_STEER_NAME, InputMethod.HOLD, InputKey.RMB)
                .makeHotbar(0, USE_SPECIAL, SWITCH_SPECIAL)
                .addToHotbar(BALL_THROW_NAME, 0, InputMethod.CLICK)
                .addToHotbar(BALL_STRIKE_NAME, 0, InputMethod.CLICK)
                .addToHotbar(HIJACK_NAME, 0, InputMethod.CLICK)
                .addToHotbar(MEDICINE_NAME, 0, InputMethod.HOLD)
                .addToHotbar(FRAME_NAME, 0, InputMethod.HOLD)
                .addToHotbar(BRACE_NAME, 0, InputMethod.HOLD)
                .addToHotbar(BALL_CHARGE_NAME, 0, InputMethod.HOLD)
                .addToHotbar(ITEM_THROW_NAME, 0, InputMethod.CLICK)
                .addToHotbar(BLOCK_THROW_NAME, 0, InputMethod.CLICK)
                .addToHotbar(BODY_CHARGE_NAME, 0, InputMethod.HOLD)
                .addToHotbar(SCAN_NAME, 0, InputMethod.CLICK)
                .addToHotbar(VIBRATION_NAME, 0, InputMethod.CLICK)
                .addToHotbar(SHARD_DROP_NAME, 0, InputMethod.CLICK)
                // Modifier.SHIFT is resolved through the core's rebindable Variation key.
                .addHotbarSlotVariation(HAND_BLOCK_THROW_NAME, BLOCK_THROW_NAME, InputKey.Modifier.SHIFT, InputMethod.CLICK)
                .addHotbarSlotVariation(DISARM_NAME, BALL_THROW_NAME, InputKey.Modifier.SHIFT, InputMethod.CLICK)
                .addHotbarSlotVariation(PUSH_NAME, BALL_STRIKE_NAME, InputKey.Modifier.SHIFT, InputMethod.CLICK)
                .addHotbarSlotVariation(REDIRECT_NAME, HIJACK_NAME, InputKey.Modifier.SHIFT, InputMethod.CLICK)
                .addHotbarSlotVariation(ILLUSION_NAME, FRAME_NAME, InputKey.Modifier.SHIFT, InputMethod.CLICK)
                .addHotbarSlotVariation(TIGHTEN_SKIN_NAME, BRACE_NAME, InputKey.Modifier.SHIFT, InputMethod.HOLD)
                .addHotbarSlotVariation(BARRAGE_NAME, BALL_CHARGE_NAME, InputKey.Modifier.SHIFT, InputMethod.HOLD)
                .addHotbarSlotVariation(CREATION_NAME, ITEM_THROW_NAME, InputKey.Modifier.SHIFT, InputMethod.HOLD)
                .addHotbarSlotVariation(MOUNT_DASH_NAME, BODY_CHARGE_NAME, InputKey.Modifier.SHIFT, InputMethod.CLICK)
                .finalizeControlScheme();
    }

    private static <T extends Ability> DeferredHolder<AbilityType<?>, AbilityType<T>> ability(
            String name, BiFunction<AbilityType<T>, AbilityId, T> factory) {
        return ABILITIES.register(name, key -> new AbilityType<>(key, factory));
    }

    private static DeferredHolder<AbilityType<?>, AbilityType<SpinTechniques.SpecialThrow>> specialThrow(
            String name, BallTechnique technique) {
        return ability(name, (type, id) -> new SpinTechniques.SpecialThrow(type, id, technique));
    }

    private static final class SpinSkill extends UnlockableSkill {
        private SpinSkill(String action) {
            super(MOD_ID + "_" + action);
        }
    }
}
