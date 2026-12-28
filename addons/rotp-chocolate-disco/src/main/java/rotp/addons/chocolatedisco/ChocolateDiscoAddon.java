package rotp.addons.chocolatedisco;

import static rotp.core.init.power.ModStands.SWITCH_SPECIAL;
import static rotp.core.init.power.ModStands.USE_SPECIAL;

import com.mojang.serialization.Codec;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import rotp.addons.chocolatedisco.bracer.BracerClient;
import rotp.addons.chocolatedisco.client.DiscoGridRenderer;
import rotp.addons.chocolatedisco.compat.mwp.ChocolateDiscoMobTactic;
import rotp.addons.chocolatedisco.hazard.HazardClient;
import rotp.addons.chocolatedisco.hazard.HazardDrop;
import rotp.addons.chocolatedisco.hazard.HazardOverwrites;
import rotp.core.api.RotpAddonApi;
import rotp.core.api.overwrite.OverwriteProviders;
import rotp.core.core.JojoRegistries;
import rotp.core.entityattachment.custom_effect.EntityCustomEffectType;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.controls.InputKey;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.StandUnlockableSkill;
import rotp.core.powersystem.standpower.entity.StandControlType;
import rotp.core.powersystem.standpower.type.StandType;

@Mod(ChocolateDiscoAddon.MOD_ID)
public final class ChocolateDiscoAddon {
    public static final String MOD_ID = "rotp_chocolatedisco";
    private static final DeferredRegister<StandType> STANDS =
            DeferredRegister.create(JojoRegistries.DEFAULT_STANDS_REG, MOD_ID);
    private static final DeferredRegister<EntityCustomEffectType<?>> EFFECTS =
            DeferredRegister.create(JojoRegistries.STAND_EFFECTS_REG, MOD_ID);
    private static final DeferredRegister<AbilityType<?>> ABILITIES =
            DeferredRegister.create(JojoRegistries.ABILITY_TYPES_REG, MOD_ID);
    private static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(Registries.SOUND_EVENT, MOD_ID);

    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MOD_ID);
    static final DeferredHolder<AttachmentType<?>, AttachmentType<GridData>> GRID_DATA =
            ATTACHMENTS.register("grid_state", () -> AttachmentType.builder(GridData::new).build());
    // The transfer cooldown runs on through death, as the Stand's ability cooldowns do.
    static final DeferredHolder<AttachmentType<?>, AttachmentType<Long>> NEXT_TRANSFER =
            ATTACHMENTS.register("next_transfer", () -> AttachmentType.builder(() -> 0L)
                    .serialize(Codec.LONG).copyOnDeath().build());
    static final DeferredHolder<AttachmentType<?>, AttachmentType<Boolean>> REDIRECTED_PROJECTILE =
            ATTACHMENTS.register("redirected_projectile",
                    () -> AttachmentType.builder(() -> Boolean.FALSE).sync(ByteBufCodecs.BOOL).build());

    public static final DeferredHolder<StandType, StandType> CHOCOLATE_DISCO =
            STANDS.register("chocolate_disco", ChocolateDiscoAddon::createStand);
    public static final DeferredHolder<EntityCustomEffectType<?>, EntityCustomEffectType<DiscoGrid>> GRID =
            EFFECTS.register("chocolate_disco", key -> new EntityCustomEffectType<>(key, DiscoGrid::new));
    private static final DeferredHolder<SoundEvent, SoundEvent> SUMMON =
            SOUNDS.register("stand_summon", SoundEvent::createVariableRangeEvent);
    private static final DeferredHolder<SoundEvent, SoundEvent> UNSUMMON =
            SOUNDS.register("stand_unsummon", SoundEvent::createVariableRangeEvent);
    static final DeferredHolder<SoundEvent, SoundEvent> SLOT =
            SOUNDS.register("chocolate_disco_slot_change", SoundEvent::createVariableRangeEvent);

    static final String SELECT = "cs_select_grid";
    static final String TRACK = "cs_select_entity";
    static final String DROP = "cs_drop_hazard";
    static final String ANCHOR = "cs_anchor";
    static final String DEFLECT = "cs_deflect";
    private static final DeferredHolder<AbilityType<?>, AbilityType<SelectGrid>> SELECT_GRID =
            ABILITIES.register(SELECT, key -> new AbilityType<>(key, SelectGrid::new));
    private static final DeferredHolder<AbilityType<?>, AbilityType<DiscoCommand>> TRACK_ENTITY = command(TRACK);
    private static final DeferredHolder<AbilityType<?>, AbilityType<DiscoCommand>> DROP_HAZARD = command(DROP);
    private static final DeferredHolder<AbilityType<?>, AbilityType<DiscoCommand>> LOCK_GRID = command(ANCHOR);
    private static final DeferredHolder<AbilityType<?>, AbilityType<DiscoCommand>> DUMP = command(DEFLECT);

    private static DeferredHolder<AbilityType<?>, AbilityType<DiscoCommand>> command(String name) {
        return ABILITIES.register(name, key -> new AbilityType<>(key, DiscoCommand::new));
    }

    public ChocolateDiscoAddon(IEventBus bus) {
        STANDS.register(bus);
        EFFECTS.register(bus);
        ATTACHMENTS.register(bus);
        bus.addListener(GridPayload::register);
        bus.addListener(ChocolateDiscoAddon::setup);
        ABILITIES.register(bus);
        SOUNDS.register(bus);
        HazardDrop.register(bus);
        NeoForge.EVENT_BUS.addListener(DiscoGrid::restoreRedirected);
        NeoForge.EVENT_BUS.addListener(DiscoGrid::onImpact);
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerChangedDimensionEvent.class, HazardOverwrites::reproject);
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerRespawnEvent.class, HazardOverwrites::reproject);
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedInEvent.class, HazardOverwrites::reproject);
        if (ModList.get().isLoaded("rotp_mwp")) {
            ChocolateDiscoMobTactic.register();
        }
        if (FMLEnvironment.dist == Dist.CLIENT) {
            BracerClient.register(bus);
            HazardClient.register(bus);
            DiscoGridRenderer.register(bus);
        }
    }

    private static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            if (!RotpAddonApi.supportsAbi(1)
                    || !RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_OVERWRITE_PROVIDERS_V1)) {
                throw new IllegalStateException("Chocolate Disco requires the overwrite provider API v1");
            }
            OverwriteProviders.register(MOD_ID, GridProvider.HANDLER, new GridProvider());
            OverwriteProviders.register(MOD_ID, CellPinProvider.HANDLER, new CellPinProvider());
            OverwriteProviders.register(MOD_ID, GridProvider.id("hazard"), new HazardOverwrites());
        });
    }

    private static StandType createStand(ResourceLocation id) {
        MovesetBuilder moves = new MovesetBuilder()
                .addAbility(SELECT, SELECT_GRID)
                .addAbility(TRACK, TRACK_ENTITY)
                .addAbility(DROP, DROP_HAZARD)
                .addAbility(ANCHOR, LOCK_GRID)
                .addAbility(DEFLECT, DUMP);
        for (String scheme : List.of("hotbar", "keybinds")) {
            var controls = moves.makeControlScheme(scheme)
                    .bind(SELECT, InputMethod.HOLD, InputKey.LMB)
                    .bind(DROP, InputMethod.CLICK, InputKey.RMB)
                    .bind(DEFLECT, InputMethod.CLICK, InputKey.RMB.withModifier(InputKey.Modifier.SHIFT));
            if (scheme.equals("hotbar")) {
                controls.makeHotbar(0, USE_SPECIAL, SWITCH_SPECIAL)
                        .addToHotbar(DEFLECT, 0, InputMethod.CLICK)
                        .addToHotbar(TRACK, 0, InputMethod.CLICK)
                        .addToHotbar(ANCHOR, 0, InputMethod.CLICK);
            }
            controls.finalizeControlScheme();
        }
        for (String action : List.of(SELECT, DROP, ANCHOR, DEFLECT, TRACK)) {
            var skill = StandUnlockableSkill.startingAbility(action);
            if (action.equals(TRACK)) skill.prerequisiteSkill(SELECT);
            moves.addSkill(skill);
        }
        // SBR vol. 17, ch. 64-65. Donor None/C/C/B/A values, with the core's minimum effective range of one.
        StandStats stats = new StandStats.Builder().power(0).speed(10).range(1, 20)
                .durability(11).precision(14).randomWeight(2).build();
        StandType type = new StandType(stats, moves, id) {
            @Override
            public boolean summon(LivingEntity user, StandPower power) {
                if (!super.summon(user, power)) return false;
                if (!user.level().isClientSide()) power.userStandEffects.getOrCreateEffect(GRID.get());
                return true;
            }

            @Override
            public void forceUnsummon(LivingEntity user, StandPower power) {
                if (!user.level().isClientSide()) {
                    power.userStandEffects.getEffectsOfType(GRID.get()).toList()
                            .forEach(power.userStandEffects::removeEffect);
                }
                super.forceUnsummon(user, power);
            }
        };
        type.nonEntityStandControlPolicy(StandControlType.PHENOMENON, false, false);
        type.discStoryPartPriority = 65;
        type.summonSound(() -> SUMMON);
        type.unsummonSound(() -> UNSUMMON);
        return type;
    }
}
