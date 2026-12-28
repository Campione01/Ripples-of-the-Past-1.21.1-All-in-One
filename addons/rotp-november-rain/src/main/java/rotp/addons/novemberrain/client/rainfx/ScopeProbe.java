package rotp.addons.novemberrain.client.rainfx;

import static org.lwjgl.opengl.GL33C.*;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import javax.annotation.Nullable;

import org.joml.Matrix4f;
import org.joml.Vector4f;

import com.mojang.blaze3d.pipeline.RenderTarget;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import rotp.addons.novemberrain.rainfx.RainFxShape;
import rotp.addons.novemberrain.rainfx.detect.ProbeVerdict;
import rotp.addons.novemberrain.rainfx.detect.WeatherVisibility.Verdict;
import rotp.core.client.postfx.PostFxGl;

/**
 * The pixel probe (signal 2), run once per pack load and dimension when the programs could not tell or said VISIBLE: for
 * cycles of six frames with the zone's columns drawn through the weather hook and six without, 32 points over the
 * nearest columns (four across each, where rain.png's streaks may or may not fall) are read from the final image, one
 * pixel each into a pixel-pack buffer (read back a cycle later behind a fence, so the frame never waits). ProbeVerdict
 * decides from the last two frames of each block.
 */
public final class ScopeProbe {
    static final int BLOCK = 6;
    static final int CYCLE_FRAMES = 2 * BLOCK;
    static final int POINTS = 32;
    /** Where on a column the points fall: across its width (a fraction of it, from the centre) and up its height. */
    private static final double[][] SPOTS = {{-0.3D, 0.4D}, {-0.1D, 0.6D}, {0.1D, 0.4D}, {0.3D, 0.6D}};
    static final int INSET = 8;
    static final double PROBE_RANGE = 24.0D;
    static final double STEADY_MOVE = 0.02D;
    static final float STEADY_TURN = 0.3F;
    /** Recorded frames per cycle: the 5th and 6th with the columns, the 5th and 6th without. */
    private static final int RECORDED = 4;
    private static final int CYCLE_BYTES = RECORDED * POINTS * 4;

    @Nullable
    private static ZoneRainState.Zone zone;
    private static int frame = -1;
    private static int[][] points = new int[0][];
    private static boolean steady;
    private static Vec3 startPos = Vec3.ZERO;
    private static float startYaw;
    private static float startPitch;
    private static final List<ProbeVerdict.Cycle> CYCLES = new ArrayList<>();
    private static int recorded;
    private static final int[] PBO = new int[2];
    private static final long[] FENCE = new long[2];
    private static final boolean[] PENDING_STEADY = new boolean[2];
    private static final int[] PENDING_POINTS = new int[2];
    private static int cycleIndex;

    private ScopeProbe() {}

    /** Whether the weather hook draws this zone's base columns this frame (the probe's frames with them). */
    public static boolean drawsThisFrame(ZoneRainState.Zone z) {
        return z == zone && frame >= 0 && frame < BLOCK;
    }

    /** Whether the zone is being probed (the own pass leaves it alone meanwhile). */
    public static boolean probing(ZoneRainState.Zone z) {
        return z == zone && frame >= 0;
    }

