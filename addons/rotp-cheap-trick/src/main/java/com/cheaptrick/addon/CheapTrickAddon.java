package com.cheaptrick.addon;

import com.cheaptrick.addon.config.CheapTrickConfig;
import com.cheaptrick.addon.data.CheapTrickData;
import com.cheaptrick.addon.entity.BackSeat;
import com.cheaptrick.addon.entity.CheapTrickEntity;
import com.cheaptrick.addon.logic.CheapTrickBodies;
import com.cheaptrick.addon.logic.CheapTrickGrip;
import com.cheaptrick.addon.logic.CheapTrickManager;
import com.cheaptrick.addon.logic.CheapTrickRescue;
import com.cheaptrick.addon.net.CheapTrickNetwork;
import com.cheaptrick.addon.stand.CheapTrickStandType;
import com.mojang.logging.LogUtils;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.slf4j.Logger;
import rotp.core.api.RotpAddonApi;
import rotp.core.api.healing.CrazyDiamondRestoreExtensions;
import rotp.core.api.perception.PerceptionBlockers;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.stand.StandGrabFallbacks;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandUniquenessApi;
import rotp.core.core.JojoRegistries;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.standpower.type.StandType;

@Mod(CheapTrickAddon.MOD_ID)
public final class CheapTrickAddon {
    public static final String MOD_ID = "cheaptrickaddon";
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MOD_ID);
    // The world record selects the one host across logouts and chunk unloads.
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<Long>> RIDER =
            ATTACHMENTS.register("rider", () -> AttachmentType.builder(() -> 0L).build());

    private static final DeferredRegister<StandType> STANDS =
            DeferredRegister.create(JojoRegistries.DEFAULT_STANDS_REG, MOD_ID);
    public static final DeferredHolder<StandType, CheapTrickStandType> CHEAP_TRICK =
            STANDS.register("cheap_trick", CheapTrickStandType::new);

    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, MOD_ID);
    /** Never saved: {@link CheapTrickBodies} makes it from the world's record. */
    public static final DeferredHolder<EntityType<?>, EntityType<CheapTrickEntity>> BODY =
            ENTITIES.register("cheap_trick", () -> EntityType.Builder.<CheapTrickEntity>of(CheapTrickEntity::new, MobCategory.MISC)
                    .sized(BackSeat.WIDTH, BackSeat.HEIGHT).noSave().noSummon().clientTrackingRange(10).updateInterval(1)
                    .build(id("cheap_trick").toString()));

    /** The mark of a body that nobody but its host moves off a back. */
    public static final ResourceLocation CLINGING = id("clinging");

    public CheapTrickAddon(IEventBus modBus, ModContainer container) {
        if (!RotpAddonApi.supportsAbi(1)
                || !RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_STAND_RANDOM_WEIGHTS_V1)) {
            throw new IllegalStateException("Cheap Trick requires ROTP addon ABI 1 with weighted Stand Arrow selection.");
        }
        STANDS.register(modBus);
        ATTACHMENTS.register(modBus);
        ENTITIES.register(modBus);
        modBus.addListener(CheapTrickAddon::registerAttributes);
        container.registerConfig(ModConfig.Type.COMMON, CheapTrickConfig.SPEC, "cheaptrickaddon-common.toml");
        PerceptionBlockers.register(id("own_back"), CheapTrickBodies::isPassedBy);
        PowerEffectImmunity.register(CLINGING, 0, new CheapTrickGrip.Clinging());
        StandGrabFallbacks.register(CheapTrickGrip::onOwnBack);
        StandPowerTransitions.registerMutationVeto(id("single_carrier"), CheapTrickManager::vetoGrant);
        StandUniquenessApi.registerOutsideHolder(CHEAP_TRICK.getId(), server -> CheapTrickData.get(server).holder());
        modBus.addListener(CheapTrickNetwork::register);
        modBus.addListener(CheapTrickAddon::commonSetup);
    }

    private static void registerAttributes(EntityAttributeCreationEvent event) {
        event.put(BODY.get(), CheapTrickEntity.createAttributes().build());
    }

    private static void commonSetup(FMLCommonSetupEvent event) {
        CrazyDiamondRestoreExtensions.register(id("sent_home"), new CheapTrickRescue.Restoring());
        event.enqueueWork(() -> ModStands.PLAYER_CAN_GET_FROM_ARROW.add(CHEAP_TRICK));
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    public static void debug(String message, Object... arguments) {
        if (CheapTrickConfig.debug()) {
            LOGGER.info("[debug] " + message, arguments);
        }
    }
}
