package rotp.addons.anubis.client.render;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import net.minecraft.util.Mth;
import rotp.addons.anubis.api.BladeCoat;

/**
 * What the powers in a blade look like on it, each in the manner of its own effects: their pictures laid along the blade, and texels of
 * the blade's own size where they have none. Nothing here keeps anything; the same tick gives the same picture, so a coat stands still
 * with its holder.
 */
final class Coats {
    /** A texel of a being's or a thing's model. */
    private static final float PIXEL_BLOCKS = 1 / 16F;
    private static final int NO_LIGHT = CoatCanvas.NO_LIGHT;
    private static final int FULL_LIGHT = 15;

    private final CoatGrid grid;
    private final CoatCanvas canvas;
    private final CoatBrush brush;
    private final float ticks;
    private final Vector3f up;
    private final float shown;

    private Coats(CoatGrid grid, CoatCanvas canvas, float ticks, Vector3f up, float shown) {
        this.grid = grid;
        this.canvas = canvas;
        this.brush = new CoatBrush(grid, canvas);
        this.ticks = ticks;
        this.up = up;
        this.shown = shown;
    }

    /**
     * @param ticks of the holder
     * @param up in the space of the model; one long
     * @param shown 0 to 1: how much of it is there while it comes and goes
     */
    static void draw(BladeCoat coat, CoatGrid grid, CoatCanvas canvas, float ticks, Vector3f up, float shown) {
        Coats coats = new Coats(grid, canvas, ticks, up, shown);
        switch (coat.kind()) {
            case VINES -> coats.vines();
            case HAMON -> coats.hamon();
            case FROST -> coats.still(coat.kind(), Coats::frost);
            case FLAME -> coats.flame();
            case ARCS -> coats.arcs((float) coat.level() / BladeCoat.MOST_LEVEL);
            case HEAT -> coats.heat();
            case VIRUS -> coats.virus();
            case SCALES -> coats.still(coat.kind(), Coats::scales);
            case FILINGS -> coats.still(coat.kind(), Coats::iron);
        }
    }

    /** What does not move is worked out anew only while it comes or goes. */
    private void still(BladeCoat.Kind kind, Consumer<Coats> look) {
        CoatRecord record = shown < 1 ? null : grid.still.get(kind);
        if (record == null) {
            record = new CoatRecord();
            look.accept(new Coats(grid, record, 0, up, shown));
            record.sort();
            if (shown >= 1) {
                grid.still.put(kind, record);
            }
        }
        record.drawInto(canvas);
    }

    // -- Hermit Purple with Hamon ------------------------------------------------------------------------------------------------

    private static final float VINE_UP_TO_SHARE = 0.88F;
    /** On a broad blade fewer: a vine that lies straight across it winds round nothing. */
    private static final float VINE_TURNS_MOST = 4;
    private static final float VINE_TURNS_LEAST = 2.5F;
    private static final float VINE_TURN_WIDTHS = 1.7F;
    private static final float VINE_HALF_PIXELS = 0.27F;
    private static final int VINE_PIECES = 260;
    private static final int VINE_THORN_EVERY_PIECES = 9;
    private static final float VINE_THORN_PIXELS = 0.95F;
    private static final float VINE_THORN_LEANS_PIXELS = 0.3F;
    private static final float VINE_THORN_HALF_PIXELS = 0.13F;
    /** Where in the vine's picture the vine and its thorns are (HermitVineGeometry of rotp-hermit-purple). */
    private static final float VINE_PICTURE_TEXELS = 64;
    private static final int VINE_LEFT = 10;
    private static final int VINE_LONG = 8;
    private static final int VINE_TOP = 34;
    private static final int THORN_LEFT = 33;
    private static final int THORN_TOP = 6;
    private static final int VINE_SPARKS = 5;
    private static final float VINE_SPARK_SHARE_PER_TICK = 0.035F;

    private void vines() {
        float until = VINE_UP_TO_SHARE * grid.rows;
        float turn = until / Mth.clamp(until / (VINE_TURN_WIDTHS * grid.width(grid.rows / 2)), VINE_TURNS_LEAST, VINE_TURNS_MOST);
        float thick = VINE_HALF_PIXELS * PIXEL_BLOCKS;
        still(BladeCoat.Kind.VINES, coats -> coats.vine(until, turn, thick));
        for (int i = 0; i < VINE_SPARKS; i++) {
            float place = Mth.positiveModulo(ticks * VINE_SPARK_SHARE_PER_TICK + i * 0.21F, 1);
            if (place <= shown) {
                Vector3f at = onVine(until * place, turn, thick).add(outOfVine(until * place, turn).mul(0.4F * PIXEL_BLOCKS));
                brush.sprite(CoatPicture.HAMON_SPARK, at, (0.55F + 0.25F * part(i, 3)) * PIXEL_BLOCKS, Tones.WHITE, 1, FULL_LIGHT);
            }
        }
    }

