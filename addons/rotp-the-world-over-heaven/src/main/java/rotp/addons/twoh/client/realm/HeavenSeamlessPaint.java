package rotp.addons.twoh.client.realm;

import static org.lwjgl.opengl.GL33C.*;

import java.util.List;
import java.util.Map;

import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.slf4j.Logger;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.real.RealFxGl;
import rotp.addons.twoh.client.canonfx.real.RealFxProgram;

/**
 * Heaven's front over the held picture (ADDENDUM-63, REALM-FX.md 12.4): one screen pass into the main target, drawn
 * after the world and the pack's final pass. Where the new world is not yet revealed the old picture shows, turned with
 * the camera since it was taken; at the front a band of warm white, gold and deep gold in hard steps, light purple and
 * white square stars, and the blocks of the edge pushed either way so it dissolves block by block. Every block is one
 * GUI pixel at the owner's 4K layout. Raw GL with the state put back.
 */
@OnlyIn(Dist.CLIENT)
final class HeavenSeamlessPaint {
    private static final Logger LOGGER = LogUtils.getLogger();

    static final String VERTEX = """
            #version 330 core
            void main() {
                vec2 p = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));
                gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
            }
            """;

    /** The distances and steps are HeavenSeamlessTimeline's, line for line; the contract compares the two. */
    static final String FRAGMENT = """
            #version 330 core
            uniform sampler2D Picture;
            uniform mat4 InvViewProj;
            uniform mat4 PictureViewProj;
            uniform vec4 Viewport;
            uniform vec2 PictureSize;
            uniform vec3 Center;
            uniform vec4 Shape;
            uniform vec4 Front;
            uniform vec4 Look;
            out vec4 fragColor;

            const vec3 WHITE = vec3(1.0);
            const vec3 WARM_WHITE = vec3(1.0, 0.973, 0.925);
            const vec3 GOLD = vec3(0.957, 0.788, 0.365);
            const vec3 DEEP_GOLD = vec3(0.784, 0.588, 0.180);
            const vec3 LIGHT_PURPLE = vec3(0.788, 0.655, 0.941);

            float hash(vec2 p) {
                vec3 q = fract(vec3(p.xyx) * 0.1031);
                q += dot(q, q.yzx + 33.33);
                return fract((q.x + q.y) * q.z);
            }

            vec3 ray(vec2 frag) {
                vec2 ndc = (frag - Viewport.xy) / Viewport.zw * 2.0 - 1.0;
                vec4 p = InvViewProj * vec4(ndc, 1.0, 1.0);
                return normalize(p.xyz / p.w);
            }

            // Shape: floor y below the eye, the arena edge, the far ground's and the sky's shares
            float revealDistance(vec3 d) {
                float edge = Shape.y;
                if (d.y < -1.0e-4) {
                    float t = Shape.x / d.y;
                    float h = length(d.xz * t - Center.xz);
                    if (h <= edge) return h;
                    return edge * (1.0 + Shape.z * (1.0 - edge / h));
                }
                float elevation = asin(clamp(d.y, 0.0, 1.0)) * 0.63661977;
                return edge * (1.0 + Shape.z + Shape.w * elevation);
            }

            float jitter(float s) { return 0.8 + 0.035 * max(s, 0.0); }
            float bandWidth(float s) { return 1.5 + 0.03 * max(s, 0.0); }
            vec3 screenOver(vec3 base, vec3 light) { return 1.0 - (1.0 - base) * (1.0 - clamp(light, 0.0, 1.0)); }

            // Front: reveal front, wash front, 1 entering or -1 back, seconds; Look: block, fade, wash, band gain
            float side(vec2 cell, float block) {
                vec2 centre = Viewport.xy + (cell + 0.5) * block;
                float s = revealDistance(ray(centre));
                return s + jitter(s) * (hash(cell) - 0.5);
            }

            void main() {
                float block = Look.x;
                float dir = Front.z;
                vec2 local = gl_FragCoord.xy - Viewport.xy;
                vec2 cell = floor(local / block);
                vec2 centre = Viewport.xy + (cell + 0.5) * block;
                float s = revealDistance(ray(centre));
                float sj = s + jitter(s) * (hash(cell) - 0.5);
                bool old = dir > 0.0 ? sj >= Front.x : sj < Front.x;
                float front = dir > 0.0 ? max(Front.x, Front.y) : min(Front.x, Front.y);
                float u = (sj - front) * dir;
                float width = bandWidth(s);

                vec3 picture = vec3(0.0);
                bool seen = false;
                vec4 clip = PictureViewProj * vec4(ray(gl_FragCoord.xy), 1.0);
                if (clip.w > 1.0e-6) {
                    vec2 uv = clip.xy / clip.w * 0.5 + 0.5;
                    if (all(greaterThanEqual(uv, vec2(0.0))) && all(lessThan(uv, vec2(1.0)))) {
                        picture = texelFetch(Picture, ivec2(uv * PictureSize), 0).rgb;
                        seen = true;
                    }
                }

                vec3 rgb = vec3(0.0);
                float a = 0.0;
                if (old && seen) {
                    vec3 c = picture;
                    if ((sj - Front.y) * dir < 0.0) {
                        c = screenOver(c, WARM_WHITE * Look.z);
                    } else if (u < width) {
                        float k = u / width;
                        vec3 tone = k < 0.25 ? WARM_WHITE * 0.85 : (k < 0.55 ? GOLD * 0.55 : DEEP_GOLD * 0.28);
                        c = screenOver(c, tone * Look.w);
                    }
                    rgb = c;
                    a = 1.0;
                } else if (u < 0.0 && u > -0.35 * width) {
                    rgb = LIGHT_PURPLE * (0.16 * Look.w);
                }

                // square stars about the front, a fresh set every eighth of a second
                vec2 starCell = floor(local / (block * 2.0));
                vec2 inCell = floor(mod(local, block * 2.0) / block);
                float flick = floor(Front.w * 8.0);
                float pick = hash(starCell + vec2(flick * 7.13, flick * 3.71));
                vec2 spot = floor(vec2(hash(starCell + 11.0), hash(starCell + 23.0)) * 2.0);
                if (pick < 0.11 && inCell == spot) {
                    float ss = side(starCell * 2.0, block);
                    float su = (ss - front) * dir;
                    float w2 = bandWidth(ss);
                    if (su > -0.6 * w2 && su < 1.4 * w2) {
                        vec3 star = hash(starCell + 37.0) < 0.7 ? LIGHT_PURPLE : WHITE;
                        float glint = pick < 0.04 ? 0.75 : 0.45;
                        rgb += star * glint * Look.w;
                    }
                }
                fragColor = vec4(rgb * Look.y, a * Look.y);
            }
            """;

