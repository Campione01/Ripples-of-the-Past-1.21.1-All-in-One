package rotp.core.impl.stands.goldexperience.client;

import rotp.core.config.client.screen.PaperKit;
import rotp.core.core.JojoMod;
import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

/**
 * The 1.16 Choose Lifeform tile frames (the skill hotbar's dark olive slot in a grey or teal rim, a white ring for the
 * chosen one, a gold ring for the cursor) at any size, and what 1.16 drew on them: the favourite's star and an item-like
 * count. Used wherever a creature's portrait sits on paper.
 */
public final class LifeformFrame {
    public static final ResourceLocation FRAME = JojoMod.resLoc("jojo_ripples/lifeform/frame");
    public static final ResourceLocation FRAME_NEW = JojoMod.resLoc("jojo_ripples/lifeform/frame_new");
    public static final ResourceLocation CURSOR = JojoMod.resLoc("jojo_ripples/lifeform/frame_cursor");
    public static final ResourceLocation CHOSEN = JojoMod.resLoc("jojo_ripples/lifeform/frame_chosen");
    public static final ResourceLocation FAVORITE = JojoMod.resLoc("jojo_ripples/lifeform/favorite");
    public static final ResourceLocation CLEAR = JojoMod.resLoc("jojo_ripples/lifeform/clear");
    public static final ResourceLocation CLEAR_HIGHLIGHTED = JojoMod.resLoc("jojo_ripples/lifeform/clear_highlighted");
    public static final ResourceLocation VIEW_GRID = JojoMod.resLoc("jojo_ripples/lifeform/view_grid");
    public static final ResourceLocation VIEW_LIST = JojoMod.resLoc("jojo_ripples/lifeform/view_list");
    /** The rim: inside it lies the well. */
    public static final int RIM = 3;
    public static final int FAVORITE_SIZE = 9;
    /** How much of what lies under it the well hides (its texture's alpha, 0xBA). */
    public static final float WELL_OPACITY = 0xBA / 255.0F;
    /** How much of a faded portrait still shows. */
    public static final float FADED_SHOWS = 0.35F;
    // a portrait is drawn in front of the page (LifeformPortrait); what goes over it must be further in front
    public static final int OVER_PORTRAIT = 300;
    /** The plane a screen's tooltip is drawn on (GuiGraphics.renderTooltipInternal). */
    public static final int TOOLTIP_Z = 400;
    /**
     * The count, the lock, the favourite's star and a humanoid's words: over the faded portrait, and behind a tooltip, which
     * would not cover a shadowed string's letters on its own plane (they sit a little in front of it).
     */
    public static final int OVERLAY_Z = 350;

    private LifeformFrame() {}

    /** The frame: grey, or teal for a creature seen for the first time. */
    public static void frame(GuiGraphics graphics, int x, int y, int width, int height, boolean isNew) {
        RenderSystem.enableBlend();
        graphics.blitSprite(isNew ? FRAME_NEW : FRAME, x, y, width, height);
    }

    /** The rings over a frame, as 1.16: the chosen one's white, and the cursor's gold over it. */
    public static void rings(GuiGraphics graphics, int x, int y, int width, int height, boolean chosen, boolean cursor) {
        RenderSystem.enableBlend();
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, OVER_PORTRAIT);
        if (chosen) {
            graphics.blitSprite(CHOSEN, x, y, width, height);
        }
        if (cursor) {
            graphics.blitSprite(CURSOR, x, y, width, height);
        }
        graphics.pose().popPose();
    }

    /**
     * The well's alpha that, laid over a portrait, lets {@code shows} (0..1) of it through: a faded portrait sinks into
     * the slot in the slot's own texture instead of under a flat wash.
     */
    public static float wellAlpha(float shows) {
        return Math.max(0.0F, Math.min(1.0F, (1.0F - shows) / WELL_OPACITY));
    }

    /** Fades the portrait in {@code fromX..toX, fromY..toY} into the frame at x, y (drawn already) to {@link #FADED_SHOWS}. */
    public static void fade(GuiGraphics graphics, int x, int y, int width, int height, boolean isNew,
            int fromX, int fromY, int toX, int toY) {
        RenderSystem.enableBlend();
        graphics.enableScissor(Math.max(x + RIM, fromX), Math.max(y + RIM, fromY),
                Math.min(x + width - RIM, toX), Math.min(y + height - RIM, toY));
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, OVER_PORTRAIT);
        graphics.setColor(1.0F, 1.0F, 1.0F, wellAlpha(FADED_SHOWS));
        graphics.blitSprite(isNew ? FRAME_NEW : FRAME, x, y, width, height);
        graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        graphics.pose().popPose();
        graphics.disableScissor();
    }

    /** The favourite's star where 1.16 put it: over the frame's top right corner. */
    public static void favorite(GuiGraphics graphics, int x, int y, int width) {
        RenderSystem.enableBlend();
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, OVERLAY_Z);
        graphics.blitSprite(FAVORITE, x + width - 5, y - 3, FAVORITE_SIZE, FAVORITE_SIZE);
        graphics.pose().popPose();
    }

    /** A number as Minecraft writes an item stack's count: shadowed, in the well's bottom right corner. */
    public static void count(GuiGraphics graphics, Font font, String text, int x, int y, int width, int height, int color) {
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, OVERLAY_Z);
        graphics.drawString(font, text, countX(x, width, font.width(text)), countY(y, height), color, true);
        graphics.pose().popPose();
    }

    /** The count's left edge: its shadow ends on the rim's inner edge. */
    public static int countX(int x, int width, int textWidth) {
        return x + width - RIM - textWidth;
    }

    /** The count's top: a line of the default font (7 pixels and the shadow) ending on the rim's inner edge. */
    public static int countY(int y, int height) {
        return y + height - RIM - 8;
    }

    /** The lock of a creature too large for the user, in the well's bottom left corner. */
    public static void lock(GuiGraphics graphics, int x, int y, int height, int color) {
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, OVERLAY_Z);
        PaperKit.glyph(graphics, PaperKit.Glyph.LOCK, x + RIM, y + height - RIM - 9, color);
        graphics.pose().popPose();
    }
}