    /** At AFTER_LEVEL, on the final image: read this frame's points, move the schedule on, start or end the probe. */
    public static void afterLevel(ClientLevel level, Camera camera, Matrix4f modelView, Matrix4f projection, float partial) {
        collect();
        if (!ScopeDetection.probeWanted()) {
            if (frame >= 0 || PBO[0] != 0 || PBO[1] != 0) {
                stop();
            }
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        boolean conditions = !minecraft.isPaused() && level.getRainLevel(partial) <= 0.0F
                && camera.getFluidInCamera() == FogType.NONE;
        if (frame < 0) {
            if (conditions) {
                startCycle(camera, modelView, projection, partial);
            }
            return;
        }
        steady &= conditions && zone != null && zone.active()
                && camera.getPosition().distanceTo(startPos) < STEADY_MOVE
                && Math.abs(Mth.wrapDegrees(camera.getYRot() - startYaw)) < STEADY_TURN
                && Math.abs(camera.getXRot() - startPitch) < STEADY_TURN;
        if (frame % BLOCK >= BLOCK - 2) {
            read(minecraft.getMainRenderTarget(), recorded++);
            if (frame < 0) {
                return;
            }
        }
        frame++;
        if (frame == CYCLE_FRAMES) {
            endCycle();
            if (!conditions || !startCycle(camera, modelView, projection, partial)) {
                zone = null;
                frame = -1;
            }
        }
    }

    /** A cycle over the nearest zone in reach, with its points as the camera sees them now. */
    private static boolean startCycle(Camera camera, Matrix4f modelView, Matrix4f projection, float partial) {
        ZoneRainState.Zone candidate = zone != null && zone.active() ? zone : candidate(camera.getPosition(), partial);
        if (candidate == null) {
            return false;
        }
        int[][] chosen = points(candidate, camera.getPosition(), modelView, projection, partial);
        if (chosen.length < ProbeVerdict.MIN_POINTS) {
            return false;
        }
        zone = candidate;
        points = chosen;
        frame = 0;
        steady = true;
        recorded = 0;
        startPos = camera.getPosition();
        startYaw = camera.getYRot();
        startPitch = camera.getXRot();
        return true;
    }

    @Nullable
    private static ZoneRainState.Zone candidate(Vec3 camera, float partial) {
        ZoneRainState.Zone best = null;
        double bestDist = PROBE_RANGE * PROBE_RANGE;
        for (ZoneRainState.Zone z : ZoneRainState.zones()) {
            if (!z.active() || z.shape() == RainFxShape.NONE || z.dropColumn() || z.columns().isEmpty()) {
                continue;
            }
            double d = camera.distanceToSqr(z.x(partial), z.y() + 1.5D, z.z(partial));
            if (d < bestDist) {
                bestDist = d;
                best = z;
            }
        }
        return best;
    }

    /** Four spots on each of the nearest columns in front of the camera, in frame pixels, kept 8 pixels inside. */
    private static int[][] points(ZoneRainState.Zone z, Vec3 camera, Matrix4f modelView, Matrix4f projection,
            float partial) {
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        Matrix4f viewProj = new Matrix4f(projection).mul(modelView);
        List<double[]> found = new ArrayList<>();
        for (ZoneRainState.DrawColumn c : z.columns()) {
            if (c.wall()) {
                continue;
            }
            double x = z.x(partial) + c.dx() - camera.x;
            double zz = z.z(partial) + c.dz() - camera.z;
            double len = Math.sqrt(x * x + zz * zz);
            // across the line from the camera, as the weather hook turns the quad
            double ax = len < 1.0E-4D ? c.width() : -zz / len * c.width();
            double az = len < 1.0E-4D ? 0.0D : x / len * c.width();
            for (double[] spot : SPOTS) {
                double y = c.bottom() + (c.top() - c.bottom()) * spot[1] - camera.y;
                double px0 = x + ax * spot[0];
                double pz0 = zz + az * spot[0];
                Vector4f clip = viewProj.transform(new Vector4f((float) px0, (float) y, (float) pz0, 1.0F));
                if (clip.w <= 1.0E-4F) {
                    continue;
                }
                double px = (clip.x / clip.w * 0.5D + 0.5D) * main.width;
                double py = (clip.y / clip.w * 0.5D + 0.5D) * main.height;
                if (px < INSET || py < INSET || px > main.width - INSET || py > main.height - INSET) {
                    continue;
                }
                found.add(new double[] {x * x + y * y + zz * zz, px, py});
            }
        }
        found.sort(Comparator.comparingDouble(p -> p[0]));
        int n = Math.min(POINTS, found.size());
        int[][] out = new int[n][];
        for (int i = 0; i < n; i++) {
            out[i] = new int[] {(int) found.get(i)[1], (int) found.get(i)[2]};
        }
        return out;
    }

    /** One pixel per point into this cycle's buffer, asynchronously (a pixel-pack buffer is bound). */
    private static void read(RenderTarget main, int recordedFrame) {
        int buffer = cycleIndex & 1;
        PostFxGl.saving(() -> {
            if (PBO[buffer] == 0) {
                PBO[buffer] = glGenBuffers();
                glBindBuffer(GL_PIXEL_PACK_BUFFER, PBO[buffer]);
                glBufferData(GL_PIXEL_PACK_BUFFER, CYCLE_BYTES, GL_STREAM_READ);
            }
            if (recordedFrame == 0 && FENCE[buffer] != 0) {
                // twelve frames on, the old read is long done; wait only as a safeguard
                glClientWaitSync(FENCE[buffer], GL_SYNC_FLUSH_COMMANDS_BIT, 1_000_000_000L);
                collectSlot(buffer);
                if (PBO[buffer] == 0) {
                    return;
                }
            }
            glBindFramebuffer(GL_READ_FRAMEBUFFER, main.frameBufferId);
            glBindBuffer(GL_PIXEL_PACK_BUFFER, PBO[buffer]);
            glPixelStorei(GL_PACK_ALIGNMENT, 1);
            for (int p = 0; p < points.length; p++) {
                glReadPixels(points[p][0], points[p][1], 1, 1, GL_RGBA, GL_UNSIGNED_BYTE,
                        (long) (recordedFrame * POINTS + p) * 4L);
            }
            glPixelStorei(GL_PACK_ALIGNMENT, 4);
        });
    }

    private static void endCycle() {
        int buffer = cycleIndex & 1;
        if (PBO[buffer] != 0) {
            FENCE[buffer] = glFenceSync(GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
            PENDING_STEADY[buffer] = steady && recorded == RECORDED;
            PENDING_POINTS[buffer] = points.length;
        }
        cycleIndex++;
    }

    /** Reads back every finished cycle whose fence has passed, and decides when ProbeVerdict can. */
    private static void collect() {
        for (int buffer = 0; buffer < 2; buffer++) {
            if (FENCE[buffer] == 0) {
                continue;
            }
            int status = glClientWaitSync(FENCE[buffer], 0, 0L);
            if (status == GL_ALREADY_SIGNALED || status == GL_CONDITION_SATISFIED) {
                int slot = buffer;
                PostFxGl.saving(() -> collectSlot(slot));
            }
        }
    }

    private static void collectSlot(int buffer) {
        glDeleteSync(FENCE[buffer]);
        FENCE[buffer] = 0;
        int n = PENDING_POINTS[buffer];
        float[][] lum = new float[RECORDED][n];
        glBindBuffer(GL_PIXEL_PACK_BUFFER, PBO[buffer]);
        ByteBuffer data = glMapBufferRange(GL_PIXEL_PACK_BUFFER, 0, CYCLE_BYTES, GL_MAP_READ_BIT);
        if (data == null) {
            glBindBuffer(GL_PIXEL_PACK_BUFFER, 0);
            return;
        }
        for (int f = 0; f < RECORDED; f++) {
            for (int p = 0; p < n; p++) {
                int at = (f * POINTS + p) * 4;
                float r = (data.get(at) & 0xFF) / 255.0F;
                float g = (data.get(at + 1) & 0xFF) / 255.0F;
                float b = (data.get(at + 2) & 0xFF) / 255.0F;
                lum[f][p] = 0.2126F * r + 0.7152F * g + 0.0722F * b;
            }
        }
        glUnmapBuffer(GL_PIXEL_PACK_BUFFER);
        glBindBuffer(GL_PIXEL_PACK_BUFFER, 0);
        CYCLES.add(new ProbeVerdict.Cycle(PENDING_STEADY[buffer], lum[0], lum[1], lum[2], lum[3]));
        Verdict verdict = ProbeVerdict.evaluate(CYCLES);
        if (verdict != null || CYCLES.size() >= ProbeVerdict.MAX_CYCLES) {
            int counted = (int) CYCLES.stream().filter(ProbeVerdict.Cycle::steady).count();
            ScopeDetection.probeFinished(verdict, "cycles=" + CYCLES.size() + " steady=" + counted + " points=" + n);
            stop();
        }
    }

    /** Ends the probe and frees its buffers; a new pack load starts it again. */
    static void stop() {
        zone = null;
        frame = -1;
        for (int i = 0; i < 2; i++) {
            if (FENCE[i] != 0) {
                glDeleteSync(FENCE[i]);
                FENCE[i] = 0;
            }
            if (PBO[i] != 0) {
                glDeleteBuffers(PBO[i]);
                PBO[i] = 0;
            }
        }
        CYCLES.clear();
        cycleIndex = 0;
    }
}
