package rotp.addons.inasilentway.construct.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;

/** Each stencil includes its own brush tips, accent marks and a one-pixel allowance for ink. */
final class KanaMesh {
    private static final int EDGE = 0x221B24;
    private static final Map<String, KanaMesh> GLYPHS = new HashMap<>();

    static {
        glyph("ン",
                "....................",
                "....................",
                "...###..............",
                "...######...........",
                "...#######........#.",
                ".....######......##.",
                ".......###......##..",
                "........#......###..",
                "..............###...",
                ".............#####..",
                "............#####...",
                "...........#####....",
                ".........#######....",
                "......#########.....",
                "...###########......",
                ".###########........",
                "..#######...........",
                "...###..............",
                "....................",
                "....................");
        glyph("ヒュ",
                "..........................",
                "......##..................",
                ".....####.....##....####..",
                ".....###....#####.........",
                "....####..######...####...",
                "....##########............",
                "...########...............",
                "...#####.............##...",
                "...####.........#######...",
                "..#####........#######....",
                "..####.............##.....",
                "..#####...........###.....",
                "..########....###########.",
                "...#######...##########...",
                ".....###..................",
                "..........................");
        glyph("ザ",
                "....................",
                "............#....#..",
                "............##...##.",
                ".........#...#....#.",
                "....##...##.........",
                "....###..###........",
                "....###..###....###.",
                "....###.###########.",
                ".###############....",
                ".###########........",
                "..#####..###........",
                ".....##..###........",
                "........###.........",
                ".......###..........",
                "......####..........",
                ".....####...........",
                "....###.............",
                "...###..............",
                "..#.................",
                "....................");
        glyph("ボ",
                "....................",
                ".............#...#..",
                ".........#...##..##.",
                "........###...#...#.",
                "........###.........",
                "........###.........",
                "........###########.",
                "..################..",
                "..#########.........",
                "...#....###.........",
                ".....#..###..#......",
                "....###.###..###....",
                "...####.###...####..",
                "..####..###....####.",
                ".####...###......##.",
                ".###.######.......#.",
                ".#....####..........",
                ".......##...........",
                "........#...........",
                "....................");
        glyph("ド",
                "....................",
                "............#....#..",
                "......###...##...##.",
                "......####...#....#.",
                "......####..........",
                "......####..........",
                "......####..........",
                ".....#####..........",
                ".....#######........",
                ".....###########....",
                ".....####.#########.",
                ".....####....#####..",
                "....#####.......#...",
                "....####............",
                "....####............",
                "....####............",
                "....###.............",
                "....##..............",
                "....#...............",
                "....................");
        glyph("ゴ",
                "....................",
                "............#....#..",
                "............##...##.",
                ".............#....#.",
                "....................",
                "....................",
                "..........########..",
                "...###############..",
                "...#############....",
                "....#.........##....",
                ".............##.....",
                ".............##.....",
                "............###.....",
                "............##......",
                "........######......",
                "..############......",
                "..##########........",
                "...####....#........",
                "....................",
                "....................");
        glyph("キ",
                "....................",
                "......##............",
                "......###...........",
                "......###.......##..",
                "......###..#######..",
                "......###########...",
                "..############......",
                "..########..........",
                "...######........##.",
                ".......###...######.",
                ".......###########..",
                "....############....",
                ".###########........",
                "..#########.........",
                "........###.........",
                ".........###........",
                ".........###........",
                "..........##........",
                "..........#.........",
                "....................");
        glyph("ギ",
                "....................",
                "......#......#...#..",
                "......###....##..##.",
                "......###.....#...#.",
                "......###...........",
                ".......##...........",
                ".......##########...",
                "..############......",
                "..########..........",
                "...######......####.",
                "........##.########.",
                "........#########...",
                "...###########......",
                ".##########.........",
                "..#####..###........",
                ".........###........",
                "..........##........",
                "..........###.......",
                "...........#........",
                "....................");
        glyph("ガ",
                "....................",
                "............#....#..",
                "........##..##...##.",
                "........###..#....#.",
                ".......####.........",
                ".......###..........",
                ".......############.",
                "..#################.",
                "..#########....###..",
                "...#######....###...",
                "......###.....###...",
                ".....####....####...",
                "....####.....###....",
                "...####.....###.....",
                "..####..#######.....",
                ".####....#####......",
                ".###......###.......",
                ".#.........#........",
                "....................",
                "....................");
        glyph("バ",
                "....................",
                "............#....#..",
                "............##...##.",
                ".............#....#.",
                "....................",
                "....................",
                ".......##.#.........",
                "......###..##.......",
                "......###..###......",
                ".....####..####.....",
                ".....####...####....",
                "....####.....####...",
                "...####......#####..",
                "..####........#####.",
                ".####..........####.",
                ".###............###.",
                ".#...............#..",
                "....................",
                "....................",
                "....................");
    }

