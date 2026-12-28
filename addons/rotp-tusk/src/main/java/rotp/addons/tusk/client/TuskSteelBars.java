package rotp.addons.tusk.client;

import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.client.act1.NailHud;

/**
 * The Tusk bars in the new look, in the core bars' antique bronze (R775 direction C, 12-20; owner, 12-20: the 0.8.x
 * bars read as plastic there): the charge line over the nail bar and ACT4's cavalry bar with its hatched gold, in the
 * places and sizes of the 0.8.x bars, which the classic look keeps. The nail bar itself keeps its 0.8.x art in both
 * looks (owner, 12-20). One atlas of 192 x 19.
 */
public final class TuskSteelBars {
    public static final String TEXTURE = "textures/gui/v1/tusk_bars.png";
    public static final int TEXTURE_WIDTH = 192;
    public static final int TEXTURE_HEIGHT = 19;
    /** The lines: one row of colour in an ink outline, rounded at both ends, cut into ten cells. */
    public static final int V_CHARGE = 0;
    public static final int V_CHARGE_FULL = 3;
    public static final int V_SPIN = 6;
    /** The cavalry gold: three rows, as deep as the housing's groove, hatched on a diagonal; nothing under it. */
    public static final int V_SPIN_FILL = 11;
    /** The hatch's period; the infinite spin steps it a column every two ticks. */
    public static final int HATCH = 6;
    public static final int SPIN_FILL = 180;

    private TuskSteelBars() {}

    // loaded on the first draw: reading the layout above must not load TuskAddon's registries (the contracts do)
    private static final class Atlas {
        private static final ResourceLocation ID = TuskAddon.id(TEXTURE);
    }

    /** Columns of cavalry gold for the 0.8.x fill, inside the bar's ends. */
    public static int spinFill(int fill) {
        return Math.max(0, Math.min(SPIN_FILL, fill));
    }

    /** The line from its ink start at x over {@code columns}, closed by its ink end. */
    public static void charge(GuiGraphics gui, int x, int top, int columns, boolean full) {
        if (columns <= 0) {
            return;
        }
        blit(gui, x, top, 0, full ? V_CHARGE_FULL : V_CHARGE, full ? NailHud.WIDTH : columns + 1, 3);
        if (!full) {
            blit(gui, x + columns + 1, top, NailHud.WIDTH - 1, V_CHARGE, 1, 3);
        }
    }

    public static void spin(GuiGraphics gui, int x, int y, int fill, int phase) {
        blit(gui, x, y, 0, V_SPIN, NailHud.WIDTH, NailHud.HEIGHT);
        int end = spinFill(fill);
        if (end > 0) {
            blit(gui, x + 1, y + 1, 1 + Math.floorMod(phase, HATCH), V_SPIN_FILL, end, NailHud.HEIGHT - 2);
        }
    }

    // the grooves and the hatch's dark are translucent
    private static void blit(GuiGraphics gui, int x, int y, int u, int v, int width, int height) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        gui.blit(Atlas.ID, x, y, u, v, width, height, TEXTURE_WIDTH, TEXTURE_HEIGHT);
        RenderSystem.disableBlend();
    }
}
