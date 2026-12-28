package rotp.addons.madeinheaven.client.sky;

import java.io.IOException;
import java.io.InputStream;
import java.nio.FloatBuffer;

import javax.annotation.Nullable;

import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL33C;
import org.lwjgl.opengl.GL45C;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;

import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.client.render.ClientSkyBodies;
import rotp.core.client.cosmos.CosmosPackRoute;
import rotp.core.client.cosmos.CosmosPackRouter;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceProvider;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * The racing sun under a shader pack that keeps vanilla's sun and only paints it its own way (PFB-17): the trail of its motion is drawn in
 * its place, at the moment and with the program it would be, so that the pack takes it for its sun and its own light, glow, clouds and
 * exposure do the rest. The trail is a strip along the path; how bright it is stands in the alpha of a white picture, as packs paint
 * the sun by its picture and not by any colour given along. Whether a pack throws vanilla's sun away in its program after all, because it
 * draws one of its own, is asked of the graphics card, without waiting; then CelestialSmear draws over the pack's picture instead.
 */
@OnlyIn(Dist.CLIENT)
final class SunRing {
    private static final Logger LOGGER = LogUtils.getLogger();
    /**
     * The ramp of brightness is a logarithmic one of half floats: a pack may multiply the sun's picture by thirty, and then every step of
     * a faint light shows, of 8 bits as of straight pieces between two corners.
     */
    private static final int SHADES = 1024;
    private static final double DARKEST = 12.0D;
    private static final double WIDEST = 0.24D;
    /** The sun as a pile of discs, their radii in radians and how much light each adds; it narrows to nothing across the strip. */
    private static final double[] DISCS = spread(16, 1, 16, 1.7D);
    private static final double[] ADDS = adds();
    private static final double[] ACROSS = spread(20, 0, 19, 1.5D);
    /** How wide the pile is at each place across, by the light of its discs: what it leaves where it has long passed. */
    private static final double[] WIDTHS = widths();
    /** A ring that is lit by the pack as its sun is needs less than one without: its picture knows more than white. */
    private static final double GAIN_POWER = 0.45D;
    private static final double CORE_RADIANS = 0.07D;
    private static final double NEAR_THE_SUN = 0.26D;
    private static final int STEPS_NEAR = 36;
    private static final int STEPS_AROUND = 76;
    /** One of the ring's corners has to be so bright and so far in the picture for the question to the graphics card to mean anything. */
    private static final float ASKS_FROM_ALPHA = 0.1F;
    private static final double ASKS_FROM_HEIGHT = 0.1D;
    private static final float WELL_IN_VIEW = 0.9F;

    private static final Matrix4f POSE = new Matrix4f();
    private static final Matrix4f TO_SCREEN = new Matrix4f();
    private static final float[][] ALPHAS = new float[STEPS_NEAR + STEPS_AROUND + 1][2 * ACROSS.length - 1];
    private static final Vector3f[][] PLACES = new Vector3f[STEPS_NEAR + STEPS_AROUND + 1][2 * ACROSS.length - 1];
    private static final Faded SUN = new Faded(CelestialSmear.SUN, 1, 1);
    private static final Faded MOON = new Faded(CelestialSmear.MOON, 4, 2);
    private static int shades;
    private static boolean isRegistered;
    private static int query;
    private static boolean isAsked;
    private static boolean isThrownAway;

    private SunRing() {}

    /** At client construction, with the core's painters of the sky's bodies; without them the trail goes over every pack's picture. */
    static void register() {
        isRegistered = true;
        ClientSkyBodies.register(MadeInHeavenAddon.id("racing_sun"), SunRing::paint);
    }

    /** With every resource reload: the pictures now in use. */
    static void reload(ResourceProvider resources) {
        SUN.read(resources);
        MOON.read(resources);
    }

    /** Whether the running pack shows what is drawn in the place of vanilla's sun. */
    static boolean isInThePack() {
        return isRegistered && !isThrownAway && ClientRenderCompatibility.shaderKeepsSun();
    }