    /** It grows from the guard up. */
    private void vine(float until, float turn, float thick) {
        Vector3f before = onVine(0, turn, thick);
        for (int i = 1; i <= VINE_PIECES * shown; i++) {
            Vector3f now = onVine(until * i / VINE_PIECES, turn, thick);
            rod(before, now, thick, VINE_LEFT + (int) (i * 0.55F) % VINE_LONG, VINE_TOP);
            if (i % VINE_THORN_EVERY_PIECES == VINE_THORN_EVERY_PIECES / 2) {
                Vector3f leans = new Vector3f(now).sub(before).normalize().mul((i % 2 == 0 ? 1 : -1) * VINE_THORN_LEANS_PIXELS * PIXEL_BLOCKS);
                Vector3f point = outOfVine(until * i / VINE_PIECES, turn).mul(VINE_THORN_PIXELS * PIXEL_BLOCKS).add(leans).add(now);
                rod(now, point, VINE_THORN_HALF_PIXELS * PIXEL_BLOCKS, THORN_LEFT + i % 3, THORN_TOP);
            }
            before = now;
        }
    }

    /** It lies on the steel: more of a flat ring than of a round one. */
    private Vector3f onVine(float row, float turn, float thick) {
        float angle = Mth.TWO_PI * row / turn;
        float half = grid.width(row) / 2;
        float side = Mth.clamp(1.25F * Mth.cos(angle), -1, 1) * (half + thick / grid.texelBlocks);
        float across = Mth.clamp(2.4F * Mth.sin(angle), -1, 1) * (grid.halfThickBlocks + thick);
        return grid.place(row, half - side, across);
    }

    private Vector3f outOfVine(float row, float turn) {
        float angle = Mth.TWO_PI * row / turn;
        return new Vector3f(grid.toEdge).mul(Mth.cos(angle)).add(new Vector3f(grid.across).mul(Mth.sin(angle))).normalize();
    }

    /** A square piece of a vine from one place to another. @param u, v its texel in the vine's picture */
    private void rod(Vector3f from, Vector3f to, float half, int u, int v) {
        Vector3f along = new Vector3f(to).sub(from).div(2);
        Vector3f middle = new Vector3f(from).add(along);
        Vector3f one = new Vector3f(along).cross(grid.across);
        if (one.lengthSquared() < 1e-10F) {
            one.set(grid.toEdge);
        }
        one.normalize().mul(half);
        Vector3f other = new Vector3f(along).cross(one).normalize().mul(half);
        // A little longer, or there would be gaps on the outside of a bend.
        along.mul(1.08F);
        brush.box(middle, along, one, other, CoatPicture.VINE, (u + 0.5F) / VINE_PICTURE_TEXELS, (v + 0.5F) / VINE_PICTURE_TEXELS);
    }

    // -- Hamon alone -------------------------------------------------------------------------------------------------------------

    /** Between the light and the dark of the core's aura. */
    private static final int HAMON = 0xF5B400;
    private static final float HAMON_WAVES = 2.2F;
    private static final float HAMON_WAVES_PER_TICK = 0.045F;
    private static final float HAMON_SHARE = 0.44F;
    private static final int HAMON_LIGHT = 7;
    private static final CoatPicture[] AURA = {CoatPicture.HAMON_AURA_1, CoatPicture.HAMON_AURA_2, CoatPicture.HAMON_AURA_3};
    private static final int AURAS = 7;
    private static final float AURA_TICKS = 30;
    /** As in HamonAuraParticle of the core. */
    private static final float AURA_LEAST_ALPHA = 0.05F;
    private static final float AURA_MORE_ALPHA = 0.3F;
    private static final float AURA_HALF_PIXELS = 1.4F;
    private static final int HAMON_SPARKS = 6;
    private static final int HAMON_SPARK_TICKS = 5;
    private static final float HAMON_SPARK_HALF_PIXELS = 0.65F;

    private void hamon() {
        for (CoatGrid.Steel texel : grid.steel) {
            float wave = Mth.sin((texel.row() / grid.rows * HAMON_WAVES - ticks * HAMON_WAVES_PER_TICK) * Mth.TWO_PI);
            float shine = HAMON_SHARE * Math.max(0, wave) * (texel.fromEdge() < 1 ? 1 : 0.6F);
            if (shine > 0.06F) {
                brush.tone(texel, HAMON, shine * shown, HAMON_LIGHT);
            }
        }
        for (int i = 0; i < AURAS; i++) {
            float life = Mth.positiveModulo(ticks / AURA_TICKS + part(i, 1), 1);
            float row = grid.rows * (0.04F + 0.92F * (i + part(i, 2)) / AURAS);
            float alpha = AURA_LEAST_ALPHA + AURA_MORE_ALPHA * (life < 0.5F ? 2 * life : 2 - 2 * life);
            Vector3f at = grid.place(row, part(i, 4) * grid.width(row), side(i) * (grid.halfThickBlocks + 0.2F * PIXEL_BLOCKS))
                    .add(new Vector3f(up).mul((0.6F + 1.8F * life) * PIXEL_BLOCKS));
            brush.sprite(AURA[i % AURA.length], at, AURA_HALF_PIXELS * PIXEL_BLOCKS, Tones.WHITE, alpha * shown, FULL_LIGHT);
        }
        for (int i = 0; i < Math.round(HAMON_SPARKS * shown); i++) {
            int seed = Mth.floor(ticks / HAMON_SPARK_TICKS) * 13 + i;
            float row = (i + part(seed, 6)) / HAMON_SPARKS * grid.rows;
            Vector3f at = grid.place(row, part(seed, 7) * grid.width(row), side(i) * (grid.halfThickBlocks + 0.6F * PIXEL_BLOCKS));
            brush.sprite(CoatPicture.HAMON_SPARK, at, HAMON_SPARK_HALF_PIXELS * PIXEL_BLOCKS, Tones.WHITE, 1, FULL_LIGHT);
        }
    }

