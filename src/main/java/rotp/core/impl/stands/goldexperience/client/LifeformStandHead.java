package rotp.core.impl.stands.goldexperience.client;

import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.client.ui.hamonkit.ModGroups;
import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.standpower.type.StandType;
import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** A Stand by its own head (its default skin's icon) and its name, where a gene or a gene copy shows the Stand it has. */
public final class LifeformStandHead {
    /** A head in a line of text: half the 16-texel icon, so whole texels at every even GUI scale. */
    public static final int LINE_SIZE = 8;
    /** From a head in a line of text to the Stand's name after it. */
    public static final int LINE_NAME_X = LINE_SIZE + 2;

    private LifeformStandHead() {}

    public static void render(GuiGraphics graphics, ResourceLocation standId, int x, int y, int size) {
        StandSkinsLoader skins = StandSkinsLoader.getInstance();
        StandSkin skin = skins != null ? skins.getDefaultSkin(standId) : null;
        if (skin != null && skin.getStandIcon() != null) {
            RenderSystem.enableBlend();
            skin.getStandIcon().render(graphics.pose(), x, y, size, size, BlitFloat.NO_TINT);
        }
    }

    public static Component name(ResourceLocation standId) {
        StandType type = JojoRegistries.DEFAULT_STANDS_REG.get(standId);
        return type != null ? type.name.get() : fallbackName(standId);
    }

    /** A Stand this game no longer has (its add-on gone): its id's words in title case, never the raw id. */
    public static Component fallbackName(ResourceLocation standId) {
        return Component.literal(ModGroups.title(standId.getPath()));
    }
}
