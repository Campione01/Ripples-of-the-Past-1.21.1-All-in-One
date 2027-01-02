package rotp.addons.ger.client;

import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.UUID;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.ability.GerLifeShotAbility;
import rotp.addons.ger.entity.GerBeamEntity;
import rotp.core.api.client.render.EntityMaskPostEffect;
import rotp.core.client.shader.ModShaders;
import rotp.core.client.shader.StandTranslucencyFramebuffer;
import rotp.core.powersystem.standpower.entity.StandEntity;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;

/**
 * Life Shot's beam and the lights at both its ends, after Gold Experience Requiem 1.2.3 (Inza, GPL-3.0; LifeShotBeam,
 * LifeShotMesh, life_shot.fsh). They go into the core's Stand queue with programs of their own, so that a Stand before the beam
 * covers it and a shader pack leaves its colours alone. Render thread.
 */
final class GerBeamLight {
    private static final float RADIUS_BLOCKS = 0.088F;
    private static final float TRIPLE_RADIUS_BLOCKS = 0.062F;
    /** The glow round the column ends at so many of its radii; life_shot.fsh has the same number. */
    private static final float EXTENT_RADII = 2.45F;
    /** The beam is at its end after so many ticks, and gone after {@link #BURN_TICKS}. */
    private static final float ARRIVES_TICKS = 0.65F;
    private static final float BURN_TICKS = 14.0F;
    private static final float WHOLE_SHARE = 0.33F;
    private static final float FIRST_SEED = 0.5F;
    private static final float SEED_STEP = 5.37F;

    private static final float MUZZLE_TICKS = 3.0F;
    private static final float MUZZLE_SCALE = 0.9F;
    private static final float HIT_TICKS = 5.0F;
    private static final float HIT_SCALE = 1.0F;
    private static final float HIT_BEFORE_WALL_BLOCKS = 0.02F;
    private static final int CHIPS = 8;
    private static final float CHIPS_BACK_BLOCKS = 0.1F;
    private static final int SPARKS = 14;
    private static final float SPARK_FALL_BLOCKS = 0.05F;
    /** From a light's size to the edge of its card, and the offset that tells life_shot_light.fsh a square chip. */
    private static final float CARD_SIZES = 2.6F;
    private static final float CHIP_OFFSET = 8.0F;

    private static final Vector3f HONEY = new Vector3f(1.00F, 0.69F, 0.035F);
    private static final Vector3f GOLD = new Vector3f(1.00F, 0.91F, 0.29F);
    private static final Vector3f IVORY = new Vector3f(1.00F, 0.99F, 0.83F);
    private static final Vector3f CORE = new Vector3f(GOLD).lerp(IVORY, 0.6F);

    /** The beam's box seen from inside: corner bits x, y, z; its far side is drawn, so an eye within it sees the beam too. */
    private static final int[] BOX_INWARDS = {
            1, 3, 2, 0, 6, 7, 5, 4, 4, 5, 1, 0, 3, 7, 6, 2, 2, 6, 4, 0, 5, 7, 3, 1};

    @Nullable private static ShaderInstance beamProgram;
    @Nullable private static ShaderInstance lightProgram;

    private GerBeamLight() {}

    static void onRegisterShaders(RegisterShadersEvent event) {
        ModShaders.loadPrivateTargetCoreShader(event, GoldExperienceRequiemAddon.id("life_shot"),
                DefaultVertexFormat.POSITION, loaded -> beamProgram = loaded);
        ModShaders.loadPrivateTargetCoreShader(event, GoldExperienceRequiemAddon.id("life_shot_light"),
                DefaultVertexFormat.POSITION_TEX_COLOR, loaded -> lightProgram = loaded);
    }

    /** The beams of one shot share the queue's scratch: they are laid over the world together. */
    private record Shot(@Nullable UUID owner, long expiresAt) {}

