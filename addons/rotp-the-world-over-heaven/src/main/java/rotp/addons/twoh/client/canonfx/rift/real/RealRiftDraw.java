package rotp.addons.twoh.client.canonfx.rift.real;

import rotp.addons.twoh.client.gl.GlUnpack;
import static org.lwjgl.opengl.GL33C.*;

import java.nio.FloatBuffer;
import java.util.List;
import java.util.function.Consumer;

import org.lwjgl.system.MemoryUtil;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.real.RealFxBatch;
import rotp.addons.twoh.client.canonfx.real.RealFxGl;
import rotp.addons.twoh.client.canonfx.real.RealFxInstances;
import rotp.addons.twoh.client.canonfx.real.RealFxProgram;
import rotp.addons.twoh.client.canonfx.real.RealFxRenderer;
import rotp.addons.twoh.client.canonfx.real.RealFxShaders;
import rotp.addons.twoh.client.canonfx.real.RealFxView;

/**
 * The realistic rifts on the GPU (CANON-FX.md 12.4.7), pure GL: the elements as instances of {@code rift} (their
 * classic quads, the atlas cell, how open, the sheen's strength, the sprite's largest distance), and where each part is
 * drawn: the openings in the world with the depth test (no shader pack) or straight into the frame after the pack's
 * final image where depth copy B shows them in front; the rims' light, the light on the ground and the shimmer as the
 * realistic step's layers. The offline harness runs this same class.
 */
@OnlyIn(Dist.CLIENT)
public final class RealRiftDraw {
    public static final String PROGRAM = "rift";
    public static final RealFxShaders.Spec SPEC = new RealFxShaders.Spec(PROGRAM, "rift.vsh", "rift.fsh",
            List.of("aC0", "aU", "aV", "aCell", "aState"));
    /** How far round a crack its light and shimmer reach, blocks. */
    public static final float GROUND_MARGIN = 0.8F;
    public static final float Y_SQUEEZE = 0.35F;
    public static final float FLOOR_BELOW = 8.0F;

    /** An element as the GPU takes it: kind (0 crack, 1 shard, 2 blotch), camera-relative corner and edges. */
    public record Element(int kind, float[] c0, float[] u, float[] v, int sprite, float open, float strength) {}

    /** The textures: the realm's three and the distance field. */
    public record Textures(int sky, int galaxy, int wash, int sdf) {}

    /** The realm's background as the classic draws it through a rift: the camera in the realm's frame, the floor, seconds. */
    public record Heaven(float camX, float camY, float camZ, float floorY, float seconds) {}

    private final RealFxInstances openings = new RealFxInstances(4, 4, 4, 4, 4);
    private final RealFxInstances sheens = new RealFxInstances(4, 4, 4, 4, 4);
    private final float[] box = new float[6];

    public boolean isEmpty() {
        return openings.isEmpty() && sheens.isEmpty();
    }

    /** The GL objects exist (made outside the frame's middle). */
    public boolean ready() {
        return openings.ready() && sheens.ready();
    }

    /** Makes the instances' GL objects (outside the frame's middle). */
    public void prime() {
        openings.upload();
        sheens.upload();
    }

    /** This frame's elements; {@code maxima}: each sprite's largest distance. */
    public void fill(List<Element> elements, float[] maxima) {
        openings.clear();
        sheens.clear();
        box[0] = box[1] = box[2] = Float.MAX_VALUE;
        box[3] = box[4] = box[5] = -Float.MAX_VALUE;
        for (Element e : elements) {
            int[] cell = RealRiftSdf.cell(e.sprite());
            float[] c = e.c0();
            float[] u = e.u();
            float[] v = e.v();
            (e.kind() == 2 ? sheens : openings).add(c[0], c[1], c[2], e.kind(), u[0], u[1], u[2], 0, v[0], v[1], v[2], 0,
                    cell[0], cell[1], cell[2], cell[3], e.open(), e.strength(), maxima[e.sprite()], e.sprite());
            for (int i = 0; i < 4; i++) {
                float a = (i & 1) == 0 ? 0.0F : 1.0F;
                float b = (i & 2) == 0 ? 0.0F : 1.0F;
                for (int k = 0; k < 3; k++) {
                    float p = c[k] + u[k] * a + v[k] * b;
                    box[k] = Math.min(box[k], p);
                    box[3 + k] = Math.max(box[3 + k], p);
                }
            }
        }
    }