    /** One on this flat side of the blade, the next on the other. */
    private static int side(int number) {
        return number % 2 == 0 ? 1 : -1;
    }

    // -- White Album -------------------------------------------------------------------------------------------------------------

    /** Those of its original suit (stand_skins/white_album_original), light to dark. */
    private static final int[] SUIT = {0xE5F3FA, 0xD1E7F2, 0xC2E1F1, 0xB9DBEC};
    /** Those of the ice of its shield. */
    private static final int CRYSTAL = 0x9FC1FC;
    private static final int CRYSTAL_POINT = 0xC6D9FC;
    private static final float CRYSTAL_ROWS = 4;
    private static final float CRYSTAL_CHANCE = 0.7F;
    private static final float CRYSTAL_CHANCE_AT_THE_POINT = 0.15F;
    private static final float ICE_PICTURE_TEXELS = 256;
    /** As the shield has them on a being. */
    private static final float ICE_TEXELS_PER_PIXEL = 4;
    private static final float ICE_ALPHA_OVER_FROST = 0.6F;
    /** Where there is no frost under it the ice lies twice. */
    private static final float ICE_SECOND_ALPHA = 0.5F;

    private void frost() {
        for (CoatGrid.Steel texel : grid.steel) {
            float width = grid.width(texel.row());
            float inward = (Math.min(texel.fromEdge(), width - texel.fromEdge()) - 0.5F) / Math.max(1, width / 2);
            // It comes from the point down.
            float cover = 1.7F * texel.row() / grid.rows - 0.3F - 0.45F * Mth.clamp(inward, 0, 1) + 0.6F * (part(texel.seed(), 1) - 0.5F)
                    - 1.7F * (1 - shown);
            if (cover > 0.75F && part(texel.seed(), 2) < 0.4F) {
                brush.raise(texel, 0.35F, 1, SUIT[(int) (part(texel.seed(), 3) * 2)], NO_LIGHT);
            } else if (cover > 0.4F) {
                brush.tone(texel, SUIT[(int) (part(texel.seed(), 3) * SUIT.length)], 0.88F, NO_LIGHT);
            }
            if (cover > 0.4F) {
                ice(texel, ICE_ALPHA_OVER_FROST);
            } else if (cover > 0) {
                ice(texel, 1);
                ice(texel, ICE_SECOND_ALPHA);
            }
        }
        for (CoatGrid.Rim texel : grid.rims) {
            if (texel.row() > (1 - 0.85F * shown) * grid.rows) {
                brush.tone(texel, SUIT[0], 0.85F, NO_LIGHT);
            }
        }
        for (CoatGrid.Air place : grid.air) {
            // Every few rows, on one side of the blade or the other, there can be a crystal, thinner toward its point.
            int number = Mth.floor(place.row() / CRYSTAL_ROWS);
            int foot = number * 7 + place.beside().ordinal() * 131;
            float at = (number + 0.3F + 0.4F * part(foot, 6)) * CRYSTAL_ROWS + (part(foot, 7) < 0.7F ? 0.5F : -0.5F) * place.off();
            float grown = Mth.clamp(2 * place.row() / grid.rows - 0.25F, 0, 1) * shown;
            float high = (1.2F + 2.6F * part(foot, 5)) * grown;
            boolean atThePoint = place.row() > grid.rows - 1.5F * grid.width(grid.rows / 2);
            if (part(foot, 4) < (atThePoint ? CRYSTAL_CHANCE_AT_THE_POINT : CRYSTAL_CHANCE) && place.off() < high
                    && Math.abs(place.row() - at) < 0.55F + 0.45F * (1 - place.off() / high)) {
                boolean point = place.off() + 1 > high;
                brush.block(place, point ? 0.65F : 1, (point ? 0.3F : 0.5F) * grid.texelBlocks, point ? CRYSTAL_POINT : CRYSTAL, NO_LIGHT);
            }
        }
    }

    private void ice(CoatGrid.Steel texel, float alpha) {
        Vector3f[] corners = new Vector3f[4];
        float[] us = new float[4];
        float[] vs = new float[4];
        float scale = grid.texelBlocks / PIXEL_BLOCKS * ICE_TEXELS_PER_PIXEL / ICE_PICTURE_TEXELS;
        for (int i = 0; i < 4; i++) {
            corners[i] = new Vector3f(texel.normal()).mul(0.08F * PIXEL_BLOCKS).add(texel.corners()[i]);
            us[i] = (texel.row() + i % 3) * scale;
            vs[i] = (texel.fromEdge() + i / 2) * scale;
        }
        canvas.at(CoatBrush.middle(texel.corners()));
        canvas.picture(CoatPicture.ICE, corners, us, vs, Tones.WHITE, alpha, texel.normal(), NO_LIGHT);
    }

    // -- Magician's Red ----------------------------------------------------------------------------------------------------------

    private static final int CHARRED = 0x1E1717;
    private static final float CHARRED_SHARE = 0.6F;
    /** Along so much of the blade there can be one flame. */
    private static final float FLAME_EVERY_PIXELS = 1.7F;
    private static final int LEAST_FLAMES = 5;
    private static final float FLAME_TICKS = 16;
    private static final float FLAMES_AT_ONCE = 0.8F;

