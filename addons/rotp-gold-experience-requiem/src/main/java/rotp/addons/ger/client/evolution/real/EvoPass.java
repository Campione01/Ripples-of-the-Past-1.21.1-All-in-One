package rotp.addons.ger.client.evolution.real;

import static org.lwjgl.opengl.GL33C.*;

import java.nio.FloatBuffer;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.system.MemoryUtil;

import rotp.addons.ger.client.evolution.real.EvoModel.Part;
import rotp.core.client.postfx.PostFxGl;
import rotp.core.client.postfx.PostFxProgram;

/**
 * Draws the evolution's second half over the finished picture: the plates and Requiem under them into a target of their own,
 * the wound's light on them and on the world, the light in the haze, the dust. Raw GL; the caller has saved the state. Render
 * thread only.
 */
public final class EvoPass {
    /** The shaders' folder under the module's shaders. */
    public static final String ROOT = "evo_real";
    /** The texture unit of what water and glass stand before, in every program that asks: the last one a pass may use. */
    public static final int FRONT_UNIT = PostFxGl.UNITS - 1;
    private static final List<String> FULL = List.of("hot", "blur", "shaft", "air", "composite", "depth");
    private static final List<String> FIGURE_ATTRIBUTES = List.of("Position", "Normal", "Uv", "Ids");
    private static final int[] FIGURE_SIZES = {3, 3, 2, 3};
    private static final int GRAINS = 420;
    private static final int BLOOMS = 3;
    private static final int WISPS = 15;
    /** Where smoke comes out, on a part and in its space (blocks, y down), and how much of it. The wound is one more. */
    private static final Part[] SMOKES = {Part.HEAD, Part.LEFT_ARM, Part.RIGHT_FOREARM, Part.CHEST};
    private static final Vector3f[] SMOKES_AT = {new Vector3f(-0.33F, -0.16F, -0.28F), new Vector3f(0.16F, -0.14F, -0.06F),
            new Vector3f(-0.12F, 0.08F, -0.18F), new Vector3f(0.18F, -0.40F, -0.24F)};
    private static final float[] SMOKES_MUCH = {1.0F, 0.75F, 0.6F, 0.8F};
    /** In the forearm's space, whose origin is the elbow. */
    private static final Vector3f WRIST = new Vector3f(0.0F, 0.34F, 0.0F);
    /** The middle of the face in the head's space. */
    private static final Vector3f FACE = new Vector3f(0.0F, -0.24F, -0.26F);

    /** One frame. Places are from {@link #origin}, a point that stands still in the world, unless a line says otherwise. */
    public static final class Frame {
        public int width;
        public int height;
        /** The framebuffer that holds the finished picture; it is drawn into. */
        public int target;
        /**
         * The depth of the world's blocks and bodies without the Stand ({@link EvoPass#keptDepth}), the same with water, glass
         * and the hand, and the part of both textures the world fills.
         */
        public int sceneDepth;
        public int frontDepth;
        /** How much of what is behind water or glass is still to be seen, 0 to 1: as through a pane of coloured glass. */
        public float seenThrough = 0.55F;
        public float extentX = 1.0F;
        public float extentY = 1.0F;
        /** From the eye's space, not turned, to the screen. */
        public final Matrix4f viewProjection = new Matrix4f();
        /** From the eye. */
        public final Vector3f origin = new Vector3f();
        public float tick;
        /** All of the light, 0 to 1: it fades as an evolution is broken off. */
        public float strength = 1.0F;
        /** The Stand's own opacity. */
        public float opacity = 1.0F;
        /** False while the Stand's own renderer still draws Gold Experience: then only the light on him is drawn here. */
        public boolean drawn;
        /** {@link EvoPass#intoWorld} has put the figure into the target's picture already. */
        private boolean inWorld;
        private int triangles;
        /** Each part's pose on Gold Experience, by {@link EvoModel.Part}. */
        public Matrix4f[] parts;
        /** By plate: how it falls, null while it hangs on its part. */
        public EvoPlates.Flight[] flights;
        /** Each of Requiem's bones; null while nothing of him is to be seen. */
        public Matrix4f[] bones;
        public final Vector3f wound = new Vector3f();
        /** The middle of the haze about him. */
        public final Vector3f heart = new Vector3f();
        /** The two leave the ground in this evolution; in a repeat they stay on it, there is no flame, and few plates fall. */
        public boolean rises = true;
        /** How strong the wound's light falls on everything, 1 as {@link EvoLight#wound} has it. */
        public float warm = 1.0F;
        /** The feet of the user and of the figure. */
        public final Vector3f user = new Vector3f();
        public final Vector3f stand = new Vector3f();
        public int skin;
        public int underSkin;
        public int cracks;
        /** The world's light where he stands: the lightmap and the place in it, and vanilla's two directions. */
        public int lightmap;
        public float lightU;
        public float lightV;
        public final Vector3f sky0 = new Vector3f(0.2F, 1.0F, -0.7F).normalize();
        public final Vector3f sky1 = new Vector3f(-0.2F, 1.0F, 0.7F).normalize();

