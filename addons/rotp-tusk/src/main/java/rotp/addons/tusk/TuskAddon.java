package rotp.addons.tusk;

import static rotp.core.init.power.ModStands.SWITCH_SPECIAL;
import static rotp.core.init.power.ModStands.USE_SPECIAL;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.attachment.IAttachmentHolder;
import net.neoforged.neoforge.attachment.IAttachmentSerializer;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.tusk.ability.TuskAdvanceAbility;
import rotp.addons.tusk.ability.TuskExecutionAbility;
import rotp.addons.tusk.ability.TuskExecutionAttackAbility;
import rotp.addons.tusk.ability.TuskMountedAssaultAbility;
import rotp.addons.tusk.ability.TuskAdvanceBarrageAbility;
import rotp.addons.tusk.ability.TuskNailImpactAbility;
import rotp.addons.tusk.ability.TuskNailModeAbility;
import rotp.addons.tusk.ability.TuskBlockBarrageAbility;
import rotp.addons.tusk.ability.TuskNailBarrageAbility;
import rotp.addons.tusk.ability.TuskMountedBarrageAbility;
import rotp.addons.tusk.ability.TuskMountedHeavyAbility;
import rotp.addons.tusk.ability.TuskBarrageAbility;
import rotp.addons.tusk.ability.TuskHoleControlAbility;
import rotp.addons.tusk.ability.TuskHoleMarkAbility;
import rotp.addons.tusk.ability.TuskHoleRecallAbility;
import rotp.addons.tusk.ability.TuskNailAirSlashAbility;
import rotp.addons.tusk.ability.TuskNailScratchAbility;
import rotp.addons.tusk.ability.TuskNailShotAbility;
import rotp.addons.tusk.ability.TuskOpenSpaceAbility;
import rotp.addons.tusk.ability.TuskHeavyPunchAbility;
import rotp.addons.tusk.ability.TuskPunchAbility;
import rotp.addons.tusk.ability.TuskSelectActAbility;
import rotp.addons.tusk.ability.TuskUppercutAbility;
import rotp.addons.tusk.effect.InfiniteSpinEffect;
import rotp.addons.tusk.effect.SpinHealing;
import rotp.addons.tusk.effect.TuskLegacyRotationEffect;
import rotp.addons.tusk.compat.TuskLoveTrain;
import rotp.addons.tusk.history.TuskHistoryParticipant;
import rotp.addons.tusk.entity.NailEntity;
import rotp.addons.tusk.entity.NailHoleEntity;
import rotp.addons.tusk.entity.HoleBodyEntity;
import rotp.addons.tusk.entity.NailAirBladeEntity;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.addons.tusk.item.TeaItem;
import rotp.addons.tusk.network.TuskActSummonedPayload;
import rotp.addons.tusk.network.TuskExecutionVoicePayload;
import rotp.addons.tusk.network.TuskFrozenLookPayload;
import rotp.addons.tusk.network.TuskHoleInputPayload;
import rotp.addons.tusk.network.TuskOpenActScreenPayload;
import rotp.addons.tusk.network.TuskRecallVisualPayload;
import rotp.addons.tusk.network.TuskRequestStatePayload;
import rotp.addons.tusk.network.TuskSelectActPayload;
import rotp.addons.tusk.network.TuskStatePayload;
import rotp.addons.tusk.network.TuskStopExecutionVoicePayload;
import rotp.addons.tusk.network.TuskSpinVisualPayload;
import rotp.addons.tusk.stand.TuskStandType;
import rotp.addons.tusk.state.TuskState;
import rotp.addons.tusk.time.TuskTimeStop;
import rotp.addons.tusk.overwrite.TuskOverwriteProvider;
import rotp.core.api.RotpAddonApi;
import rotp.core.api.overwrite.OverwriteProviders;
import rotp.core.api.power.AbilityRefusals;
import rotp.core.api.stand.ManualControlBlocker;
import rotp.core.api.stand.ManualControlBlockers;
import rotp.core.api.timestop.TimeStopAwareness;
import rotp.core.api.timestop.TimeStopAwarenessProviders;
import rotp.core.api.timestop.TimeStopEntityMovementAuthorizers;
import rotp.core.api.timestop.TimeStopViewProviders;
import rotp.core.core.JojoRegistries;
import rotp.core.impl.stands._entitybase.StandEntityBlockAbility;
import rotp.core.impl.stands._entitybase.StandEntityGrabAbility;
import rotp.core.impl.stands._entitybase.StandEntityGrabThrowAbility;
import rotp.core.impl.stands._entitybase.StandEntityHeavyPunchChargedAbility;
import rotp.core.init.ModItems;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputKey;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.StandUnlockableSkill;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.util.sound.OstSoundList;

@Mod(TuskAddon.MOD_ID)
public final class TuskAddon {
    public static final String MOD_ID = "rotp_t";
    public static final int ACT_1 = 0;
    public static final int ACT_2 = 1;
    public static final int ACT_3 = 2;
    public static final int ACT_4 = 3;
    public static final float STAND_WIDTH = 0.7F;
    public static final float STAND_HEIGHT = 1.95F;

