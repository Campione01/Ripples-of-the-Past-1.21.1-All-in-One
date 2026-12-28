package rotp.addons.twoh.client.canonfx.overwrite.real;

/**
 * The round shadow Minecraft draws on the ground under a body, as EntityRenderDispatcher works it out: the light on the
 * ground fills it, or its rim would be a ring in that light.
 *
 * @param radius  in blocks; 0 for no shadow
 * @param weight  by the distance from the viewer, 1 beside them; half a unit less for every block the ground lies lower
 * @param light   what it is multiplied by for how bright the place is: its share of the picture taken away at weight 1
 * @param texture the GL name of its picture, whose alpha is its shape
 */
record GroundShadow(float radius, float weight, float light, int texture) {
    static final GroundShadow NONE = new GroundShadow(0.0F, 0.0F, 0.0F, 0);
    /** Minecraft's: the widest one, the square of the distance at which none is left, the light level that has none. */
    static final float MOST_BLOCKS = 32.0F;
    static final double GONE_AT_SQR = 256.0;
    static final int DARK = 3;
}
