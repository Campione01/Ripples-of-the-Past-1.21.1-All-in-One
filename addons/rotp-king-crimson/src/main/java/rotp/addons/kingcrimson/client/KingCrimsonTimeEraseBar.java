package rotp.addons.kingcrimson.client;

import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.client.ui.hud_layout.HudBox;
import rotp.core.client.ui.hud_layout.HudFrame;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_layout.Placement;

import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.state.KingCrimsonTemporalState;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

/**
 * The eraser's own Time Erase: the seconds left over a red bar in the experience bar's place, drawn as the Time Stop
 * countdown add-on draws its bar (vanilla's experience bar art, tinted). It holds the core HUD layout's XP slot; the
 * core hides vanilla's bar and level while it does. Design reference: Roundabout's (Hydraheads) Time Erase bar.
 */
public final class KingCrimsonTimeEraseBar implements LayeredDraw.Layer {
    public static final String ID = "rotp_kingcrimson:time_erase_bar";
    private static final ResourceLocation BACKGROUND =
            ResourceLocation.withDefaultNamespace("hud/experience_bar_background");
    private static final ResourceLocation PROGRESS =
            ResourceLocation.withDefaultNamespace("hud/experience_bar_progress");
    private static final int BAR_WIDTH = 182;
    private static final int BAR_HEIGHT = 5;
    // Factors on the green art; they pass 1 on purpose: the shader multiplies and the colour written to the screen is
    // capped at full, while the art multiplied by at most 1 can only turn a dull brown. The art's main green (#719A50)
    // becomes #CB221C in the body.
    static final float TIP_RED = 2.0F;
    static final float TIP_GREEN = 0.6F;
    static final float TIP_BLUE = 0.9F;
    static final float BODY_RED = 1.8F;
    static final float BODY_GREEN = 0.22F;
    static final float BODY_BLUE = 0.35F;
    static final int NUMBER_RGB = 0xF6CAFF;
    private static final int OUTLINE_ARGB = 0xFF000000;

    private static final KingCrimsonTimeEraseBarClock CLOCK = new KingCrimsonTimeEraseBarClock();

    // A time stop can outlast the last deadline sent to the client while the HUD is hidden.
    static void tick() {
        read(Minecraft.getInstance());
    }

    static void clear() {
        CLOCK.reset();
    }

    @Override
    public void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!drawable(minecraft)) {
            return;
        }
        KingCrimsonTimeEraseBarClock.Reading reading = read(minecraft);
        if (reading == null) {
            return;
        }
        try (Placement p = HudLayout.place(graphics, ID,
                box(graphics.guiWidth(), graphics.guiHeight(), minecraft.font.lineHeight))) {
            if (p.shown()) {
                draw(graphics, minecraft.font, reading.filledWidth(BAR_WIDTH), reading.seconds());
            }
        }
    }

    @Nullable
    private static KingCrimsonTimeEraseBarClock.Reading read(Minecraft minecraft) {
        if (!hasState(minecraft)) {
            clear();
            return null;
        }
        KingCrimsonTemporalState state = KingCrimsonAddon.temporalState(minecraft.player);
        long gameTime = minecraft.level.getGameTime();
        return CLOCK.read(
                state.isErasing(gameTime),
                state.isErasePaused(),
                new SessionKey(minecraft.level.dimension(), minecraft.player.getUUID(), state.erasePresentationId()),
                state.expiresAt(),
                gameTime);
    }

    /** The bar, and the number's line above it with its one-pixel outline. */
    public static HudBox box(int guiWidth, int guiHeight, int lineHeight) {
        int x = (guiWidth - BAR_WIDTH) / 2;
        return HudBox.ofEdges(x, guiHeight - 26 - lineHeight - 1, x + BAR_WIDTH, guiHeight - 29 + BAR_HEIGHT);
    }

    public static HudBox box(HudFrame frame) {
        return box(frame.width(), frame.height(), frame.lineHeight());
    }

    /** Three seconds left of five. */
    public static void preview(GuiGraphics graphics) {
        draw(graphics, Minecraft.getInstance().font, (int) (BAR_WIDTH * 0.6F), 3);
    }

    static boolean shown() {
        Minecraft minecraft = Minecraft.getInstance();
        return drawable(minecraft)
                && KingCrimsonAddon.temporalState(minecraft.player).isErasing(minecraft.level.getGameTime());
    }

    private static boolean drawable(Minecraft minecraft) {
        return !minecraft.options.hideGui && hasState(minecraft);
    }

    private static boolean hasState(Minecraft minecraft) {
        return minecraft.player != null
                && minecraft.level != null
                && minecraft.player.hasData(KingCrimsonAddon.TEMPORAL_STATE);
    }

    private static void draw(GuiGraphics graphics, Font font, int filledWidth, int seconds) {
        int x = (graphics.guiWidth() - BAR_WIDTH) / 2;
        int y = graphics.guiHeight() - 29;
        graphics.blitSprite(BACKGROUND, x, y, BAR_WIDTH, BAR_HEIGHT);
        try {
            // The tip colour under the whole filled part, the body over all of it but its last four pixels.
            graphics.setColor(TIP_RED, TIP_GREEN, TIP_BLUE, 1.0F);
            slice(graphics, x, y, 0, filledWidth);
            graphics.setColor(BODY_RED, BODY_GREEN, BODY_BLUE, 1.0F);
            slice(graphics, x, y, 0, filledWidth - 4);
        } finally {
            graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        }
        String text = Integer.toString(seconds);
        int textX = graphics.guiWidth() / 2 - font.width(text) / 2;
        int textY = graphics.guiHeight() - 26 - font.lineHeight;
        graphics.drawString(font, text, textX - 1, textY, OUTLINE_ARGB, false);
        graphics.drawString(font, text, textX + 1, textY, OUTLINE_ARGB, false);
        graphics.drawString(font, text, textX, textY - 1, OUTLINE_ARGB, false);
        graphics.drawString(font, text, textX, textY + 1, OUTLINE_ARGB, false);
        graphics.drawString(font, text, textX, textY, 0xFF000000 | NUMBER_RGB, false);
    }

    private static void slice(GuiGraphics graphics, int x, int y, int sourceX, int width) {
        if (width > 0) {
            graphics.blitSprite(PROGRESS, BAR_WIDTH, BAR_HEIGHT, sourceX, 0, x + sourceX, y, width, BAR_HEIGHT);
        }
    }

    private record SessionKey(ResourceKey<Level> dimension, UUID playerId, long presentationId) {}
}
