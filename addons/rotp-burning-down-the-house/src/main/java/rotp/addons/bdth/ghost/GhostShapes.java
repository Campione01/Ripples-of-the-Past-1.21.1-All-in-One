package rotp.addons.bdth.ghost;

final class GhostShapes {
    private static final int BLACK = 0x15151A;
    private static final int KEY_WHITE = 0xEDEDE6;
    private static final int WOOD_DARK = 4862498;
    private static final int WOOD_MID = 7227952;
    private static final int WINE = 7022128;
    private static final int METAL = 5593699;
    private static final int BEIGE = 13617332;

    private GhostShapes() {}

    static GhostShape piano() {
        GhostShape.Builder b = GhostShape.builder();
        b.column(-0.7F, 0.0F, -0.45F, 0.1F, 0.55F, 0.1F, BLACK);
        b.column(0.7F, 0.0F, -0.45F, 0.1F, 0.55F, 0.1F, BLACK);
        b.column(0.0F, 0.0F, 0.75F, 0.1F, 0.55F, 0.1F, BLACK);
        b.box(-0.8F, 0.55F, -0.6F, 0.8F, 0.8F, 0.8F, BLACK);
        b.box(-0.55F, 0.55F, 0.8F, 0.55F, 0.8F, 1.0F, BLACK);
        b.box(-0.78F, 0.8F, -0.2F, 0.78F, 0.84F, 0.8F, 0x23232B);
        b.box(-0.78F, 0.84F, 0.6F, 0.78F, 1.2F, 0.64F, 0x23232B);
        b.box(-0.7F, 0.55F, -0.95F, 0.7F, 0.65F, -0.6F, KEY_WHITE);
        for (int i = 0; i < 12; ++i) {
            if (i % 7 == 2 || i % 7 == 6) continue;
            float x = -0.62F + (float) i * 0.113F;
            b.box(x - 0.02F, 0.65F, -0.95F, x + 0.02F, 0.69F, -0.78F, BLACK);
        }
        b.box(-0.3F, 0.8F, -0.58F, 0.3F, 1.0F, -0.52F, 0x2B2B33);
        b.box(-0.12F, 0.0F, -0.55F, 0.12F, 0.05F, -0.4F, 11901525);
        return b.build();
    }

    static GhostShape pianoBench() {
        GhostShape.Builder b = GhostShape.builder();
        b.box(-0.45F, 0.4F, -0.2F, 0.45F, 0.52F, 0.2F, WINE);
        float[] xs = {-0.4F, 0.4F};
        float[] zs = {-0.15F, 0.15F};
        for (float x : xs) {
            for (float z : zs) {
                b.column(x, 0.0F, z, 0.06F, 0.4F, 0.06F, BLACK);
            }
        }
        return b.build();
    }

    static GhostShape bookshelf() {
        GhostShape.Builder b = GhostShape.builder();
        b.box(-0.55F, 0.0F, 0.12F, 0.55F, 2.0F, 0.18F, WOOD_DARK);
        b.box(-0.55F, 0.0F, -0.2F, -0.5F, 2.0F, 0.18F, WOOD_DARK);
        b.box(0.5F, 0.0F, -0.2F, 0.55F, 2.0F, 0.18F, WOOD_DARK);
        int[] bookColors = {8007214, 3035002, 4090682, 9071146, 5913195};
        for (int shelf = 0; shelf < 4; ++shelf) {
            float y = 0.04F + (float) shelf * 0.62F;
            b.box(-0.55F, y, -0.2F, 0.55F, y + 0.04F, 0.18F, WOOD_MID);
            if (shelf == 3) break;
            for (int i = 0; i < 9; ++i) {
                float h = 0.38F + (float) ((i * 7 + shelf * 3) % 4) * 0.04F;
                b.box(-0.46F + (float) i * 0.1F, y + 0.04F, -0.12F, -0.38F + (float) i * 0.1F, y + 0.04F + h, 0.1F,
                        bookColors[(i + shelf) % bookColors.length]);
            }
        }
        return b.build();
    }

    static GhostShape armchair() {
        GhostShape.Builder b = GhostShape.builder();
        b.box(-0.4F, 0.15F, -0.4F, 0.4F, 0.45F, 0.4F, WINE);
        b.box(-0.4F, 0.45F, 0.28F, 0.4F, 1.0F, 0.4F, WINE);
        b.box(-0.48F, 0.15F, -0.4F, -0.4F, 0.65F, 0.4F, 5578794);
        b.box(0.4F, 0.15F, -0.4F, 0.48F, 0.65F, 0.4F, 5578794);
        b.column(-0.36F, 0.0F, -0.36F, 0.08F, 0.15F, 0.08F, BLACK);
        b.column(0.36F, 0.0F, -0.36F, 0.08F, 0.15F, 0.08F, BLACK);
        b.column(-0.36F, 0.0F, 0.36F, 0.08F, 0.15F, 0.08F, BLACK);
        b.column(0.36F, 0.0F, 0.36F, 0.08F, 0.15F, 0.08F, BLACK);
        return b.build();
    }

