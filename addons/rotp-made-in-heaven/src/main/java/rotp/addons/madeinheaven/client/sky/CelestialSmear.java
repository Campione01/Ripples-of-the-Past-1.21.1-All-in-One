package rotp.addons.madeinheaven.client.sky;

import static org.lwjgl.opengl.GL45C.GL_TEXTURE_HEIGHT;
import static org.lwjgl.opengl.GL45C.GL_TEXTURE_WIDTH;
import static org.lwjgl.opengl.GL45C.GL_VIEWPORT;
import static org.lwjgl.opengl.GL45C.glGetIntegerv;
import static org.lwjgl.opengl.GL45C.glGetTextureLevelParameteri;

import java.io.IOException;
import java.io.InputStream;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.IntBuffer;
import java.util.Arrays;

import javax.annotation.Nullable;

import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.system.MemoryStack;
import org.slf4j.Logger;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;

import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.client.render.ClientSkyRenderers;
import rotp.core.api.client.render.ShaderPackPrograms;
import rotp.core.client.cosmos.CosmosCompositeHooks;
import rotp.core.client.cosmos.CosmosDepthMask;
import rotp.core.client.cosmos.CosmosPackRoute;
import rotp.core.client.cosmos.CosmosPackRouter;
import rotp.core.client.cosmos.CosmosRenderExtent;
import rotp.core.client.cosmos.CosmosShellDepth;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import rotp.addons.madeinheaven.client.cinematic.CriticalPointClient;
import rotp.addons.madeinheaven.client.cinematic.GpuPassTimer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceProvider;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * The sun and the moon as an eye sees them race (PFB-17, program rotp_mih:celestial_smear): vanilla's own pictures while the day runs
 * slowly, then a round light with the trail of its motion behind it, and a ring once the days run into one another. Without shaders
 * AccelerationSkyRenderer draws it as the sky's sun and moon. Under a shader pack that keeps vanilla's sun it is SunRing that draws, into
 * the pack's own picture. A pack that draws a sun of its own has only one a frame, in one place: the colour of that one is noted while it
 * still goes round (SunLook), the sky's depth is copied before the pack's composites, and the trail is laid into the finished picture
 * where the sky shows, along the pack's sun path; the pack's sun, which rests by then (SunRest), is smaller than the ring's white core.
 * Over a mod's own sky only the round trail is added, with or without a pack, and never vanilla's pictures: that sky has its own sun.
 */
@OnlyIn(Dist.CLIENT)
public final class CelestialSmear {
    private static final Logger LOGGER = LogUtils.getLogger();
    static final ResourceLocation SUN = ResourceLocation.withDefaultNamespace("textures/environment/sun.png");
    static final ResourceLocation MOON = ResourceLocation.withDefaultNamespace("textures/environment/moon_phases.png");
    static final ResourceLocation MOON_MEAN = MadeInHeavenAddon.id("dynamic/moon_mean");
    /** The sky's depth: what nothing was drawn over. */
    private static final int SKY_BITS = CosmosShellDepth.bits(1.0F);
    private static final CosmosDepthMask SKY = new CosmosDepthMask(SKY_BITS);
    private static final SkyBackdrop BACKDROP = new SkyBackdrop();
    private static final MethodHandle PATH_ROTATION = pathRotationHandle();
    private static final GpuPassTimer TIMER = new GpuPassTimer("celestial_smear");
    private static final Matrix4f IDENTITY = new Matrix4f();
    private static final Matrix4f INVERSE = new Matrix4f();
    private static final Matrix4f VIEW_PROJECTION = new Matrix4f();
    private static final Vector3f PACK_SUN = new Vector3f();
    private static final SunLook LOOK = new SunLook();
    private static final double[] WIDTHS = SunProfile.widths();
    @Nullable private static ShaderInstance program;
    @Nullable private static ShaderInstance lookProgram;
    @Nullable private static VertexBuffer screen;
    private static boolean meanMoon;
    @Nullable private static Object notedPack;
    private static boolean wanted;
    private static boolean captured;
    private static boolean faulted;
    private static boolean loggedFault;

    private CelestialSmear() {}

    /** At client construction. */
    public static void register() {
        CosmosCompositeHooks.register(MadeInHeavenAddon.id("celestial_smear_sky"), CelestialSmear::beforeComposites);
    }

