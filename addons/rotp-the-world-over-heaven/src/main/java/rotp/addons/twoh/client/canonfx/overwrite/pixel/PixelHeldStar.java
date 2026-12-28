package rotp.addons.twoh.client.canonfx.overwrite.pixel;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.real.RealFx;
import rotp.addons.twoh.client.overwrite.fx.HeldItemStar;

/**
 * What {@link PixelItems} paints on a written item, on the one in the viewer's own hand: over the finished picture and under
 * the whole HUD, for the hands are drawn after the world. Its cells are those of {@link PixelOwnView}. So few cells, for so
 * short a time, that they are painted here and not by the worker. Render thread only.
 */
@OnlyIn(Dist.CLIENT)
public final class PixelHeldStar implements LayeredDraw.Layer {
    public static final PixelHeldStar INSTANCE = new PixelHeldStar();
    private static final int TICKS = 2;

    private record Frame(int number, PixelPicture picture) {}

    private final PixelPainter painter = new PixelPainter();
    /** By a star's number, while it is seen. */
    private final Map<Long, Frame> frames = new HashMap<>();

    private PixelHeldStar() {}

    @Override
    public void render(GuiGraphics graphics, DeltaTracker time) {
        if (!HeldItemStar.any() || RealFx.enabled() || PixelFx.failed()) {
            frames.clear();
            return;
        }
        try {
            render(graphics, HeldItemStar.stars(time.getGameTimeDeltaPartialTick(false)));
        } catch (RuntimeException | LinkageError e) {
            PixelFx.fail(e);
        }
    }

    private void render(GuiGraphics graphics, List<HeldItemStar.Star> stars) {
        Set<Long> seen = new HashSet<>();
        for (HeldItemStar.Star star : stars) {
            seen.add(star.seed());
            int number = (int) star.age() / TICKS;
            Frame frame = frames.get(star.seed());
            if (frame == null || frame.number() != number) {
                PixelPicture picture = frame == null ? PixelItems.picture() : frame.picture();
                PixelItems.paint(painter, picture, number * TICKS + PixelItems.BEGINS_AT, star.seed());
                frame = new Frame(number, picture);
                frames.put(star.seed(), frame);
            }
            draw(graphics, frame.picture(), star);
        }
        frames.keySet().retainAll(seen);
    }

    private static void draw(GuiGraphics graphics, PixelPicture picture, HeldItemStar.Star star) {
        double scale = Minecraft.getInstance().getWindow().getGuiScale();
        double halfHigh = 0.5 * Minecraft.getInstance().getWindow().getHeight();
        double halfWide = 0.5 * Minecraft.getInstance().getWindow().getWidth();
        // whole pixels of the window: a cell's edge would tremble otherwise
        int cell = Math.max((int) Math.round(halfHigh / PixelOwnView.CELLS_OF_HALF), 1);
        graphics.pose().pushPose();
        graphics.pose().scale((float) (1.0 / scale), (float) (1.0 / scale), 1.0F);
        graphics.pose().translate(Math.round(halfWide * (1.0 + star.x())), Math.round(halfHigh * (1.0 - star.y())), 0.0);
        for (int y = 0; y < picture.height; y++) {
            for (int x = 0; x < picture.width; x++) {
                int colour = picture.colours[y * picture.width + x];
                if (colour != PixelPicture.EMPTY) {
                    int left = (x - picture.left) * cell;
                    int top = (picture.below - y - 1) * cell;
                    graphics.fill(left, top, left + cell, top + cell, PixelHues.argb(colour));
                }
            }
        }
        graphics.pose().popPose();
    }
}
