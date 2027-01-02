package rotp.addons.twoh.client.realm;

import rotp.addons.twoh.client.gl.GlUnpack;
import static org.lwjgl.opengl.GL30C.GL_RGBA32F;

import java.nio.FloatBuffer;
import java.util.function.Consumer;

import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.CanonFxConfig;
import rotp.addons.twoh.client.env.EnvHeaven;
import rotp.addons.twoh.client.fx.AscensionFx;
import rotp.addons.twoh.client.overwrite.looks.LookRenderer;
import rotp.core.client.cosmos.CosmosFinalPaint;
import rotp.core.client.cosmos.CosmosPicture;
import rotp.core.client.cosmos.CosmosShellDepth;
import rotp.core.client.util.functions.ClientUtil;

/**
 * The realm's background and floor marks, one fullscreen pass of {@code heaven_paint}: as the sky with no shader pack, and
 * over a pack's final image where the void shell's mask shows (REALM-FX.md 6.2). Sets the program's uniforms and its
 * textures from slot 2 on; slot 0 is the mask and slot 1 the pack's finished picture, which the core's final paint binds.
 */
@OnlyIn(Dist.CLIENT)
final class HeavenRealmPaint {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int DATA_TEXELS = 512;   // floor marks 0..47, the sky additions 64..397 (HeavenSky55.TEXELS)
    private static final Matrix4f INVERSE = new Matrix4f();
    private static final float[] DATA = new float[DATA_TEXELS * 4];
    private static final int FIRST_TEXTURE = 2;
    private static final int LAST_TEXTURE = 7;
    private static final CosmosPicture PICTURE = new CosmosPicture();
    private static final ResourceLocation SUN = ResourceLocation.withDefaultNamespace("textures/environment/sun.png");
    private static final ResourceLocation MOON = ResourceLocation.withDefaultNamespace("textures/environment/moon_phases.png");

    @Nullable private static ShaderInstance program;
    private static int dataTexture;
    private static FloatBuffer upload;
    private static boolean failed;
    private static boolean failureLogged;

    /** The mask of the general route; {@link #NONE} paints everywhere. */
    record Mask(int texture, int width, int height) {
        static final Mask NONE = new Mask(0, 0, 0);
    }

    private HeavenRealmPaint() {}

    static void setProgram(ShaderInstance shader) {
        program = shader;
        failed = false;
    }

    static boolean ready() {
        return program != null && !failed;
    }

    /** True while drawGlass runs the pass in its glass mode (render thread). */
    private static boolean glass;

    /**
     * The glass over what lies under the floor (the reality copy's underside), after the mist: the same program and
     * uniforms in its glass mode, over the scene's depth the mist read this frame.
     */
    static void drawGlass(ClientLevel level, Matrix4fc view, Matrix4fc projection, Vec3 camera, float partial,
                          Mask depth) {
        if (depth.texture() == 0 || camera.y <= HeavenRealm.FLOOR_TOP) {
            return;
        }
        glass = true;
        try {
            draw(level, view, projection, camera, partial, depth);
        } finally {
            glass = false;
        }
    }

