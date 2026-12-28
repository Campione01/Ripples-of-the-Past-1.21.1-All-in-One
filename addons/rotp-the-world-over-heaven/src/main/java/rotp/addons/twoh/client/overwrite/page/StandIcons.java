package rotp.addons.twoh.client.overwrite.page;

import java.util.HashMap;
import java.util.Map;

import javax.annotation.Nullable;

import com.mojang.blaze3d.systems.RenderSystem;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.overwrite.OwText;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.client.ui.utils.GuiIcon;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * A Stand's own head icon (owner, 2026-11-26: a row or card showing a Stand uses that Stand's head, never a placeholder):
 * the default skin's stand_icon, as the core's settings page shows a Stand (StandViews). The page's snapshot names a
 * Stand by its shown name only until the server sends its type; until then the type is found by that name in this
 * client's Stand registry, in the language now in use. Public: the diary draws the Whitesnake line's Stands with it.
 */
public final class StandIcons {
    static final ResourceLocation TWOH =
            ResourceLocation.fromNamespaceAndPath(TheWorldOverHeavenAddon.MOD_ID, "the_world_over_heaven");
    private static final Map<String, ResourceLocation> BY_NAME = new HashMap<>();
    private static String language = "";

    private StandIcons() {}

    @Nullable
    static ResourceLocation byName(@Nullable Component name) {
        if (name == null) {
            return null;
        }
        String lang = Minecraft.getInstance().options.languageCode;
        if (!lang.equals(language)) {
            BY_NAME.clear();
            for (Map.Entry<net.minecraft.resources.ResourceKey<StandType>, StandType> e
                    : JojoRegistries.DEFAULT_STANDS_REG.entrySet()) {
                BY_NAME.putIfAbsent(e.getValue().name.get().getString(), e.getKey().location());
            }
            language = lang;
        }
        return BY_NAME.get(name.getString());
    }

    /** The first Stand, by id, that a mod registers; null when it registers none (an owner's header then shows its group). */
    @Nullable
    static ResourceLocation firstOf(String namespace) {
        ResourceLocation first = null;
        for (ResourceLocation id : JojoRegistries.DEFAULT_STANDS_REG.keySet()) {
            if (id.getNamespace().equals(namespace) && (first == null || id.getPath().compareTo(first.getPath()) < 0)) {
                first = id;
            }
        }
        return first;
    }

    /** This client's Stand registry has the type. */
    public static boolean known(ResourceLocation stand) {
        return JojoRegistries.DEFAULT_STANDS_REG.get(stand) != null;
    }

    /** A Stand's name as this client's Stand registry gives it; its id in words when this client does not have it. */
    public static Component name(ResourceLocation stand) {
        StandType type = JojoRegistries.DEFAULT_STANDS_REG.get(stand);
        return type != null ? type.name.get() : Component.literal(OwText.words(stand.toString()));
    }

    @Nullable
    static GuiIcon icon(@Nullable ResourceLocation stand) {
        StandSkinsLoader skins = StandSkinsLoader.getInstance();
        if (stand == null || skins == null) {
            return null;
        }
        StandSkin skin = skins.getDefaultSkin(stand);
        return skin != null ? skin.getStandIcon() : null;
    }

    /** Draws the Stand's icon at {@code size}; false when this client has no icon for it. */
    public static boolean draw(GuiGraphics g, @Nullable ResourceLocation stand, int x, int y, int size) {
        return draw(g, stand, x, y, size, 0xFFFFFFFF);
    }

    /** As {@link #draw(GuiGraphics, ResourceLocation, int, int, int)}, tinted (a faded Stand not yet reached). */
    public static boolean draw(GuiGraphics g, @Nullable ResourceLocation stand, int x, int y, int size, int argb) {
        GuiIcon icon = icon(stand);
        if (icon == null) {
            return false;
        }
        RenderSystem.enableBlend();
        icon.render(g.pose(), x, y, size, size, argb);
        RenderSystem.disableBlend();
        return true;
    }
}
