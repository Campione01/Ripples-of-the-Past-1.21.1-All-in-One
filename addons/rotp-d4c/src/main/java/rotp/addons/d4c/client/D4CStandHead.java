package rotp.addons.d4c.client;

import com.mojang.blaze3d.systems.RenderSystem;

import rotp.addons.d4c.D4CAddon;
import rotp.core.client.standskin.StandSkinsLoader;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

/** D4C's own head, its default skin's 16 x 16 icon, where a selector row stands for D4C or its parallel worlds. */
final class D4CStandHead {
    // 1.16 drew textures/power/d4c.png; the port keeps those bytes as the default skin's stand icon
    static final ResourceLocation ICON = StandSkinsLoader.remap(
            D4CAddon.id("textures/stand_icon.png"), D4CAddon.D4C.getId());

    private D4CStandHead() {}

    static void render(GuiGraphics graphics, int x, int y) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        graphics.blit(ICON, x, y, 0.0F, 0.0F, 16, 16, 16, 16);
        RenderSystem.disableBlend();
    }
}
