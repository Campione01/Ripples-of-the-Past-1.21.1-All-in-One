package rotp.addons.madeinheaven.client.sky;

import java.io.IOException;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

import javax.annotation.Nullable;

import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.lwjgl.opengl.GL45C;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.logging.LogUtils;

import rotp.core.api.client.render.ClientStarField;
import rotp.core.api.client.render.ClientStarFields;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.RandomSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;

/**
 * The stars' trails while the sky races, without a shader pack (PFB-17, program rotp_mih:star_trails): the same stars the sky has, vanilla's
 * or those of a new universe, each with an arc behind it that closes to a circle, as a long exposure shows them. The brightest ones lie in
 * a small texture, sorted into belts round the axis the sky turns about; it is filled again only when the sky gets other stars.
 */
@OnlyIn(Dist.CLIENT)
final class StarTrails {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int BELTS = 512;
    private static final int MOST_IN_A_BELT = 6;
    private static final int MOST_STARS = 900;
    /** LevelRenderer.drawStars: its seed, how many it tries, and the smallest and largest star. */
    private static final long VANILLA_SEED = 10842L;
    private static final int VANILLA_TRIES = 1500;
    private static final float VANILLA_SMALLEST = 0.15F;
    private static final float VANILLA_SPREAD = 0.1F;
    private static final Matrix4f INVERSE = new Matrix4f();
    @Nullable private static ShaderInstance program;
    private static int table;
    @Nullable private static Long tableKey;
    private static boolean loggedFault;

    /** @param angle from noon's zenith along the sky's turn; @param along its place on the axis, -1 to 1; @param light 0 to 1 */
    private record Placed(float angle, float along, float light, int rgb) {}

    private StarTrails() {}