        /** How many triangles of the plates, Requiem, the smoke and the dust have been drawn for this frame. */
        public int triangles() {
            return triangles;
        }
    }

    private record Mesh(int vao, int vertices, int count) {
        void delete() {
            glDeleteVertexArrays(vao);
            glDeleteBuffers(vertices);
        }
    }

    private final Map<String, PostFxProgram> programs = new HashMap<>();
    private Mesh plates;
    private Mesh under;
    private int[] underBones;
    private int quads;
    private int empty;
    private EvoShell shell;

    private int kept;
    private int keptFbo;
    private int keptWidth;
    private int keptHeight;
    private boolean holdsDepth;

    private int width;
    private int height;
    private int copy;
    private int copyFbo;
    private int colour;
    private int facing;
    private int figureDepth;
    /** The frame whose figure the targets hold; null for none. */
    private Frame figureOf;
    private int figureFbo;
    private int air;
    private int airFbo;
    private final int[][] glow = new int[BLOOMS][2];
    private final int[][] glowFbo = new int[BLOOMS][2];
    private final int[] shaft = new int[2];
    private final int[] shaftFbo = new int[2];

    /** @param read a shader's text by its path under {@link #ROOT} */
    public void build(Function<String, String> read) {
        for (String name : FULL) {
            programs.put(name, PostFxProgram.build(name, "full.vsh", name + ".fsh", List.of(), read));
        }
        programs.put("figure", PostFxProgram.build("figure", "figure.vsh", "figure.fsh", FIGURE_ATTRIBUTES, read));
        programs.put("dust", PostFxProgram.build("dust", "dust.vsh", "dust.fsh", List.of(), read));
        programs.put("wisp", PostFxProgram.build("wisp", "wisp.vsh", "wisp.fsh", List.of(), read));
        empty = glGenVertexArrays();
    }

    public void load(EvoShell shell, float[] plateMesh, EvoShell.Under underMesh) {
        deleteMeshes();
        figureOf = null;
        this.shell = shell;
        int most = Math.max(plateMesh.length, underMesh.vertices().length) / EvoShell.FLOATS / 4;
        quads = quadIndices(most);
        plates = mesh(plateMesh);
        under = mesh(underMesh.vertices());
        underBones = underMesh.bones();
    }

    /** Keeps a depth texture as it is now, for the {@link #draw} of the same frame. */
    public void keepDepth(int depthTexture, int w, int h) {
        if (w != keptWidth || h != keptHeight) {
            deleteKept();
            kept = PostFxGl.texture2d(GL_R32F, GL_RED, GL_FLOAT, w, h, false, 1);
            keptFbo = PostFxGl.framebuffer(kept);
            keptWidth = w;
            keptHeight = h;
        }
        PostFxGl.blend(PostFxGl.Blend.NONE);
        PostFxProgram p = programs.get("depth");
        p.use();
        p.sampler("Source", 0, GL_TEXTURE_2D, depthTexture);
        fill(keptFbo, w, h);
        holdsDepth = true;
    }

    /** At the beginning of a frame: a depth of the one before is not this one's. */
    public void dropDepth() {
        holdsDepth = false;
    }