    private static final int REQUIRED_CORE_ABI = 1;
    private static final String TUSK_PUNCH_NAME = "tusk_punch";
    private static final String TUSK_BARRAGE_NAME = "tusk_barrage";
    private static final String TUSK_HEAVY_PUNCH_NAME = "tusk_heavy_punch";
    private static final String TUSK_UPPERCUT_NAME = "tusk_uppercut";
    private static final String SELECT_ACT_NAME = "tusk_select_act";
    private static final String NAIL_SCRATCH_NAME = "tusk_nail_scratch";
    private static final String NAIL_LEAP_NAME = "tusk_nail_leap";
    private static final String NAIL_MODE_NAME = "tusk_nail_mode";
    private static final String QUICK_NAIL_NAME = "tusk_quick_nail";
    private static final String NAIL_SHOT_NAME = "tusk_nail_shot";
    private static final String NAIL_AIR_SLASH_NAME = "tusk_nail_air_slash";
    private static final String NAIL_AIR_SLASH_CHARGE_NAME = "tusk_nail_air_slash_charge";
    private static final String HOLE_CONTROL_NAME = "tusk_hole_control";
    private static final String HOLE_ENTER_NAME = "tusk_hole_enter";
    private static final String HOLE_RECALL_NAME = "tusk_hole_recall";
    private static final String HOLE_MARK_NAME = "tusk_hole_mark";
    private static final String ADVANCE_NAME = "tusk_advance";
    private static final String MOUNTED_ASSAULT_NAME = "tusk_mounted_assault";
    private static final String EXECUTION_NAME = "tusk_execution";
    private static final String EXECUTION_ATTACK_NAME = "tusk_execution_attack";
    private static final String ADVANCE_BARRAGE_NAME = "tusk_advance_barrage";
    private static final String NAIL_IMPACT_NAME = "tusk_nail_impact";
    private static final String BLOCK_BARRAGE_NAME = "tusk_block_barrage";
    private static final String NAIL_BARRAGE_NAME = "tusk_nail_barrage";
    private static final String MOUNTED_BARRAGE_NAME = "tusk_mounted_barrage";
    private static final String MOUNTED_HEAVY_NAME = "tusk_mounted_heavy";
    public static final String OPEN_SPACE_NAME = "tusk_open_space";