    /** No shader pack, AFTER_BLOCK_ENTITIES: the openings into the bound framebuffer with the depth test and write. */
    public void drawInWorld(RealFxView view, Textures tx, Heaven h) {
        if (isEmpty() || !ready()) {
            return;
        }
        RealFxProgram p = RealFxShaders.require(PROGRAM);
        p.use();
        RealFxRenderer.common(p, view, view.width(), view.height());
        uniforms(tx, h, 0, false, 0.0F).accept(p);
        glViewport(0, 0, view.width(), view.height());
        glDisable(GL_CULL_FACE);
        glDisable(GL_SCISSOR_TEST);
        glDisable(GL_STENCIL_TEST);
        glEnable(GL_DEPTH_TEST);
        glDepthFunc(GL_LEQUAL);
        glColorMask(true, true, true, true);
        if (!openings.isEmpty()) {
            glDepthMask(true);
            RealFxGl.blend(RealFxGl.Blend.MIX);
            openings.upload();
            openings.draw(0, openings.count());
        }
        if (!sheens.isEmpty()) {
            glDepthMask(false);
            RealFxGl.blend(RealFxGl.Blend.SCREEN);
            sheens.upload();
            sheens.draw(0, sheens.count());
        }
    }

    /** The realistic step's parts: the openings into the frame under a pack, the rims' light, the ground's light and shimmer. */
    public void addTo(RealFxBatch batch, boolean underPack, Textures tx, Heaven h) {
        if (isEmpty()) {
            return;
        }
        float m = GROUND_MARGIN;
        if (underPack) {
            draw(batch, RealFxBatch.Layer.FRAME, openings, RealFxGl.Blend.MIX, 0.0F, uniforms(tx, h, 0, true, 0.0F));
            draw(batch, RealFxBatch.Layer.FRAME, sheens, RealFxGl.Blend.SCREEN, 0.0F, uniforms(tx, h, 0, true, 0.0F));
        }
        draw(batch, RealFxBatch.Layer.EMISSION, openings, null, 0.0F, uniforms(tx, h, 1, false, 0.0F));
        draw(batch, RealFxBatch.Layer.EMISSION, sheens, null, 0.0F, uniforms(tx, h, 1, false, 0.0F));
        draw(batch, RealFxBatch.Layer.SURFACE, openings, null, m, uniforms(tx, h, 2, false, m));
        draw(batch, RealFxBatch.Layer.DISTORT, openings, null, m, uniforms(tx, h, 3, false, m));
    }

    private void draw(RealFxBatch batch, RealFxBatch.Layer layer, RealFxInstances inst, RealFxGl.Blend blend, float grow,
                      Consumer<RealFxProgram> set) {
        batch.draw(layer, PROGRAM, 0.0F, inst, blend, box[0] - grow, box[1] - 0.1F, box[2] - grow, box[3] + grow, box[4] + 0.1F,
                box[5] + grow, set);
    }

    private static Consumer<RealFxProgram> uniforms(Textures tx, Heaven h, int mode, boolean useDepth, float margin) {
        return p -> {
            p.setInt("Mode", mode).setInt("UseDepth", useDepth ? 1 : 0).set("Margin", margin);
            p.set("CameraRel", h.camX(), h.camY(), h.camZ()).set("FloorY", h.floorY()).set("HeavenTime", h.seconds());
            p.set("YSqueeze", Y_SQUEEZE);
            p.sampler("Sampler1", 1, GL_TEXTURE_2D, tx.sky());
            p.sampler("Sampler2", 2, GL_TEXTURE_2D, tx.galaxy());
            p.sampler("Sampler3", 3, GL_TEXTURE_2D, tx.wash());
            p.sampler("RiftSdf", 4, GL_TEXTURE_2D, tx.sdf());
        };
    }

    /** The field as an R32F texture, linear between samples (render thread, outside the frame's middle). */
    public static int upload(RealRiftSdf.Field field) {
        FloatBuffer b = MemoryUtil.memAllocFloat(field.values().length);
        try {
            b.put(field.values()).flip();
            int id = glGenTextures();
            glBindTexture(GL_TEXTURE_2D, id);
            GlUnpack.texImage2D(GL_TEXTURE_2D, 0, GL_R32F, RealRiftSdf.SIZE, RealRiftSdf.SIZE, GL_RED, GL_FLOAT, b, 4);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAX_LEVEL, 0);
            return id;
        } finally {
            MemoryUtil.memFree(b);
        }
    }

    public void close() {
        openings.close();
        sheens.close();
    }
}