    /** Draws the pass; false when the program is missing or the draw failed (logged once), so the caller falls back. */
    static boolean draw(ClientLevel level, Matrix4fc view, Matrix4fc projection, Vec3 camera, float partial, Mask mask) {
        ShaderInstance shader = program;
        if (shader == null || failed) {
            return false;
        }
        int[] previous = new int[LAST_TEXTURE + 1];
        for (int i = FIRST_TEXTURE; i <= LAST_TEXTURE; i++) previous[i] = RenderSystem.getShaderTexture(i);
        try {
            HeavenRealmState.Frame frame = HeavenRealmState.frame(level, camera, partial);
            Vec3 origin = HeavenRealm.origin(camera);
            int[] counts = HeavenFloorMarks.pack(level, camera, origin, partial, DATA);
            HeavenRealmState.Session sky = frame.session();
            boolean realistic = CanonFxConfig.realisticSkillEffects();
            boolean evolved = HeavenSky55.evolved();
            float seconds = ((level.getGameTime() % 72000L) + partial) / 20.0F;
            // no session yet: the star and the debris, no meteors or lightning
            double[] look = HeavenSky55.view(view, projection);
            int[] scheduled = HeavenSky55.pack(
                    sky == null ? 0 : HeavenSky55.sessionSeed(sky.arenaX(), sky.arenaZ(), sky.startGameTime()),
                    sky == null ? -1.0 : (level.getGameTime() - sky.startGameTime() + partial) / 20.0, seconds, realistic,
                    evolved, look, look[3], DATA);
            uploadData();
            RenderSystem.setShaderTexture(7, HeavenRealm.SKY_CUBE);
            RenderSystem.setShaderTexture(2, HeavenRealm.GALAXY);
            RenderSystem.setShaderTexture(3, HeavenRealm.GALAXY_WASH);
            RenderSystem.setShaderTexture(4, dataTexture);
            RenderSystem.setShaderTexture(5, SUN);
            RenderSystem.setShaderTexture(6, MOON);
            EnvHeaven.Veil veil = EnvHeaven.frame();
            boolean overPack = mask.texture() != 0 && !glass;
            Consumer<ShaderInstance> uniforms = s -> {
                s.safeGetUniform("InvViewProj").set(INVERSE.set(projection).mul(view).invert());
                s.safeGetUniform("CameraRel").set((float) (camera.x - origin.x), (float) (camera.y - origin.y),
                        (float) (camera.z - origin.z));
                s.safeGetUniform("FloorY").set(HeavenRealm.FLOOR_TOP - (float) origin.y);
                s.safeGetUniform("Time").set(seconds);
                s.safeGetUniform("UseMask").set(overPack ? 1 : 0);
                s.safeGetUniform("GlassMode").set(glass ? 1 : 0);
                s.safeGetUniform("MarkerA").set(CosmosShellDepth.bits(HeavenRealmShell.DEPTH));
                s.safeGetUniform("MarkerB").set(CosmosShellDepth.bits(HeavenRealmShell.READ_BACK_DEPTH));
                s.safeGetUniform("MaskSize").set((float) Math.max(1, mask.width()), (float) Math.max(1, mask.height()));
                HeavenRealmState.Session session = frame.session();
                if (session != null) {
                    s.safeGetUniform("Arena").set((float) (session.arenaX() - origin.x), (float) (session.arenaZ() - origin.z),
                            session.arenaRadius());
                    Vec3 caster = throne(level, session);
                    s.safeGetUniform("Clock").set((float) (caster.x - origin.x), (float) (caster.z - origin.z),
                            frame.clockRemaining(), 0.9F * AscensionFx.feetRing(session.casterId(), partial));
                } else {
                    s.safeGetUniform("Arena").set(0.0F, 0.0F, 0.0F);
                    s.safeGetUniform("Clock").set(0.0F, 0.0F, 0.0F, 0.0F);
                }
                s.safeGetUniform("Warn").set(frame.overtime(), frame.pulse(), frame.drainPhase(), frame.gather());
                s.safeGetUniform("Ending").set(frame.collapseLight(), frame.domeRadius(), 0.0F, 0.0F);
                Vec3 dome = frame.domeCenter();
                s.safeGetUniform("DomeCenter").set((float) (dome.x - origin.x), (float) (dome.y - origin.y),
                        (float) (dome.z - origin.z));
                s.safeGetUniform("Counts").set((float) counts[0], (float) counts[1], (float) counts[2]);
                s.safeGetUniform("Sky55").set(realistic ? 1.0F : 0.0F, (float) scheduled[0], (float) scheduled[1],
                        evolved ? 1.0F : 0.0F);
                s.safeGetUniform("Sky55More").set((float) scheduled[2], (float) scheduled[3]);
                veil(s, veil);
            };
            if (overPack) {
                PICTURE.take();
                CosmosFinalPaint.drawOver(shader, mask.texture(), PICTURE.texture(), uniforms);
            } else {
                CosmosFinalPaint.draw(shader, mask.texture(), 1.0F, uniforms);
            }
            return true;
        } catch (RuntimeException | LinkageError failure) {
            failed = true;
            if (!failureLogged) {
                failureLogged = true;
                LOGGER.warn("Heaven realm: the background pass failed; the plain fallback stays.", failure);
            }
            return false;
        } finally {
            for (int i = FIRST_TEXTURE; i <= LAST_TEXTURE; i++) RenderSystem.setShaderTexture(i, previous[i]);
        }
    }

