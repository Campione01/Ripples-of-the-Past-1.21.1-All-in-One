package rotp.addons.kingcrimson.client.epitaph;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;
import net.minecraft.util.FastColor;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipView;

/** A light crimson over the whole view while a clip of Epitaph plays, the clip's overlay under it too. */
@OnlyIn(Dist.CLIENT)
public final class EpitaphClipFilter implements LayeredDraw.Layer {
    @Override
    public void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        if (Minecraft.getInstance().options.hideGui) {
            return;
        }
        float alpha = EpitaphClipClient.filterAlpha(deltaTracker.getGameTimeDeltaPartialTick(false));
        if (alpha <= 0.0F) {
            return;
        }
        int rgb = EpitaphClipView.FILTER_RGB;
        graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(),
                FastColor.ARGB32.color(Math.round(alpha * 255.0F), rgb >> 16 & 0xFF, rgb >> 8 & 0xFF, rgb & 0xFF));
    }
}
