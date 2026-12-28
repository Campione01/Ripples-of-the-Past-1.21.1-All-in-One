package rotp.addons.anubis.client.render;

import static org.lwjgl.opengl.GL33C.*;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import javax.annotation.Nullable;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.slf4j.Logger;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.mixin.client.LightTextureAccessor;
import rotp.core.client.cosmos.CosmosRenderExtent;
import rotp.core.client.postfx.PostFxGl;
import rotp.core.client.postfx.PostFxProgram;
import rotp.core.client.postfx.SceneDepth;

/**
 * Draws the second blades {@link BladeShade} has noted, with two programs of our own: what they do to the steel, then the blade itself in
 * nine slices from the far side to the near one. With a shader pack, which keeps the light of the place to itself, a third takes that out
 * of the picture round each sword first. Where any of it fails there are none until the next resource reload.
 */
@EventBusSubscriber(modid = AnubisAddon.MOD_ID, value = Dist.CLIENT)
final class ShadePainter {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int MOST_KEPT = 64;

    private static final float CLOSE_TEXELS = 1.05F;
    private static final float COMES_OUT_TEXELS = 1.75F;
    private static final float BREATH_TEXELS = 0.12F;
    private static final float BREATH_PER_SECOND = 1.3F;
    static final float MOST_OUT_TEXELS = CLOSE_TEXELS + COMES_OUT_TEXELS + BREATH_TEXELS;

    /** Of the slices, from the far one to the near one, in texels from the middle of the steel. The middle one is the glass. */
    private static final float[] SLICES = {-1.4F, -1, -0.6F, -0.2F, 0, 0.2F, 0.6F, 1, 1.4F};
    private static final float SLICES_APART = 0.4F;
    private static final int GLASS = 4;
    private static final int CORNERS_OF_PIECE = 6;

    /** As the game's own layer before a surface, twice: a light on the edge lies in the first. */
    private static final float NEARER = 0.9995F;
    /** The hands of a shader pack's picture stand a trace elsewhere in each frame. */
    private static final float NEARER_OVER_PICTURE = 0.997F;

    /** The sun counts as this high at least, and turns into the moon while it is overhead for the shader. */
    private static final float LOWEST_SUN = 0.35F;
    private static final float TURNS_BELOW = 0.2F;
    private static final float RAIN_HIDES = 0.8F;
    private static final float FULL_LIGHT = 15;

    /** Of the rectangle round the blade, to each side. */
    private static final float ROUND_WIDER_SHARE = 0.5F;

    /** By identity, for a sword is one object as long as it is kept. Empty for one without a blade to speak of. */
    private static final Map<ShadeForm.Sword, Optional<ShadeForm>> FORMS = new IdentityHashMap<>();

    @Nullable
    private static PostFxProgram glass;
    @Nullable
    private static PostFxProgram steel;
    @Nullable
    private static PostFxProgram mean;
    private static int noVertices;
    /** One texel, for one sword after the other: the mean of the picture round it. */
    private static int round;
    private static int roundTarget;
    /** Reads the picture between its pixels too. */
    private static int smooth;

    private ShadePainter() {}