    private record Strip(int x, int y, int end, boolean edge) {}
    private record Wall(int x, int y, int toX, int toY) {}
    private final List<Strip> strips = new ArrayList<>();
    private final List<Wall> walls = new ArrayList<>();
    final int width;
    final int height;

    static KanaMesh forGlyph(String glyph) {
        return GLYPHS.get(glyph);
    }

    private static void glyph(String glyph, String... rows) {
        GLYPHS.put(glyph, new KanaMesh(rows));
    }

    private KanaMesh(String[] rows) {
        width = rows[0].length();
        height = rows.length;
        int[][] pixels = new int[height + 2][width + 2];
        for (int y = 1; y <= height; y++) {
            for (int x = 1; x <= width; x++) {
                if (rows[y - 1].charAt(x - 1) == '#') {
                    pixels[y][x] |= 2;
                    pixels[y][x - 1] |= 1;
                    pixels[y][x + 1] |= 1;
                    pixels[y - 1][x] |= 1;
                    pixels[y + 1][x] |= 1;
                }
            }
        }
        // Merge like-coloured spans across each face. Extrude only the perimeter.
        for (int y = 1; y <= height; y++) {
            for (int x = 1; x <= width; x++) {
                int tone = pixels[y][x];
                if (tone == 0) continue;
                int left = x - 1 - width / 2;
                int top = height / 2 + 1 - y;
                if (pixels[y][x - 1] == 0) walls.add(new Wall(left, top, left, top - 1));
                if (pixels[y][x + 1] == 0) walls.add(new Wall(left + 1, top - 1, left + 1, top));
                if (pixels[y - 1][x] == 0) walls.add(new Wall(left + 1, top, left, top));
                if (pixels[y + 1][x] == 0) walls.add(new Wall(left, top - 1, left + 1, top - 1));
                if (pixels[y][x - 1] == 0 || (pixels[y][x - 1] & 2) != (tone & 2)) {
                    int end = x;
                    while (pixels[y][end + 1] != 0 && (pixels[y][end + 1] & 2) == (tone & 2)) end++;
                    strips.add(new Strip(left, top - 1, end - width / 2, tone == 1));
                }
            }
        }
    }

    void draw(PoseStack.Pose pose, VertexConsumer buffer, int light, int tint) {
        // The atlas is a continuous engraving across both faces. Row 31 keeps the ink unmodulated.
        for (Strip run : strips) {
            int color = run.edge ? EDGE : tint;
            int x = run.x, y = run.y, end = run.end;
            int u = x + width / 2, u2 = end + width / 2, v = run.edge ? 31 : height / 2 - y - 1;
            vertex(pose, buffer, x, y, 0.5F, u, v + 1, color, light, 0, 0, 1);
            vertex(pose, buffer, end, y, 0.5F, u2, v + 1, color, light, 0, 0, 1);
            vertex(pose, buffer, end, y + 1, 0.5F, u2, v, color, light, 0, 0, 1);
            vertex(pose, buffer, x, y + 1, 0.5F, u, v, color, light, 0, 0, 1);
            vertex(pose, buffer, x, y, -0.5F, u, v + 1, color, light, 0, 0, -1);
            vertex(pose, buffer, x, y + 1, -0.5F, u, v, color, light, 0, 0, -1);
            vertex(pose, buffer, end, y + 1, -0.5F, u2, v, color, light, 0, 0, -1);
            vertex(pose, buffer, end, y, -0.5F, u2, v + 1, color, light, 0, 0, -1);
        }
        int top = shade(tint, 1.08F), side = shade(tint, 0.72F), bottom = shade(tint, 0.45F);
        for (Wall wall : walls) {
            int nx = wall.toY - wall.y, ny = wall.x - wall.toX;
            int color = ny > 0 ? top : ny < 0 ? bottom : side;
            int u = ny == 0 ? height / 2 - wall.y : width / 2 + wall.x;
            int u2 = u - ny - nx;
            vertex(pose, buffer, wall.x, wall.y, -0.5F, u, 28, color, light, nx, ny, 0);
            vertex(pose, buffer, wall.toX, wall.toY, -0.5F, u2, 28, color, light, nx, ny, 0);
            vertex(pose, buffer, wall.toX, wall.toY, 0.5F, u2, 24, color, light, nx, ny, 0);
            vertex(pose, buffer, wall.x, wall.y, 0.5F, u, 24, color, light, nx, ny, 0);
        }
    }

    private static int shade(int rgb, float factor) {
        return Math.round((rgb >> 16 & 255) * factor) << 16
                | Math.round((rgb >> 8 & 255) * factor) << 8
                | Math.round((rgb & 255) * factor);
    }

    private static void vertex(PoseStack.Pose pose, VertexConsumer buffer, float x, float y, float z,
            int u, int v, int color, int light, int nx, int ny, int nz) {
        buffer.addVertex(pose, x, y, z).setColor(color | 0xFF000000).setUv(u / 32.0F, v / 32.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
    }
}
