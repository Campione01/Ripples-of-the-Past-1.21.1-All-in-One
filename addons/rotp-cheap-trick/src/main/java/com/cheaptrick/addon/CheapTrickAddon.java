package com.cheaptrick.addon;

import com.cheaptrick.addon.config.CheapTrickConfig;
import com.cheaptrick.addon.logic.CheapTrickManager;
import com.cheaptrick.addon.net.CheapTrickNetwork;
import com.cheaptrick.addon.stand.CheapTrickStandType;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.slf4j.Logger;
import rotp.core.api.RotpAddonApi;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoRegistries;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.standpower.type.StandType;

@Mod(CheapTrickAddon.MOD_ID)
public final class CheapTrickAddon {
    public static final String MOD_ID = "cheaptrickaddon";
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final DeferredRegister<StandType> STANDS =
            DeferredRegister.create(JojoRegistries.DEFAULT_STANDS_REG, MOD_ID);
    public static final DeferredHolder<StandType, CheapTrickStandType> CHEAP_TRICK =
            STANDS.register("cheap_trick", CheapTrickStandType::new);

    public CheapTrickAddon(IEventBus modBus, ModContainer container) {
        if (!RotpAddonApi.supportsAbi(1)
                || !RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_STAND_RANDOM_WEIGHTS_V1)) {
            throw new IllegalStateException("Cheap Trick requires ROTP addon ABI 1 with weighted Stand Arrow selection.");
        }
        STANDS.register(modBus);
        container.registerConfig(ModConfig.Type.COMMON, CheapTrickConfig.SPEC, "cheaptrickaddon-common.toml");
        StandPowerTransitions.registerMutationVeto(id("single_carrier"), CheapTrickManager::vetoGrant);
        modBus.addListener(CheapTrickNetwork::register);
        modBus.addListener(CheapTrickAddon::commonSetup);
    }

    private static void commonSetup(FMLCommonSetupEvent event) {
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
