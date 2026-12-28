package rotp.addons.novemberrain.client.rainfx.own;

import static org.lwjgl.opengl.GL33C.*;

import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;

import javax.annotation.Nullable;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import rotp.addons.novemberrain.NovemberRainAddon;
import rotp.addons.novemberrain.NovemberRainZones;
import rotp.addons.novemberrain.client.rainfx.ScopeProbe;
import rotp.addons.novemberrain.client.rainfx.ZoneRainState;
import rotp.addons.novemberrain.rainfx.OwnRainDrops;
import rotp.addons.novemberrain.rainfx.RainFxScope;
import rotp.addons.novemberrain.rainfx.RainFxShape;
import rotp.addons.novemberrain.rainfx.ZoneRainField;
import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.client.ClientTimeStopHandler;
import rotp.core.client.cosmos.CosmosRenderExtent;
import rotp.core.client.postfx.PostFxGl;
import rotp.core.client.postfx.PostFxProgram;
import rotp.core.client.postfx.SceneDepth;

/**
 * November Rain's own rain under a pack that hides rain in clear weather (OWN scope), drawn over the pack's final image
 * at AFTER_LEVEL: the frame copied inside the zones' screen box, then the wet look, the streaks and the splashes, all
 * depth-tested against core's SceneDepth copies, under one saved GL state. GL objects are made only at frame start. A
 * failure is logged once and turns the zones to the drip path until the next resource reload.
 */
@EventBusSubscriber(modid = NovemberRainAddon.MOD_ID, value = Dist.CLIENT)
public final class OwnRainPass {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String ROOT = "rainfx";
    static final int MAX_ZONES = 8;
    private static final int UNIT_DEPTH_A = 0;
    private static final int UNIT_DEPTH_B = 1;
    private static final int UNIT_COPY = 2;
    private static final int UNIT_FIELD = 3;
    private static final long IDLE_NANOS = 10_000_000_000L;
    private static final int FULL_STEPS = 12;
    private static final int LOW_STEPS = 4;
    private static final float LOW_DROPS = 0.6F;
    private static final int TIMER_SLOTS = 4;

    private static boolean failed;
    private static boolean depthMissing;
    private static boolean stale = true;
    private static boolean wanted;
    @Nullable
    private static PostFxProgram wet;
    @Nullable
    private static PostFxProgram streak;
    @Nullable
    private static PostFxProgram splash;
    private static int vao;
    private static int copyTexture;
    private static int copyFbo;
    private static int copyW;
    private static int copyH;
    private static int fieldTexture;
    /** The texels from one zone's cells to the next's: the widest field uploaded for this frame. */
    private static int fieldStride = ZoneRainField.SIZE;
    private static long lastUsed;
    private static final Budget BUDGET = new Budget();

    private OwnRainPass() {}

    /** Whether OWN zones should take the drip path: a failed pass, or no depth to test against this frame. */
    public static boolean failing() {
        return failed || depthMissing;
    }

    /** The resource reload: programs are rebuilt at the next frame start and a failed pass gets another go. */
    public static ResourceManagerReloadListener reloadListener() {
        return (ResourceManager manager) -> {
            stale = true;
            failed = false;
        };
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        RenderSystem.recordRenderCall(OwnRainPass::release);
    }

    /** Frame start: whether an own-rain zone is near, then depth asked of core and GL objects made, outside the world. */
    @SubscribeEvent
    public static void beginFrame(RenderFrameEvent.Pre event) {
        Minecraft minecraft = Minecraft.getInstance();
        long now = System.nanoTime();
        wanted = minecraft.level != null && ZoneRainState.scope() == RainFxScope.OWN && anyNear(minecraft);
        if (!wanted) {
            if (lastUsed != 0L && now - lastUsed > IDLE_NANOS) {
                release();
            }
            return;
        }
        lastUsed = now;
        if (failed) {
            return;
        }
        SceneDepth.request();
        try {
            PostFxGl.saving(() -> prepare(minecraft));
        }
        catch (RuntimeException | LinkageError failure) {
            fail("preparing its programs and targets", failure);
        }
    }

