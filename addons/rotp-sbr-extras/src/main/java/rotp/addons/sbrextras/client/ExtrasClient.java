package rotp.addons.sbrextras.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.recipebook.RecipeUpdateListener;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.crafting.RecipeManager;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RecipesUpdatedEvent;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.addons.sbrextras.FeatureState;
import rotp.addons.sbrextras.network.FeatureSync;

@EventBusSubscriber(modid = ExtrasAddon.MOD_ID, value = Dist.CLIENT)
public final class ExtrasClient {
    private ExtrasClient() {}

    public static FeatureState current() {
        var connection = Minecraft.getInstance().getConnection();
        return connection == null ? null : FeatureSync.current(connection.getConnection().channel());
    }

    @SubscribeEvent
    public static void onReceived(FeatureSync.Received event) {
        Minecraft mc = Minecraft.getInstance();
        var connection = mc.getConnection();
        if (connection == null || connection.getConnection().channel() != event.channel || mc.player == null) {
            return;
        }
        if (event.previous == null || event.previous.configured().enabled().equals(event.state.configured().enabled())) {
            return;
        }
        // A fresh provider invalidates the tab cache. Vanilla refreshes the open
        // tab and its search index on its next pass with the level provider.
        CreativeModeTabs.tryRebuildTabContents(connection.enabledFeatures(),
                mc.player.canUseGameMasterBlocks() && mc.options.operatorItemsTab().get(),
                new RegistryAccess.ImmutableRegistryAccess(connection.registryAccess().registries()));
        rebuildBook(connection.getRecipeManager(), event.state);
    }

    @SubscribeEvent
    public static void onRecipes(RecipesUpdatedEvent event) {
        FeatureState state = current();
        if (state != null) {
            rebuildBook(event.getRecipeManager(), state);
        }
    }

    private static void rebuildBook(RecipeManager recipes, FeatureState state) {
        Minecraft mc = Minecraft.getInstance();
        var connection = mc.getConnection();
        var book = mc.player.getRecipeBook();
        // Keep learned IDs and the complete recipe manager intact for re-enabling.
        book.setupCollections(recipes.getOrderedRecipes().stream()
                .filter(recipe -> ExtrasAddon.showRecipe(state, recipe.id())).toList(), connection.registryAccess());
        book.getCollections().forEach(collection -> collection.updateKnownRecipes(book));
        connection.searchTrees().updateRecipes(book, connection.registryAccess());
        if (mc.screen instanceof RecipeUpdateListener listener) {
            listener.recipesUpdated();
        }
    }
}
