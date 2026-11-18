package rotp.core.client.cosmos;

/**
 * A plate's displacement, rotation and scale about its pivot, as a {@link CosmosPlatePlan} fills it for a tick. Pure: the plans
 * that fill it are pure maths, so game tests on a dedicated server can load them.
 */
public class CosmosPlatePose {
    public float dx;
    public float dy;
    public float dz;
    public float m00;
    public float m01;
    public float m02;
    public float m10;
    public float m11;
    public float m12;
    public float m20;
    public float m21;
    public float m22;
    public float scale;

    public CosmosPlatePose() {
        setIdentity();
    }

    public final void setIdentity() {
        dx = 0.0F;
        dy = 0.0F;
        dz = 0.0F;
        m00 = 1.0F;
        m01 = 0.0F;
        m02 = 0.0F;
        m10 = 0.0F;
        m11 = 1.0F;
        m12 = 0.0F;
        m20 = 0.0F;
        m21 = 0.0F;
        m22 = 1.0F;
        scale = 1.0F;
    }

    public final boolean isIdentity() {
        return dx == 0.0F && dy == 0.0F && dz == 0.0F && scale == 1.0F
                && m00 == 1.0F && m01 == 0.0F && m02 == 0.0F
                && m10 == 0.0F && m11 == 1.0F && m12 == 0.0F
                && m20 == 0.0F && m21 == 0.0F && m22 == 1.0F;
    }

    /** Sets the rotation to the one about the unit axis b applied after the one about the unit axis a; leaves the rest. */
    public final void rotate(
            float ax, float ay, float az, float aAngle,
            float bx, float by, float bz, float bAngle) {
        float ac = (float) Math.cos(aAngle);
        float as = (float) Math.sin(aAngle);
        float at = 1.0F - ac;
        float a00 = at * ax * ax + ac;
        float a01 = at * ax * ay - as * az;
        float a02 = at * ax * az + as * ay;
        float a10 = at * ax * ay + as * az;
        float a11 = at * ay * ay + ac;
        float a12 = at * ay * az - as * ax;
        float a20 = at * ax * az - as * ay;
        float a21 = at * ay * az + as * ax;
        float a22 = at * az * az + ac;
        float bc = (float) Math.cos(bAngle);
        float bs = (float) Math.sin(bAngle);
        float bt = 1.0F - bc;
        float b00 = bt * bx * bx + bc;
        float b01 = bt * bx * by - bs * bz;
        float b02 = bt * bx * bz + bs * by;
        float b10 = bt * bx * by + bs * bz;
        float b11 = bt * by * by + bc;
        float b12 = bt * by * bz - bs * bx;
        float b20 = bt * bx * bz - bs * by;
        float b21 = bt * by * bz + bs * bx;
        float b22 = bt * bz * bz + bc;
        m00 = b00 * a00 + b01 * a10 + b02 * a20;
        m01 = b00 * a01 + b01 * a11 + b02 * a21;
        m02 = b00 * a02 + b01 * a12 + b02 * a22;
        m10 = b10 * a00 + b11 * a10 + b12 * a20;
        m11 = b10 * a01 + b11 * a11 + b12 * a21;
        m12 = b10 * a02 + b11 * a12 + b12 * a22;
        m20 = b20 * a00 + b21 * a10 + b22 * a20;
        m21 = b20 * a01 + b21 * a11 + b22 * a21;
        m22 = b20 * a02 + b21 * a12 + b22 * a22;
    }
}
