package rotp.addons.ger.client.evolution.air;

import static org.lwjgl.opengl.GL33C.*;

import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import javax.annotation.Nullable;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.system.MemoryUtil;

import rotp.addons.ger.client.evolution.real.EvoLight;
import rotp.addons.ger.client.evolution.real.EvoPass;
import rotp.addons.ger.evolution.GerEvolutionTimeline;
import rotp.core.client.postfx.PostFxGl;
import rotp.core.client.postfx.PostFxProgram;

/**
 * Draws the air about the evolution over the picture that {@link EvoPass} has finished: the mist on the ground, the flame
 * round the user and Requiem together, splinters of the ground and dust that rise, the bands of golden cloud. Raw GL; the
 * caller has saved the state. Render thread only.
 */
public final class AirPass {
    /** The shaders' folder under the module's shaders. */
    public static final String ROOT = "evo_air";
    /** How many blocks the ground's heights span, each way; one height a block. */
    public static final int GROUND_BLOCKS = 12;
    private static final int[] TWO_TRIANGLES = {0, 1, 2, 0, 2, 3};
    private static final int BANDS = 4;
    private static final int STONES = 26;
    /** The corners of one stone's twenty faces, as stone.vsh has them. */
    private static final int STONE_CORNERS = 60;
    /** How high the lightest splinters get over the ground, in blocks. */
    private static final float STONES_UP_BLOCKS = 2.3F;
    private static final int MOTES = 110;
    /** Mist and clouds are worked out at the frame's size divided by this. */
    private static final int VOLUME_SHARE = 3;
    /** The flame's window: its size in points, and how far it goes from the middle of the two, in blocks. */
    private static final int WINDOW = 416;
    private static final int OUTLINE = WINDOW / 2;
    private static final int WIDELY = OUTLINE / 4;
    private static final float WINDOW_ASIDE = 2.3F;
    private static final float WINDOW_DOWN = 1.75F;
    private static final float WINDOW_UP = 2.85F;
    /** How high the flame reaches over what it burns on, in blocks. */
    private static final float FLAME_BLOCKS = 0.95F;
    /** The flame stands so far behind their middle, in blocks. */
    private static final float BEHIND_BLOCKS = 0.1F;
    /** The middle of a body over its feet, in blocks. */
    private static final float BODY_MIDDLE_BLOCKS = 1.05F;
    /** Requiem's body from his middle: across, down, up, in blocks. */
    private static final float[] FIGURE_REACH = {1.15F, 1.32F, 1.85F};
    private static final float HEAD_BLOCKS = 0.36F;
    private static final float NEAREST_BLOCKS = 0.45F;
    /**
     * For each band: its bearing from the way the user looks, in degrees to the left; its distance, its height over the user's
     * feet, half its length.
     */
    private static final float[][] CLOUDS = {{116, 2.6F, 1.8F, 2.9F}, {-130, 2.8F, 2.3F, 3.2F}, {170, 4.0F, 2.8F, 3.4F},
            {-100, 2.9F, 1.5F, 2.6F}};
    private static final float CLOUD_BLOCKS_A_TICK = 0.0045F;

    /** What {@link EvoPass.Frame} does not know. Places are from {@link EvoPass.Frame#origin}. */
    public static final class Surroundings {
        /** The user's body, the corners of its quads from the eye; empty when nobody sees it, as with their own eyes. */
        public float[] user = {};
        /** The middle of the user's head, null when their body is not to be seen. */
        @Nullable public Vector3f userHead;
        /** The middle of Requiem's head, null while he is not to be seen. */
        @Nullable public Vector3f figureHead;
        /** The middle of the mist, on the ground; it follows them. */
        public final Vector3f mist = new Vector3f();
        /** Where on the ground the two were when they left it; it stays there. */
        public final Vector3f left = new Vector3f();
        /** The ground's height for each block, rows along x, from {@link #groundX} and {@link #groundZ} on. */
        public float[] heights = new float[GROUND_BLOCKS * GROUND_BLOCKS];
        public float groundX;
        public float groundZ;
        /** Which way the user looked as they left the ground: x and z, length 1. */
        public float lookX;
        public float lookZ = 1.0F;
        /** Whether this is the user's own first person view. */
        public boolean ownEyes;
        /** The texture of the ground they left, the part of it that is the block's own, and its tint; 0 for no splinters. */
        public int groundSkin;
        public final float[] groundSkinAt = {0.0F, 0.0F, 1.0F, 1.0F};
        public final Vector3f groundTint = new Vector3f(1.0F);
    }