    private void flame() {
        for (CoatGrid.Steel texel : grid.steel) {
            brush.tone(texel, CHARRED, CHARRED_SHARE * shown, NO_LIGHT);
        }
        for (CoatGrid.Rim texel : grid.rims) {
            brush.tone(texel, CHARRED, CHARRED_SHARE * shown, NO_LIGHT);
        }
        int flames = Math.max(LEAST_FLAMES, Math.round(grid.rows * grid.texelBlocks / PIXEL_BLOCKS / FLAME_EVERY_PIXELS));
        boolean edgeAbove = up.dot(grid.toEdge) >= 0;
        for (int i = 0; i < flames; i++) {
            float life = ticks / FLAME_TICKS + part(i, 21);
            int seed = i * 977 + Mth.floor(life) * 31;
            if (part(seed, 24) > FLAMES_AT_ONCE) {
                continue;
            }
            float row = (i + 0.25F + 0.5F * part(seed, 22)) / flames * grid.rows;
            float size = Mth.sqrt(Mth.sin(Mth.PI * (life - Mth.floor(life)))) * Mth.clamp(row / (0.3F * grid.rows), 0.5F, 1) * shown;
            float wide = (0.9F + 0.6F * part(seed, 26)) * size * PIXEL_BLOCKS;
            if (wide > 0) {
                // Its foot is inside the outermost row of texels of the side that is above, edge or back: from below it would burn across the steel.
                fire(grid.place(row, edgeAbove ? 0.6F : grid.width(row) - 0.6F, 0), wide * 1.4F, part(seed, 23) < 0.7F ? 1 : 2, i % 2, i / 2 % 2 == 1);
            }
        }
    }

    /**
     * The quads of the flames on Silver Chariot's rapier (SilverChariotRapierFlameLayer.renderFlame of the core), but rising to the sky.
     * The fire has one clock for all of them, so neighbours differ in which of its two pictures comes first and in which way round it is.
     */
    private void fire(Vector3f foot, float scale, int pictures, int first, boolean mirrored) {
        canvas.at(foot);
        Matrix4f base = new Matrix4f().translate(foot).rotate(new Quaternionf().rotationTo(new Vector3f(0, 1, 0), up));
        for (int turn = 0; turn < 4; turn++) {
            Matrix4f at = new Matrix4f(base).scale(scale).rotateY(turn * Mth.HALF_PI).translate(0, 0, -0.4F);
            float half = 0.5F;
            for (int i = 0; i < pictures; i++) {
                float low = 0.45F * i;
                float z = 0.03F * i;
                Vector3f[] corners = {at.transformPosition(new Vector3f(half, low, z)), at.transformPosition(new Vector3f(-half, low, z)),
                        at.transformPosition(new Vector3f(-half, low + 1.4F, z)), at.transformPosition(new Vector3f(half, low + 1.4F, z))};
                canvas.picture((first + i) % 2 == 0 ? CoatPicture.FIRE_0 : CoatPicture.FIRE_1, corners, mirrored ? FIRE_US_MIRRORED : FIRE_US, FIRE_VS,
                        Tones.WHITE, 1, null, FULL_LIGHT);
                half *= 0.9F;
            }
        }
    }

    private static final float[] FIRE_US = {0, 1, 1, 0};
    private static final float[] FIRE_US_MIRRORED = {1, 0, 0, 1};
    private static final float[] FIRE_VS = {1, 1, 0, 0};

    // -- Red Hot Chili Pepper ----------------------------------------------------------------------------------------------------

    /** The light it gives itself (its picture textures/entity/stand/glow/rhcp.png), and the same nearly white. */
    private static final int ARC = 0xF7DE37;
    private static final int ARC_WHITE = 0xFFF8C4;
    private static final float ARC_TICKS = 2.5F;
    private static final int MOST_ARCS = 3;
    private static final int ARC_CORNERS = 4;
    private static final float ARC_NEAR_TEXELS = 0.44F;
    /** That of its particle. */
    private static final int SPARK_RED = 0xFF0000;
    private static final CoatPicture[] SPARKS = {CoatPicture.SPARK_YOUNG, CoatPicture.SPARK, CoatPicture.SPARK, CoatPicture.SPARK_OLD};
    private static final int MOST_SPARKS = 6;
    private static final int SPARK_TICKS = 4;
    private static final float SPARK_HALF_PIXELS = 0.75F;