    /** What {@link #keepDepth} has kept in this frame, 0 for nothing. */
    public int keptDepth() {
        return holdsDepth ? kept : 0;
    }

    private void deleteKept() {
        PostFxGl.deleteFramebuffer(keptFbo);
        PostFxGl.deleteTexture(kept);
        kept = keptFbo = keptWidth = keptHeight = 0;
        holdsDepth = false;
    }

    /**
     * Puts the plates and Requiem, lit, into the target's picture and its depth, while water and glass are not drawn yet: the
     * game then draws those over them as over any body. {@link #draw} of the same frame adds the rest at the end.
     */
    public void intoWorld(Frame f) {
        Matrix4f back = new Matrix4f(f.viewProjection).invert();
        Vector3f wound = new Vector3f(f.wound).add(f.origin);
        begin(f, back, wound);
        PostFxProgram p = composite(f, back, wound).setInt("World", 1);
        glEnable(GL_DEPTH_TEST);
        glDepthFunc(GL_ALWAYS);
        glDepthMask(true);
        glColorMask(true, true, true, false);
        fill(f.target, width, height);
        glColorMask(true, true, true, true);
        glDepthMask(false);
        glDisable(GL_DEPTH_TEST);
        f.inWorld = true;
    }

    /** The figure, the picture as it is, and what hangs in the air before and behind him. */
    private void begin(Frame f, Matrix4f back, Vector3f wound) {
        size(f.width, f.height);
        if (figureOf != f) {
            figure(f);
            figureOf = f;
        }
        glDisable(GL_DEPTH_TEST);
        glDepthMask(false);
        glBindVertexArray(empty);
        glBindFramebuffer(GL_READ_FRAMEBUFFER, f.target);
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, copyFbo);
        glBlitFramebuffer(0, 0, width, height, 0, 0, width, height, GL_COLOR_BUFFER_BIT, GL_NEAREST);