    @SubscribeEvent
    static void onReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) ShadePainter::build);
    }

    private static void build(ResourceManager resources) {
        try {
            PostFxGl.saving(() -> {
                release();
                var files = PostFxProgram.resources(resources, AnubisAddon.MOD_ID, "program");
                glass = PostFxProgram.build("blade_glass", "blade_glass.vsh", "blade_glass.fsh", List.of(), files);
                steel = PostFxProgram.build("blade_steel", "blade_steel.vsh", "blade_steel.fsh", List.of("Position", "Straight"), files);
                mean = PostFxProgram.build("blade_round", "blade_round.vsh", "blade_round.fsh", List.of(), files);
                noVertices = glGenVertexArrays();
                round = PostFxGl.texture2d(GL_RGBA8, GL_RGBA, GL_UNSIGNED_BYTE, 1, 1, false, 1);
                roundTarget = PostFxGl.framebuffer(round);
                smooth = glGenSamplers();
                glSamplerParameteri(smooth, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
                glSamplerParameteri(smooth, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
                glSamplerParameteri(smooth, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
                glSamplerParameteri(smooth, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
            });
        } catch (RuntimeException | LinkageError failure) {
            fail("building its programs", failure);
        }
    }

    private static void release() {
        if (glass != null) {
            glass.delete();
        }
        if (steel != null) {
            steel.delete();
        }
        if (mean != null) {
            mean.delete();
        }
        glass = null;
        steel = null;
        mean = null;
        glDeleteVertexArrays(noVertices);
        PostFxGl.deleteFramebuffer(roundTarget);
        PostFxGl.deleteTexture(round);
        glDeleteSamplers(smooth);
        noVertices = 0;
        roundTarget = 0;
        round = 0;
        smooth = 0;
    }

    private static void fail(String what, Throwable failure) {
        LOGGER.warn("The second blade of Anubis: {} failed; there is none until the next resource reload.", what, failure);
        release();
    }

    static void forgetAll() {
        FORMS.values().forEach(form -> form.ifPresent(ShadeForm::delete));
        FORMS.clear();
    }

    @Nullable
    private static ShadeForm of(ShadeForm.Sword sword) {
        Optional<ShadeForm> form = FORMS.get(sword);
        if (form == null) {
            if (FORMS.size() >= MOST_KEPT) {
                forgetAll();
            }
            form = Optional.ofNullable(ShadeForm.of(sword));
            FORMS.put(sword, form);
        }
        return form.orElse(null);
    }

    // -- Drawing ------------------------------------------------------------------------------------------------------------------

    /** What is the same for all swords of a frame. */
    private record Place(boolean overPicture, int lightMap, float fogFrom, float fogTo, Vector3f toSun, Vector3f up, float rain) {}

    /**
     * @param swords the farthest first
     * @param overPicture over a shader pack's finished picture, with the depth the core has kept of it; else into what is drawn now
     */
    static void paint(List<BladeShade.Seen> swords, boolean overPicture) {
        if (glass == null || steel == null || mean == null || overPicture && !hasDepth()) {
            return;
        }
        Place place = place(overPicture);
        try {
            PostFxGl.saving(() -> {
                PostFxGl.plain();
                // With "Fabulous!" graphics the particles' own target is bound now, and what has no alpha there is lost.
                if (overPicture || Minecraft.useShaderTransparency()) {
                    RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
                    glBindFramebuffer(GL_FRAMEBUFFER, main.frameBufferId);
                    glViewport(0, 0, main.width, main.height);
                }
                if (!overPicture) {
                    glEnable(GL_DEPTH_TEST);
                    glDepthFunc(GL_LEQUAL);
                }
                glEnable(GL_BLEND);
                glBlendEquation(GL_FUNC_ADD);
                glColorMask(true, true, true, false);
                for (BladeShade.Seen sword : swords) {
                    ShadeForm form = of(sword.sword());
                    if (form != null) {
                        paint(sword, form, place);
                    }
                }
                // NVIDIA's plain query still tells the last mask set for all buffers after each has got its own back.
                glColorMask(true, true, true, true);
            });
        } catch (RuntimeException | LinkageError failure) {
            fail("drawing", failure);
        }
    }

    private static boolean hasDepth() {
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        return SceneDepth.depthB() != 0 && SceneDepth.width() == main.width && SceneDepth.height() == main.height
                && !CosmosRenderExtent.unavailable();
    }

    private static Place place(boolean overPicture) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        float partialTick = mc.getTimer().getGameTimeDeltaPartialTick(false);
        int lightMap = ((LightTextureAccessor) mc.gameRenderer.lightTexture()).anubis$texture().getId();

        float angle = level.getSunAngle(partialTick);
        float high = Mth.cos(angle);
        float turned = Mth.clamp(Math.abs(high) / TURNS_BELOW, 0, 1);
        Quaternionf toView = mc.gameRenderer.getMainCamera().rotation().conjugate(new Quaternionf());
        Vector3f toSun = new Vector3f(-Mth.sin(angle) * Math.signum(high) * turned, Math.max(Math.abs(high), LOWEST_SUN), 0).normalize();
        return new Place(overPicture, lightMap, RenderSystem.getShaderFogStart(), RenderSystem.getShaderFogEnd(),
                toView.transform(toSun), toView.transform(new Vector3f(0, 1, 0)), level.getRainLevel(partialTick));
    }

    private static void paint(BladeShade.Seen sword, ShadeForm form, Place place) {
        Matrix4f toView = new Matrix4f(sword.toView()).mul(form.toModel());
        if (place.overPicture && !takeRound(toView, sword.projection(), form.corners(sword.toEdgeSide()))) {
            return;
        }
        Matrix4f toSword = new Matrix4f(toView).invert();
        Vector3f camera = toSword.transformPosition(new Vector3f()).sub(0, 0, ShadeForm.MIDDLE_DEEP);
        if (form.hasSteel()) {
            steel.use();
            tell(steel, sword, toView, form, place);
            steel.set("Nearer", place.overPicture ? NEARER_OVER_PICTURE : NEARER);
            glBlendFunc(GL_ONE, GL_SRC1_COLOR);
            form.drawSteel(camera.z > 0);
        }

        Vector3f toSun = toSword.transformDirection(new Vector3f(place.toSun)).normalize();
        Vector3f up = toSword.transformDirection(new Vector3f(place.up)).normalize();
        float sky = LightTexture.sky(sword.light()) / FULL_LIGHT;
        glass.use();
        tell(glass, sword, toView, form, place);
        glass.set("Camera", camera.x, camera.y, camera.z).set("ToSun", toSun.x, toSun.y, toSun.z).set("Up", up.x, up.y, up.z)
                .set("Direct", sky * sky * (1 - RAIN_HIDES * place.rain));
        glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
        glBindVertexArray(noVertices);
        float nearSide = camera.z > 0 ? 1 : -1;
        for (int i = 0; i < SLICES.length; i++) {
            float deep = i == GLASS ? -form.glassBehindTexels() : SLICES[i];
            glass.set("Depths", nearSide * deep).set("IsVeil", i == GLASS ? 0 : 1).set("Gap", SLICES_APART);
            glDrawArrays(GL_TRIANGLES, 0, form.pieces() * CORNERS_OF_PIECE);
        }
    }

    /** @param toView from the texels of the form */
    private static void tell(PostFxProgram program, BladeShade.Seen sword, Matrix4f toView, ShadeForm form, Place place) {
        float shift = CLOSE_TEXELS + COMES_OUT_TEXELS * sword.out() + BREATH_TEXELS * Mth.sin(sword.seconds() * BREATH_PER_SECOND);
        form.tell(program, sword.toEdgeSide(), form.outTexels(shift), sword.until());
        program.set("ToView", toView).set("Projection", sword.projection())
                .set("Seconds", sword.seconds()).set("Eye", sword.out())
                .set("LightLevels", LightTexture.block(sword.light()), LightTexture.sky(sword.light()))
                .set("Fog", place.fogFrom, place.fogTo).set("Opacity", sword.opacity())
                .set("OverPicture", place.overPicture ? 1 : 0).set("LitByPicture", place.overPicture ? 1 : 0)
                .set("DepthFilled", SceneDepth.extentX(), SceneDepth.extentY())
                .sampler("LightMap", 2, GL_TEXTURE_2D, place.lightMap)
                .sampler("Round", 3, GL_TEXTURE_2D, round)
                .sampler("Depth", 4, GL_TEXTURE_2D, SceneDepth.depthB());
    }

    /** Takes the mean of the picture round a sword. False when nothing of the sword is in the picture. */
    private static boolean takeRound(Matrix4f toView, Matrix4f projection, List<Vector3f> corners) {
        float left = 1;
        float low = 1;
        float right = -1;
        float high = -1;
        for (Vector3f corner : corners) {
            Vector4f seen = new Vector4f(corner, 1).mul(toView).mul(projection);
            if (seen.w <= 0) {
                left = -1;
                low = -1;
                right = 1;
                high = 1;
                break;
            }
            left = Math.min(left, seen.x / seen.w);
            right = Math.max(right, seen.x / seen.w);
            low = Math.min(low, seen.y / seen.w);
            high = Math.max(high, seen.y / seen.w);
        }
        float wider = (right - left) * ROUND_WIDER_SHARE;
        float higher = (high - low) * ROUND_WIDER_SHARE;
        float x = shareOfPicture(left - wider);
        float y = shareOfPicture(low - higher);
        float wide = shareOfPicture(right + wider) - x;
        float tall = shareOfPicture(high + higher) - y;
        if (wide <= 0 || tall <= 0) {
            return false;
        }
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        glBindFramebuffer(GL_FRAMEBUFFER, roundTarget);
        glViewport(0, 0, 1, 1);
        glDisable(GL_BLEND);
        mean.use();
        mean.set("Box", x, y, wide, tall).sampler("Picture", 0, GL_TEXTURE_2D, main.getColorTextureId());
        glBindSampler(0, smooth);
        glBindVertexArray(noVertices);
        glDrawArrays(GL_TRIANGLES, 0, 3);
        glEnable(GL_BLEND);
        glBindFramebuffer(GL_FRAMEBUFFER, main.frameBufferId);
        glViewport(0, 0, main.width, main.height);
        return true;
    }

    /** @param place -1 at the left or lower side of the picture, 1 at the other */
    private static float shareOfPicture(float place) {
        return Mth.clamp((place + 1) / 2, 0, 1);
    }
}