    private static boolean anyNear(Minecraft minecraft) {
        Vec3 camera = minecraft.gameRenderer.getMainCamera().getPosition();
        for (ZoneRainState.Zone zone : ZoneRainState.zones()) {
            if ((zone.active() || zone.localWet() > 0.01F)
                    && camera.distanceToSqr(zone.x(1.0F), zone.y(), zone.z(1.0F)) < ZoneRainState.FX_RANGE * ZoneRainState.FX_RANGE) {
                return true;
            }
        }
        return false;
    }

    private static void prepare(Minecraft minecraft) {
        if (stale || wet == null) {
            deletePrograms();
            Function<String, String> read = PostFxProgram.resources(minecraft.getResourceManager(), NovemberRainAddon.MOD_ID, ROOT);
            wet = PostFxProgram.build("rainfx/wet", "fullscreen.vsh", "wet.fsh", List.of(), read);
            streak = PostFxProgram.build("rainfx/streak", "streak.vsh", "streak.fsh", List.of(), read);
            splash = PostFxProgram.build("rainfx/splash", "splash.vsh", "splash.fsh", List.of(), read);
            stale = false;
        }
        if (vao == 0) {
            vao = glGenVertexArrays();
        }
        if (fieldTexture == 0) {
            fieldTexture = PostFxGl.texture2d(GL_RGBA16F, GL_RGBA, GL_FLOAT, ZoneRainField.MAX_SIZE * MAX_ZONES,
                    ZoneRainField.MAX_SIZE, false, 1);
        }
        RenderTarget main = minecraft.getMainRenderTarget();
        if (copyTexture == 0 || copyW != main.width || copyH != main.height) {
            PostFxGl.deleteFramebuffer(copyFbo);
            PostFxGl.deleteTexture(copyTexture);
            copyTexture = PostFxGl.texture2d(GL_RGBA8, GL_RGBA, GL_UNSIGNED_BYTE, main.width, main.height, true, 1);
            copyFbo = PostFxGl.framebuffer(copyTexture);
            copyW = main.width;
            copyH = main.height;
        }
    }