        PostFxGl.blend(PostFxGl.Blend.NONE);
        PostFxProgram p = common("air", f, back, wound);
        p.set("Haze", EvoLight.haze(f.tick)).set("Heart", f.heart.x + f.origin.x, f.heart.y + f.origin.y, f.heart.z + f.origin.z);
        face(p, f);
        fill(airFbo, width / 2, height / 2);
    }

    /** Without its last word, how much of it all goes into the picture now. */
    private PostFxProgram composite(Frame f, Matrix4f back, Vector3f wound) {
        PostFxProgram p = common("composite", f, back, wound);
        face(p, f);
        p.set("Clear", EvoLight.clear(f.tick)).set("Reflex", EvoLight.reflex(f.tick));
        // the light of the flame that evo_air draws round the two
        p.set("Flame", f.rises ? EvoLight.flame(f.tick) : 0.0F).set("Cold", EvoLight.cold(f.tick));
        p.set("User", f.user.x + f.origin.x, f.user.y + f.origin.y, f.user.z + f.origin.z);
        p.set("Stand", f.stand.x + f.origin.x, f.stand.y + f.origin.y, f.stand.z + f.origin.z);
        p.sampler("Scene", 2, GL_TEXTURE_2D, copy).sampler("Colour", 3, GL_TEXTURE_2D, colour);
        p.sampler("Facing", 4, GL_TEXTURE_2D, facing).sampler("Air", 5, GL_TEXTURE_2D, air);
        p.sampler("Shafts", 6, GL_TEXTURE_2D, shaft[1]).sampler("Bloom0", 7, GL_TEXTURE_2D, glow[0][0]);
        p.sampler("Bloom1", 8, GL_TEXTURE_2D, glow[1][0]).sampler("Bloom2", 9, GL_TEXTURE_2D, glow[2][0]);
        p.set("AirSize", width / 2, height / 2).set("Drawn", f.drawn ? 1.0F : 0.0F).set("Opacity", f.opacity);
        p.set("Strength", f.strength).set("ShaftLight", EvoLight.shafts(f.tick) * 0.75F);
        p.sampler("Lightmap", 10, GL_TEXTURE_2D, f.lightmap).set("LightAt", f.lightU, f.lightV);
        p.set("Sky0", f.sky0.x, f.sky0.y, f.sky0.z).set("Sky1", f.sky1.x, f.sky1.y, f.sky1.z);
        return p;
    }

    public void draw(Frame f) {
        Matrix4f back = new Matrix4f(f.viewProjection).invert();
        Vector3f wound = new Vector3f(f.wound).add(f.origin);
        Vector3f heart = new Vector3f(f.heart).add(f.origin);
        float blockHigh = blockHigh(f, wound);
        begin(f, back, wound);

        PostFxProgram p = common("hot", f, back, wound);
        p.sampler("Facing", 2, GL_TEXTURE_2D, facing);
        p.set("Core", EvoLight.shafts(f.tick) * 0.45F).set("BlockHigh", blockHigh);
        fill(glowFbo[0][0], width / 4, height / 4);
        Vector3f seen = seen(f, wound);
        shaft(glow[0][0], shaftFbo[0], seen, 0.62F, 2.2F);
        shaft(shaft[0], shaftFbo[1], seen, 0.62F / 14.0F * 1.6F, 0.6F);
        for (int level = 0; level < BLOOMS; level++) {
            int w = width / 4 >> level;
            int h = height / 4 >> level;
            // each level blurs the one before it on
            blur(level == 0 ? glow[0][0] : glow[level - 1][0], glowFbo[level][1], w, h, 1.0F / w, 0.0F);
            blur(glow[level][1], glowFbo[level][0], w, h, 0.0F, 1.0F / h);
        }

        composite(f, back, wound).setInt("World", f.inWorld ? 2 : 0);
        glColorMask(true, true, true, false);
        fill(f.target, width, height);

        smoke(f, back, wound);
        dust(f, back, wound, heart);
        glColorMask(true, true, true, true);
    }

    /**
     * The depth of the figure of the last {@link #draw}, 1 where it is not: a texture of the frame's size, until the next
     * draw or change of size; 0 before the first.
     */
    public int figureDepth() {
        return figureDepth;
    }

    private static void face(PostFxProgram p, Frame f) {
        Vector3f face = f.parts[Part.HEAD.ordinal()].transformPosition(FACE, new Vector3f()).add(f.origin);
        p.set("Face", face.x, face.y, face.z, EvoLight.face(f.tick));
    }

    private void figure(Frame f) {
        glBindFramebuffer(GL_FRAMEBUFFER, figureFbo);
        glViewport(0, 0, width, height);
        glClearBufferfv(GL_COLOR, 0, new float[4]);
        glClearBufferfv(GL_COLOR, 1, new float[4]);
        glDepthMask(true);
        glClearBufferfv(GL_DEPTH, 0, new float[] {1.0F});
        glEnable(GL_DEPTH_TEST);
        glDepthFunc(GL_LEQUAL);
        PostFxGl.blend(PostFxGl.Blend.NONE);
        PostFxProgram p = programs.get("figure");
        p.use();
        p.set("ViewProj", f.viewProjection).set("CrackHeat", EvoLight.cracks(f.tick)).set("LiftTicks", EvoPlates.LIFT_TICKS);
        p.set("Wound", f.wound.x + f.origin.x, f.wound.y + f.origin.y, f.wound.z + f.origin.z, EvoLight.wound(f.tick));
        p.set("Tick", f.tick).set("Drawn", f.drawn ? 1.0F : 0.0F);
        Vector3f vein = f.parts[Part.RIGHT_FOREARM.ordinal()].transformPosition(
                new Vector3f(WRIST).mul(1.0F - EvoLight.veinWay(f.tick)), new Vector3f()).add(f.origin);
        p.set("Vein", vein.x, vein.y, vein.z, EvoLight.vein(f.tick));
        int count = EvoPlates.TABLE.size();
        float[] state = new float[count * 4];
        float[] poses = new float[count * 12];
        for (int i = 0; i < count; i++) {
            EvoShell.Seat seat = shell.seat(i);
            boolean brief = !f.rises;
            float since = f.tick - EvoPlates.loose(i, brief);
            EvoPlates.Flight flight = f.flights == null ? null : f.flights[i];
            state[i * 4] = since;
            state[i * 4 + 1] = EvoPlates.lift(i, f.tick, brief);
            float left = flight != null ? EvoPlates.left(i, flight, since, brief) : 1.0F;
            state[i * 4 + 2] = left;
            state[i * 4 + 3] = EvoPlates.TABLE.get(i).part() == Part.HEAD ? 1.0F : 0.0F;
            if (seat != null) {
                Matrix4f pose = flight != null ? EvoPlates.falling(flight, since, left)
                        : EvoPlates.hanging(f.parts[seat.part().ordinal()], seat, i, f.tick, brief);
                rows(pose, f.origin, poses, i);
            }
        }
        p.setVec4Array("Plates", state, count);
        p.sampler("Cracks", 1, GL_TEXTURE_2D, f.cracks);
        if (f.tick < EvoPlates.GONE) {
            p.setInt("Under", 0).setVec4Array("Pose", poses, count * 3);
            p.sampler("Skin", 0, GL_TEXTURE_2D, f.skin);
            draw(f, plates);
        }
        if (f.bones != null) {
            float[] bones = new float[underBones.length * 12];
            for (int i = 0; i < underBones.length; i++) {
                rows(f.bones[underBones[i]], f.origin, bones, i);
            }
            p.setInt("Under", 1).setVec4Array("Pose", bones, underBones.length * 3);
            p.sampler("Skin", 0, GL_TEXTURE_2D, f.underSkin);
            draw(f, under);
        }
    }

    private void smoke(Frame f, Matrix4f back, Vector3f wound) {
        float much = EvoLight.smoke(f.tick);
        if (much <= 0.0F) {
            return;
        }
        float[] sources = new float[(SMOKES.length + 1) * 4];
        for (int i = 0; i <= SMOKES.length; i++) {
            Vector3f at = i == SMOKES.length ? new Vector3f(wound)
                    : f.parts[SMOKES[i].ordinal()].transformPosition(SMOKES_AT[i], new Vector3f()).add(f.origin);
            sources[i * 4] = at.x;
            sources[i * 4 + 1] = at.y;
            sources[i * 4 + 2] = at.z;
            sources[i * 4 + 3] = i == SMOKES.length ? 0.7F : SMOKES_MUCH[i];
        }
        PostFxProgram p = common("wisp", f, back, wound);
        Vector3f right = side(back, 1, 0);
        p.set("EyeRight", right.x, right.y, right.z).set("Smoke", much).set("Strength", f.strength);
        p.setVec4Array("Source", sources, SMOKES.length + 1);
        p.sampler("Lightmap", 2, GL_TEXTURE_2D, f.lightmap).set("LightAt", f.lightU, f.lightV);
        PostFxGl.blend(PostFxGl.Blend.OVER);
        strips(f, WISPS);
    }

    /** The eye's own direction to the right or up, out of the matrix. */
    private static Vector3f side(Matrix4f back, float x, float y) {
        return back.transformProject(new Vector3f(x, y, 0)).sub(back.transformProject(new Vector3f(-x, -y, 0))).normalize();
    }

    private void strips(Frame f, int count) {
        glBindFramebuffer(GL_FRAMEBUFFER, f.target);
        glViewport(0, 0, width, height);
        glBindVertexArray(empty);
        glDrawArraysInstanced(GL_TRIANGLE_STRIP, 0, 4, count);
        PostFxGl.blend(PostFxGl.Blend.NONE);
        f.triangles += count * 2;
    }

    private void draw(Frame f, Mesh mesh) {
        glBindVertexArray(mesh.vao);
        glDrawElements(GL_TRIANGLES, mesh.count, GL_UNSIGNED_INT, 0L);
        f.triangles += mesh.count / 3;
    }

    private void dust(Frame f, Matrix4f back, Vector3f wound, Vector3f heart) {
        float grains = EvoLight.dust(f.tick);
        if (grains <= 0.0F) {
            return;
        }
        PostFxProgram p = common("dust", f, back, wound);
        Vector3f right = side(back, 1, 0);
        Vector3f up = side(back, 0, 1);
        p.set("EyeRight", right.x, right.y, right.z).set("EyeUp", up.x, up.y, up.z);
        p.set("Heart", heart.x, heart.y, heart.z).set("Grains", grains).set("Strength", f.strength);
        PostFxGl.blend(PostFxGl.Blend.SCREEN);
        strips(f, GRAINS);
    }

    private PostFxProgram common(String name, Frame f, Matrix4f back, Vector3f wound) {
        PostFxProgram p = programs.get(name);
        p.use();
        p.set("ViewProj", f.viewProjection).set("InvViewProj", back).set("FrameSize", width, height);
        p.set("DepthExtent", f.extentX, f.extentY).set("Tick", f.tick);
        p.set("Wound", wound.x, wound.y, wound.z, EvoLight.wound(f.tick) * f.warm);
        p.sampler("SceneDepth", 0, GL_TEXTURE_2D, f.sceneDepth).sampler("FigureDepth", 1, GL_TEXTURE_2D, figureDepth);
        p.sampler("FrontDepth", FRONT_UNIT, GL_TEXTURE_2D, f.frontDepth).set("SeenThrough", f.seenThrough);
        return p;
    }

    private void blur(int source, int into, int w, int h, float x, float y) {
        PostFxProgram p = programs.get("blur");
        p.use();
        p.sampler("Source", 0, GL_TEXTURE_2D, source).set("Along", x, y);
        fill(into, w, h);
    }

    private void shaft(int source, int into, Vector3f from, float share, float fall) {
        PostFxProgram p = programs.get("shaft");
        p.use();
        p.sampler("Source", 0, GL_TEXTURE_2D, source).set("From", from.x, from.y).set("Share", share).set("Fall", fall);
        fill(into, width / 4, height / 4);
    }

    private void fill(int framebuffer, int w, int h) {
        glBindFramebuffer(GL_FRAMEBUFFER, framebuffer);
        glViewport(0, 0, w, h);
        glBindVertexArray(empty);
        glDrawArrays(GL_TRIANGLES, 0, 3);
    }

    /** Where a point from the eye is in the picture, 0 to 1. */
    private static Vector3f seen(Frame f, Vector3f at) {
        Vector3f p = f.viewProjection.transformProject(at, new Vector3f());
        return p.mul(0.5F).add(0.5F, 0.5F, 0.5F);
    }

    /** How much of the picture's height one block at the wound takes. */
    private static float blockHigh(Frame f, Vector3f wound) {
        return Math.max(seen(f, new Vector3f(wound).add(0, 0.5F, 0)).distance(seen(f, new Vector3f(wound).sub(0, 0.5F, 0))), 1.0E-3F);
    }

    private static void rows(Matrix4f m, Vector3f origin, float[] into, int index) {
        int i = index * 12;
        into[i] = m.m00();
        into[i + 1] = m.m10();
        into[i + 2] = m.m20();
        into[i + 3] = m.m30() + origin.x;
        into[i + 4] = m.m01();
        into[i + 5] = m.m11();
        into[i + 6] = m.m21();
        into[i + 7] = m.m31() + origin.y;
        into[i + 8] = m.m02();
        into[i + 9] = m.m12();
        into[i + 10] = m.m22();
        into[i + 11] = m.m32() + origin.z;
    }

    // ---- what is kept on the card ----

    private Mesh mesh(float[] data) {
        int vao = glGenVertexArrays();
        int vertices = glGenBuffers();
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, vertices);
        FloatBuffer buffer = MemoryUtil.memAllocFloat(data.length);
        try {
            glBufferData(GL_ARRAY_BUFFER, buffer.put(data).flip(), GL_STATIC_DRAW);
        }
        finally {
            MemoryUtil.memFree(buffer);
        }
        long offset = 0L;
        for (int a = 0; a < FIGURE_SIZES.length; a++) {
            glEnableVertexAttribArray(a);
            glVertexAttribPointer(a, FIGURE_SIZES[a], GL_FLOAT, false, EvoShell.FLOATS * Float.BYTES, offset);
            offset += (long) FIGURE_SIZES[a] * Float.BYTES;
        }
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, quads);
        glBindVertexArray(0);
        return new Mesh(vao, vertices, data.length / EvoShell.FLOATS / 4 * 6);
    }

    private static int quadIndices(int most) {
        var buffer = MemoryUtil.memAllocInt(most * 6);
        try {
            for (int q = 0; q < most; q++) {
                buffer.put(q * 4).put(q * 4 + 1).put(q * 4 + 2).put(q * 4).put(q * 4 + 2).put(q * 4 + 3);
            }
            int id = glGenBuffers();
            glBindVertexArray(0);
            glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, id);
            glBufferData(GL_ELEMENT_ARRAY_BUFFER, buffer.flip(), GL_STATIC_DRAW);
            return id;
        }
        finally {
            MemoryUtil.memFree(buffer);
        }
    }

    private void size(int w, int h) {
        if (w == width && h == height) {
            return;
        }
        deleteTargets();
        width = w;
        height = h;
        copy = PostFxGl.texture2d(GL_RGBA8, GL_RGBA, GL_UNSIGNED_BYTE, w, h, false, 1);
        copyFbo = PostFxGl.framebuffer(copy);
        colour = PostFxGl.texture2d(GL_RGBA8, GL_RGBA, GL_UNSIGNED_BYTE, w, h, false, 1);
        facing = PostFxGl.texture2d(GL_RGBA16F, GL_RGBA, GL_FLOAT, w, h, false, 1);
        figureDepth = PostFxGl.texture2d(GL_DEPTH_COMPONENT32F, GL_DEPTH_COMPONENT, GL_FLOAT, w, h, false, 1);
        figureFbo = PostFxGl.framebuffer(colour, facing);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D, figureDepth, 0);
        air = PostFxGl.texture2d(GL_RGBA16F, GL_RGBA, GL_FLOAT, w / 2, h / 2, false, 1);
        airFbo = PostFxGl.framebuffer(air);
        for (int level = 0; level < BLOOMS; level++) {
            for (int k = 0; k < 2; k++) {
                glow[level][k] = PostFxGl.texture2d(GL_RGBA16F, GL_RGBA, GL_FLOAT, w / 4 >> level, h / 4 >> level, true, 1);
                glowFbo[level][k] = PostFxGl.framebuffer(glow[level][k]);
            }
        }
        for (int k = 0; k < 2; k++) {
            shaft[k] = PostFxGl.texture2d(GL_RGBA16F, GL_RGBA, GL_FLOAT, w / 4, h / 4, true, 1);
            shaftFbo[k] = PostFxGl.framebuffer(shaft[k]);
        }
    }

    private void deleteTargets() {
        for (int id : new int[] {copyFbo, figureFbo, airFbo, shaftFbo[0], shaftFbo[1]}) {
            PostFxGl.deleteFramebuffer(id);
        }
        for (int id : new int[] {copy, colour, facing, figureDepth, air, shaft[0], shaft[1]}) {
            PostFxGl.deleteTexture(id);
        }
        for (int level = 0; level < BLOOMS; level++) {
            for (int k = 0; k < 2; k++) {
                PostFxGl.deleteFramebuffer(glowFbo[level][k]);
                PostFxGl.deleteTexture(glow[level][k]);
                glowFbo[level][k] = glow[level][k] = 0;
            }
        }
        copy = copyFbo = colour = facing = figureDepth = figureFbo = air = airFbo = 0;
        shaft[0] = shaft[1] = shaftFbo[0] = shaftFbo[1] = 0;
        width = height = 0;
        figureOf = null;
    }

    private void deleteMeshes() {
        if (plates != null) {
            plates.delete();
            under.delete();
            glDeleteBuffers(quads);
            plates = under = null;
        }
    }

    public void close() {
        deleteTargets();
        deleteKept();
        deleteMeshes();
        programs.values().forEach(PostFxProgram::delete);
        programs.clear();
        if (empty != 0) {
            glDeleteVertexArrays(empty);
            empty = 0;
        }
    }
}
