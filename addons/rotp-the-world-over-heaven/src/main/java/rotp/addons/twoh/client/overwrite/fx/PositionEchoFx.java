package rotp.addons.twoh.client.overwrite.fx;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import rotp.addons.twoh.client.canonfx.overwrite.lasting.RealEcho;
import rotp.addons.twoh.net.PositionEchoPayloads;
import rotp.addons.twoh.overwrite.Looks;
import rotp.addons.twoh.overwrite.position.EchoPose;
import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.powersystem.standpower.entity.StandEntity;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * The position echo (rotp_twoh:position_echo_result): where Rewind Position or Restore Truth would put a body. Each real
 * history sample the server sent is seen in its own recorded pose, facing and size, the oldest (where Rewind Position
 * lands) the most solid; {@link RealEcho} says how, in either style. The shapes come from a stand-in body of the same kind,
 * dressed as the traced entity is and posed per sample, whose model quads are caught here. A Stand, or a body this client
 * cannot copy, has none. The stand-in holds the client level, so it goes with the trace, on every level unload, logout and
 * dimension change (OwFx.reset). Render thread only.
 */
final class PositionEchoFx {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int MAX = PositionEchoPayloads.MAX_SAMPLES;

    @Nullable
    private PositionEchoPayloads.Trace trace;
    /** The stand-in body the samples are drawn with; it holds the level, and leaves with the trace. */
    @Nullable
    private LivingEntity copy;
    private boolean modelFailed;
    /** Per sample: half its width and its height in blocks, at its own size. */
    private final float[] half = new float[MAX];
    private final float[] height = new float[MAX];
    private final Catch caught = new Catch();
    /**
     * Per sample its model's faces, four corners each, from its feet. A pose does not change, so they are caught once a
     * trace; null until then.
     */
    @Nullable
    private float[][] keptFaces;

    PositionEchoFx() {
        RealEcho.INSTANCE.from(this::echo);
    }