    private final Map<String, PostFxProgram> programs = new HashMap<>();
    private int empty;
    private int bodyVao;
    private int bodyVertices;
    private int ground;
    // of a fixed size
    private int outline;
    private int outlineFbo;
    private final int[] near = new int[2];
    private final int[] nearFbo = new int[2];
    private final int[] wide = new int[2];
    private final int[] wideFbo = new int[2];
    private int flame;
    private int flameFbo;
    private final int[][] glow = new int[2][2];
    private final int[][] glowFbo = new int[2][2];
    // of the frame's size
    private int width;
    private int height;
    private int volume;
    private int stops;
    private int volumeFbo;

    /** The middle of the two in this frame, from {@link EvoPass.Frame#origin}. */
    private final Vector3f two = new Vector3f();
    // the flame's window in this frame
    private final Vector3f middle = new Vector3f();
    private final Vector3f facing = new Vector3f();
    private final float[] window = new float[4];
    private final float[] middleAt = new float[2];
    private final float[] steps = new float[4];
    private float rise;

    /** @param read a shader's text by its path under {@link #ROOT} */
    public void build(Function<String, String> read) {
        String full = "../" + EvoPass.ROOT + "/full.vsh";
        for (String name : List.of("shape", "flame", "volume", "lay")) {
            programs.put(name, PostFxProgram.build(name, full, name + ".fsh", List.of(), read));
        }
        programs.put("blur", PostFxProgram.build("blur", full, "../" + EvoPass.ROOT + "/blur.fsh", List.of(), read));
        programs.put("aura", PostFxProgram.build("aura", "window.vsh", "aura.fsh", List.of(), read));
        for (String name : List.of("stone", "mote")) {
            programs.put(name, PostFxProgram.build(name, name + ".vsh", name + ".fsh", List.of(), read));
        }
        programs.put("body", PostFxProgram.build("body", "body.vsh", "body.fsh", List.of("Position"), read));
        empty = glGenVertexArrays();
        bodyVao = glGenVertexArrays();
        bodyVertices = glGenBuffers();
        glBindVertexArray(bodyVao);
        glBindBuffer(GL_ARRAY_BUFFER, bodyVertices);
        glEnableVertexAttribArray(0);
        glVertexAttribPointer(0, 3, GL_FLOAT, false, 0, 0L);
        ground = PostFxGl.texture2d(GL_R32F, GL_RED, GL_FLOAT, GROUND_BLOCKS, GROUND_BLOCKS, true, 1);
        outline = target(OUTLINE);
        outlineFbo = PostFxGl.framebuffer(outline);
        flame = target(WINDOW);
        flameFbo = PostFxGl.framebuffer(flame);
        for (int k = 0; k < 2; k++) {
            near[k] = target(OUTLINE);
            nearFbo[k] = PostFxGl.framebuffer(near[k]);
            wide[k] = target(WIDELY);
            wideFbo[k] = PostFxGl.framebuffer(wide[k]);
            for (int level = 0; level < glow.length; level++) {
                glow[level][k] = target(OUTLINE / 2 >> level);
                glowFbo[level][k] = PostFxGl.framebuffer(glow[level][k]);
            }
        }
    }

    private static int target(int side) {
        return PostFxGl.texture2d(GL_RGBA16F, GL_RGBA, GL_FLOAT, side, side, true, 1);
    }

