package rotp.addons.twoh.client.canonfx.bend;

import static org.lwjgl.opengl.GL33C.*;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.real.RealFxGl;

/**
 * A body taken out of the picture as it was seen, the light and the colours of whatever drew it in it (BendField.layer): it can
 * be drawn over a picture without it. The caller keeps the drawing state. No Minecraft class is used. Client, render thread.
 */
@OnlyIn(Dist.CLIENT)
public final class BodyLayer {
    /** The textures grow by this much at a time, so that a body that moves does not have them made anew in every frame. */
    private static final int GROWS_PIXELS = 64;
    /** The core leaves so much room round a body whose effect reaches no farther than its outline. */
    private static final float ROOM_PIXELS = 3.0F;
    /**
     * Of 8 bytes each. A body is kept as sharp as the screen up to a square of 1536 pixels, a standing player up to some 2170
     * high; what is larger is read coarser. By their number and not by the longer side, which would cost a tall thin body its
     * sharpness for no memory saved.
     */
    private static final int MOST_PIXELS = 1536 * 1536;

    private int width;
    private int height;
    private int colour;
    private int lies;
    private int target;
    private boolean taken;
    /** The middle of the body, and a block there, in the layer's pixels. */
    private float middleX;
    private float middleY;
    private float blockPixels;
    /** Of the screen, to one of the layer's, each way; 1 for all but the largest. */
    private float screenPixels;
    /** The layer's pixels in use, from its lower left corner. */
    private int usedWide;
    private int usedHigh;
    /** How far the body goes to each side of its middle, in blocks. */
    private float wide;
    private float high;

    void prepare(BendField.Body body) {
        float partWide = body.right() - body.left();
        float partHigh = body.top() - body.bottom();
        screenPixels = Math.max((float) Math.sqrt(partWide * partHigh / MOST_PIXELS), 1.0F);
        usedWide = Math.max((int) Math.ceil(partWide / screenPixels), 1);
        usedHigh = Math.max((int) Math.ceil(partHigh / screenPixels), 1);
        if (usedWide > width || usedHigh > height) {
            // never smaller the other way: a wide body and a tall one in one frame would each have them made anew
            int wider = Math.max(grown(usedWide), width);
            int higher = Math.max(grown(usedHigh), height);
            release();
            width = wider;
            height = higher;
            colour = RealFxGl.texture2d(GL_RGBA8, GL_RGBA, GL_UNSIGNED_BYTE, width, height, true, 1);
            // half floats: to a two-thousandth of the distance, finer than BendField.HIDES_PER_BLOCK
            lies = RealFxGl.texture2d(GL_RG16F, GL_RG, GL_FLOAT, width, height, false, 1);
            target = RealFxGl.framebuffer(colour, lies);
        }
        // beside this body lies what an earlier one left, or nothing in particular
        glBindFramebuffer(GL_FRAMEBUFFER, target);
        glClearBufferfv(GL_COLOR, 0, new float[4]);
        glClearBufferfv(GL_COLOR, 1, new float[4]);
        float fromLeft = body.originX() - body.left();
        float fromBottom = body.originY() - body.bottom();
        wide = Math.max(Math.max(fromLeft, partWide - fromLeft) - ROOM_PIXELS, 1.0F) / body.blockPixels();
        high = Math.max(Math.max(fromBottom, partHigh - fromBottom) - ROOM_PIXELS, 1.0F) / body.blockPixels();
        middleX = fromLeft / screenPixels;
        middleY = fromBottom / screenPixels;
        blockPixels = body.blockPixels() / screenPixels;
        taken = true;
    }

    float screenPixels() {
        return screenPixels;
    }

    int usedWide() {
        return usedWide;
    }

    int usedHigh() {
        return usedHigh;
    }

    private static int grown(int pixels) {
        return (pixels + GROWS_PIXELS - 1) / GROWS_PIXELS * GROWS_PIXELS;
    }

    int target() {
        return target;
    }

    public int colour() {
        return colour;
    }

    public int lies() {
        return lies;
    }

    boolean isTaken() {
        return taken;
    }

    public float middleX() {
        return middleX;
    }

    public float middleY() {
        return middleY;
    }

    public float blockPixels() {
        return blockPixels;
    }

    public float wide() {
        return wide;
    }

    public float high() {
        return high;
    }

    public void release() {
        RealFxGl.deleteFramebuffer(target);
        RealFxGl.deleteTexture(colour);
        RealFxGl.deleteTexture(lies);
        target = 0;
        colour = 0;
        lies = 0;
        width = 0;
        height = 0;
        taken = false;
    }
}
