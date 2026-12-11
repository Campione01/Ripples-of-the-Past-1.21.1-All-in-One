package rotp.addons.madeinheaven.client.cinematic;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * Over everything, the hand included, with or without shaders: the Big Bang's white-out, whole at the cut, which also
 * hides the survivors' arrival and the chunks that come in around it; and the light that engulfs everything at the end
 * as a warm white veil where its post effect (UniverseLightPostEffect) cannot run.
 */
@OnlyIn(Dist.CLIENT)
final class CinematicOverlay implements LayeredDraw.Layer {
    static final CinematicOverlay INSTANCE = new CinematicOverlay();
    private static final int VEIL = 0xFFF4E6;
    private static final int WHITE = 0xFFFFFF;

    private CinematicOverlay() {}

    @Override
    public void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        float[] overlay = UniverseCinematicClient.overlay(deltaTracker.getGameTimeDeltaPartialTick(false));
        if (overlay == null) {
            return;
        }
        int width = graphics.guiWidth();
        int height = graphics.guiHeight();
        // the post effect lights the world and drains its colours; only where it cannot run does the veil stand in
        if (overlay[0] > 0.0F && !UniverseLightPostEffect.draws()) {
            graphics.fill(0, 0, width, height, alpha(overlay[0]) << 24 | VEIL);
        }
        if (overlay[1] > 0.0F) {
            graphics.fill(0, 0, width, height, alpha(overlay[1]) << 24 | WHITE);
        }
    }

    private static int alpha(float share) {
        return Math.round(Math.max(0.0F, Math.min(1.0F, share)) * 255.0F);
    }
}