    /** @param figureDepth the depth of what {@code EvoPass} has drawn in this frame, of the frame's size */
    public void draw(EvoPass.Frame f, int figureDepth, Surroundings s) {
        float mist = EvoLight.mist(f.tick);
        float flameNow = EvoLight.flame(f.tick);
        boolean aloft = f.tick > GerEvolutionTimeline.RISE;
        if (!f.rises || mist <= 0.0F && !aloft) {
            return;
        }
        // from the feet: the middle of a body between two of them; with the user's own eyes there is only Requiem's
        two.set(f.user).lerp(f.stand, s.ownEyes ? 1.0F : 0.5F).add(0.0F, BODY_MIDDLE_BLOCKS, 0.0F);
        size(f.width, f.height);
        Matrix4f back = new Matrix4f(f.viewProjection).invert();
        glDisable(GL_DEPTH_TEST);
        glDepthMask(false);
        glBindVertexArray(empty);
        ground(f, s);
        glColorMask(true, true, true, true);
        PostFxGl.blend(PostFxGl.Blend.NONE);
        List<float[]> bands = aloft ? bands(f, s) : List.of();
        boolean air = mist > 0.0F || !bands.isEmpty();
        if (air) {
            volume(f, figureDepth, back, s, mist, bands);
        }
        boolean burns = flameNow > 0.0F && window(f);
        if (burns) {
            flame(f, figureDepth, back, s);
        }

        glColorMask(true, true, true, false);
        if (air) {
            PostFxProgram p = common("lay", f, figureDepth, back);
            p.sampler("Small", 2, GL_TEXTURE_2D, volume).sampler("Stops", 3, GL_TEXTURE_2D, stops).set("Strength", f.strength);
            PostFxGl.blend(PostFxGl.Blend.OVER);
            fill(f.target, width, height);
        }
        if (burns) {
            aura(f, figureDepth, back, s, flameNow);
        }
        if (aloft && s.groundSkin != 0) {
            stones(f, figureDepth, back, s, flameNow);
        }
        if (aloft) {
            motes(f, figureDepth, back);
        }
        PostFxGl.blend(PostFxGl.Blend.NONE);
        glColorMask(true, true, true, true);
    }

    // ---- mist and clouds ----

    private void volume(EvoPass.Frame f, int figureDepth, Matrix4f back, Surroundings s, float mist, List<float[]> bands) {
        PostFxProgram p = common("volume", f, figureDepth, back);
        light(p, f, 2);
        place(p, "Middle", s.mist, f).set("Mist", mist);
        groundAt(p, f, s, 3);
        float[] data = new float[BANDS * 8];
        for (int i = 0; i < bands.size(); i++) {
            System.arraycopy(bands.get(i), 0, data, i * 8, 8);
        }
        p.setInt("Bands", bands.size()).setVec4Array("Band", data, BANDS * 2);
        place(p, "Two", two, f);
        eye(p, back, s);
        fill(volumeFbo, width / VOLUME_SHARE, height / VOLUME_SHARE);
    }

    /** For each band there now: its middle from the eye and half its length; its direction, its strength, its own number. */
    private static List<float[]> bands(EvoPass.Frame f, Surroundings s) {
        List<float[]> out = new ArrayList<>();
        // they go up with the two, or they would lie below the horizon of whoever is up there
        float feet = Math.max(f.user.y, s.left.y);
        for (int i = 0; i < CLOUDS.length; i++) {
            float strength = EvoLight.cloud(i, CLOUDS.length, f.tick);
            if (strength <= 0.0F) {
                continue;
            }
            float[] c = CLOUDS[i];
            double bearing = Math.toRadians(c[0]);
            float cos = (float) Math.cos(bearing);
            float sin = (float) Math.sin(bearing);
            // the way out from the two, and the way along the band
            float x = s.lookX * cos + s.lookZ * sin;
            float z = s.lookZ * cos - s.lookX * sin;
            float along = (f.tick - GerEvolutionTimeline.RISE - 45.0F) * CLOUD_BLOCKS_A_TICK * ((i & 1) == 0 ? 1.0F : -1.0F);
            out.add(new float[] {f.origin.x + s.left.x + x * c[1] - z * along, f.origin.y + feet + c[2],
                    f.origin.z + s.left.z + z * c[1] + x * along, c[3], -z, x, strength, 17.0F * i + 3.0F});
        }
        return out;
    }