    /** The environment rules' weather and day veil over the star ocean (ADDENDUM-52 section 3; EnvHeaven). */
    private static void veil(ShaderInstance s, EnvHeaven.Veil v) {
        s.safeGetUniform("EnvWeather").set(v.rain(), v.thunder(), v.flash(), v.day());
        s.safeGetUniform("EnvSky").set(v.sky()[0], v.sky()[1], v.sky()[2]);
        s.safeGetUniform("EnvFog").set(v.fog()[0], v.fog()[1], v.fog()[2]);
        s.safeGetUniform("EnvSunrise").set(v.sunrise()[0], v.sunrise()[1], v.sunrise()[2], v.sunrise()[3]);
        s.safeGetUniform("EnvFanX").set(v.fanX()[0], v.fanX()[1], v.fanX()[2]);
        s.safeGetUniform("EnvFanY").set(v.fanY()[0], v.fanY()[1], v.fanY()[2]);
        s.safeGetUniform("EnvFanZ").set(v.fanZ()[0], v.fanZ()[1], v.fanZ()[2]);
        s.safeGetUniform("EnvSunN").set(v.sunN()[0], v.sunN()[1], v.sunN()[2]);
        s.safeGetUniform("EnvSunX").set(v.sunX()[0], v.sunX()[1], v.sunX()[2]);
        s.safeGetUniform("EnvSunZ").set(v.sunZ()[0], v.sunZ()[1], v.sunZ()[2]);
        s.safeGetUniform("EnvMoon").set(v.moonUv()[0], v.moonUv()[1]);
        s.safeGetUniform("EnvFar").set(v.far());
    }

    /**
     * The throne ring stands under the caster. While he is out of sight it is at the arena's centre, and for everybody else
     * also while he is seen as a thing: it would tell which one he is.
     */
    private static Vec3 throne(ClientLevel level, HeavenRealmState.Session session) {
        var caster = level.getEntity(session.casterId());
        boolean shown = caster != null && (caster == Minecraft.getInstance().player || !LookRenderer.isSeenAsThing(caster));
        return shown ? caster.getPosition(ClientUtil.partialTick(caster)) : new Vec3(session.arenaX(), session.floorY(), session.arenaZ());
    }

    private static void uploadData() {
        if (dataTexture == 0) {
            dataTexture = GlStateManager._genTexture();
            GlStateManager._bindTexture(dataTexture);
            GL11C.glTexImage2D(GL11C.GL_TEXTURE_2D, 0, GL_RGBA32F, DATA_TEXELS, 1, 0, GL11C.GL_RGBA, GL11C.GL_FLOAT,
                    (FloatBuffer) null);
            GlStateManager._texParameter(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MIN_FILTER, GL11C.GL_NEAREST);
            GlStateManager._texParameter(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MAG_FILTER, GL11C.GL_NEAREST);
            upload = MemoryUtil.memAllocFloat(DATA.length);
        }
        upload.clear();
        upload.put(DATA).flip();
        GlStateManager._bindTexture(dataTexture);
        GlUnpack.texSubImage2D(GL11C.GL_TEXTURE_2D, 0, 0, 0, DATA_TEXELS, 1, GL11C.GL_RGBA, GL11C.GL_FLOAT, upload, 4);
    }

    /** The level is left: the copy of the picture, as large as the screen, is not kept outside the realm. */
    static void releasePicture() {
        PICTURE.close();
    }

    static void close() {
        RenderSystem.assertOnRenderThread();
        PICTURE.close();
        if (dataTexture != 0) {
            GlStateManager._deleteTexture(dataTexture);
            dataTexture = 0;
        }
        if (upload != null) {
            MemoryUtil.memFree(upload);
            upload = null;
        }
    }
}
