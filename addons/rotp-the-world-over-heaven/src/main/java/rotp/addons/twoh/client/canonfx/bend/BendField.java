package rotp.addons.twoh.client.canonfx.bend;

import static org.lwjgl.opengl.GL33C.*;

import java.util.List;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.real.RealFxGl;
import rotp.addons.twoh.client.canonfx.real.RealFxProgram;
import rotp.addons.twoh.client.canonfx.real.RealFxShaders;

/**
 * How a body's picture is bent, worked out small before the picture itself is read once at full size: a field of texels over
 * the body's part of the screen, about {@link #TEXELS_PER_BLOCK} to a block and never more than {@link #MOST_TEXELS} each way,
 * whatever the screen's size. Its textures are made for the first body and kept until {@link #release}. The caller keeps the
 * drawing state. No Minecraft class is used: a bench runs the same passes on its own context. Client, render thread.
 */
@OnlyIn(Dist.CLIENT)
public final class BendField {
    /** So much nearer than the body, in blocks, is what hides it, and more for each block it is away: a pack shakes the picture by a pixel. */
    public static final float HIDES_BLOCKS = 0.06F;
    public static final float HIDES_PER_BLOCK = 0.004F;
    /** Of the picture's height: so wide, two pixels at the least, is the edge of an outline that a pack smooths (bend_seen.glsl). */
    private static final float EDGE_SHARE = 1.0F / 600.0F;

    private static final int MOST_TEXELS = 512;
    private static final float TEXELS_PER_BLOCK = 160.0F;

    public static final List<RealFxShaders.Spec> PROGRAMS = List.of(
            RealFxShaders.Spec.fullscreen("bend_outline", "bend_outline.fsh"),
            RealFxShaders.Spec.fullscreen("bend_flows", "bend_flows.fsh"),
            RealFxShaders.Spec.fullscreen("bend_shift", "bend_shift.fsh"),
            RealFxShaders.Spec.fullscreen("bend_layer", "bend_layer.fsh"));

    /**
     * What is bent, as EntityMaskCompositeContext.Sources has it.
     *
     * @param groupDepth  the depth of the body alone, 1 where it is not
     * @param sceneDepth  the depth of the picture, the body in it
     * @param left        with {@code bottom}, the first pixel of its part of the screen
     * @param right       with {@code top}, the pixel after the last
     * @param near        a depth d lies near / ((1 - d) + d x nearOverFar) blocks before the eye
     * @param originX     where the bending goes out from, in pixels, as {@code originY}
     * @param blockPixels a block there
     * @param mayBeGone   whether the picture may show what is behind the body in its place: a block that has just been changed
     */
    public record Body(int groupDepth, int sceneDepth, int left, int bottom, int right, int top, float near, float nearOverFar,
            float originX, float originY, float blockPixels, boolean mayBeGone) {}

    /** The texels in use, from the lower left corner of the textures; the first lies on the first pixel of the body's part. */
    public record Field(int width, int height, float texelPixels, float texelBlocks) {
        static Field of(Body body) {
            int wide = body.right() - body.left();
            int high = body.top() - body.bottom();
            float texelPixels = Math.max(Math.max(body.blockPixels() / TEXELS_PER_BLOCK, 1.0F),
                    (float) Math.max(wide, high) / MOST_TEXELS);
            return new Field(Math.clamp((int) Math.ceil(wide / texelPixels), 1, MOST_TEXELS),
                    Math.clamp((int) Math.ceil(high / texelPixels), 1, MOST_TEXELS), texelPixels, texelPixels / body.blockPixels());
        }
    }

    private final int[] found = new int[2];
    private final int[] foundTargets = new int[2];
    private int flows;
    private int rest;
    private int flowsTarget;
    private int shift;
    private int air;
    private int shiftTarget;
    private int vertexArray;

    /** The first of {@code bend_shift.fsh}'s pictures of the body worked out last. */
    public int shift() {
        return shift;
    }

    /** The second. */
    public int air() {
        return air;
    }

    /** Whether the programs are there; they are built anew at every reload. */
    public static boolean ready() {
        return PROGRAMS.stream().allMatch(program -> RealFxShaders.get(program.name()) != null);
    }