    static void onRegisterShaders(RegisterShadersEvent event) {
        program = null;
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), MadeInHeavenAddon.id("star_trails"),
                    DefaultVertexFormat.POSITION), loaded -> program = loaded);
        }
        catch (IOException | RuntimeException failure) {
            LOGGER.error("Unable to load the stars' trails; the accelerating sky goes without them.", failure);
        }
    }

    static boolean ready() {
        return program != null;
    }

    /** Adds the trails to the sky drawn so far. @param brightness of the stars now, as the sky has it */
    static void draw(ClientLevel level, Matrix4fc view, Matrix4fc projection, float brightness) {
        ShaderInstance shader = program;
        double hz = AccelerationSkyRules.tailHz(SkyClock.tail());
        float light = brightness * AccelerationSkyRules.starTrailLight(hz);
        if (shader == null || !(light > 1.0F / 512.0F)) {
            return;
        }
        try {
            int stars = table(level);
            double turns = SkyCycle.turns(SkyClock.dayTime());
            shader.safeGetUniform("InvViewProj").set(INVERSE.set(projection).mul(view).invert());
            shader.safeGetUniform("AngleNow").set((float) ((turns - Math.floor(turns)) * Math.PI * 2.0D));
            shader.safeGetUniform("Reach").set((float) (hz * AccelerationSkyRules.PERSISTENCE_SECONDS * Math.PI * 2.0D));
            shader.safeGetUniform("Even").set(AccelerationSkyRules.evenness(hz));
            shader.safeGetUniform("Light").set(light);
            shader.safeGetUniform("Glare").set(SkyClock.averaging());
            shader.setSampler("Stars", stars);
            CelestialSmear.pass(shader, 0, 0);
        }
        catch (RuntimeException | LinkageError failure) {
            if (!loggedFault) {
                loggedFault = true;
                LOGGER.warn("The stars' trails could not be drawn; the sky goes without them.", failure);
            }
        }
    }

    private static int table(ClientLevel level) {
        ClientStarFields.Active field = ClientStarFields.resolve(level);
        Long key = field != null ? field.key() : null;
        if (table == 0 || !Objects.equals(key, tableKey)) {
            List<ClientStarField.Star> stars = field != null ? ClientStarFields.drawableStars(field) : List.of();
            upload(placed(stars.isEmpty() ? vanillaStars() : stars));
            tableKey = key;
        }
        return table;
    }

    // The stars LevelRenderer.drawStars makes, in its order.
    private static List<ClientStarField.Star> vanillaStars() {
        RandomSource random = RandomSource.create(VANILLA_SEED);
        List<ClientStarField.Star> stars = new ArrayList<>();
        for (int i = 0; i < VANILLA_TRIES; i++) {
            float x = random.nextFloat() * 2.0F - 1.0F;
            float y = random.nextFloat() * 2.0F - 1.0F;
            float z = random.nextFloat() * 2.0F - 1.0F;
            float size = VANILLA_SMALLEST + random.nextFloat() * VANILLA_SPREAD;
            float length = x * x + y * y + z * z;
            if (length > 0.010000001F && length < 1.0F) {
                stars.add(new ClientStarField.Star(x, y, z, size, (float) (random.nextDouble() * Math.PI * 2.0D), 0xFFFFFFFF));
            }
        }
        return stars;
    }

    // The brightest first. In a real sky a few stars outshine all others, and only their trails are seen one by one.
    private static List<Placed> placed(List<ClientStarField.Star> stars) {
        List<ClientStarField.Star> sorted = new ArrayList<>(stars);
        sorted.sort(Comparator.comparingDouble((ClientStarField.Star star) -> magnitude(star)).reversed());
        List<Placed> placed = new ArrayList<>();
        for (int i = 0; i < Math.min(MOST_STARS, sorted.size()); i++) {
            ClientStarField.Star star = sorted.get(i);
            double length = Math.sqrt(star.x() * star.x() + star.y() * star.y() + star.z() * star.z());
            int most = Math.max(1, Math.max(star.argb() >> 16 & 0xFF, Math.max(star.argb() >> 8 & 0xFF, star.argb() & 0xFF)));
            int rgb = (star.argb() >> 16 & 0xFF) * 255 / most << 16 | (star.argb() >> 8 & 0xFF) * 255 / most << 8 | (star.argb() & 0xFF) * 255 / most;
            placed.add(new Placed((float) Math.atan2(star.z(), star.y()), (float) (star.x() / length),
                    AccelerationSkyRules.starLight(i / (double) sorted.size()), rgb));
        }
        return placed;
    }

    private static double magnitude(ClientStarField.Star star) {
        int argb = star.argb();
        return star.size() * star.size() * (argb >>> 24) * ((argb >> 16 & 0xFF) + (argb >> 8 & 0xFF) + (argb & 0xFF));
    }

    private static void upload(List<Placed> stars) {
        int[] counts = new int[BELTS];
        FloatBuffer texels = MemoryUtil.memCallocFloat(BELTS * MOST_IN_A_BELT * 4);
        try {
            for (Placed star : stars) {
                int belt = Math.min(BELTS - 1, (int) ((star.along() * 0.5F + 0.5F) * BELTS));
                if (counts[belt] < MOST_IN_A_BELT) {
                    int at = (belt * MOST_IN_A_BELT + counts[belt]++) * 4;
                    texels.put(at, star.angle()).put(at + 1, star.along()).put(at + 2, star.light()).put(at + 3, star.rgb() + 1.0F);
                }
            }
            if (table == 0) {
                table = GL45C.glCreateTextures(GL45C.GL_TEXTURE_2D);
                GL45C.glTextureStorage2D(table, 1, GL45C.GL_RGBA32F, MOST_IN_A_BELT, BELTS);
                GL45C.glTextureParameteri(table, GL45C.GL_TEXTURE_MIN_FILTER, GL45C.GL_NEAREST);
                GL45C.glTextureParameteri(table, GL45C.GL_TEXTURE_MAG_FILTER, GL45C.GL_NEAREST);
            }
            readFromTheStart();
            GL45C.glTextureSubImage2D(table, 0, 0, 0, MOST_IN_A_BELT, BELTS, GL45C.GL_RGBA, GL45C.GL_FLOAT, texels);
        }
        finally {
            MemoryUtil.memFree(texels);
        }
    }

    /** Vanilla's pictures leave the place in a buffer they were read from; ours are read whole. */
    static void readFromTheStart() {
        GlStateManager._pixelStore(GL45C.GL_UNPACK_ROW_LENGTH, 0);
        GlStateManager._pixelStore(GL45C.GL_UNPACK_SKIP_ROWS, 0);
        GlStateManager._pixelStore(GL45C.GL_UNPACK_SKIP_PIXELS, 0);
        GlStateManager._pixelStore(GL45C.GL_UNPACK_ALIGNMENT, 4);
    }

    /** On leaving a world. */
    static void release() {
        RenderSystem.assertOnRenderThread();
        if (table != 0) {
            GlStateManager._deleteTexture(table);
            table = 0;
        }
        tableKey = null;
    }
}