    private void arcs(float charge) {
        float strength = charge * shown;
        // On a short blade there is no room for all of them.
        int arcs = strength <= 0 ? 0 : Mth.clamp(Math.round(MOST_ARCS * strength), 1, Math.max(1, (int) (grid.rows / 11)));
        for (int i = 0; i < arcs; i++) {
            int seed = Mth.floor(ticks / ARC_TICKS + (float) i / arcs) * 31 + i * 7919;
            // Not all of them at every moment: between two there is a little dark.
            if (part(seed, 1) > 0.6F + 0.35F * strength) {
                continue;
            }
            float width = grid.width(grid.rows / 2);
            float length = 5 + 0.4F * width + 3 * part(seed, 3);
            float from = (i + part(seed, 2)) / arcs * Math.max(0, grid.rows - length);
            float out = 1.4F + 1.2F * part(seed, 4);
            boolean overEdge = part(seed, 5) < 0.5F;
            float beyond = overEdge ? -out : width + out;
            // From the steel, over its outline, back across it and to the steel again. Rows and texels from the edge.
            float[] rows = {from, from + length * (0.25F + 0.1F * part(seed, 6)), from + length * (0.6F + 0.1F * part(seed, 7)), from + length};
            float[] sides = {width * (0.3F + 0.4F * part(seed, 8)), beyond, overEdge ? width * 0.85F : width * 0.15F, width * (0.35F + 0.3F * part(seed, 9))};
            for (CoatGrid.Steel texel : grid.steel) {
                float end = nearArc(rows, sides, texel.row(), texel.fromEdge());
                if (end >= 0) {
                    brush.raise(texel, 0.25F, end < 0.12F ? 0.6F : 0.95F, end < 0.2F ? ARC : ARC_WHITE, FULL_LIGHT);
                }
            }
            for (CoatGrid.Air place : grid.air) {
                float end = nearArc(rows, sides, place.row(), place.fromEdge());
                if (end >= 0) {
                    brush.block(place, 0.9F, 0.25F * grid.texelBlocks, ARC, FULL_LIGHT);
                }
            }
        }
        for (int i = 0; i < Math.round(MOST_SPARKS * strength); i++) {
            int seed = Mth.floor(ticks / SPARK_TICKS + i * 0.3F) * 17 + i;
            float row = part(seed, 6) * grid.rows;
            Vector3f at = grid.place(row, (1.8F * part(seed, 7) - 0.4F) * grid.width(row),
                    (part(seed, 8) < 0.5F ? 1 : -1) * (grid.halfThickBlocks + 0.5F * PIXEL_BLOCKS));
            brush.sprite(SPARKS[i % SPARKS.length], at, SPARK_HALF_PIXELS * PIXEL_BLOCKS, SPARK_RED, 1, FULL_LIGHT);
        }
    }

    /** How far from the nearer end of the arc this place on it is, 0 to 0.5; less than 0 when it lies beside it. */
    private static float nearArc(float[] rows, float[] sides, float row, float side) {
        for (int i = 0; i < ARC_CORNERS - 1; i++) {
            float x = rows[i + 1] - rows[i];
            float y = sides[i + 1] - sides[i];
            float share = Mth.clamp(((row - rows[i]) * x + (side - sides[i]) * y) / (x * x + y * y), 0, 1);
            if (Mth.square(rows[i] + share * x - row) + Mth.square(sides[i] + share * y - side) < ARC_NEAR_TEXELS * ARC_NEAR_TEXELS) {
                float along = (i + share) / (ARC_CORNERS - 1);
                return Math.min(along, 1 - along);
            }
        }
        return -1;
    }

    // -- Speed King --------------------------------------------------------------------------------------------------------------

    /** Those of its body (textures/entity/stand/speedking_stand.png), the first two darker. */
    private static final int[] GLOWS = {0x3E1808, 0x7C360C, 0xA84000, 0xE53A00, 0xFF7000, 0xFF9400};
    private static final int[] GLOW_LIGHT = {0, 6, 9, 11, 13, 14};
    private static final float GLOW_SHARE = 0.94F;

    /** It comes from the guard up: a thinner glow all over would be pink on the grey steel. */
    private void heat() {
        float until = shown * grid.rows + 1;
        for (CoatGrid.Steel texel : grid.steel) {
            if (texel.row() <= until) {
                int glow = glow(texel.row(), texel.fromEdge());
                brush.tone(texel, inSteel(GLOWS[glow], texel.rgb()), GLOW_SHARE, GLOW_LIGHT[glow]);
            }
        }
        for (CoatGrid.Rim texel : grid.rims) {
            if (texel.row() <= until) {
                int glow = glow(texel.row(), texel.atEdge() ? 0 : grid.width(texel.row()));
                brush.tone(texel, inSteel(GLOWS[glow], texel.rgb()), GLOW_SHARE, GLOW_LIGHT[glow]);
            }
        }
    }

    /** The steel's light and dark texels stay to be seen in the glow: brighter and darker, never paler. */
    private static int inSteel(int glow, int steel) {
        float bright = 0.6F + 0.45F * ((steel >> 16 & 255) + (steel >> 8 & 255) + (steel & 255)) / 765F;
        int rgb = 0;
        for (int shift = 0; shift <= 16; shift += 8) {
            rgb |= Math.min(255, Math.round((glow >> shift & 255) * bright)) << shift;
        }
        return rgb;
    }

    /** Hottest at the edge near the point, and never quite still. */
    private int glow(float row, float fromEdge) {
        float along = Mth.clamp(row / grid.rows, 0, 1);
        float inward = Mth.clamp(fromEdge / Math.max(2, grid.width(row)), 0, 1);
        float hot = 0.1F + 0.75F * Mth.sqrt(along) - 0.42F * inward + 0.28F * (noise(row * 0.33F, fromEdge * 0.3F + ticks * 0.02F) - 0.5F);
        return Mth.clamp((int) (hot * GLOWS.length), 0, GLOWS.length - 1);
    }

    // -- Scary Monsters: the virus in a half dragon ------------------------------------------------------------------------------