    /** A first mark's field at {@code seconds} since the touch. */
    public Field mark(Body body, float size, float seconds, int seed) {
        Field field = Field.of(body);
        begin(field);
        int outline = outline(body, field,
                (int) Math.ceil(Math.max(MarkShow.OUTLINE_BLOCKS, MarkShow.AIR_BLOCKS) / field.texelBlocks()) + 1, 0.0F);

        RealFxProgram program = use("bend_flows", body, field, flowsTarget);
        program.sampler("Found", 0, GL_TEXTURE_2D, outline);
        program.sampler("GroupDepth", 1, GL_TEXTURE_2D, body.groupDepth());
        program.set("DepthRange", body.near(), body.nearOverFar());
        program.set("Size", size);
        program.set("Margin", MarkShow.margin(size));
        program.set("Turn", MarkShow.TURN_RADIANS);
        program.set("Fold", MarkShow.FOLD_SIZES);
        program.set("Wave", MarkShow.WAVE_SIZES);
        program.set("Far", MarkShow.FAR);
        program.set("Front", MarkShow.front(seconds, size));
        program.set("Drift", MarkShow.DRIFT_PER_SECOND * seconds);
        program.setInt("Seed", seed);
        glDrawArrays(GL_TRIANGLES, 0, 3);

        program = use("bend_shift", body, field, shiftTarget);
        program.sampler("Flows", 0, GL_TEXTURE_2D, flows);
        program.sampler("Rest", 1, GL_TEXTURE_2D, rest);
        program.set("Amount", MarkShow.strength(seconds));
        program.set("Blur", MarkShow.BLUR);
        program.set("DrawIn", MarkShow.DRAW_IN);
        program.set("Size", size);
        program.set("Air", MarkShow.AIR_BLOCKS);
        program.set("Tremble", MarkShow.TREMBLE_BLOCKS);
        program.set("Seconds", seconds);
        program.setInt("Seed", seed);
        glDrawArrays(GL_TRIANGLES, 0, 3);
        return field;
    }

    /**
     * How a pixel and its distance ahead make a place: at x, y of -1 to 1 on the screen and so many blocks ahead it lies at
     * eye + (ahead + x across + y upwards) times that, camera-relative.
     */
    public record Rays(Vector3f eye, Vector3f ahead, Vector3f across, Vector3f upwards) {}

    /**
     * Takes a body out of the picture, whose colours are in {@code sceneColor}.
     *
     * @param keep the pixel fronts over written blocks, null where there are none
     */
    public void layer(Body body, int sceneColor, BodyLayer into, Rays rays, @Nullable BendKeep keep) {
        Field field = Field.of(body);
        begin(field);
        int outline = outline(body, field, Math.max(field.width(), field.height()), EDGE_SHARE);
        into.prepare(body);
        glViewport(0, 0, into.usedWide(), into.usedHigh());
        RealFxProgram program = use("bend_layer", body, field, into.target());
        program.set("ScreenPixels", into.screenPixels());
        program.set("Edge", EDGE_SHARE);
        program.sampler("Found", 0, GL_TEXTURE_2D, outline);
        program.sampler("GroupDepth", 1, GL_TEXTURE_2D, body.groupDepth());
        program.sampler("SceneDepth", 2, GL_TEXTURE_2D, body.sceneDepth());
        program.sampler("SceneColor", 3, GL_TEXTURE_2D, sceneColor);
        program.set("DepthRange", body.near(), body.nearOverFar());
        hidden(program, body);
        program.setInt("KeepCount", keep == null ? 0 : keep.count());
        // a sampler that is not set reads another one's texture, of another kind maybe
        program.sampler("KeepSheet", 4, GL_TEXTURE_2D, keep == null ? sceneColor : keep.sheet());
        if (keep != null) {
            program.setVec4Array("KeepFrom", keep.from(), keep.count());
            program.setVec4Array("KeepSize", keep.size(), keep.count());
            program.set("KeepCells", keep.cells(), keep.face(), keep.lift());
            set(program, "Eye", rays.eye());
            set(program, "Ahead", rays.ahead());
            set(program, "Across", rays.across());
            set(program, "Upwards", rays.upwards());
        }
        glDrawArrays(GL_TRIANGLES, 0, 3);
    }