    private static boolean paint(ClientSkyBodies.Body body, Matrix4fc sky, Runnable usual) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || CosmosPackRouter.general() == CosmosPackRoute.NO_SHADERS || !CelestialSmear.shows(level)
                || !ClientRenderCompatibility.shaderKeepsSun()) {
            return false;
        }
        float round = SkyClock.roundness();
        boolean isRing = round > 0.0F && !isThrownAway && SUN.isThere() && MOON.isThere();
        if (body == ClientSkyBodies.Body.MOON) {
            if (isRing && round < 1.0F) {
                int phase = level.getMoonPhase();
                MOON.draw(sky, phase % 4, phase / 4 % 2, 1.0F - round, true);
            }
            return isRing;
        }
        TO_SCREEN.set(RenderSystem.getProjectionMatrix()).mul(RenderSystem.getModelViewMatrix());
        double height = Math.cos(SkyClock.presentedTimeOfDay() * Math.PI * 2.0D) * Math.cos(Math.toRadians(CelestialSmear.pathRotation()));
        boolean isSeen = isRing ? layOut(sky, round)
                : height > ASKS_FROM_HEIGHT && isWellInView(TO_SCREEN.transform(sky.transform(new Vector4f(0.0F, 100.0F, 0.0F, 1.0F))));
        // in the rain a pack may leave out the sun it draws otherwise
        boolean asks = hear() && isSeen && level.getRainLevel(1.0F) == 0.0F;
        if (asks) {
            GL33C.glBeginQuery(GL33C.GL_ANY_SAMPLES_PASSED, query);
        }
        try {
            if (isRing) {
                if (round < 1.0F) {
                    SUN.draw(sky, 0, 0, 1.0F - round, false);
                }
                strip();
            }
            else {
                usual.run();
            }
        }
        finally {
            RenderSystem.setShaderTexture(0, CelestialSmear.SUN);
            if (asks) {
                GL33C.glEndQuery(GL33C.GL_ANY_SAMPLES_PASSED);
                isAsked = true;
            }
        }
        return true;
    }

    /** Takes the last answer if it is there. @return whether the next question can be asked */
    private static boolean hear() {
        if (query == 0) {
            query = GL33C.glGenQueries();
        }
        if (isAsked) {
            if (GL33C.glGetQueryObjecti(query, GL33C.GL_QUERY_RESULT_AVAILABLE) == GL33C.GL_FALSE) {
                return false;
            }
            isThrownAway = GL33C.glGetQueryObjecti(query, GL33C.GL_QUERY_RESULT) == GL33C.GL_FALSE;
            isAsked = false;
        }
        return true;
    }

    private static boolean isWellInView(Vector4f clip) {
        return clip.w > 0.0F && Math.abs(clip.x) < WELL_IN_VIEW * clip.w && Math.abs(clip.y) < WELL_IN_VIEW * clip.w;
    }

    /**
     * How bright the trail is in each corner of the strip, by AccelerationSkyRules.seen as in celestial_smear.fsh.
     *
     * @param sky turned to where the pack's sun is drawn
     * @return whether some of it lies well in view
     */
    private static boolean layOut(Matrix4fc sky, float round) {
        double tail = SkyClock.tail();
        double hz = AccelerationSkyRules.tailHz(tail);
        double even = AccelerationSkyRules.evenness(hz);
        double gain = AccelerationSkyRules.trailGain(hz, CORE_RADIANS, GAIN_POWER);
        double turns = SkyCycle.turns(SkyClock.dayTime());
        double now = SkyCycle.sinceNoon(turns);
        double tilt = Math.toRadians(CelestialSmear.pathRotation());
        POSE.set(sky).rotateX((float) (-SkyClock.presentedTimeOfDay() * Math.PI * 2.0D));
        int middle = ACROSS.length - 1;
        boolean isSeen = false;
        for (int step = 0; step < ALPHAS.length; step++) {
            double behind = step <= STEPS_NEAR ? NEAR_THE_SUN * (2.0D * step / STEPS_NEAR - 1.0D)
                    : NEAR_THE_SUN + (Math.PI * 2.0D - 2.0D * NEAR_THE_SUN) * (step - STEPS_NEAR) / STEPS_AROUND;
            double angle = (turns - Math.floor(turns)) * Math.PI * 2.0D - behind;
            double passed = SkyCycle.sinceNoon(angle / (Math.PI * 2.0D));
            double since = now - passed + SkyCycle.DAY_TICKS * 0.25D;
            since -= Math.floor(since / SkyCycle.DAY_TICKS) * SkyCycle.DAY_TICKS + SkyCycle.DAY_TICKS * 0.25D;
            double phase = passed / SkyCycle.DAY_TICKS * Math.PI;
            double ticksPerRadian = SkyCycle.DAY_TICKS * 1.5D / (Math.PI * (2.0D + 0.5D * Math.PI * Math.sin(phase)));
            // away from the sun all discs have passed or not come yet, and their light goes by the time they took
            double density = step <= STEPS_NEAR ? 0.0D
                    : (AccelerationSkyRules.seen(since + 0.5D, tail, even) - AccelerationSkyRules.seen(since - 0.5D, tail, even)) * ticksPerRadian;
            for (int row = 0; row <= middle; row++) {
                double light = WIDTHS[row] * density;
                for (int disc = 0; step <= STEPS_NEAR && disc < DISCS.length; disc++) {
                    if (DISCS[disc] > ACROSS[row]) {
                        double half = Math.sqrt(DISCS[disc] * DISCS[disc] - ACROSS[row] * ACROSS[row]) * ticksPerRadian;
                        light += ADDS[disc] * (AccelerationSkyRules.seen(since + half, tail, even) - AccelerationSkyRules.seen(since - half, tail, even));
                    }
                }
                double alpha = (1.0D - Math.exp(-light * gain)) * round;
                for (int side = -1; side <= 1; side += 2) {
                    int column = middle + side * row;
                    double x = Math.sin(side * ACROSS[row]);
                    double y = Math.cos(ACROSS[row]) * Math.cos(angle);
                    // nothing below the horizon
                    double height = x * Math.sin(tilt) + y * Math.cos(tilt);
                    ALPHAS[step][column] = (float) alpha * AccelerationSkyRules.smooth((float) ((height + 0.02D) / 0.05D));
                    Vector3f place = PLACES[step][column];
                    if (place == null) {
                        place = new Vector3f();
                        PLACES[step][column] = place;
                    }
                    POSE.transformPosition(place.set(100.0F * (float) x, 100.0F * (float) y, 100.0F * (float) (Math.cos(ACROSS[row]) * Math.sin(angle))));
                    isSeen = isSeen || ALPHAS[step][column] > ASKS_FROM_ALPHA && isWellInView(TO_SCREEN.transform(new Vector4f(place, 1.0F)));
                }
            }
        }
        return isSeen;
    }

    private static void strip() {
        BufferBuilder builder = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        for (int step = 0; step + 1 < ALPHAS.length; step++) {
            for (int column = 0; column + 1 < ALPHAS[step].length; column++) {
                corner(builder, step + 1, column);
                corner(builder, step + 1, column + 1);
                corner(builder, step, column + 1);
                corner(builder, step, column);
            }
        }
        RenderSystem.setShaderTexture(0, shades());
        BufferUploader.drawWithShader(builder.buildOrThrow());
    }

    private static void corner(BufferBuilder builder, int step, int column) {
        double shade = Math.max(0.0D, 1.0D + Math.log(Math.max(1.0E-9D, ALPHAS[step][column])) / DARKEST);
        builder.addVertex(PLACES[step][column]).setUv((float) ((0.5D + shade * (SHADES - 1)) / SHADES), 0.5F);
    }

    // white, from nothing on the left over e^-DARKEST to all of it on the right
    private static int shades() {
        if (shades == 0) {
            FloatBuffer texels = MemoryUtil.memAllocFloat(SHADES * 4);
            try {
                for (int shade = 0; shade < SHADES; shade++) {
                    texels.put(1.0F).put(1.0F).put(1.0F)
                            .put(shade == 0 ? 0.0F : (float) Math.exp((shade / (SHADES - 1.0D) - 1.0D) * DARKEST));
                }
                texels.flip();
                int texture = GL45C.glCreateTextures(GL45C.GL_TEXTURE_2D);
                GL45C.glTextureStorage2D(texture, 1, GL45C.GL_RGBA16F, SHADES, 1);
                GL45C.glTextureParameteri(texture, GL45C.GL_TEXTURE_MIN_FILTER, GL45C.GL_LINEAR);
                GL45C.glTextureParameteri(texture, GL45C.GL_TEXTURE_MAG_FILTER, GL45C.GL_LINEAR);
                GL45C.glTextureParameteri(texture, GL45C.GL_TEXTURE_WRAP_S, GL45C.GL_CLAMP_TO_EDGE);
                GL45C.glTextureParameteri(texture, GL45C.GL_TEXTURE_WRAP_T, GL45C.GL_CLAMP_TO_EDGE);
                StarTrails.readFromTheStart();
                GL45C.glTextureSubImage2D(texture, 0, 0, 0, SHADES, 1, GL45C.GL_RGBA, GL45C.GL_FLOAT, texels);
                shades = texture;
            }
            finally {
                MemoryUtil.memFree(texels);
            }
        }
        return shades;
    }

    // count places from first / last to 1 of the way to WIDEST, closer together in the middle
    private static double[] spread(int count, int first, int last, double power) {
        double[] places = new double[count];
        for (int i = 0; i < count; i++) {
            places[i] = WIDEST * Math.pow((i + first) / (double) last, power);
        }
        return places;
    }

    private static double[] widths() {
        double[] widths = new double[ACROSS.length];
        for (int row = 0; row < ACROSS.length; row++) {
            for (int disc = 0; disc < DISCS.length; disc++) {
                if (DISCS[disc] > ACROSS[row]) {
                    widths[row] += ADDS[disc] * 2.0D * Math.sqrt(DISCS[disc] * DISCS[disc] - ACROSS[row] * ACROSS[row]);
                }
            }
        }
        return widths;
    }

    private static double[] adds() {
        double[] adds = new double[DISCS.length];
        for (int disc = 0; disc < DISCS.length; disc++) {
            adds[disc] = light(disc) - (disc + 1 < DISCS.length ? light(disc + 1) : 0.0D);
        }
        return adds;
    }

    // between two of the discs' edges: an even core that ends within a little, so that the trail ends round, and a glow, faint, as the pack
    // gives its sun a bloom of its own
    private static double light(int disc) {
        double r = 0.5D * (DISCS[disc] + (disc == 0 ? 0.0D : DISCS[disc - 1]));
        // so steep that the bright head is no wider than the paler ring it runs along
        return 2.4D * Math.exp(-Math.pow(r * r / 0.0029D, 4.0D)) + (0.38D * Math.exp(-r / 0.040D) + 0.05D * Math.exp(-r / 0.10D))
                * (1.0D - AccelerationSkyRules.smooth((float) ((r - 0.10D) / 0.14D)));
    }

    /** On leaving a world: another pack may run in the next one. */
    static void release() {
        isThrownAway = false;
        if (query != 0) {
            GL33C.glDeleteQueries(query);
            query = 0;
            isAsked = false;
        }
        if (shades != 0) {
            GlStateManager._deleteTexture(shades);
            shades = 0;
        }
        SUN.close();
        MOON.close();
    }

    /** Vanilla's picture of a body, going as the body becomes its trail: with less and less alpha, by which alone every pack dims it. */
    private static final class Faded {
        private final ResourceLocation file;
        private final int columns;
        private final int rows;
        @Nullable private NativeImage picture;
        @Nullable private DynamicTexture shown;

        Faded(ResourceLocation file, int columns, int rows) {
            this.file = file;
            this.columns = columns;
            this.rows = rows;
        }

        void read(ResourceProvider resources) {
            close();
            if (picture != null) {
                picture.close();
                picture = null;
            }
            try (InputStream stream = resources.open(file)) {
                picture = NativeImage.read(stream);
            }
            catch (IOException | RuntimeException failure) {
                LOGGER.warn("The picture {} could not be read; under a shader pack the racing sun is drawn over its picture.", file, failure);
            }
        }

        boolean isThere() {
            return picture != null;
        }

        void draw(Matrix4fc sky, int column, int row, float share, boolean isMoon) {
            NativeImage all = picture;
            if (all == null) {
                return;
            }
            int width = all.getWidth() / columns;
            int height = all.getHeight() / rows;
            DynamicTexture texture = shown;
            if (texture == null) {
                texture = new DynamicTexture(width, height, false);
                shown = texture;
            }
            NativeImage pixels = texture.getPixels();
            if (pixels == null) {
                return;
            }
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    int texel = all.getPixelRGBA(column * width + x, row * height + y);
                    pixels.setPixelRGBA(x, y, Math.round((texel >>> 24) * share) << 24 | texel & 0xFFFFFF);
                }
            }
            texture.upload();
            RenderSystem.setShaderTexture(0, texture.getId());
            BufferBuilder builder = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            Matrix4f pose = new Matrix4f(sky);
            // the corners LevelRenderer.renderSky gives them
            if (isMoon) {
                builder.addVertex(pose, -20.0F, -100.0F, 20.0F).setUv(1.0F, 1.0F);
                builder.addVertex(pose, 20.0F, -100.0F, 20.0F).setUv(0.0F, 1.0F);
                builder.addVertex(pose, 20.0F, -100.0F, -20.0F).setUv(0.0F, 0.0F);
                builder.addVertex(pose, -20.0F, -100.0F, -20.0F).setUv(1.0F, 0.0F);
            }
            else {
                builder.addVertex(pose, -30.0F, 100.0F, -30.0F).setUv(0.0F, 0.0F);
                builder.addVertex(pose, 30.0F, 100.0F, -30.0F).setUv(1.0F, 0.0F);
                builder.addVertex(pose, 30.0F, 100.0F, 30.0F).setUv(1.0F, 1.0F);
                builder.addVertex(pose, -30.0F, 100.0F, 30.0F).setUv(0.0F, 1.0F);
            }
            BufferUploader.drawWithShader(builder.buildOrThrow());
        }

        void close() {
            if (shown != null) {
                shown.close();
                shown = null;
            }
        }
    }
}