    /** Round that of the effect "dinosaur virus", 5E953B. */
    private static final int VEIN = 0x2F5220;
    private static final int VEIN_MIDDLE = 0x47752F;
    private static final int VEIN_LIGHT = 0x86BE4E;
    private static final float VEIN_SHARE = 0.92F;
    /** One runs up from the guard, the others leave it or one another. Shares of the length, and of the width from the edge. */
    private static final float[][][] VEINS = {
            {{0, 0.5F}, {0.1F, 0.38F}, {0.2F, 0.55F}, {0.32F, 0.45F}, {0.44F, 0.62F}, {0.56F, 0.42F}, {0.68F, 0.55F}, {0.8F, 0.45F}},
            {{0.2F, 0.55F}, {0.28F, 0.75F}, {0.38F, 0.85F}, {0.5F, 0.86F}},
            {{0.32F, 0.45F}, {0.4F, 0.22F}, {0.52F, 0.14F}, {0.62F, 0.2F}},
            {{0.38F, 0.85F}, {0.45F, 0.7F}}};
    /** On a narrower blade a vein of a whole texel would cover all of it. */
    private static final float VEINS_QUARTERED_UNDER_TEXELS = 3.5F;
    private static final float PULSE_EVERY_ROWS = 13;
    private static final float PULSE_ROWS_PER_TICK = 0.22F;

    private void virus() {
        if (grid.veins == null) {
            grid.veins = veins();
        }
        for (CoatGrid.Steel piece : grid.veins) {
            if (piece.row() <= shown * grid.rows) {
                float pulse = Mth.positiveModulo(piece.row() - ticks * PULSE_ROWS_PER_TICK, PULSE_EVERY_ROWS);
                brush.tone(piece, pulse < 1.6F ? VEIN_LIGHT : pulse < 3.4F ? VEIN_MIDDLE : VEIN, VEIN_SHARE, NO_LIGHT);
            }
        }
    }

    private List<CoatGrid.Steel> veins() {
        int cut = grid.width(grid.rows / 2) < VEINS_QUARTERED_UNDER_TEXELS ? 2 : 1;
        List<CoatGrid.Steel> veins = new ArrayList<>();
        for (CoatGrid.Steel texel : grid.steel) {
            float width = grid.width(texel.row());
            Vector3f middle = within(texel.corners(), 0.5F, 0.5F);
            for (int i = 0; i < cut * cut; i++) {
                float s = (float) (i % cut) / cut;
                float r = (float) (i / cut) / cut;
                float size = 1F / cut;
                Vector3f[] corners = {within(texel.corners(), s, r), within(texel.corners(), s + size, r), within(texel.corners(), s + size, r + size),
                        within(texel.corners(), s, r + size)};
                Vector3f from = within(corners, 0.5F, 0.5F).sub(middle);
                float row = texel.row() + from.dot(grid.toPoint) / grid.texelBlocks;
                float fromEdge = texel.fromEdge() - from.dot(grid.toEdge) / grid.texelBlocks;
                if (toVein(row, fromEdge, width) < size / 2) {
                    veins.add(new CoatGrid.Steel(corners, texel.normal(), texel.rgb(), row, fromEdge, texel.front(), texel.seed()));
                }
            }
        }
        return veins;
    }

    /** How far the nearest vein is, in texels. */
    private float toVein(float row, float fromEdge, float width) {
        float nearest = Float.POSITIVE_INFINITY;
        for (float[][] vein : VEINS) {
            for (int i = 0; i + 1 < vein.length; i++) {
                float x = vein[i][0] * grid.rows;
                float y = vein[i][1] * width;
                float dx = vein[i + 1][0] * grid.rows - x;
                float dy = vein[i + 1][1] * width - y;
                float share = Mth.clamp(((row - x) * dx + (fromEdge - y) * dy) / (dx * dx + dy * dy), 0, 1);
                nearest = Math.min(nearest, Mth.sqrt(Mth.square(x + share * dx - row) + Mth.square(y + share * dy - fromEdge)));
            }
        }
        return nearest;
    }

    /** A place on a face of four corners. @param s, r the share of the way from the first to the second, and from there to the third */
    private static Vector3f within(Vector3f[] corners, float s, float r) {
        return new Vector3f(corners[0]).lerp(corners[1], s).lerp(new Vector3f(corners[3]).lerp(corners[2], s), r);
    }

    // -- Scary Monsters: the sword itself a dinosaur -----------------------------------------------------------------------------

    /** The skin of the half dragon, light to dark (its picture textures/ability/dragon.png), and the teeth of the other dinosaur tools. */
    private static final int SCALE_LIGHT = 0x94D1C0;
    private static final int SCALE = 0x62AAA7;
    private static final int SCALE_LOW = 0x46737A;
    private static final int SCALE_GAP = 0x2B5A5F;
    private static final int TOOTH = 0xEEE8D5;
    private static final int TOOTH_ROOT = 0x3E2622;
    private static final float SCALE_LONG_ROWS = 3;
    private static final float SCALES_UNTIL = 0.85F;
    private static final float SCALES_UNDER = 0.55F;
    private static final int TOOTH_EVERY_ROWS = 4;
    /** So many texels of a model the picture of the glint goes over, as over an item. */
    private static final float GLINT_PIXELS = 128;