    static GhostShape lamp() {
        GhostShape.Builder b = GhostShape.builder();
        b.column(0.0F, 0.0F, 0.0F, 0.3F, 0.04F, 0.3F, BLACK);
        b.column(0.0F, 0.04F, 0.0F, 0.05F, 1.35F, 0.05F, 11901525);
        b.glowBox(-0.2F, 1.3F, -0.2F, 0.2F, 1.65F, 0.2F, 16767370);
        return b.build();
    }

    static GhostShape painting() {
        GhostShape.Builder b = GhostShape.builder();
        b.box(-0.6F, 0.0F, -0.03F, 0.6F, 0.9F, 0.03F, 11901525);
        b.box(-0.54F, 0.06F, -0.04F, 0.54F, 0.84F, 0.04F, 3035002);
        b.glowBox(-0.54F, 0.06F, -0.045F, 0.54F, 0.3F, 0.0F, 8368344);
        b.box(-0.3F, 0.3F, -0.045F, 0.1F, 0.62F, 0.0F, 0x4A7A4A);
        return b.build();
    }

    static GhostShape desk() {
        GhostShape.Builder b = GhostShape.builder();
        b.box(-0.6F, 0.7F, -0.3F, 0.6F, 0.76F, 0.3F, WOOD_MID);
        b.column(-0.55F, 0.0F, -0.25F, 0.07F, 0.7F, 0.07F, WOOD_DARK);
        b.column(0.55F, 0.0F, -0.25F, 0.07F, 0.7F, 0.07F, WOOD_DARK);
        b.column(-0.55F, 0.0F, 0.25F, 0.07F, 0.7F, 0.07F, WOOD_DARK);
        b.column(0.55F, 0.0F, 0.25F, 0.07F, 0.7F, 0.07F, WOOD_DARK);
        b.box(0.2F, 0.45F, -0.28F, 0.58F, 0.7F, 0.28F, WOOD_DARK);
        return b.build();
    }

    static GhostShape chocolate() {
        GhostShape.Builder b = GhostShape.builder();
        b.box(-0.1F, 0.0F, -0.16F, 0.1F, 0.03F, 0.16F, 4925978);
        for (int i = 0; i < 4; ++i) {
            b.box(-0.09F, 0.03F, -0.15F + (float) i * 0.075F, 0.09F, 0.04F, -0.095F + (float) i * 0.075F, 6174242);
        }
        b.box(-0.105F, 0.0F, 0.04F, 0.105F, 0.035F, 0.16F, 13214282);
        return b.build();
    }

    static GhostShape juice() {
        GhostShape.Builder b = GhostShape.builder();
        b.column(0.0F, 0.0F, 0.0F, 0.12F, 0.2F, 0.12F, 15262930);
        b.column(0.0F, 0.14F, 0.0F, 0.125F, 0.04F, 0.125F, 14119979);
        b.box(-0.04F, 0.2F, -0.04F, 0.04F, 0.24F, 0.04F, 15262930);
        return b.build();
    }

    static GhostShape book() {
        GhostShape.Builder b = GhostShape.builder();
        b.box(-0.1F, 0.0F, -0.14F, 0.1F, 0.05F, 0.14F, 8007214);
        b.box(-0.09F, 0.005F, -0.13F, 0.1F, 0.045F, 0.13F, 15590344);
        return b.build();
    }

    static GhostShape computer() {
        GhostShape.Builder b = GhostShape.builder();
        b.box(-0.22F, 0.0F, -0.12F, 0.22F, 0.05F, 0.12F, BEIGE);
        b.box(-0.1F, 0.05F, 0.0F, 0.1F, 0.1F, 0.06F, BEIGE);
        b.box(-0.19F, 0.1F, 0.0F, 0.19F, 0.4F, 0.12F, BEIGE);
        b.glowBox(-0.155F, 0.14F, -0.01F, 0.155F, 0.36F, 0.0F, 8382680);
        return b.build();
    }

    static GhostShape pistol() {
        GhostShape.Builder b = GhostShape.builder();
        b.box(-0.025F, 0.07F, -0.16F, 0.025F, 0.12F, 0.1F, METAL);
        b.box(-0.03F, 0.0F, 0.04F, 0.03F, 0.08F, 0.1F, 0x2B2B33);
        b.box(-0.02F, 0.04F, -0.01F, 0.02F, 0.07F, 0.02F, METAL);
        return b.build();
    }
}
