package rotp.addons.sbrextras;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import rotp.addons.sbrextras.ExtrasConfig.Feature;
import rotp.addons.sbrextras.bear.BearFeature;
import rotp.addons.sbrextras.camp.CampFeature;
import rotp.addons.sbrextras.cigarettes.CigarettesFeature;
import rotp.addons.sbrextras.explosives.ExplosivesFeature;
import rotp.addons.sbrextras.guns.GunsFeature;
import rotp.addons.sbrextras.mount.MountFeature;
import rotp.addons.sbrextras.network.FeatureSync;
import rotp.addons.sbrextras.overwrite.ExtrasProvider;
import rotp.addons.sbrextras.plate.PlateFeature;
import rotp.addons.sbrextras.wardrobe.WardrobeFeature;

@Mod(ExtrasAddon.MOD_ID)
public final class ExtrasAddon {
    public static final String MOD_ID = "rotp_sbr_extras";
    private static final Map<ResourceLocation, Feature> NEW_RECIPES = new HashMap<>();

    public ExtrasAddon(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.COMMON, ExtrasDefaults.SPEC);
        modBus.addListener(ExtrasDefaults::changed);
        modBus.addListener(ExtrasProvider::setup);
        modBus.addListener(FeatureSync::register);
        NeoForge.EVENT_BUS.addListener(FeatureState::openWorld);
        NeoForge.EVENT_BUS.addListener(FeatureState::closeWorld);
        NeoForge.EVENT_BUS.addListener(FeatureSync::onDatapackSync);

        // Always register content so saved stacks and entities can still load.
        CampFeature.register(modBus);
        GunsFeature.register(modBus);
        ExplosivesFeature.register(modBus);
        CigarettesFeature.register(modBus);
        BearFeature.register(modBus);
        MountFeature.register(modBus);
        PlateFeature.register(modBus);
        WardrobeFeature.register(modBus);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    /** Only recipes that produce new feature content belong here. */
    public static void newRecipes(Feature feature, String... paths) {
        for (String path : paths) {
            NEW_RECIPES.put(id(path), feature);
        }
    }

    public static boolean showRecipe(FeatureState state, ResourceLocation id) {
        Feature feature = NEW_RECIPES.get(id);
        return feature == null || state.allowsNew(feature);
    }
}
