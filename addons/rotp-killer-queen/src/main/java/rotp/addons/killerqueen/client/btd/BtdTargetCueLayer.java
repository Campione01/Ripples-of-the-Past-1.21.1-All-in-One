package rotp.addons.killerqueen.client.btd;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * The target's own screen in the 40 ticks before the blast (DESIGN-btd.md 4.3): the donor's eye mark swells as a
 * vignette over a faint violet edge. The donor's countdown overlay keeps drawing beside it. F1 hides it; its time runs on.
 */
@OnlyIn(Dist.CLIENT)
public final class BtdTargetCueLayer implements LayeredDraw.Layer {
    @Override
    public void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        if (Minecraft.getInstance().options.hideGui) {
            return;
        }
        float progress = BtdLook.targetCueProgress(deltaTracker.getGameTimeDeltaPartialTick(true));
        if (progress < 0.0F) {
            return;
        }
        int width = graphics.guiWidth();
        int height = graphics.guiHeight();
        float size = height * (0.3F + 1.9F * progress * progress);
        BtdScreen.fill(graphics, 0x2A0636, 0.22F * progress);
        BtdScreen.image(graphics, BtdScreen.EYE_MARK, width / 2.0F, height / 2.0F, size, size, 0.0F,
                1.0F, 0.55F, 0.85F, 0.25F + 0.55F * progress);
    }
}