    /**
     * Queues one beam with its lights.
     *
     * @param from the fist and {@code to} the place that was hit, both from the camera, in blocks
     * @param opacity the Stand's, 0 to 1
     * @return false if it cannot be drawn this way now, and the caller draws the plain beam
     */
    static boolean queue(GerBeamEntity beam, Vector3f from, Vector3f to, float partialTick, float opacity) {
        ShaderInstance beamShader = beamProgram;
        ShaderInstance lightShader = lightProgram;
        ModShaders shaders = ModShaders.getInstance();
        StandTranslucencyFramebuffer queue = shaders != null ? shaders.standTranslucencyFramebuffer : null;
        if (beamShader == null || lightShader == null || queue == null || !queue.canResolveBodySurface()
                || EntityMaskPostEffect.isCapturePass()) {
            return false;
        }
        float remaining = beam.getExpiresAt() - (beam.level().getGameTime() + partialTick);
        float age = Math.max(0.0F, GerLifeShotAbility.VISUAL_LIFETIME_TICKS - remaining);
        List<GerBeamEntity> shot = beam.level().getEntitiesOfClass(GerBeamEntity.class, beam.getBoundingBox().inflate(1.0D),
                other -> other.getExpiresAt() == beam.getExpiresAt()
                        && Objects.equals(other.getOwnerUuid(), beam.getOwnerUuid()));
        int index = (int) shot.stream().filter(other -> other.getId() < beam.getId()).count();
        float radius = shot.size() > 1 ? TRIPLE_RADIUS_BLOCKS : RADIUS_BLOCKS;
        float seed = FIRST_SEED + index * SEED_STEP;
        StandEntity stand = GerVisuals.standOf(beam.level(), beam.getOwnerUuid());
        Shot group = new Shot(beam.getOwnerUuid(), beam.getExpiresAt());
        int standId = stand != null ? stand.getId() : 0;

        Frame frame = Frame.of(from, to);
        if (age < BURN_TICKS) {
            float dissolve = Mth.clamp((age / BURN_TICKS - WHOLE_SHARE) / (1.0F - WHOLE_SHARE), 0.0F, 1.0F);
            float length = frame.length * Math.min(1.0F, age / ARRIVES_TICKS);
            // The depth comes after all the colours of the shot: written with them, one beam would cut a piece out of the next.
            // Without it the queue takes the depth of what lies behind, and water or glass there is drawn over the beam.
            for (boolean depthOnly : length > 0.0F ? new boolean[] { false, true } : new boolean[0]) {
                queue.drawStandSurface(frame.box(length, radius * EXTENT_RADII), new Material("life_shot", beamShader,
                        DefaultVertexFormat.POSITION, true, depthOnly, program -> {
                            frame.uniforms(program);
                            program.safeGetUniform("BeamLength").set(length);
                            program.safeGetUniform("BeamRadius").set(radius);
                            program.safeGetUniform("Age").set(age);
                            program.safeGetUniform("Seed").set(seed);
                            program.safeGetUniform("Dissolve").set(dissolve);
                            program.safeGetUniform("Opacity").set(opacity);
                            program.safeGetUniform("SolidOnly").set(depthOnly ? 1.0F : 0.0F);
                        }), beamShader, 0.0D, standId, group, depthOnly ? 2 * shot.size() + index : index, false);
            }
        }

        BufferBuilder cards = RenderSystem.renderThreadTesselator().begin(VertexFormat.Mode.QUADS,
                DefaultVertexFormat.POSITION_TEX_COLOR);
        if (index == 0 && age < MUZZLE_TICKS) {
            light(cards, frame, from, age / MUZZLE_TICKS, radius * MUZZLE_SCALE, radius, seed, opacity);
        }
        float sinceHit = age - ARRIVES_TICKS;
        if (sinceHit >= 0.0F && sinceHit < HIT_TICKS) {
            light(cards, frame, new Vector3f(frame.axis).mul(-HIT_BEFORE_WALL_BLOCKS).add(to), sinceHit / HIT_TICKS,
                    radius * HIT_SCALE, radius, seed, opacity);
        }
        MeshData lights = cards.build();
        if (lights != null) {
            queue.drawStandSurface(lights, new Material("life_shot_light", lightShader, DefaultVertexFormat.POSITION_TEX_COLOR,
                    false, false, program -> {}), lightShader, 0.0D, standId, group, shot.size() + index, false);
        }
        return true;
    }

