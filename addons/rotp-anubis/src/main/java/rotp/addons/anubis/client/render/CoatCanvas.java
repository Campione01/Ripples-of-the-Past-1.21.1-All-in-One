package rotp.addons.anubis.client.render;

import javax.annotation.Nullable;

import org.joml.Vector3f;

/** What a coat is drawn into, in the space of the sword's model. */
interface CoatCanvas {
    /** Takes the light of the place. */
    int NO_LIGHT = 0;

    /** What comes next stands at this place of the blade: all of it is left out where the steel there is not whole now. */
    void at(Vector3f place);

    /**
     * Four corners in one colour, as a texel of the sword itself.
     *
     * @param ownLight 1 to 15 for what gives light, else {@link #NO_LIGHT}
     */
    void texel(Vector3f[] corners, Vector3f normal, int rgb, int ownLight);

    /**
     * @param us for each corner, 0 at the left of the picture, 1 at its right
     * @param vs for each corner, 0 at its top, 1 at its foot
     * @param tint what its colours are multiplied with
     * @param normal null for what gives light and for what always faces whoever looks at it
     */
    void picture(CoatPicture picture, Vector3f[] corners, float[] us, float[] vs, int tint, float alpha, @Nullable Vector3f normal, int ownLight);

    /** The right of whoever looks at it; one long. */
    Vector3f right();

    /** What is above for whoever looks at it, at a right angle to the way they look; one long. */
    Vector3f above();
}