    // ---- the flame ----

    /** Finds the part of the picture the flame is in; false when that is none, or when the eye is in it. */
    private boolean window(EvoPass.Frame f) {
        middle.set(two).add(f.origin);
        float away = middle.length();
        if (away < NEAREST_BLOCKS) {
            return false;
        }
        Vector3f to = new Vector3f(middle).div(away);
        Vector3f side = new Vector3f(to).cross(0.0F, 1.0F, 0.0F);
        if (side.length() < 0.05F) {
            // from straight above or below: the picture's own right
            new Matrix4f(f.viewProjection).invert().transformDirection(1.0F, 0.0F, 0.0F, side);
        }
        side.normalize();
        Vector3f up = new Vector3f(side).cross(to).normalize();
        rise = Math.max(up.y, 0.3F);
        facing.set(to).negate();
        float x0 = 9.0F;
        float y0 = 9.0F;
        float x1 = -9.0F;
        float y1 = -9.0F;
        for (int k = 0; k < 4; k++) {
            Vector3f at = new Vector3f(middle).fma((k & 1) == 0 ? -WINDOW_ASIDE : WINDOW_ASIDE, side)
                    .fma(k < 2 ? -WINDOW_DOWN : WINDOW_UP, up);
            org.joml.Vector4f clip = f.viewProjection.transform(new org.joml.Vector4f(at, 1.0F));
            if (clip.w < 0.1F) {
                x0 = y0 = -9.0F;
                x1 = y1 = 9.0F;
                break;
            }
            x0 = Math.min(x0, clip.x / clip.w);
            y0 = Math.min(y0, clip.y / clip.w);
            x1 = Math.max(x1, clip.x / clip.w);
            y1 = Math.max(y1, clip.y / clip.w);
        }
        x0 = Math.max(x0, -1.3F);
        y0 = Math.max(y0, -1.3F);
        x1 = Math.min(x1, 1.3F);
        y1 = Math.min(y1, 1.3F);
        if (x1 - x0 < 0.004F || y1 - y0 < 0.004F) {
            return false;
        }
        window[0] = x0 * 0.5F + 0.5F;
        window[1] = y0 * 0.5F + 0.5F;
        window[2] = (x1 - x0) * 0.5F;
        window[3] = (y1 - y0) * 0.5F;
        float[] at = inWindow(f, middle);
        float[] right = inWindow(f, new Vector3f(middle).fma(0.25F, side));
        float[] higher = inWindow(f, new Vector3f(middle).fma(0.25F, up));
        middleAt[0] = at[0];
        middleAt[1] = at[1];
        steps[0] = (right[0] - at[0]) * 4.0F;
        steps[1] = (right[1] - at[1]) * 4.0F;
        steps[2] = (higher[0] - at[0]) * 4.0F;
        steps[3] = (higher[1] - at[1]) * 4.0F;
        return Math.abs(steps[0] * steps[3] - steps[1] * steps[2]) > 1.0E-6F;
    }

    private float[] inWindow(EvoPass.Frame f, Vector3f at) {
        Vector3f p = f.viewProjection.transformProject(at, new Vector3f());
        return new float[] {(p.x * 0.5F + 0.5F - window[0]) / window[2], (p.y * 0.5F + 0.5F - window[1]) / window[3]};
    }

