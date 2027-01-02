package rotp.addons.sugarmountain;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;
import net.neoforged.neoforge.common.NeoForge;
import rotp.core.api.RotpAddonApi;
import rotp.core.api.creature.HandAnswers;

@Mod(SugarMountainAddon.MOD_ID)
public final class SugarMountainAddon {
    public static final String MOD_ID = "rotp_sugarmountain";

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    public SugarMountainAddon(IEventBus bus, ModContainer container) {
        if (!RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_SAINT_CORPSE_HOLDERS_V1)) {
            throw new IllegalStateException(
                    "RotP Sugar Mountain requires the core's Saint's Corpse holders (saint_corpse_holders_v1).");
        }
        GreatTree.register(bus, container);
        bus.addListener((FMLConstructModEvent event) -> event.enqueueWork(() -> Guardian.register(bus)));
        SugarStand.register(bus);
        SunsetLedger.COMPONENTS.register(bus);
        SpringTrial.register(bus);
        bus.addListener(SpringPackets::register);
        bus.addListener(SugarMountainAddon::setup);
        NeoForge.EVENT_BUS.register(SpringTrial.class);
        NeoForge.EVENT_BUS.register(SunsetLedger.class);
        NeoForge.EVENT_BUS.register(Assimilation.class);
        NeoForge.EVENT_BUS.register(SpringPackets.class);
        NeoForge.EVENT_BUS.register(SpringViolations.class);
        NeoForge.EVENT_BUS.register(FairTrade.class);
        HandAnswers.register(id("fair_trade"), FairTrade::offersTo);
    }

    private static void setup(FMLCommonSetupEvent event) {
        if (ModList.get().isLoaded("rotp_mwp")) {
            event.enqueueWork(() -> SugarMobTactic.register());
        }
    }
}