    /** The beam's own space in the space of the camera: z along it from the fist, x and y across. */
    private record Frame(Vector3f start, Vector3f across, Vector3f up, Vector3f axis, float length, Vector3f eye) {
        static Frame of(Vector3f from, Vector3f to) {
            Vector3f axis = new Vector3f(to).sub(from);
            float length = axis.length();
            axis.div(length);
            Vector3f across = new Vector3f(0.0F, 1.0F, 0.0F).cross(axis);
            if (across.lengthSquared() < 1.0E-6F) {
                across.set(1.0F, 0.0F, 0.0F);
            }
            across.normalize();
            // View bobbing is in the projection: the place that every ray comes from is read back out of the matrices.
            Vector4f eye = new Matrix4f(RenderSystem.getProjectionMatrix()).mul(RenderSystem.getModelViewMatrix()).invert()
                    .transform(new Vector4f(0.0F, 0.0F, 1.0F, 0.0F));
            return new Frame(from, across, new Vector3f(axis).cross(across), axis, length,
                    new Vector3f(eye.x, eye.y, eye.z).div(eye.w));
        }

        private Vector3f place(float x, float y, float z) {
            return new Vector3f(start).fma(x, across).fma(y, up).fma(z, axis);
        }

        MeshData box(float length, float extent) {
            BufferBuilder box = RenderSystem.renderThreadTesselator().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
            for (int corner : BOX_INWARDS) {
                box.addVertex(place((corner & 1) == 0 ? -extent : extent, (corner & 2) == 0 ? -extent : extent,
                        (corner & 4) == 0 ? 0.0F : length));
            }
            return box.buildOrThrow();
        }

        void uniforms(ShaderInstance program) {
            program.safeGetUniform("Start").set(start.x, start.y, start.z);
            program.safeGetUniform("Across").set(across.x, across.y, across.z);
            program.safeGetUniform("Up").set(up.x, up.y, up.z);
            program.safeGetUniform("Axis").set(axis.x, axis.y, axis.z);
            Vector3f fromStart = new Vector3f(eye).sub(start);
            program.safeGetUniform("Eye").set(fromStart.dot(across), fromStart.dot(up), fromStart.dot(axis));
        }
    }

    /**
     * A bright square with chips that fly off across the beam, as 1.2.3 has them, small sparks between them and soft light round
     * it all; {@code t} runs from 0 to 1.
     */
    private static void light(BufferBuilder cards, Frame frame, Vector3f spot, float t, float scaled, float radius, float seed,
            float opacity) {
        float left = 1.0F - t;
        float flown = 1.0F - left * left;
        float glow = scaled * (1.5F + 1.3F * Mth.sqrt(t));
        card(cards, frame, spot, glow * 1.5F, HONEY, 0.30F * (float) Math.pow(left, 1.5D) * opacity, false);
        card(cards, frame, spot, glow * 0.6F, CORE, 0.60F * (float) Math.pow(left, 1.2D) * opacity, false);
        card(cards, frame, spot, 0.62F * left * scaled, IVORY, 0.95F * opacity, true);
        for (int i = 0; i < CHIPS; i++) {
            float turn = i * Mth.TWO_PI / CHIPS + seed;
            float far = scaled * (1.2F + flown * (3 + i % 3));
            boolean large = i % 2 == 0;
            Vector3f at = new Vector3f(spot).fma(Mth.cos(turn) * far, frame.across).fma(Mth.sin(turn) * far, frame.up)
                    .fma(-t * CHIPS_BACK_BLOCKS, frame.axis);
            card(cards, frame, at, (large ? 0.30F : 0.20F) * left * scaled, large ? IVORY : GOLD, left * opacity, true);
        }
        Random random = new Random(Float.floatToIntBits(seed));
        for (int i = 0; i < SPARKS; i++) {
            float turn = random.nextFloat() * Mth.TWO_PI;
            float speed = Mth.lerp(random.nextFloat(), 0.7F, 1.8F);
            float back = Mth.lerp(random.nextFloat(), -0.6F, 0.2F);
            float sparkSize = radius * Mth.lerp(random.nextFloat(), 0.06F, 0.13F) * (1.0F - 0.6F * t);
            float far = scaled * (0.8F + 4.6F * speed * flown);
            Vector3f at = new Vector3f(spot).fma(Mth.cos(turn) * far, frame.across).fma(Mth.sin(turn) * far, frame.up)
                    .fma(back * far, frame.axis).sub(0.0F, SPARK_FALL_BLOCKS * t * t, 0.0F);
            card(cards, frame, at, sparkSize, i % 3 == 0 ? GOLD : IVORY, (float) Math.pow(left, 0.7D) * opacity, true);
        }
    }