    private void flame(EvoPass.Frame f, int figureDepth, Matrix4f back, Surroundings s) {
        PostFxProgram p = windowed("shape", f, figureDepth, back);
        place(p, "Figure", new Vector3f(f.stand).add(0.0F, BODY_MIDDLE_BLOCKS, 0.0F), f);
        p.set("FigureReach", FIGURE_REACH[0], FIGURE_REACH[1], FIGURE_REACH[2]);
        fill(outlineFbo, OUTLINE, OUTLINE);
        if (s.user.length > 0) {
            windowed("body", f, figureDepth, back);
            PostFxGl.blend(PostFxGl.Blend.MAX);
            quads(s.user);
            PostFxGl.blend(PostFxGl.Blend.NONE);
        }
        blur(outline, near, nearFbo, OUTLINE);
        blur(near[0], wide, wideFbo, WIDELY);

        p = windowed("flame", f, figureDepth, back);
        p.sampler("Near", 2, GL_TEXTURE_2D, near[0]).sampler("Wide", 3, GL_TEXTURE_2D, wide[0]);
        p.set("Rise", rise).set("Reach", FLAME_BLOCKS * EvoLight.reach(f.tick)).set("Cold", EvoLight.cold(f.tick));
        fill(flameFbo, WINDOW, WINDOW);
        blur(flame, glow[0], glowFbo[0], OUTLINE / 2);
        blur(glow[0][0], glow[1], glowFbo[1], OUTLINE / 4);
    }

    private void aura(EvoPass.Frame f, int figureDepth, Matrix4f back, Surroundings s, float strength) {
        PostFxProgram p = windowed("aura", f, figureDepth, back);
        p.sampler("Near", 2, GL_TEXTURE_2D, near[0]).sampler("Wide", 3, GL_TEXTURE_2D, wide[0]);
        p.sampler("Flame", 4, GL_TEXTURE_2D, flame).sampler("Glow0", 5, GL_TEXTURE_2D, glow[0][0]);
        p.sampler("Glow1", 6, GL_TEXTURE_2D, glow[1][0]);
        p.set("Middle", middle.x - facing.x * BEHIND_BLOCKS, middle.y - facing.y * BEHIND_BLOCKS,
                middle.z - facing.z * BEHIND_BLOCKS).set("Facing", facing.x, facing.y, facing.z);
        p.set("Strength", strength * f.strength).set("Cold", EvoLight.cold(f.tick));
        light(p, f, 7);
        eye(p, back, s);
        p.sampler("Outline", 8, GL_TEXTURE_2D, outline);
        // the pose lets the toes hang a little lower than the feet's place once they are up
        float over = Math.max(f.user.y - s.mist.y, 0.0F);
        p.set("Soles", f.user.y + f.origin.y + Math.max(0.01F - 0.3F * over, -0.1F));
        float[] heads = new float[8];
        head(heads, 0, s.figureHead, f.origin);
        head(heads, 4, s.userHead, f.origin);
        p.setVec4Array("Heads", heads, 2);
        PostFxGl.blend(PostFxGl.Blend.OVER);
        glBindFramebuffer(GL_FRAMEBUFFER, f.target);
        glViewport(0, 0, width, height);
        glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
    }

    private static void head(float[] into, int at, @Nullable Vector3f head, Vector3f origin) {
        if (head == null) {
            return;
        }
        into[at] = head.x + origin.x;
        into[at + 1] = head.y + origin.y;
        into[at + 2] = head.z + origin.z;
        into[at + 3] = HEAD_BLOCKS;
    }

    /** Draws quads by their corners alone, three numbers each. */
    private void quads(float[] corners) {
        int count = corners.length / 12;
        FloatBuffer buffer = MemoryUtil.memAllocFloat(count * 18);
        try {
            for (int quad = 0; quad < count; quad++) {
                for (int corner : TWO_TRIANGLES) {
                    buffer.put(corners, quad * 12 + corner * 3, 3);
                }
            }
            glBindVertexArray(bodyVao);
            glBindBuffer(GL_ARRAY_BUFFER, bodyVertices);
            glBufferData(GL_ARRAY_BUFFER, buffer.flip(), GL_STREAM_DRAW);
        }
        finally {
            MemoryUtil.memFree(buffer);
        }
        glDrawArrays(GL_TRIANGLES, 0, count * 6);
        glBindVertexArray(empty);
    }

    // ---- what rises ----