    /** After the pack's final image; before other add-ons' effects drawn later at lower priority. */
    @SubscribeEvent(priority = EventPriority.NORMAL)
    public static void afterLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null || ClientRenderCompatibility.isIrisShadowPass()) {
            return;
        }
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Camera camera = event.getCamera();
        ScopeProbe.afterLevel(level, camera, event.getModelViewMatrix(), event.getProjectionMatrix(), partial);
        if (!wanted || failed || camera.getFluidInCamera() != FogType.NONE) {
            return;
        }
        RenderSystem.assertOnRenderThread();
        try {
            draw(level, camera, event.getModelViewMatrix(), event.getProjectionMatrix(), event.getFrustum(), partial);
        }
        catch (RuntimeException | LinkageError failure) {
            fail("drawing", failure);
        }
    }

    private record Slot(ZoneRainState.Zone zone, double x, double z, int index) {}

    private static void draw(ClientLevel level, Camera camera, Matrix4f modelView, Matrix4f projection, Frustum frustum,
            float partial) {
        Vec3 cam = camera.getPosition();
        float drawPartial = ClientTimeStopHandler.getConstantWorldPartialTick(partial);
        List<Slot> slots = zones(cam, frustum, drawPartial);
        if (slots.isEmpty()) {
            return;
        }
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        Matrix4f viewProj = new Matrix4f(projection).mul(modelView);
        int[] rect = rect(viewProj, slots, cam, main.width, main.height);
        if (rect == null) {
            return;
        }
        int depthA = SceneDepth.depthA();
        int depthB = SceneDepth.depthB();
        depthMissing = depthA == 0 && depthB == 0 || CosmosRenderExtent.unavailable()
                || SceneDepth.width() != main.width || SceneDepth.height() != main.height;
        if (depthMissing || wet == null || copyTexture == 0) {
            return;
        }
        int ticks = Minecraft.getInstance().levelRenderer.getTicks();
        float seconds = ((ticks & 131071) + drawPartial) / 20.0F;
        Slot near = slots.get(0);
        OwnRainLight.Sky sky = OwnRainLight.at(level, near.x(), near.zone().y() + 2.0D, near.z(), drawPartial);
        View view = new View(main.width, main.height, viewProj, new Matrix4f(viewProj).invert(), cam, camera, projection.m11(),
                seconds, sky, depthA, depthB);
        PostFxGl.saving(() -> {
            BUDGET.begin();
            PostFxGl.plain();
            glBindVertexArray(vao);
            uploadField(slots);
            glBindFramebuffer(GL_READ_FRAMEBUFFER, main.frameBufferId);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, copyFbo);
            // the reflections and the streaks' refraction read anywhere in the frame, not only where the zones are
            glBlitFramebuffer(0, 0, main.width, main.height, 0, 0, main.width, main.height, GL_COLOR_BUFFER_BIT, GL_NEAREST);
            glBindFramebuffer(GL_FRAMEBUFFER, main.frameBufferId);
            glViewport(0, 0, main.width, main.height);
            PostFxGl.scissor(rect);
            PostFxGl.blend(PostFxGl.Blend.MIX);
            // a drop's column wets nothing: with no rain zone the wet pass would shade the frame only to discard it
            if (depthA != 0 && slots.stream().anyMatch(slot -> !slot.zone().dropColumn())) {
                wetPass(view, slots);
            }
            for (Slot slot : slots) {
                if (slot.zone().active()) {
                    drops(streak, view, slot, 1);
                    drops(splash, view, slot, 5);
                }
            }
            PostFxGl.scissor(null);
            BUDGET.end();
        });
    }

    /** OWN zones in view within reach, nearest first, at most eight; a zone under the probe is left alone. */
    private static List<Slot> zones(Vec3 cam, Frustum frustum, float partial) {
        List<Slot> slots = new ArrayList<>();
        for (ZoneRainState.Zone zone : ZoneRainState.zones()) {
            if (zone.scope() != RainFxScope.OWN || ScopeProbe.probing(zone)) {
                continue;
            }
            if (!zone.active() && zone.localWet() <= 0.01F) {
                continue;
            }
            if (!zone.dropColumn() && zone.field() == null || !frustum.isVisible(zone.box())) {
                continue;
            }
            double x = zone.x(partial);
            double z = zone.z(partial);
            if (cam.distanceToSqr(x, zone.y(), z) > ZoneRainState.FX_RANGE * ZoneRainState.FX_RANGE) {
                continue;
            }
            slots.add(new Slot(zone, x, z, 0));
        }
        slots.sort(Comparator.comparingDouble(s -> cam.distanceToSqr(s.x(), s.zone().y(), s.z())));
        List<Slot> out = new ArrayList<>(Math.min(slots.size(), MAX_ZONES));
        for (int i = 0; i < slots.size() && i < MAX_ZONES; i++) {
            Slot s = slots.get(i);
            out.add(new Slot(s.zone(), s.x(), s.z(), i));
        }
        return out;
    }

    /** The frame rectangle (x, y, w, h) covering every zone's box; the whole frame when a corner is behind the camera. */
    @Nullable
    private static int[] rect(Matrix4f viewProj, List<Slot> slots, Vec3 cam, int w, int h) {
        float x0 = Float.MAX_VALUE;
        float y0 = Float.MAX_VALUE;
        float x1 = -Float.MAX_VALUE;
        float y1 = -Float.MAX_VALUE;
        for (Slot slot : slots) {
            AABB box = slot.zone().box();
            for (int i = 0; i < 8; i++) {
                Vector4f c = viewProj.transform(new Vector4f((float) (((i & 1) == 0 ? box.minX : box.maxX) - cam.x),
                        (float) (((i & 2) == 0 ? box.minY : box.maxY) - cam.y),
                        (float) (((i & 4) == 0 ? box.minZ : box.maxZ) - cam.z), 1.0F));
                if (c.w <= 1.0E-4F) {
                    return new int[] {0, 0, w, h};
                }
                float px = (c.x / c.w * 0.5F + 0.5F) * w;
                float py = (c.y / c.w * 0.5F + 0.5F) * h;
                x0 = Math.min(x0, px);
                y0 = Math.min(y0, py);
                x1 = Math.max(x1, px);
                y1 = Math.max(y1, py);
            }
        }
        int ix0 = Math.max(0, (int) Math.floor(x0) - 4);
        int iy0 = Math.max(0, (int) Math.floor(y0) - 4);
        int ix1 = Math.min(w, (int) Math.ceil(x1) + 4);
        int iy1 = Math.min(h, (int) Math.ceil(y1) + 4);
        return ix1 <= ix0 || iy1 <= iy0 ? null : new int[] {ix0, iy0, ix1 - ix0, iy1 - iy0};
    }

    /** One RGBA16F texel per cell: roof and floor above the Stand's feet, weight, landing kind. */
    private static void uploadField(List<Slot> slots) {
        fieldStride = ZoneRainField.SIZE;
        for (Slot slot : slots) {
            ZoneRainField field = slot.zone().field();
            fieldStride = field == null ? fieldStride : Math.max(fieldStride, field.size());
        }
        int width = fieldStride * MAX_ZONES;
        FloatBuffer data = MemoryUtil.memAllocFloat(width * fieldStride * 4);
        try {
            for (int j = 0; j < fieldStride; j++) {
                for (int k = 0; k < MAX_ZONES; k++) {
                    ZoneRainField field = k < slots.size() ? slots.get(k).zone().field() : null;
                    double feet = k < slots.size() ? slots.get(k).zone().y() : 0.0D;
                    for (int i = 0; i < fieldStride; i++) {
                        if (field == null || i >= field.size() || j >= field.size()) {
                            data.put(0.0F).put(1.0F).put(0.0F).put(3.0F);
                            continue;
                        }
                        ZoneRainField.Cell cell = field.cell(i, j);
                        data.put((float) (cell.roof() - feet)).put((float) (cell.floor() - feet)).put(cell.weight())
                                .put(cell.kind().ordinal());
                    }
                }
            }
            data.flip();
            PostFxGl.bind(UNIT_FIELD, GL_TEXTURE_2D, fieldTexture);
            glPixelStorei(GL_UNPACK_ALIGNMENT, 4);
            glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, width, fieldStride, GL_RGBA, GL_FLOAT, data);
        }
        finally {
            MemoryUtil.memFree(data);
        }
    }

    /** The frame's camera and light for the shaders. */
    private record View(int width, int height, Matrix4f viewProj, Matrix4f invViewProj, Vec3 cam, Camera camera, float p11,
            float seconds, OwnRainLight.Sky sky, int depthA, int depthB) {}

    private static void common(PostFxProgram p, View v) {
        p.use();
        p.set("FullSize", v.width(), v.height());
        p.set("InvViewProj", v.invViewProj());
        p.set("ViewProj", v.viewProj());
        Vector3f right = new Vector3f(v.camera().getLeftVector()).negate();
        Vector3f up = new Vector3f(v.camera().getUpVector());
        p.set("CamRight", right.x, right.y, right.z);
        p.set("CamUp", up.x, up.y, up.z);
        p.set("DepthScale", SceneDepth.extentX(), SceneDepth.extentY());
        p.set("PixelAngle", 2.0F / (v.p11() * v.height()));
        p.set("Seconds", v.seconds());
        int a = v.depthA() != 0 ? v.depthA() : v.depthB();
        p.sampler("DepthA", UNIT_DEPTH_A, GL_TEXTURE_2D, a);
        p.sampler("DepthB", UNIT_DEPTH_B, GL_TEXTURE_2D, v.depthB() != 0 ? v.depthB() : a);
        p.setInt("HasB", v.depthB() != 0 ? 1 : 0);
        p.sampler("Copy", UNIT_COPY, GL_TEXTURE_2D, copyTexture);
        p.sampler("Field", UNIT_FIELD, GL_TEXTURE_2D, fieldTexture);
        p.setInt("FieldStride", fieldStride);
        p.set("SunDir", v.sky().sunDir().x, v.sky().sunDir().y, v.sky().sunDir().z);
        p.set("SunColor", v.sky().sun().x, v.sky().sun().y, v.sky().sun().z);
        p.set("Ambient", v.sky().ambient().x, v.sky().ambient().y, v.sky().ambient().z);
        p.set("NoiseCam", (float) Math.floorMod((long) Math.floor(v.cam().x), 256L) + (float) (v.cam().x - Math.floor(v.cam().x)),
                (float) v.cam().y,
                (float) Math.floorMod((long) Math.floor(v.cam().z), 256L) + (float) (v.cam().z - Math.floor(v.cam().z)));
        p.setInt("Steps", BUDGET.low() ? LOW_STEPS : FULL_STEPS);
    }

    private static void wetPass(View v, List<Slot> slots) {
        PostFxProgram p = wet;
        common(p, v);
        float[] a = new float[MAX_ZONES * 4];
        float[] b = new float[MAX_ZONES * 4];
        float[] c = new float[MAX_ZONES * 4];
        int count = 0;
        for (Slot slot : slots) {
            ZoneRainState.Zone zone = slot.zone();
            int k = slot.index();
            count = k + 1;
            if (zone.dropColumn()) {
                continue;
            }
            a[k * 4] = (float) (slot.x() - v.cam().x);
            a[k * 4 + 1] = (float) (zone.y() - v.cam().y);
            a[k * 4 + 2] = (float) (slot.z() - v.cam().z);
            a[k * 4 + 3] = zone.bodyYaw();
            b[k * 4] = (float) (slot.x() - cornerX(slot));
            b[k * 4 + 1] = (float) (slot.z() - cornerZ(slot));
            b[k * 4 + 2] = (float) (NovemberRainZones.lightRainSink(zone.sink()) * NovemberRainZones.MODEL_UNIT * zone.body());
            b[k * 4 + 3] = zone.localWet();
            c[k * 4] = zone.shown();
            c[k * 4 + 1] = (float) zone.size();
            c[k * 4 + 2] = (float) zone.body();
            c[k * 4 + 3] = from(slot);
        }
        p.setInt("ZoneCount", count);
        p.setVec4Array("ZoneA", a, MAX_ZONES);
        p.setVec4Array("ZoneB", b, MAX_ZONES);
        p.setVec4Array("ZoneC", c, MAX_ZONES);
        glDrawArrays(GL_TRIANGLES, 0, 3);
    }

    // The field's cells were laid from the block the Stand stood in when it was built; between ticks it can be in the next.
    private static double cornerX(Slot slot) {
        ZoneRainField field = slot.zone().field();
        return field != null ? field.originX() - field.from() : Math.floor(slot.x());
    }

    private static double cornerZ(Slot slot) {
        ZoneRainField field = slot.zone().field();
        return field != null ? field.originZ() - field.from() : Math.floor(slot.z());
    }

    private static int from(Slot slot) {
        ZoneRainField field = slot.zone().field();
        return field != null ? field.from() : ZoneRainField.FROM;
    }

    /** One instanced draw of a zone's drops (streaks) or their crowns (five droplets each). */
    private static void drops(@Nullable PostFxProgram p, View v, Slot slot, int perDrop) {
        ZoneRainState.Zone zone = slot.zone();
        RainFxShape shape = zone.shape();
        if (p == null || shape == RainFxShape.NONE || shape.intensity() <= 0.0F) {
            return;
        }
        int count = Math.round(OwnRainDrops.count(shape, zone.size()) * Math.min(1.0F, zone.shown() / shape.intensity())
                * (BUDGET.low() ? LOW_DROPS : 1.0F));
        if (count <= 0) {
            return;
        }
        common(p, v);
        double feet = zone.dropColumn() ? zone.dropBottom() : zone.y();
        p.set("StandRel", (float) (slot.x() - v.cam().x), (float) (feet - v.cam().y), (float) (slot.z() - v.cam().z));
        p.set("StandFrac", (float) (slot.x() - cornerX(slot)), (float) (slot.z() - cornerZ(slot)));
        p.set("BodyYaw", zone.bodyYaw());
        p.set("Yaw", zone.yaw());
        p.set("Sink", (float) (NovemberRainZones.lightRainSink(zone.sink()) * NovemberRainZones.MODEL_UNIT * zone.body()));
        p.set("ZoneSize", (float) zone.size());
        p.set("BodySize", (float) zone.body());
        p.setInt("FieldFrom", from(slot));
        p.setInt("Shape", shape.ordinal());
        p.set("Speed", shape.speed());
        p.set("Intensity", zone.shown());
        p.set("Fall", (float) fall(zone));
        p.setInt("Seed", zone.id());
        p.setInt("FieldIndex", slot.index());
        double rise = zone.dropTop() - zone.dropBottom();
        p.set("DropTop", (float) rise);
        p.set("Slant", zone.dropColumn() && rise > 0.0D ? (float) (zone.slantX() / rise) : 0.0F,
                zone.dropColumn() && rise > 0.0D ? (float) (zone.slantZ() / rise) : 0.0F);
        glDrawArraysInstanced(GL_TRIANGLE_STRIP, 0, 4, count * perDrop);
    }

    /** The zone's typical fall: the mean of its weighted cells' columns, which sets the drops' clock. */
    private static double fall(ZoneRainState.Zone zone) {
        if (zone.dropColumn()) {
            return zone.dropTop() - zone.dropBottom();
        }
        ZoneRainField field = zone.field();
        double sum = 0.0D;
        int n = 0;
        if (field != null) {
            for (int j = 0; j < field.size(); j++) {
                for (int i = 0; i < field.size(); i++) {
                    ZoneRainField.Cell cell = field.cell(i, j);
                    if (cell.weight() > 0.0F) {
                        sum += cell.columnTop() - cell.floor();
                        n++;
                    }
                }
            }
        }
        return n == 0 ? NovemberRainZones.UNDERSIDE * zone.body() : sum / n;
    }

    private static void fail(String what, Throwable failure) {
        if (!failed) {
            LOGGER.warn("November Rain own rain failed {}; zones use drips until the next resource reload.", what, failure);
        }
        failed = true;
    }

    private static void deletePrograms() {
        for (PostFxProgram p : new PostFxProgram[] {wet, streak, splash}) {
            if (p != null) {
                p.delete();
            }
        }
        wet = null;
        streak = null;
        splash = null;
    }

    private static void release() {
        deletePrograms();
        stale = true;
        PostFxGl.deleteFramebuffer(copyFbo);
        PostFxGl.deleteTexture(copyTexture);
        PostFxGl.deleteTexture(fieldTexture);
        if (vao != 0) {
            glDeleteVertexArrays(vao);
        }
        copyFbo = 0;
        copyTexture = 0;
        fieldTexture = 0;
        vao = 0;
        copyW = 0;
        copyH = 0;
        lastUsed = 0L;
        BUDGET.release();
    }

    /**
     * GPU time of the pass from timestamp queries read a few frames later: averaged over two seconds, over 1 ms steps
     * down (fewer reflection steps, fewer drops), under 0.5 ms back up; each change logged.
     */
    private static final class Budget {
        private static final long WINDOW_NANOS = 2_000_000_000L;
        private final int[] queries = new int[TIMER_SLOTS * 2];
        private final boolean[] pending = new boolean[TIMER_SLOTS];
        private int slot;
        private boolean low;
        private double sumMs;
        private int frames;
        private long windowStart;

        boolean low() {
            return low;
        }

        void begin() {
            if (queries[0] == 0) {
                glGenQueries(queries);
            }
            collect();
            if (pending[slot]) {
                return;
            }
            glQueryCounter(queries[slot * 2], GL_TIMESTAMP);
        }

        void end() {
            if (pending[slot]) {
                return;
            }
            glQueryCounter(queries[slot * 2 + 1], GL_TIMESTAMP);
            pending[slot] = true;
            slot = (slot + 1) % TIMER_SLOTS;
        }

        private void collect() {
            for (int s = 0; s < TIMER_SLOTS; s++) {
                if (!pending[s] || glGetQueryObjecti(queries[s * 2 + 1], GL_QUERY_RESULT_AVAILABLE) == GL_FALSE) {
                    continue;
                }
                long start = glGetQueryObjecti64(queries[s * 2], GL_QUERY_RESULT);
                long stop = glGetQueryObjecti64(queries[s * 2 + 1], GL_QUERY_RESULT);
                pending[s] = false;
                sumMs += (stop - start) / 1.0E6D;
                frames++;
            }
            long now = System.nanoTime();
            if (windowStart == 0L) {
                windowStart = now;
            }
            if (now - windowStart < WINDOW_NANOS || frames == 0) {
                return;
            }
            double mean = sumMs / frames;
            boolean next = low ? mean >= 0.5D : mean > 1.0D;
            if (next != low) {
                low = next;
                LOGGER.info("November Rain own rain: budget step {} ({} ms)", low ? "low" : "full",
                        String.format(java.util.Locale.ROOT, "%.2f", mean));
            }
            sumMs = 0.0D;
            frames = 0;
            windowStart = now;
        }

        void release() {
            if (queries[0] != 0) {
                glDeleteQueries(queries);
                java.util.Arrays.fill(queries, 0);
            }
            java.util.Arrays.fill(pending, false);
            slot = 0;
            sumMs = 0.0D;
            frames = 0;
            windowStart = 0L;
        }
    }
}
