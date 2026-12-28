package rotp.addons.sbrextras.client.plate;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import rotp.addons.sbrextras.plate.NumberPlate;

/** All panels, dye zones and digits share one 64 x 32 atlas, independent of the number of stacks. */
record PlateMesh(PoseStack poses, VertexConsumer vertices, int light, int overlay, NumberPlate plate) {
    private static final float FOLD = 0.6F;

    void bridge(float radius, float length) {
        float half = length / 2;
        float inside = radius - FOLD;
        quad(Face.TOP, -radius, 0, half, 2 * radius, length, 16, 8, 15, 8, plate.cloth());
        quad(Face.FRONT, -inside, 0, -half, 2 * inside, FOLD, 16, 8, 15, 1, plate.cloth());
        quad(Face.BACK, inside, 0, half, 2 * inside, FOLD, 16, 8, 15, 1, plate.cloth());
    }

    void panel(boolean item) {
        float thickness = item ? 1 : FOLD;
        int cloth = plate.cloth();
        face(Face.FRONT, 0);
        if (item) {
            quad(Face.TOP, -7.5F, 0, thickness, 15, thickness, 0, 0, 15, 1, cloth);
            face(Face.BACK, thickness);
        } else {
            quad(Face.BACK, 7.5F, FOLD, thickness, 15, 11 - FOLD, 0, 0, 15, 11, cloth);
        }
        quad(Face.BOTTOM, -7.5F, 11, 0, 15, thickness, 0, 10, 15, 1, cloth);
        quad(Face.LEFT, -7.5F, 0, thickness, thickness, 11, 0, 0, 1, 11, cloth);
        quad(Face.RIGHT, 7.5F, 0, 0, thickness, 11, 14, 0, 1, 11, cloth);
    }

    private void face(Face side, float z) {
        // Reversing the local X axis on the reverse also reverses the order of the glyph origins.
        int right = side.ux;
        quad(side, -7.5F * right, 0, z, 15, 11, 0, 0, 15, 11, plate.cloth());
        float paper = z - right * 0.0625F;
        quad(side, -6.5F * right, 2, paper, 13, 7, 16, 0, 13, 7, plate.base());

        String number = plate.number();
        float left = 0.5F - 2 * number.length();
        for (int i = 0; i < number.length(); ++i) {
            int digit = number.charAt(i) - '0';
            quad(side, (left + 4 * i) * right, 3, paper - right * 0.0625F, 3, 5,
                    digit * 3, 25, 3, 5, plate.text());
        }
    }

    private void quad(Face side, float x, float y, float z, float width, float height,
            int u, int v, int du, int dv, int rgb) {
        float dx = width * side.ux;
        float dz = width * side.uz;
        float dy = height * side.vy;
        float depth = height * side.vz;
        vertex(side, x, y, z, u, v, rgb);
        vertex(side, x, y + dy, z + depth, u, v + dv, rgb);
        vertex(side, x + dx, y + dy, z + depth + dz, u + du, v + dv, rgb);
        vertex(side, x + dx, y, z + dz, u + du, v, rgb);
    }

    private void vertex(Face side, float x, float y, float z, int u, int v, int rgb) {
        PoseStack.Pose pose = poses.last();
        vertices.addVertex(pose, x, y, z).setColor(0xFF000000 | rgb).setUv(u / 64F, v / 32F)
                .setOverlay(overlay).setLight(light).setNormal(pose, side.nx, side.ny, side.nz);
    }

    // U runs along X or Z, V along Y or Z. Winding is V cross U on every face.
    private enum Face {
        FRONT(1, 0, 1, 0), BACK(-1, 0, 1, 0),
        LEFT(0, -1, 1, 0), RIGHT(0, 1, 1, 0),
        TOP(1, 0, 0, -1), BOTTOM(1, 0, 0, 1);

        final int ux, uz, vy, vz, nx, ny, nz;

        Face(int ux, int uz, int vy, int vz) {
            this.ux = ux;
            this.uz = uz;
            this.vy = vy;
            this.vz = vz;
            nx = vy * uz;
            ny = vz * ux;
            nz = -vy * ux;
        }
    }
}
