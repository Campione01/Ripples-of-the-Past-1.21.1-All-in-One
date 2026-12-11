package rotp.addons.tusk.client.act1;

import net.minecraft.util.FastColor;

/** 0.8.0's nail tints as packed ARGB. */
public final class NailColors {
    public static final float BLUE_R = 0.49803922F;
    public static final float BLUE_G = 0.7607843F;
    public static final float BLUE_B = 0.9764706F;
    public static final int BLUE = argb(BLUE_R, BLUE_G, BLUE_B, 1.0F);
    public static final int GOLD = argb(1.0F, 1.0F, 0.33F, 1.0F);

    public static int argb(float r, float g, float b, float a) {
        return FastColor.ARGB32.colorFromFloat(a, r, g, b);
    }

    public static int blueOrGold(boolean golden) {
        return golden ? GOLD : BLUE;
    }

    private NailColors() {}
}