    /** With every resource reload: the program, and the moon's mean phase from the moon texture now in use. */
    public static void onRegisterShaders(RegisterShadersEvent event) {
        program = null;
        lookProgram = null;
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), MadeInHeavenAddon.id("celestial_smear"),
                    DefaultVertexFormat.POSITION), loaded -> program = loaded);
            event.registerShader(new ShaderInstance(event.getResourceProvider(), MadeInHeavenAddon.id("sun_look"),
                    DefaultVertexFormat.POSITION), loaded -> lookProgram = loaded);
        }
        catch (IOException | RuntimeException failure) {
            LOGGER.error("Unable to load the smear of the sun and the moon; the accelerating sky keeps vanilla's.", failure);
        }
        meanMoon = buildMeanMoon(event.getResourceProvider());
        SunRing.reload(event.getResourceProvider());
    }

    /** Whether the smear can draw: the sky without shaders only takes vanilla's place with it. */
    static boolean ready() {
        return program != null;
    }

    /** As the sky's sun and moon, without shaders: added over the sky drawn so far. */
    static void drawSky(Matrix4fc view, Matrix4fc projection, float clear) {
        TIMER.begin();
        try {
            draw(view, projection, 0, 0, 0, 0.0F, 0, clear, true);
        }
        finally {
            TIMER.end();
        }
    }

    /** At AFTER_SKY without shaders: the round trail over the finished sky of a mod, before the world is drawn. */
    static void addRing(RenderLevelStageEvent event, ClientLevel level) {
        if (CosmosPackRouter.general() != CosmosPackRoute.NO_SHADERS || program == null || !addsRing(level)) {
            return;
        }
        float clear = 1.0F - level.getRainLevel(event.getPartialTick().getGameTimeDeltaPartialTick(false));
        TIMER.begin();
        try {
            draw(event.getModelViewMatrix(), event.getProjectionMatrix(), 0, 0, 0, 0.0F, 0, clear, false);
        }
        finally {
            TIMER.end();
        }
    }

    /**
     * At AFTER_SKY under a shader pack: whether the frame is for the trail over the finished picture, or for a look at the pack's own sun.
     * SunRing only stands in for the sun of vanilla's overworld sky, so over a mod's sky the trail always comes this way.
     */
    static void afterSky(ClientLevel level) {
        wanted = CosmosPackRouter.general() != CosmosPackRoute.NO_SHADERS && !faulted && program != null
                && (shows(level) && !SunRing.isInThePack() || addsRing(level)) && CosmosDepthMask.supported();
    }

    /** At AFTER_LEVEL, over the final image of a pack that draws its own sun: a look at that one, then its trail where the sky shows. */
    static void renderOverPack(RenderLevelStageEvent event) {
        boolean paint = wanted && captured && !faulted;
        wanted = false;
        captured = false;
        ClientLevel level = Minecraft.getInstance().level;
        if (!paint || level == null || SKY.copy() == 0) {
            return;
        }
        boolean isOverworlds = shows(level);
        if (!isOverworlds && !addsRing(level)) {
            return;
        }
        float clear = 1.0F - level.getRainLevel(event.getPartialTick().getGameTimeDeltaPartialTick(false));
        VIEW_PROJECTION.set(event.getProjectionMatrix()).mul(event.getModelViewMatrix());
        double angle = SkyClock.presentedTimeOfDay() * Math.PI * 2.0D;
        double tilt = Math.toRadians(pathRotation());
        PACK_SUN.set((float) -Math.sin(angle), (float) (Math.cos(angle) * Math.cos(tilt)), (float) (-Math.cos(angle) * Math.sin(tilt)));
        // a mod's sun would go into the notes the overworld's trail takes its colour from
        boolean looks = isOverworlds && lookProgram != null && SkyClock.standing() == 0.0F && clear == 1.0F
                && SunLook.isInView(VIEW_PROJECTION, PACK_SUN);
        boolean trails = SkyClock.roundness() > 0.0F && clear > 0.0F;
        if (!looks && !trails) {
            return;
        }
        Object pack = ClientRenderCompatibility.shaderPackPrograms("minecraft:overworld").map(ShaderPackPrograms::packKey).orElse(null);
        if (pack != notedPack) {
            notedPack = pack;
            LOOK.forget();
        }
        TIMER.begin();
        try {
            // over a pack's picture its clouds are sky pixels too: the program fades the trail where the picture is cloud
            int backdrop = BACKDROP.capture();
            if (trails) {
                draw(event.getModelViewMatrix(), event.getProjectionMatrix(), SKY.copy(), SKY.width(), SKY.height(),
                        pathRotation(), backdrop, clear, false);
            }
            // for the next frame: before the trail, the whole of it would wait for these few pixels
            if (lookProgram != null && backdrop != 0) {
                LOOK.note(lookProgram, screen(), VIEW_PROJECTION, SKY.copy(), SKY.width(), SKY.height(), SKY_BITS, backdrop, PACK_SUN, looks);
            }
        }
        finally {
            TIMER.end();
        }
    }

    /** The acceleration's time runs here, under vanilla's overworld sky and no sky drawn in its place. */
    static boolean shows(ClientLevel level) {
        return SkyClock.running(level) && way(level) == AccelerationSkyRules.SkyWay.IN_PLACE;
    }

    // It runs under a mod's own sky, and the trail begins to be round: before that a second sun would stand beside the mod's.
    private static boolean addsRing(ClientLevel level) {
        return SkyClock.running(level) && SkyClock.roundness() > 0.0F && way(level) == AccelerationSkyRules.SkyWay.RING_ADDED
                && !isInFog(level);
    }

    // Where the dimension's own thick fog or a boss's stands, LevelRenderer draws no sky; it asks with the camera's x and y.
    private static boolean isInFog(ClientLevel level) {
        Minecraft minecraft = Minecraft.getInstance();
        Vec3 camera = minecraft.gameRenderer.getMainCamera().getPosition();
        return level.effects().isFoggyAt(Mth.floor(camera.x), Mth.floor(camera.y))
                || minecraft.gui.getBossOverlay().shouldCreateWorldFog();
    }

    // A pack's blindness or lava fog leaves the depth of the sky, so the camera is asked as the sky renderer asks it.
    private static AccelerationSkyRules.SkyWay way(ClientLevel level) {
        return AccelerationSkyRules.skyWay(AccelerationSkyRenderer.vanillaSky(level),
                level.effects().skyType() == DimensionSpecialEffects.SkyType.NORMAL,
                CriticalPointClient.hidesWorld() || ClientSkyRenderers.suppressesClouds(level)
                        || AccelerationSkyRenderer.skyHidden(Minecraft.getInstance().gameRenderer.getMainCamera()));
    }

    // The core's pre-composite hook: a copy of the depth, which says where only sky is.
    private static void beforeComposites() {
        if (!wanted || faulted) {
            return;
        }
        RenderSystem.assertOnRenderThread();
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer viewport = stack.mallocInt(4);
            glGetIntegerv(GL_VIEWPORT, viewport);
            int x = viewport.get(0);
            int y = viewport.get(1);
            int width = viewport.get(2);
            int height = viewport.get(3);
            int[] scaled = CosmosRenderExtent.scaledOrNull(width, height);
            if (scaled != null) {
                width = scaled[0];
                height = scaled[1];
            }
            else if (CosmosRenderExtent.unavailable()) {
                throw new IllegalStateException("the render extent is unavailable");
            }
            int depth = Minecraft.getInstance().getMainRenderTarget().getDepthTextureId();
            if (depth <= 0 || width <= 0 || height <= 0 || x < 0 || y < 0
                    || x + width > glGetTextureLevelParameteri(depth, 0, GL_TEXTURE_WIDTH)
                    || y + height > glGetTextureLevelParameteri(depth, 0, GL_TEXTURE_HEIGHT)) {
                throw new IllegalStateException("the world's viewport is outside its depth texture");
            }
            SKY.capture(depth, x, y, width, height, 1.0F, false, viewport, stack);
            captured = true;
        }
        catch (RuntimeException | LinkageError failure) {
            faulted = true;
            if (!loggedFault) {
                loggedFault = true;
                LOGGER.warn("The sun's smear cannot find the sky under this shader pack; it goes without it.", failure);
            }
        }
    }

    /**
     * @param backdrop    a copy of the finished picture under a shader pack, into which the trail is laid; else 0, and it is added
     * @param hasPictures vanilla's sun and moon are drawn too as far as they are not the round trail yet: the sky has no others
     */
    private static void draw(Matrix4fc view, Matrix4fc projection, int mask, int maskWidth, int maskHeight,
            float pathDegrees, int backdrop, float light, boolean hasPictures) {
        ShaderInstance shader = program;
        if (shader == null || !(light > 0.0F)) {
            return;
        }
        double end = SkyClock.dayTime();
        double turns = SkyCycle.turns(end);
        double tail = SkyClock.tail();
        double hz = AccelerationSkyRules.tailHz(tail);
        long day = (long) Math.floor(end / SkyCycle.DAY_TICKS);
        int phase = (int) Math.floorMod(day, 8L);
        double tilt = Math.toRadians(pathDegrees);
        TextureManager textures = Minecraft.getInstance().getTextureManager();
        AbstractTexture moon = textures.getTexture(MOON);
        try {
            shader.safeGetUniform("InvViewProj").set(INVERSE.set(projection).mul(view).invert());
            shader.safeGetUniform("Widths").set((float) WIDTHS[0], (float) WIDTHS[1], (float) WIDTHS[2]);
            shader.safeGetUniform("MaskSize").set((float) maskWidth, (float) maskHeight);
            shader.safeGetUniform("UseMask").set(mask != 0 ? 1 : 0);
            shader.safeGetUniform("UseBackdrop").set(backdrop != 0 ? 1 : 0);
            shader.safeGetUniform("UsePictures").set(hasPictures ? 1 : 0);
            shader.safeGetUniform("MarkerA").set(SKY_BITS);
            shader.safeGetUniform("MarkerB").set(SKY_BITS);
            shader.safeGetUniform("PathE1").set(-1.0F, 0.0F, 0.0F);
            shader.safeGetUniform("PathE2").set(0.0F, (float) Math.cos(tilt), (float) -Math.sin(tilt));
            shader.safeGetUniform("AngleNow").set((float) ((turns - Math.floor(turns)) * Math.PI * 2.0D));
            shader.safeGetUniform("DayNow").set((float) SkyCycle.sinceNoon(turns));
            shader.safeGetUniform("Tail").set((float) Math.max(1.0D, tail));
            shader.safeGetUniform("Even").set(AccelerationSkyRules.evenness(hz));
            shader.safeGetUniform("Round").set(SkyClock.roundness());
            shader.safeGetUniform("Reach").set((float) (Math.min(1.0D, hz * AccelerationSkyRules.PERSISTENCE_SECONDS) * Math.PI * 2.0D));
            shader.safeGetUniform("SunAt").set(PACK_SUN.x, PACK_SUN.y, PACK_SUN.z);
            shader.safeGetUniform("MoonCell").set((phase % 4) / 4.0F, (phase / 4 % 2) / 2.0F);
            shader.safeGetUniform("MoonMix").set(meanMoon ? SkyClock.averaging() : 0.0F);
            shader.safeGetUniform("Light").set(light);
            shader.setSampler("Sun", textures.getTexture(SUN));
            shader.setSampler("Moon", moon);
            shader.setSampler("MoonMean", meanMoon ? textures.getTexture(MOON_MEAN) : moon);
            shader.setSampler("Look", backdrop != 0 ? LOOK.notes() : moon);
            shader.setSampler("Profile", backdrop != 0 ? LOOK.profile() : moon);
            pass(shader, mask, backdrop);
        }
        catch (RuntimeException | LinkageError failure) {
            if (!loggedFault) {
                loggedFault = true;
                LOGGER.warn("The sun's smear could not draw; the sky goes without it.", failure);
            }
        }
    }

    // One screen-covering triangle, its light added or, over a backdrop, the whole of its picture; the state is put back afterwards, also
    // when the draw throws.
    static void pass(ShaderInstance shader, int mask, int backdrop) {
        boolean depthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        int previousMask = RenderSystem.getShaderTexture(0);
        int previousBackdrop = RenderSystem.getShaderTexture(1);
        VertexBuffer triangle = screen();
        try {
            RenderSystem.setShaderTexture(0, mask);
            RenderSystem.setShaderTexture(1, backdrop);
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE,
                    backdrop != 0 ? GlStateManager.DestFactor.ZERO : GlStateManager.DestFactor.ONE);
            triangle.bind();
            triangle.drawWithShader(IDENTITY, IDENTITY, shader);
        }
        finally {
            VertexBuffer.unbind();
            RenderSystem.setShaderTexture(0, previousMask);
            RenderSystem.setShaderTexture(1, previousBackdrop);
            RenderSystem.depthMask(true);
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            if (depthTest) {
                RenderSystem.enableDepthTest();
            }
            if (cull) {
                RenderSystem.enableCull();
            }
        }
    }

    private static VertexBuffer screen() {
        VertexBuffer triangle = screen;
        if (triangle == null) {
            BufferBuilder builder = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION);
            builder.addVertex(-1.0F, -1.0F, 0.0F);
            builder.addVertex(3.0F, -1.0F, 0.0F);
            builder.addVertex(-1.0F, 3.0F, 0.0F);
            triangle = new VertexBuffer(VertexBuffer.Usage.STATIC);
            triangle.bind();
            triangle.upload(builder.buildOrThrow());
            VertexBuffer.unbind();
            screen = triangle;
        }
        return triangle;
    }

    // The mean light of the eight phases of the moon texture in use, texel by texel, as the nights blur into one moon:
    // each phase's colour by its alpha, as vanilla adds it, and opaque.
    private static boolean buildMeanMoon(ResourceProvider resources) {
        try (InputStream stream = resources.open(MOON); NativeImage atlas = NativeImage.read(stream)) {
            int width = atlas.getWidth() / 4;
            int height = atlas.getHeight() / 2;
            if (width <= 0 || height <= 0) {
                return false;
            }
            NativeImage mean = new NativeImage(width, height, false);
            boolean owned = false;
            try {
                int[] sum = new int[3];
                for (int y = 0; y < height; y++) {
                    for (int x = 0; x < width; x++) {
                        Arrays.fill(sum, 0);
                        for (int phase = 0; phase < 8; phase++) {
                            int texel = atlas.getPixelRGBA(x + phase % 4 * width, y + phase / 4 * height);
                            int alpha = texel >>> 24;
                            for (int channel = 0; channel < 3; channel++) {
                                sum[channel] += (texel >>> (channel * 8) & 0xFF) * alpha;
                            }
                        }
                        int packed = 0xFF000000;
                        for (int channel = 0; channel < 3; channel++) {
                            packed |= (sum[channel] + 1020) / 2040 << (channel * 8);
                        }
                        mean.setPixelRGBA(x, y, packed);
                    }
                }
                DynamicTexture texture = new DynamicTexture(mean);
                owned = true;
                Minecraft.getInstance().getTextureManager().register(MOON_MEAN, texture);
            }
            finally {
                if (!owned) {
                    mean.close();
                }
            }
            return true;
        }
        catch (IOException | RuntimeException failure) {
            LOGGER.warn("The moon's mean phase could not be made; the smeared moon keeps its current phase.", failure);
            return false;
        }
    }

    /** The running shader pack's sun path rotation in degrees, through the core; 0 without a pack. */
    static float pathRotation() {
        if (PATH_ROTATION == null) {
            return 0.0F;
        }
        try {
            float degrees = (float) PATH_ROTATION.invokeExact();
            return Float.isFinite(degrees) ? degrees : 0.0F;
        }
        catch (Throwable failure) {
            if (failure instanceof Error error && !(error instanceof LinkageError)) {
                throw error;
            }
            return 0.0F;
        }
    }

    // Looked up when the class loads, so that a core from before the sun path API still smears on vanilla's path.
    @Nullable
    private static MethodHandle pathRotationHandle() {
        try {
            return MethodHandles.publicLookup().findStatic(ClientRenderCompatibility.class, "shaderSunPathRotation",
                    MethodType.methodType(float.class));
        }
        catch (ReflectiveOperationException | LinkageError absent) {
            LOGGER.info("The core has no shader sun path yet: the sun's smear follows vanilla's path under shader packs.");
            return null;
        }
    }

    /** On leaving a world: nothing of a frame is kept, and the copies and the screen triangle go. */
    public static void release() {
        RenderSystem.assertOnRenderThread();
        wanted = false;
        captured = false;
        faulted = false;
        notedPack = null;
        SKY.close();
        BACKDROP.close();
        LOOK.close();
        SunRing.release();
        if (screen != null) {
            screen.close();
            screen = null;
        }
    }
}
