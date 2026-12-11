package rotp.addons.maidinheaven;

import rotp.addons.maidinheaven.compat.mwp.MihMwpCompat;
import rotp.addons.maidinheaven.compat.tlm.MihMenuTypes;
import rotp.addons.maidinheaven.compat.tlm.TlmCompat;
import rotp.addons.maidinheaven.config.MihClientConfig;
import rotp.addons.maidinheaven.config.MihConfig;
import rotp.addons.maidinheaven.network.MihNetwork;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;

/** RotP Maid in Heaven: a guarded Touhou Little Maid job for a maid whose Stand is Whitesnake. */
@Mod(MaidInHeavenAddon.MOD_ID)
public final class MaidInHeavenAddon {
    public static final String MOD_ID = "rotp_maid_in_heaven";
    public static final String TLM_ID = "touhou_little_maid";
    public static final String WHITESNAKE_ID = "rotp_whitesnake";
    public static final String MWP_ID = "rotp_mwp";

    public MaidInHeavenAddon(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, MihConfig.SPEC);
        container.registerConfig(ModConfig.Type.CLIENT, MihClientConfig.SPEC);
        MihSounds.SOUNDS.register(modBus);
        MihMenuTypes.register(modBus);
        modBus.addListener(MihNetwork::register);
        if (isActive()) {
            TlmCompat.init();
            if (isMwpLoaded()) {
                // Revision 3 in Stand-bearing Creatures' mob Stand roll; without mwp the compat class is never loaded
                MihMwpCompat.register();
                MihMwpCompat.registerSupportInventory();
            }
        }
    }

    /** Touhou Little Maid and Whitesnake are both loaded. */
    public static boolean isActive() {
        ModList mods = ModList.get();
        return mods != null && mods.isLoaded(TLM_ID) && mods.isLoaded(WHITESNAKE_ID);
    }

    public static boolean isMwpLoaded() {
        ModList mods = ModList.get();
        return mods != null && mods.isLoaded(MWP_ID);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }
}