    /** Loose groups of them, more toward the guard and none at the point: the steel is seen between them (owner, 12-27). */
    private boolean isScale(int line, int column) {
        float toPoint = line * SCALE_LONG_ROWS / grid.rows;
        float group = noise(line / 1.9F + 7, column / 1.9F + 3);
        return toPoint < SCALES_UNTIL && 0.5F * group + 0.5F * part(line * 7919 + column, 3) + 0.4F * toPoint < SCALES_UNDER;
    }

    /** They come from the guard up. A flat sword has its scales and its teeth from that power itself, as every flat tool. */
    private void scales() {
        if (grid.isPicture) {
            return;
        }
        float until = shown * grid.rows + 1;
        for (CoatGrid.Steel texel : grid.steel) {
            if (texel.row() > until) {
                continue;
            }
            // One row of them lies over the next, half a scale aside, their round ends toward the point.
            float wide = grid.width(texel.row()) > 3 ? 3 : 2;
            float place = texel.row() / SCALE_LONG_ROWS;
            int line = Mth.floor(place);
            float across = texel.fromEdge() / wide + (line % 2 == 0 ? 0 : 0.5F);
            if (!isScale(line, Mth.floor(across))) {
                continue;
            }
            float aside = Math.abs(across - Mth.floor(across) - 0.5F) * 2;
            float down = place - line;
            if (down > 0.66F && aside <= 0.55F) {
                brush.raise(texel, 0.3F, 1, part(line * 57 + Mth.floor(across) * 911, 41) < 0.35F ? SCALE : SCALE_LIGHT, NO_LIGHT);
                continue;
            }
            brush.tone(texel, down > 0.33F && down <= 0.66F ? SCALE : aside > 0.55F ? SCALE_GAP : SCALE_LOW, 1, NO_LIGHT);
            glint(texel.corners());
        }
        for (CoatGrid.Rim texel : grid.rims) {
            float wide = grid.width(texel.row()) > 3 ? 3 : 2;
            int line = Mth.floor(texel.row() / SCALE_LONG_ROWS);
            float fromEdge = texel.atEdge() ? 0.5F : grid.width(texel.row()) - 0.5F;
            if (texel.row() <= until && isScale(line, Mth.floor(fromEdge / wide + (line % 2 == 0 ? 0 : 0.5F)))) {
                brush.tone(texel, SCALE_LOW, 1, NO_LIGHT);
                glint(texel.corners());
            }
        }
        for (CoatGrid.Air place : grid.air) {
            float at = Mth.positiveModulo(place.row(), TOOTH_EVERY_ROWS) - TOOTH_EVERY_ROWS / 2F;
            if (place.row() <= until && place.beside() == CoatGrid.Beside.EDGE && place.off() < 2 && Math.abs(at) < 1.1F - 0.5F * place.off()) {
                brush.block(place, place.off() < 1 ? 0.95F : 0.6F, 0.35F * grid.texelBlocks,
                        place.off() < 1 && Math.abs(at) > 0.6F ? TOOTH_ROOT : TOOTH, NO_LIGHT);
            }
        }
    }

    /** That power's own glint lies on the steel, under the scales: so it goes over them once more. */
    private void glint(Vector3f[] corners) {
        float[] us = new float[4];
        float[] vs = new float[4];
        for (int i = 0; i < 4; i++) {
            us[i] = corners[i].dot(grid.toEdge) / PIXEL_BLOCKS / GLINT_PIXELS;
            vs[i] = corners[i].dot(grid.toPoint) / PIXEL_BLOCKS / GLINT_PIXELS;
        }
        canvas.at(CoatBrush.middle(corners));
        canvas.picture(CoatPicture.DINOSAUR_GLINT, corners, us, vs, Tones.WHITE, 1, null, NO_LIGHT);
    }

    // -- Metallica, Tomb of the Boom ---------------------------------------------------------------------------------------------

    private static final float SPIKE_EVERY_PIXELS = 1.3F;
    private static final float LEAST_SPIKE = 0.09F;
    /** Its four boxes, each a step thinner: the left and the top in the picture, how thick, where it begins (SandShard of Tomb of the Boom). */
    private static final int[][] SPIKE_BOXES = {{0, 0, 6, 0}, {0, 10, 5, 4}, {0, 19, 3, 8}, {0, 26, 2, 12}};
    private static final int SPIKE_BOX_LONG = 4;
    private static final float SPIKE_PICTURE_TEXELS = 32;
    private static final float SPIKE_PIXELS_PER_UNIT = 0.5F;
    private static final CoatPicture[] SAND = {CoatPicture.IRON_SAND_1, CoatPicture.IRON_SAND_2, CoatPicture.IRON_SAND_3, CoatPicture.IRON_SAND_4};
    private static final int SAND_HEAPS = 5;
    private static final float SAND_HALF_PIXELS = 1.35F;
    private static final float[] SAND_US = {0, 1, 1, 0};
    private static final float[] SAND_VS = {0, 0, 1, 1};