    private static final DeferredRegister<AbilityType<?>> ABILITY_TYPES =
            DeferredRegister.create(JojoRegistries.ABILITY_TYPES_REG, MOD_ID);
    private static final DeferredRegister<EntityType<?>> ENTITY_TYPES =
            DeferredRegister.create(Registries.ENTITY_TYPE, MOD_ID);
    private static final DeferredRegister<ParticleType<?>> PARTICLE_TYPES =
            DeferredRegister.create(Registries.PARTICLE_TYPE, MOD_ID);
    private static final DeferredRegister<MobEffect> EFFECTS =
            DeferredRegister.create(Registries.MOB_EFFECT, MOD_ID);
    private static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(Registries.ITEM, MOD_ID);
    private static final DeferredRegister<StandType> STAND_TYPES =
            DeferredRegister.create(JojoRegistries.DEFAULT_STANDS_REG, MOD_ID);
    private static final DeferredRegister<SoundEvent> SOUND_EVENTS =
            DeferredRegister.create(Registries.SOUND_EVENT, MOD_ID);
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENT_TYPES =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MOD_ID);

    public static final DeferredHolder<AttachmentType<?>, AttachmentType<TuskState>> TUSK_STATE =
            ATTACHMENT_TYPES.register("tusk_state", () -> AttachmentType.serializable(
                    holder -> holder instanceof Player player ? new TuskState(player) : null).copyOnDeath().build());

    private static final IAttachmentSerializer<CompoundTag, CompoundTag> DISCARD_LEGACY_DATA =
            new IAttachmentSerializer<>() {
                @Override
                public CompoundTag read(IAttachmentHolder holder, CompoundTag tag, HolderLookup.Provider registries) {
                    return new CompoundTag();
                }

                @Override
                public CompoundTag write(CompoundTag value, HolderLookup.Provider registries) {
                    return null;
                }
            };

    static {
        ATTACHMENT_TYPES.register("tusk_nail_state", TuskAddon::discardedAttachment);
        ATTACHMENT_TYPES.register("tusk_infinite_rotation_state", TuskAddon::discardedAttachment);
    }

    private static final DeferredHolder<AbilityType<?>, AbilityType<TuskPunchAbility>> PUNCH =
            ABILITY_TYPES.register(TUSK_PUNCH_NAME, key -> new AbilityType<>(key, TuskPunchAbility::new));
    private static final DeferredHolder<AbilityType<?>, AbilityType<TuskBarrageAbility>> BARRAGE =
            ABILITY_TYPES.register(TUSK_BARRAGE_NAME, key -> new AbilityType<>(key, TuskBarrageAbility::new));
    private static final DeferredHolder<AbilityType<?>, AbilityType<TuskHeavyPunchAbility>> HEAVY_PUNCH =
            ABILITY_TYPES.register(TUSK_HEAVY_PUNCH_NAME, key -> new AbilityType<>(key, TuskHeavyPunchAbility::new));
    private static final DeferredHolder<AbilityType<?>, AbilityType<TuskUppercutAbility>> UPPERCUT =
            ABILITY_TYPES.register(TUSK_UPPERCUT_NAME, key -> new AbilityType<>(key, TuskUppercutAbility::new));
    private static final DeferredHolder<AbilityType<?>, AbilityType<TuskSelectActAbility>> SELECT_ACT =
            ABILITY_TYPES.register(SELECT_ACT_NAME, key -> new AbilityType<>(key, TuskSelectActAbility::new));
    private static final DeferredHolder<AbilityType<?>, AbilityType<Act4GuardAbility>> GUARD =
            ABILITY_TYPES.register("guard", key -> new AbilityType<>(key, Act4GuardAbility::new));
    private static final DeferredHolder<AbilityType<?>, AbilityType<Act4ChargedHeavyAbility>> CHARGED_HEAVY =
            ABILITY_TYPES.register("heavy_charged", key -> new AbilityType<>(key, Act4ChargedHeavyAbility::new));
    private static final DeferredHolder<AbilityType<?>, AbilityType<Act4GrabAbility>> GRAB =
            ABILITY_TYPES.register("grab", key -> new AbilityType<>(key, Act4GrabAbility::new));
    private static final DeferredHolder<AbilityType<?>, AbilityType<Act4GrabThrowAbility>> GRAB_THROW =
            ABILITY_TYPES.register("grab_throw", key -> new AbilityType<>(key, Act4GrabThrowAbility::new));

    public static final DeferredHolder<EntityType<?>, EntityType<TuskEntity>> TUSK_ENTITY =
            ENTITY_TYPES.register("tusk", key -> EntityType.Builder.of(TuskEntity::new, MobCategory.MISC)
                    .noSave().noSummon().sized(STAND_WIDTH, STAND_HEIGHT)
                    .clientTrackingRange(32).updateInterval(2).build(key.toString()));
    public static final DeferredHolder<EntityType<?>, EntityType<NailEntity>> NAIL_ENTITY =
            ENTITY_TYPES.register("nail", key -> EntityType.Builder.<NailEntity>of(NailEntity::new, MobCategory.MISC)
                    .sized(0.125F, 0.125F).clientTrackingRange(8).updateInterval(1).build(key.toString()));
    public static final DeferredHolder<EntityType<?>, EntityType<NailHoleEntity>> NAIL_HOLE_ENTITY =
            ENTITY_TYPES.register("nail_hole", key -> EntityType.Builder.<NailHoleEntity>of(NailHoleEntity::new, MobCategory.MISC)
                    .sized(0.55F, 0.05F).clientTrackingRange(8).updateInterval(1).build(key.toString()));
    public static final DeferredHolder<EntityType<?>, EntityType<HoleBodyEntity>> HOLE_BODY_ENTITY =
            ENTITY_TYPES.register("hole_body", key -> EntityType.Builder.<HoleBodyEntity>of(HoleBodyEntity::new, MobCategory.MISC)
                    .sized(0.6F, 1.3F).clientTrackingRange(8).updateInterval(1).build(key.toString()));
    public static final DeferredHolder<EntityType<?>, EntityType<NailAirBladeEntity>> NAIL_AIR_BLADE_ENTITY =
            ENTITY_TYPES.register("nail_air_blade", key -> EntityType.Builder.<NailAirBladeEntity>of(NailAirBladeEntity::new, MobCategory.MISC)
                    .sized(0.12F, 0.12F).clientTrackingRange(6).updateInterval(1).build(key.toString()));

    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> BLUE_NAIL_RING =
            PARTICLE_TYPES.register("blue_nail_ring", () -> new SimpleParticleType(false));
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> EXECUTION_EXIT_RING =
            PARTICLE_TYPES.register("execution_exit_ring", () -> new SimpleParticleType(false));
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> GOLD_IMPACT_A =
            PARTICLE_TYPES.register("gold_impact_a", () -> new SimpleParticleType(false));
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> GOLD_IMPACT_B =
            PARTICLE_TYPES.register("gold_impact_b", () -> new SimpleParticleType(false));
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> GOLD_IMPACT_C =
            PARTICLE_TYPES.register("gold_impact_c", () -> new SimpleParticleType(false));
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> GOLDEN_NAIL_RING =
            PARTICLE_TYPES.register("golden_nail_ring", () -> new SimpleParticleType(false));
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> HOLE_VORTEX =
            PARTICLE_TYPES.register("hole_vortex", () -> new SimpleParticleType(false));
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> NAIL_HOLE =
            PARTICLE_TYPES.register("nail_hole", () -> new SimpleParticleType(false));
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> STEEL_SPIN_TRAIL =
            PARTICLE_TYPES.register("steel_spin_trail", () -> new SimpleParticleType(false));

    private static final DeferredHolder<AbilityType<?>, AbilityType<TuskNailScratchAbility>> NAIL_SCRATCH =
            ABILITY_TYPES.register(NAIL_SCRATCH_NAME, key -> new AbilityType<>(key, TuskNailScratchAbility::new));
    private static final DeferredHolder<AbilityType<?>, AbilityType<TuskNailScratchAbility>> NAIL_LEAP =
            ABILITY_TYPES.register(NAIL_LEAP_NAME, key -> new AbilityType<>(key, (type, abilityId) -> new TuskNailScratchAbility(type, abilityId, true)));
    private static final DeferredHolder<AbilityType<?>, AbilityType<TuskNailModeAbility>> NAIL_MODE =
            ABILITY_TYPES.register(NAIL_MODE_NAME, key -> new AbilityType<>(key, TuskNailModeAbility::new));
    private static final DeferredHolder<AbilityType<?>, AbilityType<TuskNailShotAbility>> QUICK_NAIL =
            ABILITY_TYPES.register(QUICK_NAIL_NAME, key -> new AbilityType<>(key,
                    (type, abilityId) -> new TuskNailShotAbility(type, abilityId, true)));
    private static final DeferredHolder<AbilityType<?>, AbilityType<TuskNailShotAbility>> NAIL_SHOT_ABILITY =
            ABILITY_TYPES.register(NAIL_SHOT_NAME, key -> new AbilityType<>(key, TuskNailShotAbility::new));
    private static final DeferredHolder<AbilityType<?>, AbilityType<TuskNailAirSlashAbility>> NAIL_AIR_SLASH =
            ABILITY_TYPES.register(NAIL_AIR_SLASH_NAME, key -> new AbilityType<>(key, TuskNailAirSlashAbility::new));
    private static final DeferredHolder<AbilityType<?>, AbilityType<TuskNailAirSlashAbility>> NAIL_AIR_SLASH_CHARGE =
            ABILITY_TYPES.register(NAIL_AIR_SLASH_CHARGE_NAME, key -> new AbilityType<>(key, (type, abilityId) -> new TuskNailAirSlashAbility(type, abilityId, true)));
    public static final DeferredHolder<AbilityType<?>, AbilityType<TuskHoleControlAbility>> HOLE_CONTROL =
            ABILITY_TYPES.register(HOLE_CONTROL_NAME, key -> new AbilityType<>(key, TuskHoleControlAbility::new));
    public static final DeferredHolder<AbilityType<?>, AbilityType<TuskHoleControlAbility>> HOLE_ENTER =
            ABILITY_TYPES.register(HOLE_ENTER_NAME, key -> new AbilityType<>(key, (type, abilityId) -> new TuskHoleControlAbility(type, abilityId, true)));
    private static final DeferredHolder<AbilityType<?>, AbilityType<TuskHoleRecallAbility>> HOLE_RECALL =
            ABILITY_TYPES.register(HOLE_RECALL_NAME, key -> new AbilityType<>(key, TuskHoleRecallAbility::new));
    private static final DeferredHolder<AbilityType<?>, AbilityType<TuskHoleMarkAbility>> HOLE_MARK =
            ABILITY_TYPES.register(HOLE_MARK_NAME, key -> new AbilityType<>(key, TuskHoleMarkAbility::new));

    private static final DeferredHolder<AbilityType<?>, AbilityType<TuskAdvanceAbility>> ADVANCE =
            ABILITY_TYPES.register(ADVANCE_NAME, key -> new AbilityType<>(key, TuskAdvanceAbility::new));
    private static final DeferredHolder<AbilityType<?>, AbilityType<TuskMountedAssaultAbility>> MOUNTED_ASSAULT =
            ABILITY_TYPES.register(MOUNTED_ASSAULT_NAME, key -> new AbilityType<>(key, TuskMountedAssaultAbility::new));
    private static final DeferredHolder<AbilityType<?>, AbilityType<TuskExecutionAbility>> EXECUTION =
            ABILITY_TYPES.register(EXECUTION_NAME, key -> new AbilityType<>(key, TuskExecutionAbility::new));
    private static final DeferredHolder<AbilityType<?>, AbilityType<TuskExecutionAttackAbility>> EXECUTION_ATTACK =
            ABILITY_TYPES.register(EXECUTION_ATTACK_NAME, key -> new AbilityType<>(key, TuskExecutionAttackAbility::new));
    private static final DeferredHolder<AbilityType<?>, AbilityType<TuskAdvanceBarrageAbility>> ADVANCE_BARRAGE =
            ABILITY_TYPES.register(ADVANCE_BARRAGE_NAME, key -> new AbilityType<>(key, TuskAdvanceBarrageAbility::new));
    private static final DeferredHolder<AbilityType<?>, AbilityType<TuskNailImpactAbility>> NAIL_IMPACT =
            ABILITY_TYPES.register(NAIL_IMPACT_NAME, key -> new AbilityType<>(key, TuskNailImpactAbility::new));
    private static final DeferredHolder<AbilityType<?>, AbilityType<TuskBlockBarrageAbility>> BLOCK_BARRAGE =
            ABILITY_TYPES.register(BLOCK_BARRAGE_NAME, key -> new AbilityType<>(key, TuskBlockBarrageAbility::new));
    private static final DeferredHolder<AbilityType<?>, AbilityType<TuskNailBarrageAbility>> NAIL_BARRAGE =
            ABILITY_TYPES.register(NAIL_BARRAGE_NAME, key -> new AbilityType<>(key, TuskNailBarrageAbility::new));
    private static final DeferredHolder<AbilityType<?>, AbilityType<TuskMountedBarrageAbility>> MOUNTED_BARRAGE =
            ABILITY_TYPES.register(MOUNTED_BARRAGE_NAME, key -> new AbilityType<>(key, TuskMountedBarrageAbility::new));
    private static final DeferredHolder<AbilityType<?>, AbilityType<TuskMountedHeavyAbility>> MOUNTED_HEAVY =
            ABILITY_TYPES.register(MOUNTED_HEAVY_NAME, key -> new AbilityType<>(key, TuskMountedHeavyAbility::new));
    private static final DeferredHolder<AbilityType<?>, AbilityType<TuskOpenSpaceAbility>> OPEN_SPACE =
            ABILITY_TYPES.register(OPEN_SPACE_NAME, key -> new AbilityType<>(key, TuskOpenSpaceAbility::new));

    public static final DeferredHolder<MobEffect, InfiniteSpinEffect> INFINITE_SPIN =
            EFFECTS.register("infinite_spin", InfiniteSpinEffect::new);
    public static final DeferredHolder<MobEffect, TuskLegacyRotationEffect> LEGACY_ROTATION =
            EFFECTS.register("infinite_rotation", TuskLegacyRotationEffect::new);
    public static final DeferredHolder<Item, TeaItem> TEA_BOTTLE =
            ITEMS.register("tea_bottle", () -> new TeaItem(new Item.Properties().stacksTo(16)));

    public static final DeferredHolder<SoundEvent, SoundEvent> TUSK_NAIL_AIR_SLASH = sound("tusk_nail_air_slash");
    public static final DeferredHolder<SoundEvent, SoundEvent> TUSK3_CONTROL = sound("tusk3_control");
    public static final DeferredHolder<SoundEvent, SoundEvent> TUSK3_SELF_ENTER = sound("tusk3_self_enter");
    public static final DeferredHolder<SoundEvent, SoundEvent> JOHNNY_WHO_IS_SACRIFICE = sound("johnny_who_is_sacrifice");
    public static final DeferredHolder<SoundEvent, SoundEvent> TUSK_HOLE_GRAB = sound("tusk_hole_grab");
    public static final DeferredHolder<SoundEvent, SoundEvent> TUSK_HOLE_WARP = sound("tusk_hole_warp");
    public static final DeferredHolder<SoundEvent, SoundEvent> TUSK_HOLE_ENTER = sound("tusk_hole_enter");
    public static final DeferredHolder<SoundEvent, SoundEvent> INFINITE_SPIN_TICK = sound("infinite_spin_tick");
    public static final DeferredHolder<SoundEvent, SoundEvent> NAIL_IMPALE_CHARGE = sound("nail_impale_charge");
    public static final DeferredHolder<SoundEvent, SoundEvent> CAVALRY_SPIN_READY = sound("cavalry_spin_ready");
    public static final DeferredHolder<SoundEvent, SoundEvent> ACT2_CHARGE = sound("act2_charge");
    public static final DeferredHolder<SoundEvent, SoundEvent> ACT2_SHOOT = sound("act2_shoot");
    public static final DeferredHolder<SoundEvent, SoundEvent> HOLE_MOVE = sound("hole_move");
    public static final DeferredHolder<SoundEvent, SoundEvent> HOLE_IMPACT = sound("hole_impact");
    public static final DeferredHolder<SoundEvent, SoundEvent> ACT1_CHARGE = sound("act1_charge");
    public static final DeferredHolder<SoundEvent, SoundEvent> NAIL_RETURN = sound("nail_return");
    public static final DeferredHolder<SoundEvent, SoundEvent> ACT1_SHOOT = sound("act1_shoot");
    public static final DeferredHolder<SoundEvent, SoundEvent> TUSK_NAIL_LEAP = sound("tusk_nail_leap");
    public static final DeferredHolder<SoundEvent, SoundEvent> ACT1_SHOCKWAVE = sound("act1_shockwave");
    public static final DeferredHolder<SoundEvent, SoundEvent> JOHNNY_BARRAGE = sound("johnny_ora");
    public static final DeferredHolder<SoundEvent, SoundEvent> JOHNNY_BARRAGE2 = sound("johnny_ora2");
    public static final DeferredHolder<SoundEvent, SoundEvent> JOHNNY_BARRAGE3 = sound("johnny_ora3");
    public static final DeferredHolder<SoundEvent, SoundEvent> JOHNNY_LESSON5 = sound("johnny_lesson5");
    public static final DeferredHolder<SoundEvent, SoundEvent> JOHNNY_LESSON5_ORA = sound("johnny_lesson5_ora");
    public static final DeferredHolder<SoundEvent, SoundEvent> JOHNNY_LESSON5_ORA2 = sound("johnny_lesson5_ora2");
    public static final DeferredHolder<SoundEvent, SoundEvent> D4C_BREACH_START = sound("d4c_breach_start");
    public static final DeferredHolder<SoundEvent, SoundEvent> TUSK_BREACH_CHOMIMI = sound("tusk_breach_chomimi");
    public static final DeferredHolder<SoundEvent, SoundEvent> JOHNNY_GOLDEN_SPIN = sound("johnny_golden_spin");
    public static final DeferredHolder<SoundEvent, SoundEvent> JOHNNY_GOLDEN_SPIN_NAIL = sound("johnny_golden_spin_nail");
    public static final DeferredHolder<SoundEvent, SoundEvent> JOHNNY_PERFECT_GOLDEN_SPIN = sound("johnny_perfect_golden_spin");
    public static final DeferredHolder<SoundEvent, SoundEvent> JOHNNY_BURST = sound("johnny_burst");
    public static final DeferredHolder<SoundEvent, SoundEvent> JOHNNY_ACT_1_SUMMON = sound("johnny_act_1_summon");
    public static final DeferredHolder<SoundEvent, SoundEvent> JOHNNY_ACT_2_SUMMON = sound("johnny_act_2_summon");
    public static final DeferredHolder<SoundEvent, SoundEvent> JOHNNY_ACT_3_SUMMON = sound("johnny_act_3_summon");
    public static final DeferredHolder<SoundEvent, SoundEvent> JOHNNY_ACT_4_SUMMON = sound("johnny_act_4_summon");
    public static final DeferredHolder<SoundEvent, SoundEvent> TUSK_CHIMIMIN = sound("chimimi");
    public static final DeferredHolder<SoundEvent, SoundEvent> SCRATCH = sound("scratch");
    public static final DeferredHolder<SoundEvent, SoundEvent> NAIL_SHOT = sound("nail_shot");
    public static final DeferredHolder<SoundEvent, SoundEvent> TUSK_SUMMON = sound("tusk_summon");
    public static final DeferredHolder<SoundEvent, SoundEvent> TUSK_UNSUMMON = sound("tusk_unsummon");
    public static final DeferredHolder<SoundEvent, SoundEvent> JOHNNY_LIGHT_ATTACK = sound("johnny_light_attack");
    public static final DeferredHolder<SoundEvent, SoundEvent> TUSK_PUNCH_LIGHT = sound("tusk_light_punch");
    public static final DeferredHolder<SoundEvent, SoundEvent> JOHNNY_HEAVY_ATTACK = sound("johnny_heavy_attack");
    public static final DeferredHolder<SoundEvent, SoundEvent> TUSK_PUNCH_HEAVY = sound("tusk_heavy_punch");
    public static final OstSoundList TUSK_OST = new OstSoundList(id("tusk_ost"), SOUND_EVENTS);

    public static final DeferredHolder<StandType, TuskStandType> TUSK =
            STAND_TYPES.register("tusk", TuskAddon::createStand);

    public TuskAddon(IEventBus modEventBus, ModContainer container) {
        if (!RotpAddonApi.supportsAbi(REQUIRED_CORE_ABI)
                || !RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_ABILITY_RESOURCE_NAMESPACE_V1)
                || !RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_STAND_VISUAL_CONTEXT_V1)
                || !RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_STAND_POWER_TRANSITIONS_V1)
                || !RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_TIME_STOP_LIFECYCLE_V1)
                || !RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_TIME_STOP_ENTITY_MOVEMENT_AUTHORIZERS_V1)
                || !RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_ABILITY_SHOUTS_V1)
                || !RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_ABILITY_CONDITION_REFUSALS_V1)) {
            throw new IllegalStateException("RotP Tusk requires ROTP addon ABI 1 with namespaced ability resources, "
                    + "stand visual contexts, server-authoritative Stand transitions, the time-stop lifecycle, "
                    + "entity movement authorizers, ability shouts and ability condition refusals.");
        }
        if (!RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_STAND_NULLIFICATION_V1)) {
            throw new IllegalStateException("RotP Tusk requires the core's Stand nullification event (stand_nullification_v1).");
        }

        if (!RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_OVERWRITE_PROVIDERS_V1)) {
            throw new IllegalStateException("RotP Tusk requires overwrite_providers_v1.");
        }

        TimeStopEntityMovementAuthorizers.register(id("act4_golden_spin"), TuskTimeStop::moves);
        TimeStopAwarenessProviders.register(id("act4_golden_spin"),
                player -> TuskTimeStop.goldenSight(player) ? TimeStopAwareness.SEE_ONLY : TimeStopAwareness.NONE);
        TimeStopViewProviders.register(TUSK.getId(), TuskAddon::isAct4User,
                player -> TuskTimeStop.goldenSight(player) && TuskTimeStop.frozen(player)
                        || TuskTimeStop.watchingExecution(player));
        ABILITY_TYPES.register(modEventBus);
        ENTITY_TYPES.register(modEventBus);
        PARTICLE_TYPES.register(modEventBus);
        EFFECTS.register(modEventBus);
        ITEMS.register(modEventBus);
        SOUND_EVENTS.register(modEventBus);
        STAND_TYPES.register(modEventBus);
        ATTACHMENT_TYPES.register(modEventBus);
        modEventBus.addListener(TuskAddon::setup);
        modEventBus.addListener(TuskAddon::registerPayloads);
        modEventBus.addListener(TuskAddon::registerAttributes);
        modEventBus.addListener(TuskAddon::addCreativeTabItems);
        container.registerConfig(ModConfig.Type.SERVER, TuskConfig.SPEC, "rotp-tusk-server.toml");
    }

    private static void setup(FMLCommonSetupEvent event) {
        // A moving Stand normally accepts its frozen user's inputs. Execution advances on its own.
        event.enqueueWork(() -> AbilityRefusals.register(id("execution_in_stopped_time"),
                (ability, power, user) -> power instanceof StandPower && TuskTimeStop.watchingExecution(user)
                        ? ConditionCheck.NEGATIVE : null, true));
        event.enqueueWork(() -> ManualControlBlockers.register(id("act4_manual_control"), ManualControlBlocker.withMessage(
                TuskEntity::blocksManualControl, Component.translatable("rotp_t.manual_control.act4_only"))));
        event.enqueueWork(TuskLoveTrain::initialize);
        event.enqueueWork(TuskHistoryParticipant::register);
        event.enqueueWork(SpinHealing::register);
        event.enqueueWork(() -> OverwriteProviders.register(MOD_ID, TuskOverwriteProvider.HANDLER,
                new TuskOverwriteProvider()));
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    public static TuskState state(LivingEntity entity) {
        return entity instanceof Player player ? player.getData(TUSK_STATE) : null;
    }

    public static int act(LivingEntity entity) {
        TuskState state = state(entity);
        return state != null ? state.getAct() : ACT_1;
    }

    public static boolean isTuskUser(LivingEntity entity) {
        StandPower power = entity != null ? StandPower.get(entity) : null;
        return power != null && power.getPowerType() == TUSK.get();
    }

    public static boolean isAct4User(LivingEntity entity) {
        return isTuskUser(entity) && act(entity) == ACT_4;
    }

    private static AttachmentType<CompoundTag> discardedAttachment() {
        return AttachmentType.builder(() -> new CompoundTag()).serialize(DISCARD_LEGACY_DATA).build();
    }

    private static DeferredHolder<SoundEvent, SoundEvent> sound(String name) {
        return SOUND_EVENTS.register(name, SoundEvent::createVariableRangeEvent);
    }

    private static void registerAttributes(EntityAttributeCreationEvent event) {
        event.put(TUSK_ENTITY.get(), StandEntity.createAttributes().build());
        event.put(HOLE_BODY_ENTITY.get(), LivingEntity.createLivingAttributes().build());
    }

    private static void addCreativeTabItems(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == ModItems.MAIN_TAB.getKey()) {
            event.accept(TEA_BOTTLE.get());
        }
    }

    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("4");
        registrar.playToClient(TuskStatePayload.TYPE, TuskStatePayload.STREAM_CODEC, TuskStatePayload::handle);
        registrar.playToClient(TuskActSummonedPayload.TYPE, TuskActSummonedPayload.STREAM_CODEC, TuskActSummonedPayload::handle);
        registrar.playToClient(TuskOpenActScreenPayload.TYPE, TuskOpenActScreenPayload.STREAM_CODEC, TuskOpenActScreenPayload::handle);
        registrar.playToServer(TuskSelectActPayload.TYPE, TuskSelectActPayload.STREAM_CODEC, TuskSelectActPayload::handle);
        registrar.playToServer(TuskRequestStatePayload.TYPE, TuskRequestStatePayload.STREAM_CODEC, TuskRequestStatePayload::handle);
        registrar.playToServer(TuskHoleInputPayload.TYPE, TuskHoleInputPayload.STREAM_CODEC, TuskHoleInputPayload::handle);
        registrar.playToClient(TuskRecallVisualPayload.TYPE, TuskRecallVisualPayload.STREAM_CODEC, TuskRecallVisualPayload::handle);
        registrar.playToClient(TuskSpinVisualPayload.TYPE, TuskSpinVisualPayload.STREAM_CODEC, TuskSpinVisualPayload::handle);
        registrar.playToServer(TuskFrozenLookPayload.TYPE, TuskFrozenLookPayload.STREAM_CODEC, TuskFrozenLookPayload::handle);
        registrar.playToClient(TuskExecutionVoicePayload.TYPE, TuskExecutionVoicePayload.STREAM_CODEC, TuskExecutionVoicePayload::handle);
        registrar.playToClient(TuskStopExecutionVoicePayload.TYPE, TuskStopExecutionVoicePayload.STREAM_CODEC,
                TuskStopExecutionVoicePayload::handle);
    }

    private static TuskStandType createStand(ResourceLocation id) {
        StandStats stats = new StandStats.Builder()
                .power(18.0).speed(14).range(8, 11).durability(16).precision(13).build();
        MovesetBuilder moveset = new MovesetBuilder();
        moveset.addHumanoidStandStuff()
                .addAbility(TUSK_PUNCH_NAME, PUNCH, ability -> ability.punchImpactSound(TUSK_PUNCH_LIGHT))
                .addAbility(TUSK_BARRAGE_NAME, BARRAGE, ability -> ability.barrageHitSound(TUSK_PUNCH_LIGHT).barrageCrySound(JOHNNY_BARRAGE))
                .addAbility(TUSK_HEAVY_PUNCH_NAME, HEAVY_PUNCH, ability -> ability.heavyPunchImpactSound(TUSK_PUNCH_HEAVY))
                .addAbility(TUSK_UPPERCUT_NAME, UPPERCUT, ability -> {
                    ability.heavyPunchImpactSound(TUSK_PUNCH_HEAVY);
                    ability.initIsFinisher(TUSK_HEAVY_PUNCH_NAME);
                })
                .addAbility("heavy_charged", CHARGED_HEAVY)
                .addAbility("guard", GUARD)
                .addAbility("grab", GRAB)
                .addAbility("grab_throw", GRAB_THROW)
                .addAbility("grab_punch", PUNCH, ability -> {
                    ability.punchImpactSound(TUSK_PUNCH_LIGHT);
                    ability.initIsGrabVariation();
                })
                .addAbility("grab_barrage", BARRAGE, ability -> {
                    ability.barrageHitSound(TUSK_PUNCH_LIGHT).barrageCrySound(JOHNNY_BARRAGE);
                    ability.initIsGrabVariation();
                })
                .addAbility("grab_heavy_punch", HEAVY_PUNCH, ability -> {
                    ability.heavyPunchImpactSound(TUSK_PUNCH_HEAVY);
                    ability.initIsGrabVariation();
                })
                .addAbility(SELECT_ACT_NAME, SELECT_ACT)
                .addAbility(NAIL_SCRATCH_NAME, NAIL_SCRATCH)
                .addAbility(NAIL_LEAP_NAME, NAIL_LEAP)
                .addAbility(NAIL_MODE_NAME, NAIL_MODE)
                .addAbility(QUICK_NAIL_NAME, QUICK_NAIL)
                .addAbility(NAIL_SHOT_NAME, NAIL_SHOT_ABILITY)
                .addAbility(NAIL_AIR_SLASH_NAME, NAIL_AIR_SLASH)
                .addAbility(NAIL_AIR_SLASH_CHARGE_NAME, NAIL_AIR_SLASH_CHARGE)
                .addAbility(HOLE_CONTROL_NAME, HOLE_CONTROL)
                .addAbility(HOLE_ENTER_NAME, HOLE_ENTER)
                .addAbility(HOLE_RECALL_NAME, HOLE_RECALL)
                .addAbility(HOLE_MARK_NAME, HOLE_MARK)
                .addAbility(ADVANCE_NAME, ADVANCE)
                .addAbility(MOUNTED_ASSAULT_NAME, MOUNTED_ASSAULT)
                .addAbility(ADVANCE_BARRAGE_NAME, ADVANCE_BARRAGE)
                .addAbility(NAIL_IMPACT_NAME, NAIL_IMPACT)
                .addAbility(NAIL_BARRAGE_NAME, NAIL_BARRAGE)
                .addAbility(BLOCK_BARRAGE_NAME, BLOCK_BARRAGE)
                .addAbility(MOUNTED_BARRAGE_NAME, MOUNTED_BARRAGE)
                .addAbility(MOUNTED_HEAVY_NAME, MOUNTED_HEAVY)
                .addAbility(EXECUTION_NAME, EXECUTION)
                .addAbility(EXECUTION_ATTACK_NAME, EXECUTION_ATTACK)
                .addAbility(OPEN_SPACE_NAME, OPEN_SPACE);

        moveset.makeControlScheme("hotbar")
                .bind(TUSK_PUNCH_NAME, InputMethod.CLICK, InputKey.LMB)
                .bind(TUSK_BARRAGE_NAME, InputMethod.HOLD, InputKey.LMB)
                .bind(TUSK_HEAVY_PUNCH_NAME, InputMethod.CLICK, InputKey.RMB)
                .bind("heavy_charged", InputMethod.HOLD, MovesetBuilder.DEFAULT_CHARGED_HEAVY_INPUT)
                .bind("grab", InputMethod.CLICK, MovesetBuilder.DEFAULT_GRAB_INPUT)
                .bind("grab_throw", InputMethod.HOLD, MovesetBuilder.DEFAULT_GRAB_THROW_INPUT)
                .bind("guard", InputMethod.HOLD, InputKey.RMB)
                .makeHotbar(0, USE_SPECIAL, SWITCH_SPECIAL)
                .addToHotbar(NAIL_SCRATCH_NAME, 0, InputMethod.CLICK)
                .addHotbarSlotVariation(NAIL_LEAP_NAME, NAIL_SCRATCH_NAME, InputKey.Modifier.SHIFT, InputMethod.CLICK)
                .addToHotbar(NAIL_MODE_NAME, 0, InputMethod.CLICK)
                .addHotbarSlotVariation(NAIL_SHOT_NAME, NAIL_MODE_NAME, InputKey.Modifier.SHIFT, InputMethod.HOLD)
                .addToHotbar(ADVANCE_NAME, 0, InputMethod.CLICK)
                .addToHotbar(MOUNTED_ASSAULT_NAME, 0, InputMethod.CLICK)
                .addToHotbar(EXECUTION_NAME, 0, InputMethod.CLICK)
                .addToHotbar(OPEN_SPACE_NAME, 0, InputMethod.CLICK)
                .addToHotbar(HOLE_CONTROL_NAME, 0, InputMethod.CLICK)
                .addHotbarSlotVariation(HOLE_ENTER_NAME, HOLE_CONTROL_NAME, InputKey.Modifier.SHIFT, InputMethod.CLICK)
                .addToHotbar(HOLE_RECALL_NAME, 0, InputMethod.CLICK)
                .addToHotbar(HOLE_MARK_NAME, 0, InputMethod.CLICK)
                .addToHotbar(SELECT_ACT_NAME, 0, InputMethod.CLICK)
                .finalizeControlScheme();

        moveset.makeControlScheme("keybinds")
                .bind(TUSK_PUNCH_NAME, InputMethod.CLICK, InputKey.LMB)
                .bind(TUSK_BARRAGE_NAME, InputMethod.HOLD, InputKey.LMB)
                .bind(TUSK_HEAVY_PUNCH_NAME, InputMethod.CLICK, InputKey.RMB)
                .bind("heavy_charged", InputMethod.HOLD, MovesetBuilder.DEFAULT_CHARGED_HEAVY_INPUT)
                .bind("grab", InputMethod.CLICK, MovesetBuilder.DEFAULT_GRAB_INPUT)
                .bind("grab_throw", InputMethod.HOLD, MovesetBuilder.DEFAULT_GRAB_THROW_INPUT)
                .bind("guard", InputMethod.HOLD, InputKey.RMB)
                .finalizeControlScheme();

        moveset.addSkill(StandUnlockableSkill.startingAbility(TUSK_PUNCH_NAME))
                .addSkill(StandUnlockableSkill.startingAbility(TUSK_BARRAGE_NAME))
                .addSkill(StandUnlockableSkill.startingAbility(TUSK_HEAVY_PUNCH_NAME))
                .addSkill(StandUnlockableSkill.startingAbility(TUSK_UPPERCUT_NAME))
                .addSkill(StandUnlockableSkill.startingAbility("heavy_charged").prerequisiteSkill(TUSK_HEAVY_PUNCH_NAME))
                .addSkill(StandUnlockableSkill.startingAbility("guard"))
                .addSkill(StandUnlockableSkill.startingAbility(SELECT_ACT_NAME))
                .addSkill(StandUnlockableSkill.startingAbility(NAIL_SCRATCH_NAME))
                .addSkill(StandUnlockableSkill.startingAbility(NAIL_LEAP_NAME))
                .addSkill(StandUnlockableSkill.startingAbility(NAIL_MODE_NAME))
                .addSkill(StandUnlockableSkill.startingAbility(QUICK_NAIL_NAME))
                .addSkill(StandUnlockableSkill.startingAbility(NAIL_SHOT_NAME))
                .addSkill(StandUnlockableSkill.startingAbility(NAIL_AIR_SLASH_NAME))
                .addSkill(StandUnlockableSkill.startingAbility(NAIL_AIR_SLASH_CHARGE_NAME))
                .addSkill(StandUnlockableSkill.startingAbility(HOLE_CONTROL_NAME))
                .addSkill(StandUnlockableSkill.startingAbility(HOLE_ENTER_NAME))
                .addSkill(StandUnlockableSkill.startingAbility(HOLE_RECALL_NAME))
                .addSkill(StandUnlockableSkill.startingAbility(HOLE_MARK_NAME))
                .addSkill(StandUnlockableSkill.startingAbility(ADVANCE_NAME))
                .addSkill(StandUnlockableSkill.startingAbility(MOUNTED_ASSAULT_NAME))
                .addSkill(StandUnlockableSkill.startingAbility(EXECUTION_NAME))
                .addSkill(StandUnlockableSkill.startingAbility(OPEN_SPACE_NAME))
                .addSkill(StandUnlockableSkill.startingAbility("grab"))
                .addSkill(StandUnlockableSkill.unlockableAbility("grab_throw", 100)
                        .withAbility("grab_punch", "grab_barrage", "grab_heavy_punch")
                        .prerequisiteSkill("grab"))
                .addHumanoidStandSkills();

        return new TuskStandType(stats, moveset, TUSK_ENTITY.get(), id);
    }

    private static final class Act4GuardAbility extends StandEntityBlockAbility {
        private Act4GuardAbility(AbilityType<?> type, AbilityId id) {
            super(type, id);
        }

        @Override
        public boolean canUserSeeInStoppedTime(LivingEntity user, Power<?> power) {
            return isTuskUser(user);
        }

        @Override
        public boolean canBeUsedInStoppedTime(Power<?> power) {
            return power != null && TuskTimeStop.powered(power.getUser());
        }

        @Override
        public boolean isAbilityAvailable(Power<?> power) {
            return isAct4User(power.getUser()) && super.isAbilityAvailable(power);
        }

        @Override
        public ConditionCheck checkSpecificConditions(Power<?> power) {
            return isAct4User(power.getUser())
                    ? super.checkSpecificConditions(power) : ConditionCheck.NEGATIVE;
        }
    }

    private static final class Act4ChargedHeavyAbility extends StandEntityHeavyPunchChargedAbility {
        private Act4ChargedHeavyAbility(AbilityType<?> type, AbilityId id) {
            super(type, id);
        }

        @Override
        public boolean canUserSeeInStoppedTime(LivingEntity user, Power<?> power) {
            return isTuskUser(user);
        }

        @Override
        public boolean canBeUsedInStoppedTime(Power<?> power) {
            return power != null && TuskTimeStop.powered(power.getUser());
        }

        @Override
        public boolean isAbilityAvailable(Power<?> power) {
            return isAct4User(power.getUser()) && super.isAbilityAvailable(power);
        }

        @Override
        public ConditionCheck checkSpecificConditions(Power<?> power) {
            return isAct4User(power.getUser())
                    ? super.checkSpecificConditions(power) : ConditionCheck.NEGATIVE;
        }
    }

    private static final class Act4GrabAbility extends StandEntityGrabAbility {
        private Act4GrabAbility(AbilityType<?> type, AbilityId id) {
            super(type, id);
        }

        @Override
        public boolean canUserSeeInStoppedTime(LivingEntity user, Power<?> power) {
            return isTuskUser(user);
        }

        @Override
        public boolean canBeUsedInStoppedTime(Power<?> power) {
            return power != null && TuskTimeStop.powered(power.getUser());
        }

        @Override
        public boolean isAbilityAvailable(Power<?> power) {
            return isAct4User(power.getUser()) && super.isAbilityAvailable(power);
        }

        @Override
        public ConditionCheck checkSpecificConditions(Power<?> power) {
            return isAct4User(power.getUser())
                    ? super.checkSpecificConditions(power) : ConditionCheck.NEGATIVE;
        }
    }

    private static final class Act4GrabThrowAbility extends StandEntityGrabThrowAbility {
        private Act4GrabThrowAbility(AbilityType<?> type, AbilityId id) {
            super(type, id);
        }

        @Override
        public boolean canUserSeeInStoppedTime(LivingEntity user, Power<?> power) {
            return isTuskUser(user);
        }

        @Override
        public boolean canBeUsedInStoppedTime(Power<?> power) {
            return power != null && TuskTimeStop.powered(power.getUser());
        }

        @Override
        public boolean isAbilityAvailable(Power<?> power) {
            return isAct4User(power.getUser()) && super.isAbilityAvailable(power);
        }

        @Override
        public ConditionCheck checkSpecificConditions(Power<?> power) {
            return isAct4User(power.getUser())
                    ? super.checkSpecificConditions(power) : ConditionCheck.NEGATIVE;
        }
    }
}