    /** Turned to the eye, and moved toward it by all it reaches, so that a wall it shines on never cuts it, at whatever angle. */
    private static void card(BufferBuilder cards, Frame frame, Vector3f at, float size, Vector3f colour, float strength,
            boolean chip) {
        Vector3f toEye = new Vector3f(frame.eye).sub(at);
        float away = toEye.length();
        if (away < 1.0E-3F) {
            return;
        }
        toEye.div(away);
        float nearer = Math.min(size * CARD_SIZES, 0.5F * away);
        Vector3f middle = new Vector3f(at).fma(nearer, toEye);
        float half = size * CARD_SIZES * (away - nearer) / away;
        Vector3f right = new Vector3f(frame.axis).cross(toEye);
        if (right.lengthSquared() < 1.0E-6F) {
            right.set(frame.across);
        }
        right.normalize(half);
        Vector3f up = new Vector3f(toEye).cross(right);
        float offset = chip ? CHIP_OFFSET : 0.0F;
        for (int i = 0; i < 4; i++) {
            float x = i == 0 || i == 3 ? -1.0F : 1.0F;
            float y = i < 2 ? -1.0F : 1.0F;
            cards.addVertex(new Vector3f(middle).fma(x, right).fma(y, up)).setUv(offset + x, y)
                    .setColor(colour.x, colour.y, colour.z, Mth.clamp(strength, 0.0F, 1.0F));
        }
    }

    /**
     * What the queue draws one mesh with. It draws long after the mesh was made, one after another: each has its own values and
     * sets them at its own draw.
     */
    private static final class Material extends RenderType {
        // The programs have multiplied the coverage in, as the queue's targets need.
        private static final TransparencyStateShard PREMULTIPLIED = new TransparencyStateShard(
                GoldExperienceRequiemAddon.MOD_ID + ":premultiplied", () -> {
                    RenderSystem.enableBlend();
                    RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
                }, () -> {
                    RenderSystem.disableBlend();
                    RenderSystem.defaultBlendFunc();
                });
        private static final int BUFFER_BYTES = 1536;

        private Material(String name, ShaderInstance program, VertexFormat format, boolean cull, boolean depthOnly,
                Consumer<ShaderInstance> values) {
            this(name, format, create(GoldExperienceRequiemAddon.MOD_ID + ":" + name, format, VertexFormat.Mode.QUADS, BUFFER_BYTES,
                    false, false, CompositeState.builder()
                            .setShaderState(new ShaderStateShard(() -> program))
                            .setTransparencyState(PREMULTIPLIED)
                            .setDepthTestState(LEQUAL_DEPTH_TEST)
                            .setCullState(cull ? CULL : NO_CULL)
                            .setWriteMaskState(depthOnly ? DEPTH_WRITE : COLOR_WRITE)
                            .createCompositeState(false)), () -> values.accept(program));
        }

        private Material(String name, VertexFormat format, RenderType state, Runnable values) {
            super(GoldExperienceRequiemAddon.MOD_ID + ":" + name, format, VertexFormat.Mode.QUADS, BUFFER_BYTES, false, false, () -> {
                state.setupRenderState();
                values.run();
            }, state::clearRenderState);
        }
    }
}
