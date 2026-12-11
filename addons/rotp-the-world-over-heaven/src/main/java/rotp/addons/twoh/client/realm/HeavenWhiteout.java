package rotp.addons.twoh.client.realm;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * The warm white over the whole screen (REALM-FX.md 4.1, 4.2, 4.6): rising from the bottom for a pulled player at the end of
 * the lead-in, then even, fading after the arrival and the return, and the endings' white.
 */
@OnlyIn(Dist.CLIENT)
final class HeavenWhiteout implements LayeredDraw.Layer {
    static final HeavenWhiteout INSTANCE = new HeavenWhiteout();
    private static final int WARM_WHITE = 0xFFF8EC;
    /** The soft edge above the rising white, as a share of the screen. */
    private static final float EDGE = 0.18F;

    private HeavenWhiteout() {}

    @Override
    public void render(GuiGraphics graphics, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        float partial = delta.getGameTimeDeltaPartialTick(false);
        Vec3 camera = mc.gameRenderer.getMainCamera().getPosition();
        float white = HeavenRealmState.frame(level, camera, partial).white();
        int w = graphics.guiWidth();
        int h = graphics.guiHeight();
        if (white > 0.0F) {
            graphics.fill(0, 0, w, h, argb(white));
        }
        float rise = HeavenRealmState.castRise(level, partial);
        if (rise > 0.0F) {
            // the front climbs from below the bottom edge to above the top, with a soft band of EDGE over it
            float front = h * (1.0F + EDGE) * (1.0F - rise);
            int solidTop = Math.max(0, Math.round(front));
            if (solidTop < h) graphics.fill(0, solidTop, w, h, argb(1.0F));
            int steps = 6;
            float band = h * EDGE;
            for (int i = 0; i < steps; i++) {
                int y0 = Math.round(front - band * (i + 1) / steps);
                int y1 = Math.round(front - band * i / steps);
                y0 = Math.max(0, Math.min(h, y0));
                y1 = Math.max(0, Math.min(h, y1));
                if (y1 > y0) graphics.fill(0, y0, w, y1, argb(1.0F - (i + 0.5F) / steps));
            }
        }
    }

    private static int argb(float alpha) {
        int a = Math.round(Math.max(0.0F, Math.min(1.0F, alpha)) * 255.0F);
        return a << 24 | WARM_WHITE;
    }
}