    private static void set(RealFxProgram program, String name, Vector3f value) {
        program.set(name, value.x, value.y, value.z);
    }

    private static void hidden(RealFxProgram program, Body body) {
        program.set("Hidden", HIDES_BLOCKS, HIDES_PER_BLOCK, body.mayBeGone() ? 0.0F : -1.0F);
    }

    private void begin(Field field) {
        if (vertexArray == 0) {
            make();
        }
        RealFxGl.plain();
        RealFxGl.blend(RealFxGl.Blend.NONE);
        glBindVertexArray(vertexArray);
        glViewport(0, 0, field.width(), field.height());
    }

    /** The nearest texels of both kinds (bend_outline.fsh, as is {@code edge}), as far as {@code reach} texels; the texture that holds them. */
    private int outline(Body body, Field field, int reach, float edge) {
        RealFxProgram program = use("bend_outline", body, field, foundTargets[0]);
        program.sampler("GroupDepth", 1, GL_TEXTURE_2D, body.groupDepth());
        program.sampler("SceneDepth", 2, GL_TEXTURE_2D, body.sceneDepth());
        program.set("DepthRange", body.near(), body.nearOverFar());
        hidden(program, body);
        program.set("Edge", edge);
        program.setInt("Jump", 0);
        // never the texture that is drawn into
        program.sampler("Found", 0, GL_TEXTURE_2D, found[1]);
        glDrawArrays(GL_TRIANGLES, 0, 3);
        int into = 0;
        for (int jump = Integer.highestOneBit(Math.clamp(reach, 1, MOST_TEXELS)); jump > 0; jump >>= 1) {
            into = 1 - into;
            glBindFramebuffer(GL_FRAMEBUFFER, foundTargets[into]);
            program.sampler("Found", 0, GL_TEXTURE_2D, found[1 - into]);
            program.setInt("Jump", jump);
            glDrawArrays(GL_TRIANGLES, 0, 3);
        }
        return found[into];
    }

    private static RealFxProgram use(String name, Body body, Field field, int target) {
        RealFxProgram program = RealFxShaders.require(name);
        glBindFramebuffer(GL_FRAMEBUFFER, target);
        program.use();
        program.set("Field", field.width(), field.height());
        program.set("First", body.left(), body.bottom());
        program.set("TexelPixels", field.texelPixels());
        program.set("TexelBlocks", field.texelBlocks());
        program.set("Origin", (body.originX() - body.left()) / field.texelPixels(),
                (body.originY() - body.bottom()) / field.texelPixels());
        return program;
    }

    private void make() {
        for (int k = 0; k < 2; k++) {
            found[k] = texture(false);
            foundTargets[k] = RealFxGl.framebuffer(found[k]);
        }
        flows = texture(true);
        rest = texture(true);
        flowsTarget = RealFxGl.framebuffer(flows, rest);
        shift = texture(true);
        air = texture(true);
        shiftTarget = RealFxGl.framebuffer(shift, air);
        vertexArray = glGenVertexArrays();
    }

    private static int texture(boolean linear) {
        return RealFxGl.texture2d(GL_RGBA16F, GL_RGBA, GL_FLOAT, MOST_TEXELS, MOST_TEXELS, linear, 1);
    }

    /** The next body makes them anew. */
    public void release() {
        if (vertexArray == 0) {
            return;
        }
        for (int k = 0; k < 2; k++) {
            RealFxGl.deleteFramebuffer(foundTargets[k]);
            RealFxGl.deleteTexture(found[k]);
        }
        RealFxGl.deleteFramebuffer(flowsTarget);
        RealFxGl.deleteTexture(flows);
        RealFxGl.deleteTexture(rest);
        RealFxGl.deleteFramebuffer(shiftTarget);
        RealFxGl.deleteTexture(shift);
        RealFxGl.deleteTexture(air);
        glDeleteVertexArrays(vertexArray);
        vertexArray = 0;
    }
}