    private static RealFxProgram program;
    private static int vao;
    private static boolean failed;
    private static final Matrix4f INVERSE = new Matrix4f();
    private static final Matrix4f PICTURE = new Matrix4f();

    private HeavenSeamlessPaint() {}

    /** Everything one pass needs, in the camera's frame of this frame. */
    record Pass(Matrix4fc projection, Matrix4fc view, Matrix4fc pictureProjection, Matrix4fc pictureView,
                Vector3f center, float groundY, float edge, float revealFront, float washFront, boolean entering,
                float seconds, float fade) {}

    /** Draws the pass into {@code main}; false (once logged) when GL refuses, and the caller lets the picture go. */
    static boolean draw(RenderTarget main, Pass pass) {
        RenderSystem.assertOnRenderThread();
        if (failed || !HeavenSeamlessPicture.held()) {
            return false;
        }
        try {
            RealFxGl.saving(() -> {
                if (program == null) build();
                glBindFramebuffer(GL_FRAMEBUFFER, main.frameBufferId);
                glViewport(0, 0, main.width, main.height);
                RealFxGl.plain();
                // premultiplied: the picture replaces, the light and the stars add
                glEnable(GL_BLEND);
                glBlendEquation(GL_FUNC_ADD);
                glBlendFuncSeparate(GL_ONE, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
                program.use();
                program.sampler("Picture", 0, GL_TEXTURE_2D, HeavenSeamlessPicture.texture());
                program.set("InvViewProj", INVERSE.set(pass.projection()).mul(pass.view()).invert());
                program.set("PictureViewProj", PICTURE.set(pass.pictureProjection()).mul(pass.pictureView()));
                program.set("Viewport", 0.0F, 0.0F, main.width, main.height);
                program.set("PictureSize", HeavenSeamlessPicture.width(), HeavenSeamlessPicture.height());
                program.set("Center", pass.center().x, pass.center().y, pass.center().z);
                program.set("Shape", pass.groundY(), pass.edge(), HeavenSeamlessTimeline.K_FAR,
                        HeavenSeamlessTimeline.K_SKY);
                program.set("Front", pass.revealFront(), pass.washFront(), pass.entering() ? 1.0F : -1.0F,
                        pass.seconds());
                program.set("Look", HeavenSeamlessTimeline.block(main.height), pass.fade(), HeavenSeamlessTimeline.WASH,
                        1.0F);
                glBindVertexArray(vao);
                glDrawArrays(GL_TRIANGLES, 0, 3);
            });
            return true;
        } catch (RuntimeException | LinkageError e) {
            failed = true;
            LOGGER.warn("Heaven seamless: the reveal pass failed; realm transfers keep the transition screen.", e);
            return false;
        }
    }

    private static void build() {
        Map<String, String> files = Map.of("heaven_reveal.vsh", VERTEX, "heaven_reveal.fsh", FRAGMENT);
        program = RealFxProgram.build("heaven_reveal", "heaven_reveal.vsh", "heaven_reveal.fsh", List.of(), files::get);
        vao = glGenVertexArrays();
    }

    static boolean failed() {
        return failed;
    }

    static void close() {
        RenderSystem.assertOnRenderThread();
        if (program != null) program.delete();
        if (vao != 0) glDeleteVertexArrays(vao);
        program = null;
        vao = 0;
        failed = false;
    }
}
