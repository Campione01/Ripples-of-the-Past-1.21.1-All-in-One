package rotp.addons.kingcrimson.client.epitaph;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.kingcrimson.KingCrimsonAddon;

/** Under the crosshair, from the clip on: Epitaph's icon and the seconds until what it showed happens; gone at 0. */
@OnlyIn(Dist.CLIENT)
public final class EpitaphClipCountdown implements LayeredDraw.Layer {
    private static final int CRIMSON = 0xFFDC143C;
    private static final int BELOW_CROSSHAIR = 14;
    private static final int ICON_SIZE = 12;
    private static final int GAP = 3;
    /** The ability's own icon, from the active skin of King Crimson; without it the seconds stand alone. */
    private static final ResourceLocation ICON = KingCrimsonAddon.id("textures/ability/kingcrimson_epitaph.png");

    @Override
    public void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.options.hideGui || minecraft.player == null) {
            return;
        }
        String seconds = EpitaphClipClient.countdown(deltaTracker.getGameTimeDeltaPartialTick(false));
        if (seconds == null) {
            return;
        }
        Component text = Component.translatable("rotp_kingcrimson.hud.epitaph_countdown", seconds);
        boolean icon = minecraft.getResourceManager().getResource(ICON).isPresent();
        int width = minecraft.font.width(text) + (icon ? ICON_SIZE + GAP : 0);
        int left = graphics.guiWidth() / 2 - width / 2;
        int top = graphics.guiHeight() / 2 + BELOW_CROSSHAIR;
        if (icon) {
            graphics.blit(ICON, left, top - 2, 0.0F, 0.0F, ICON_SIZE, ICON_SIZE, ICON_SIZE, ICON_SIZE);
            left += ICON_SIZE + GAP;
        }
        graphics.drawString(minecraft.font, text, left, top, CRIMSON);
    }
}