    private void stones(EvoPass.Frame f, int figureDepth, Matrix4f back, Surroundings s, float light) {
        PostFxProgram p = common("stone", f, figureDepth, back);
        light(p, f, 2);
        place(p, "Middle", s.left, f);
        groundAt(p, f, s, 3);
        place(p, "Flame", two, f).set("Light", light).set("Cold", EvoLight.cold(f.tick)).set("Strength", f.strength);
        p.sampler("Skin", 4, GL_TEXTURE_2D, s.groundSkin);
        p.set("SkinAt", s.groundSkinAt[0], s.groundSkinAt[1], s.groundSkinAt[2], s.groundSkinAt[3]);
        p.set("Tint", s.groundTint.x, s.groundTint.y, s.groundTint.z);
        p.set("Sky0", f.sky0.x, f.sky0.y, f.sky0.z).set("Sky1", f.sky1.x, f.sky1.y, f.sky1.z);
        p.set("Since", f.tick - GerEvolutionTimeline.RISE).set("Sunk", EvoLight.sunk(f.tick)).set("Ceiling", STONES_UP_BLOCKS);
        PostFxGl.blend(PostFxGl.Blend.OVER);
        glBindFramebuffer(GL_FRAMEBUFFER, f.target);
        glViewport(0, 0, width, height);
        glDrawArraysInstanced(GL_TRIANGLES, 0, STONE_CORNERS, STONES);
    }

    private void motes(EvoPass.Frame f, int figureDepth, Matrix4f back) {
        float grains = EvoLight.motes(f.tick);
        if (grains <= 0.0F) {
            return;
        }
        PostFxProgram p = common("mote", f, figureDepth, back);
        Vector3f right = back.transformProject(new Vector3f(1, 0, 0)).sub(back.transformProject(new Vector3f(-1, 0, 0))).normalize();
        Vector3f up = back.transformProject(new Vector3f(0, 1, 0)).sub(back.transformProject(new Vector3f(0, -1, 0))).normalize();
        p.set("EyeRight", right.x, right.y, right.z).set("EyeUp", up.x, up.y, up.z);
        place(p, "Feet", new Vector3f(two).sub(0.0F, BODY_MIDDLE_BLOCKS, 0.0F), f);
        p.set("Grains", grains).set("Strength", f.strength);
        PostFxGl.blend(PostFxGl.Blend.SCREEN);
        glBindFramebuffer(GL_FRAMEBUFFER, f.target);
        glViewport(0, 0, width, height);
        glDrawArraysInstanced(GL_TRIANGLE_STRIP, 0, 4, MOTES);
    }

    // ---- what the passes share ----

    private PostFxProgram common(String name, EvoPass.Frame f, int figureDepth, Matrix4f back) {
        PostFxProgram p = programs.get(name);
        p.use();
        p.set("ViewProj", f.viewProjection).set("InvViewProj", back).set("FrameSize", width, height);
        p.set("DepthExtent", f.extentX, f.extentY).set("Tick", f.tick);
        place(p, "Origin", new Vector3f(), f);
        Vector3f wound = new Vector3f(f.wound).add(f.origin);
        p.set("Wound", wound.x, wound.y, wound.z, EvoLight.wound(f.tick));
        p.sampler("SceneDepth", 0, GL_TEXTURE_2D, f.sceneDepth).sampler("FigureDepth", 1, GL_TEXTURE_2D, figureDepth);
        p.sampler("FrontDepth", EvoPass.FRONT_UNIT, GL_TEXTURE_2D, f.frontDepth).set("SeenThrough", f.seenThrough);
        return p;
    }

    private PostFxProgram windowed(String name, EvoPass.Frame f, int figureDepth, Matrix4f back) {
        PostFxProgram p = common(name, f, figureDepth, back);
        p.set("Window", window[0], window[1], window[2], window[3]).set("MiddleAt", middleAt[0], middleAt[1]);
        return p.set("Steps", steps[0], steps[1], steps[2], steps[3]);
    }

    private static PostFxProgram place(PostFxProgram p, String name, Vector3f at, EvoPass.Frame f) {
        return p.set(name, at.x + f.origin.x, at.y + f.origin.y, at.z + f.origin.z);
    }