    /** The spikes stand in tufts along the edge and, smaller, along the back; between them sand lies on the steel. */
    private void iron() {
        int count = Math.round(grid.rows * grid.texelBlocks / PIXEL_BLOCKS / SPIKE_EVERY_PIXELS);
        for (int back = 0; back < 2; back++) {
            for (int i = 0; i < count; i++) {
                int seed = i * 31 + back * 977;
                float tuft = Mth.square(Mth.sin(i * 0.62F + back * 1.3F));
                float size = (0.06F + 0.12F * tuft * (0.5F + 0.5F * part(seed, 1))) * (back == 0 ? 1 : 0.6F);
                if (size < LEAST_SPIKE && part(seed, 2) < 0.75F) {
                    continue;
                }
                float row = (i + 0.3F + 0.4F * part(seed, 3)) / count * grid.rows;
                Vector3f out = new Vector3f(grid.toEdge).mul(back == 0 ? 1 : -1).add(new Vector3f(grid.toPoint).mul(0.9F * (part(seed, 4) - 0.35F)))
                        .add(new Vector3f(grid.across).mul(0.9F * (part(seed, 5) - 0.5F))).normalize();
                if (shown > 0) {
                    spike(grid.place(row, back == 0 ? 0.4F : grid.width(row) - 0.4F, 0), out, size * shown);
                }
            }
        }
        for (int i = 0; i < Math.round(SAND_HEAPS * shown); i++) {
            float row = grid.rows * (i + 0.5F) / SAND_HEAPS;
            Vector3f one = new Vector3f(grid.toPoint).mul(SAND_HALF_PIXELS * PIXEL_BLOCKS);
            Vector3f other = new Vector3f(grid.toEdge).mul(SAND_HALF_PIXELS * PIXEL_BLOCKS);
            for (int way = -1; way <= 1; way += 2) {
                Vector3f at = grid.place(row, (part(i, 9) * 0.6F + 0.2F) * grid.width(row), way * (grid.halfThickBlocks + 0.05F * PIXEL_BLOCKS));
                canvas.at(at);
                canvas.picture(SAND[i % SAND.length], CoatBrush.around(at, one, other), SAND_US, SAND_VS, Tones.WHITE, 1,
                        new Vector3f(grid.across).mul(way), NO_LIGHT);
            }
        }
    }

    private void spike(Vector3f root, Vector3f out, float size) {
        canvas.at(root);
        Matrix4f at = new Matrix4f().translate(root).rotate(new Quaternionf().rotationTo(new Vector3f(0, 0, 1), out)).rotateZ(Mth.PI / 4)
                .scale(size * SPIKE_PIXELS_PER_UNIT * PIXEL_BLOCKS);
        for (int[] box : SPIKE_BOXES) {
            float half = box[2] / 2F;
            float from = box[3];
            float to = from + SPIKE_BOX_LONG;
            float[][] corners = {{-half, -half}, {half, -half}, {half, half}, {-half, half}};
            Vector3f[] end = new Vector3f[4];
            for (int i = 0; i < 4; i++) {
                float[] a = corners[i];
                float[] b = corners[(i + 1) % 4];
                Vector3f[] side = {at.transformPosition(new Vector3f(a[0], a[1], from)), at.transformPosition(new Vector3f(b[0], b[1], from)),
                        at.transformPosition(new Vector3f(b[0], b[1], to)), at.transformPosition(new Vector3f(a[0], a[1], to))};
                Vector3f normal = at.transformDirection(new Vector3f(a[0] + b[0], a[1] + b[1], 0)).normalize();
                iron(side, box[0] + SPIKE_BOX_LONG + i % 2 * box[2], box[1] + SPIKE_BOX_LONG, box[2], -SPIKE_BOX_LONG, normal);
                end[i] = side[3];
            }
            iron(end, box[0] + SPIKE_BOX_LONG, box[1] + SPIKE_BOX_LONG, box[2], box[2], out);
        }
    }

    /** @param u, v in texels of the spike's picture where the first corner is @param wide to the second @param high from there to the third */
    private void iron(Vector3f[] corners, float u, float v, float wide, float high, Vector3f normal) {
        float left = u / SPIKE_PICTURE_TEXELS;
        float right = (u + wide) / SPIKE_PICTURE_TEXELS;
        float first = v / SPIKE_PICTURE_TEXELS;
        float second = (v + high) / SPIKE_PICTURE_TEXELS;
        canvas.picture(CoatPicture.IRON_SPIKE, corners, new float[] {left, right, right, left}, new float[] {first, first, second, second},
                Tones.WHITE, 1, normal, NO_LIGHT);
    }

    // -- Chance that is the same every time -------------------------------------------------------------------------------------

    /** 0 to 1, without a jump in either direction. */
    private static float noise(float x, float y) {
        int left = Mth.floor(x);
        int low = Mth.floor(y);
        float a = smooth(x - left);
        float b = smooth(y - low);
        return Mth.lerp(b, Mth.lerp(a, at(left, low), at(left + 1, low)), Mth.lerp(a, at(left, low + 1), at(left + 1, low + 1)));
    }

    private static float at(int x, int y) {
        return part(x * 73856093 ^ y * 19349663, 0);
    }

    private static float smooth(float share) {
        return share * share * (3 - 2 * share);
    }

    /** 0 to 1. */
    static float part(int seed, int salt) {
        int hash = seed * 0x9E3779B9 + salt * 0x7F4A7C15;
        hash = (hash ^ hash >>> 15) * 0x2C1B3C6D;
        hash = (hash ^ hash >>> 12) * 0x297A2D39;
        return ((hash ^ hash >>> 15) >>> 8) / (float) (1 << 24);
    }
}
