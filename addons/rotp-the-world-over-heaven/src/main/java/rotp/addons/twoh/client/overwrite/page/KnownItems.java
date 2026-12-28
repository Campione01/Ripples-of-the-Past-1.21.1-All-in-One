package rotp.addons.twoh.client.overwrite.page;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;

import com.mojang.logging.LogUtils;

import org.slf4j.Logger;

import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * The items a player knows to be there: those the game shows plain in its creative tabs, in the order of the tabs. What is
 * shown only with something in it, as a potion, is not one of them. Client thread.
 */
final class KnownItems {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** The tabs that were filled here. The game itself fills them only for a creative player, and anew whenever it wants to. */
    private static final Set<CreativeModeTab> FILLED = new HashSet<>();

    private KnownItems() {}

    /** A new set each time. */
    static Set<Item> in(Level level) {
        Set<Item> out = new LinkedHashSet<>();
        for (CreativeModeTab tab : CreativeModeTabs.allTabs()) {
            if (tab.getType() != CreativeModeTab.Type.CATEGORY) {
                continue;
            }
            if (tab.getDisplayItems().isEmpty() && FILLED.add(tab)) {
                fill(tab, level);
            }
            for (ItemStack shown : tab.getDisplayItems()) {
                if (!shown.isEmpty() && shown.isComponentsPatchEmpty()) {
                    out.add(shown.getItem());
                }
            }
        }
        return out;
    }

    private static void fill(CreativeModeTab tab, Level level) {
        try {
            tab.buildContents(new CreativeModeTab.ItemDisplayParameters(level.enabledFeatures(), false, level.registryAccess()));
        }
        catch (RuntimeException | LinkageError e) {
            // another mod's own tab: the rest of the list does not depend on it
            LOGGER.warn("The creative tab {} could not be filled, its items are not listed", tab.getDisplayName().getString(), e);
        }
    }
}
