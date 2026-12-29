package rotp.addons.milagroman;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;

@Mod(MilagromanAddon.MOD_ID)
public final class MilagromanAddon {
    public static final String MOD_ID = "milagroman";

    public MilagromanAddon(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.COMMON, MilagromanConfig.SPEC);
        Content.register(modBus);
        modBus.addListener(ShowPayload::register);
        CurseEvents.register();
        CurseHistory.register();
        MilagromanCommands.register();
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }
}