    private static void light(PostFxProgram p, EvoPass.Frame f, int unit) {
        p.sampler("Lightmap", unit, GL_TEXTURE_2D, f.lightmap).set("LightAt", f.lightU, f.lightV);
    }

    private static void eye(PostFxProgram p, Matrix4f back, Surroundings s) {
        Vector3f ahead = back.transformProject(new Vector3f(0.0F, 0.0F, 1.0F)).normalize();
        p.set("Ahead", ahead.x, ahead.y, ahead.z).set("OwnEyes", s.ownEyes ? 1.0F : 0.0F);
    }

    private void groundAt(PostFxProgram p, EvoPass.Frame f, Surroundings s, int unit) {
        p.sampler("Ground", unit, GL_TEXTURE_2D, ground);
        p.set("GroundAt", s.groundX + f.origin.x, s.groundZ + f.origin.z, GROUND_BLOCKS);
    }

    /** The heights, from the eye. */
    private void ground(EvoPass.Frame f, Surroundings s) {
        FloatBuffer buffer = MemoryUtil.memAllocFloat(s.heights.length);
        try {
            for (float height : s.heights) {
                buffer.put(height + f.origin.y);
            }
            PostFxGl.bind(0, GL_TEXTURE_2D, ground);
            glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, GROUND_BLOCKS, GROUND_BLOCKS, GL_RED, GL_FLOAT, buffer.flip());
        }
        finally {
            MemoryUtil.memFree(buffer);
        }
    }

    /** {@code source} softened into {@code pair[0]}, both ways. */
    private void blur(int source, int[] pair, int[] framebuffers, int side) {
        PostFxProgram p = programs.get("blur");
        p.use();
        p.sampler("Source", 0, GL_TEXTURE_2D, source).set("Along", 1.0F / side, 0.0F);
        fill(framebuffers[1], side, side);
        p.sampler("Source", 0, GL_TEXTURE_2D, pair[1]).set("Along", 0.0F, 1.0F / side);
        fill(framebuffers[0], side, side);
    }

    private static void fill(int framebuffer, int w, int h) {
        glBindFramebuffer(GL_FRAMEBUFFER, framebuffer);
        glViewport(0, 0, w, h);
        glDrawArrays(GL_TRIANGLES, 0, 3);
    }

    // ---- what is kept on the card ----

    private void size(int w, int h) {
        if (w == width && h == height) {
            return;
        }
        deleteVolume();
        width = w;
        height = h;
        int sw = Math.max(w / VOLUME_SHARE, 1);
        int sh = Math.max(h / VOLUME_SHARE, 1);
        volume = PostFxGl.texture2d(GL_RGBA16F, GL_RGBA, GL_FLOAT, sw, sh, false, 1);
        stops = PostFxGl.texture2d(GL_R16F, GL_RED, GL_FLOAT, sw, sh, false, 1);
        volumeFbo = PostFxGl.framebuffer(volume, stops);
    }

    private void deleteVolume() {
        PostFxGl.deleteFramebuffer(volumeFbo);
        PostFxGl.deleteTexture(volume);
        PostFxGl.deleteTexture(stops);
        volume = stops = volumeFbo = 0;
        width = height = 0;
    }

    public void close() {
        deleteVolume();
        for (int[] framebuffers : new int[][] {{outlineFbo, flameFbo}, nearFbo, wideFbo, glowFbo[0], glowFbo[1]}) {
            for (int id : framebuffers) {
                PostFxGl.deleteFramebuffer(id);
            }
        }
        for (int[] textures : new int[][] {{ground, outline, flame}, near, wide, glow[0], glow[1]}) {
            for (int id : textures) {
                PostFxGl.deleteTexture(id);
            }
        }
        programs.values().forEach(PostFxProgram::delete);
        programs.clear();
        if (empty != 0) {
            glDeleteVertexArrays(empty);
            glDeleteVertexArrays(bodyVao);
            glDeleteBuffers(bodyVertices);
            empty = bodyVao = bodyVertices = 0;
        }
    }
}