    // ---------------------------------------------------------------------------------------------- the trace
    void show(PositionEchoPayloads.Trace next) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || !level.dimension().location().equals(next.dimension())) {
            clear();
            return;
        }
        trace = next;
        LivingEntity live = traced(level, next);
        if (live == null || live instanceof StandEntity || next.samples().isEmpty()) {
            dropCopy();
            return;
        }
        // A new stand-in for every answer: a reused one keeps looks the body has since put back to their defaults
        // (the synced list names non-defaults only), and a model that failed once gets another try.
        dropCopy();
        copy = standIn(level, live);
        modelFailed = copy == null;
        if (copy != null && !dress(copy, live, next)) {
            dropCopy();
            modelFailed = true;
        }
    }

    void clear() {
        trace = null;
        dropCopy();
    }

    boolean shown() {
        return trace != null;
    }

    private void dropCopy() {
        copy = null;
        modelFailed = false;
        keptFaces = null;
    }

    /** What {@link RealEcho} draws; null without a trace, and until the bodies' faces are caught. */
    @Nullable
    private RealEcho.Echo echo() {
        PositionEchoPayloads.Trace t = trace;
        boolean bodies = copy != null && !modelFailed;
        if (t == null || bodies && keptFaces == null) {
            return null;
        }
        int n = Math.min(MAX, t.samples().size());
        List<RealEcho.Shape> shapes = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            PositionEchoPayloads.Sample s = t.samples().get(i);
            float scale = Math.max(0.25F, s.scale());
            float solid = RealEcho.solid(i, n);
            shapes.add(bodies ? new RealEcho.Shape(s.position(), 2 * half[i], height[i], solid, RealEcho.edge(i, n), keptFaces[i])
                    : new RealEcho.Shape(s.position(), 0.6F * scale, 1.8F * scale, solid, TimeVisualMath.echoRim(i, n), null));
        }
        return new RealEcho.Echo(t.landing(), shapes);
    }

    /** The faces caught last, taken from the camera to the sample's feet. */
    private float[] fromFeet(Vec3 feet, Vec3 cam) {
        float[] out = Arrays.copyOf(caught.pos, caught.quads * 12);
        float x = (float) (feet.x - cam.x), y = (float) (feet.y - cam.y), z = (float) (feet.z - cam.z);
        for (int o = 0; o < out.length; o += 3) {
            out[o] -= x;
            out[o + 1] -= y;
            out[o + 2] -= z;
        }
        return out;
    }

    /** The traced entity as this client has it: same id and UUID, or none. */
    @Nullable
    private static LivingEntity traced(ClientLevel level, PositionEchoPayloads.Trace t) {
        if (t.entityId() < 0 || t.entityUuid() == null) {
            return null;
        }
        Entity e = level.getEntity(t.entityId());
        return e instanceof LivingEntity living && !living.isRemoved() && t.entityUuid().equals(living.getUUID())
                ? living : null;
    }

    /** A body of the same kind, never added to the level: a player's own profile (so his skin), else a new mob. */
    @Nullable
    private static LivingEntity standIn(ClientLevel level, LivingEntity live) {
        try {
            if (live instanceof AbstractClientPlayer player) {
                return new RemotePlayer(level, player.getGameProfile());
            }
            Entity made = live.getType().create(level);
            return made instanceof LivingEntity body && !(body instanceof StandEntity) ? body : null;
        }
        catch (RuntimeException e) {
            LOGGER.debug("No stand-in body for the position echo of {}", live.getType(), e);
            return null;
        }
    }

    /** The stand-in takes the traced body's synced looks and equipment; its own sizes are read per sample. */
    private boolean dress(LivingEntity body, LivingEntity live, PositionEchoPayloads.Trace t) {
        try {
            List<SynchedEntityData.DataValue<?>> values = live.getEntityData().getNonDefaultValues();
            if (values != null) {
                body.getEntityData().assignValues(values);
            }
            for (EquipmentSlot slot : EquipmentSlot.values()) {
                body.setItemSlot(slot, live.getItemBySlot(slot).copy());
            }
            Looks.lend(live, body);
            body.setSharedFlagOnFire(false);
            // the echo is a silhouette: an invisible body still has its shape here
            body.setInvisible(false);
            Vec3 at = t.samples().getFirst().position();
            body.setPos(at.x, at.y, at.z);
            body.setOldPosAndRot();
            if (body instanceof Player player) {
                // a cape hangs from where the body stands, not swung out toward the world's origin
                player.xCloak = player.xCloakO = at.x;
                player.yCloak = player.yCloakO = at.y;
                player.zCloak = player.zCloakO = at.z;
            }
            for (int i = 0; i < t.samples().size(); i++) {
                PositionEchoPayloads.Sample s = t.samples().get(i);
                EntityDimensions d = body.getDimensions(s.pose());
                float k = scaleOf(body, s);
                half[i] = d.width() * k * 0.5F;
                height[i] = d.height() * k;
            }
            return true;
        }
        catch (RuntimeException e) {
            LOGGER.debug("Could not dress the position echo of {}", live.getType(), e);
            return false;
        }
    }

    private static float scaleOf(LivingEntity body, PositionEchoPayloads.Sample s) {
        float own = body.getScale();
        float k = s.scale() / (own > 1.0E-3F ? own : 1F);
        return Float.isFinite(k) && k > 0 ? k : 1F;
    }

    // ---------------------------------------------------------------------------------------------- the poses
    /** AFTER_ENTITIES, once a trace: the stand-in is posed as each sample was, and its faces are caught. Draws nothing. */
    void catchBodies(PoseStack poseStack, Vec3 cam) {
        PositionEchoPayloads.Trace t = trace;
        LivingEntity body = copy;
        if (t == null || body == null || modelFailed || keptFaces != null || ClientRenderCompatibility.isIrisShadowPass()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (body.level() != mc.level) {
            dropCopy();
            return;
        }
        List<PositionEchoPayloads.Sample> samples = t.samples();
        int n = Math.min(MAX, samples.size());
        float[][] faces = new float[n][];
        EntityRenderer<? super LivingEntity> renderer = mc.getEntityRenderDispatcher().getRenderer(body);
        for (int i = 0; i < n; i++) {
            PositionEchoPayloads.Sample s = samples.get(i);
            Vec3 p = s.position();
            pose(body, s);
            float k = scaleOf(body, s);
            caught.reset();
            PoseStack own = apart(poseStack);
            try {
                own.translate(p.x - cam.x, p.y - cam.y, p.z - cam.z);
                own.scale(k, k, k);
                Vec3 offset = renderer.getRenderOffset(body, 1F);
                own.translate(offset.x, offset.y, offset.z);
                renderer.render(body, s.yaw(), 1F, own, caught, LightTexture.FULL_BRIGHT);
            }
            catch (RuntimeException e) {
                modelFailed = true;
                LOGGER.debug("The position echo of {} could not be drawn", body.getType(), e);
                return;
            }
            if (caught.quads == 0) {
                // a renderer drawing in formats the catch cannot take: a flame of the aura stands in (RealEcho)
                modelFailed = true;
                return;
            }
            faces[i] = fromFeet(p, cam);
        }
        keptFaces = faces;
    }

    /**
     * A stack of its own at the frame's current pose. A renderer that throws midway leaves its pushes on this one, not on
     * the level's stack, which the game checks is empty after the entities and would crash on.
     */
    static PoseStack apart(PoseStack frame) {
        PoseStack own = new PoseStack();
        own.last().pose().set(frame.last().pose());
        own.last().normal().set(frame.last().normal());
        return own;
    }

    private static void pose(LivingEntity body, PositionEchoPayloads.Sample s) {
        EchoPose.apply(body, s.pose());
        body.setYRot(s.yaw());
        body.yRotO = s.yaw();
        body.setXRot(s.pitch());
        body.xRotO = s.pitch();
        body.yBodyRot = s.bodyYaw();
        body.yBodyRotO = s.bodyYaw();
        body.yHeadRot = s.headYaw();
        body.yHeadRotO = s.headYaw();
    }

    // ---------------------------------------------------------------------------------------------- the catch
    /**
     * What the stand-in's model is drawn into: its quads in the entity format, in camera space; everything else (names,
     * glint, lines) is taken and dropped. Consumers come from small rings, since a renderer may join two of them and a
     * joined pair refuses two that are the same object.
     */
    private static final class Catch implements MultiBufferSource {
        float[] pos = new float[256 * 12];
        int quads;
        private final Quads[] takers = {new Quads(), new Quads(), new Quads(), new Quads()};
        private final Nothing[] droppers = {new Nothing(), new Nothing()};
        private int taker;
        private int dropper;

        void reset() {
            quads = 0;
            for (Quads q : takers) {
                q.n = 0;
            }
        }

        @Override
        public VertexConsumer getBuffer(RenderType type) {
            if (type.mode() == VertexFormat.Mode.QUADS && type.format() == DefaultVertexFormat.NEW_ENTITY) {
                taker = (taker + 1) % takers.length;
                return takers[taker];
            }
            dropper = (dropper + 1) % droppers.length;
            return droppers[dropper];
        }

        void add(float[] corners) {
            if (quads * 12 + 12 > pos.length) {
                pos = Arrays.copyOf(pos, pos.length * 2);
            }
            System.arraycopy(corners, 0, pos, quads * 12, 12);
            quads++;
        }

        /** One quad at a time: a vertex ends at its normal, the last element of the entity format. */
        private final class Quads implements VertexConsumer {
            private final float[] corners = new float[12];
            int n;

            @Override
            public VertexConsumer addVertex(float x, float y, float z) {
                if (n >= 4) {
                    n = 0;
                }
                corners[n * 3] = x;
                corners[n * 3 + 1] = y;
                corners[n * 3 + 2] = z;
                return this;
            }

            @Override
            public VertexConsumer setColor(int r, int g, int b, int a) {
                return this;
            }

            @Override
            public VertexConsumer setUv(float u, float v) {
                return this;
            }

            @Override
            public VertexConsumer setUv1(int u, int v) {
                return this;
            }

            @Override
            public VertexConsumer setUv2(int u, int v) {
                return this;
            }

            @Override
            public VertexConsumer setNormal(float x, float y, float z) {
                n++;
                if (n == 4) {
                    add(corners);
                    n = 0;
                }
                return this;
            }
        }
    }

    /** Takes every vertex and keeps none. */
    private static final class Nothing implements VertexConsumer {
        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            return this;
        }
    }
}
