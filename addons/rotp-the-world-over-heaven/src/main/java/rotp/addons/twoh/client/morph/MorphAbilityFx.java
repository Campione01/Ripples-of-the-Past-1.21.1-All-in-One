package rotp.addons.twoh.client.morph;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

import javax.annotation.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import rotp.addons.twoh.net.MorphAbilityPayload;

/**
 * What vanilla draws only for its own mobs, drawn for a morphed player's abilities (rotp_twoh:morph_ability_fx): the
 * guardian's beam (GuardianRenderer's geometry, colours and texture, its bubbles from Guardian.aiStep, its time the
 * lock's, set again by the server's BEAM_PROGRESS every 5 ticks), the warden's sonic boom (SonicBoom's particle line) and the squid's ink (Squid.spawnInk's thirty
 * particles, glowing for a glow squid). The beam's sound is vanilla's attack loop on the beam (MorphBeamSound); the
 * server plays the others. Where vanilla's view would be the mob's own
 * eye, the caster's first-person view keeps the effect off his eye: his beam starts a little ahead of and below it,
 * and no sonic boom sprite (three blocks wide) comes nearer than SONIC_NEAR. Render thread only.
 */
@OnlyIn(Dist.CLIENT)
public final class MorphAbilityFx {
    static final ResourceLocation BEAM_TEXTURE = ResourceLocation.withDefaultNamespace("textures/entity/guardian_beam.png");
    /** A beam whose end never comes goes this long after its lock should have ended. */
    static final int BEAM_GRACE = 20;
    /** The caster's own beam in first person: from this far ahead of his eye, along the beam, and this far below it. */
    static final double FIRST_PERSON_FORWARD = 1.0;
    static final double FIRST_PERSON_DROP = 0.3;
    /** The caster's own sonic boom in first person: no sprite nearer his eye than this. */
    static final double SONIC_NEAR = 3.0;
    /** Squid.spawnInk's particle count. */
    static final int INK_PARTICLES = 30;

    /** A beam in flight: who casts it at whom, the lock's length and how far into it (Guardian's clientSideAttackTime). */
    static final class Beam {
        final int caster;
        final int target;
        final Vec3 from;
        Vec3 to;
        final int duration;
        int time;
        int age;

        Beam(int caster, int target, Vec3 from, Vec3 to, int duration) {
            this.caster = caster;
            this.target = target;
            this.from = from;
            this.to = to;
            this.duration = duration;
        }

        /** Guardian.getAttackAnimationScale. */
        float scale(float partial) {
            return (time + partial) / duration;
        }
    }

    private static final Map<Integer, Beam> BEAMS = new HashMap<>();

    /** GuardianRenderer's BEAM_RENDER_TYPE, made when the first beam is drawn. */
    private static final class BeamType {
        static final RenderType TYPE = RenderType.entityCutoutNoCull(BEAM_TEXTURE);
    }

    private MorphAbilityFx() {}

    public static void accept(MorphAbilityPayload.Effect effect) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        switch (effect.cue()) {
            case BEAM_START -> startBeam(level, effect);
            case BEAM_PROGRESS -> progress(effect.casterEntityId(), effect.targetEntityId(), effect.to(), effect.durationTicks());
            case BEAM_END -> end(effect.casterEntityId());
            case SONIC_BOOM -> sonicBoom(level, effect, selfFirstPersonEye(effect.casterEntityId()));
            case INK -> ink(level, effect);
        }
    }

    /** A beam begins (a caster's earlier one gives way) with its sound, as vanilla's guardian on its attack event. */
    private static void startBeam(ClientLevel level, MorphAbilityPayload.Effect effect) {
        Beam beam = begin(effect.casterEntityId(), effect.targetEntityId(), effect.from(), effect.to(), effect.durationTicks());
        Entity caster = level.getEntity(effect.casterEntityId());
        if (caster != null) {
            Minecraft.getInstance().getSoundManager().play(new MorphBeamSound(caster, beam));
        }
    }

    static Beam begin(int caster, int target, Vec3 from, Vec3 to, int duration) {
        Beam beam = new Beam(caster, target, from, to, Math.max(1, duration));
        BEAMS.put(caster, beam);
        return beam;
    }

    /**
     * BEAM_PROGRESS: the server's lock with {@code remaining} ticks to go sets the caster's beam's time (the client
     * ticks it on between two), so its colour and its sound's volume and pitch follow the server's. A beam this client
     * never saw start is not made here; one at another target is not this lock's.
     */
    static void progress(int caster, int target, Vec3 to, int remaining) {
        Beam beam = BEAMS.get(caster);
        if (beam == null || remaining < 0 || target >= 0 && target != beam.target) {
            return;
        }
        beam.time = Mth.clamp(beam.duration - remaining, 0, beam.duration);
        beam.to = to;
    }

    /** The beam ends, hit (0) or cancelled (-1): drawn no more, and its sound stops (MorphBeamSound.tick). */
    static void end(int caster) {
        BEAMS.remove(caster);
    }

    /** The beam's sound goes on only while this beam is its caster's. */
    static boolean sounding(Beam beam) {
        return BEAMS.get(beam.caster) == beam;
    }

    /** GuardianAttackSoundInstance.tick's volume for a lock this far in: f². */
    static float beamVolume(float scale) {
        return 0.0F + 1.0F * scale * scale;
    }

    /** GuardianAttackSoundInstance.tick's pitch: 0.7 + 0.5 f. */
    static float beamPitch(float scale) {
        return 0.7F + 0.5F * scale;
    }

    /** A client tick: each beam one tick further (and its bubbles), the ended ones dropped. */
    static void tick(ClientLevel level) {
        Iterator<Beam> it = BEAMS.values().iterator();
        while (it.hasNext()) {
            Beam beam = it.next();
            Entity caster = level.getEntity(beam.caster);
            if (caster == null || caster.isRemoved() || ++beam.age > beam.duration + BEAM_GRACE) {
                it.remove();
                continue;
            }
            if (beam.time < beam.duration) {
                beam.time++;
            }
            bubbles(level, beam, caster);
        }
    }

    /** Guardian.aiStep's bubbles along the beam (they live only in water). */
    private static void bubbles(ClientLevel level, Beam beam, Entity caster) {
        Vec3 start = new Vec3(caster.getX(), caster.getEyeY(), caster.getZ());
        Entity target = level.getEntity(beam.target);
        Vec3 end = target instanceof LivingEntity living ? new Vec3(living.getX(), living.getY(0.5), living.getZ()) : beam.to;
        double scale = beam.scale(0.0F);
        Vec3 span = end.subtract(start);
        double length = span.length();
        if (length < 1.0E-4) {
            return;
        }
        Vec3 dir = span.scale(1.0 / length);
        RandomSource random = level.random;
        double at = random.nextDouble();
        while (at < length) {
            at += 1.8 - scale + random.nextDouble() * (1.7 - scale);
            level.addParticle(ParticleTypes.BUBBLE, start.x + dir.x * at, start.y + dir.y * at, start.z + dir.z * at,
                    0.0, 0.0, 0.0);
        }
    }

    /** AFTER_ENTITIES: every beam, camera-relative. */
    static void render(PoseStack poseStack, Camera camera, float partial, MultiBufferSource.BufferSource buffers) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || BEAMS.isEmpty()) {
            return;
        }
        Vec3 eye = camera.getPosition();
        boolean drew = false;
        for (Beam beam : BEAMS.values()) {
            Entity caster = level.getEntity(beam.caster);
            if (caster == null) {
                continue;
            }
            Vec3 start = at(caster, caster.getEyeHeight(), partial);
            Entity target = level.getEntity(beam.target);
            Vec3 end = target instanceof LivingEntity living ? at(living, living.getBbHeight() * 0.5, partial) : beam.to;
            if (caster == mc.getCameraEntity() && !camera.isDetached()) {
                start = firstPersonStart(start, end);
            }
            poseStack.pushPose();
            poseStack.translate(start.x - eye.x, start.y - eye.y, start.z - eye.z);
            beam(poseStack, buffers.getBuffer(BeamType.TYPE), start, end, beam.scale(partial), beam.time + partial,
                    caster.tickCount);
            poseStack.popPose();
            drew = true;
        }
        if (drew) {
            buffers.endBatch(BeamType.TYPE);
        }
    }

    /** GuardianRenderer.getPosition. */
    static Vec3 at(Entity entity, double up, float partial) {
        return new Vec3(Mth.lerp(partial, entity.xOld, entity.getX()), Mth.lerp(partial, entity.yOld, entity.getY()) + up,
                Mth.lerp(partial, entity.zOld, entity.getZ()));
    }

    /** The caster's own beam in first person starts ahead of and below his eye, so it is seen (not edge-on). */
    static Vec3 firstPersonStart(Vec3 eye, Vec3 end) {
        Vec3 span = end.subtract(eye);
        double length = span.length();
        if (length <= FIRST_PERSON_FORWARD) {
            return eye.add(0.0, -FIRST_PERSON_DROP, 0.0);
        }
        return eye.add(span.scale(FIRST_PERSON_FORWARD / length)).add(0.0, -FIRST_PERSON_DROP, 0.0);
    }

    /**
     * GuardianRenderer.render's beam from {@code start} (the pose's origin) to {@code end}: two crossed quads with a
     * scrolling texture and a cap at the far end, purple to yellow as the lock fills ({@code scale}, the animation
     * scale; {@code attackTime}, the attack time with the partial tick; {@code tickCount}, the caster's, for the cap).
     */
    static void beam(PoseStack poseStack, VertexConsumer consumer, Vec3 start, Vec3 end, float scale, float attackTime,
                     int tickCount) {
        float f2 = attackTime * 0.5F % 1.0F;
        Vec3 span = end.subtract(start);
        float f4 = (float) (span.length() + 1.0);
        span = span.normalize();
        float f5 = (float) Math.acos(span.y);
        float f6 = (float) Math.atan2(span.z, span.x);
        poseStack.mulPose(Axis.YP.rotationDegrees(((float) (Math.PI / 2) - f6) * (180.0F / (float) Math.PI)));
        poseStack.mulPose(Axis.XP.rotationDegrees(f5 * (180.0F / (float) Math.PI)));
        float f7 = attackTime * 0.05F * -1.5F;
        float f8 = scale * scale;
        int j = 64 + (int) (f8 * 191.0F);
        int k = 32 + (int) (f8 * 191.0F);
        int l = 128 - (int) (f8 * 64.0F);
        float f11 = Mth.cos(f7 + (float) (Math.PI * 3.0 / 4.0)) * 0.282F;
        float f12 = Mth.sin(f7 + (float) (Math.PI * 3.0 / 4.0)) * 0.282F;
        float f13 = Mth.cos(f7 + (float) (Math.PI / 4)) * 0.282F;
        float f14 = Mth.sin(f7 + (float) (Math.PI / 4)) * 0.282F;
        float f15 = Mth.cos(f7 + ((float) Math.PI * 5.0F / 4.0F)) * 0.282F;
        float f16 = Mth.sin(f7 + ((float) Math.PI * 5.0F / 4.0F)) * 0.282F;
        float f17 = Mth.cos(f7 + ((float) Math.PI * 7.0F / 4.0F)) * 0.282F;
        float f18 = Mth.sin(f7 + ((float) Math.PI * 7.0F / 4.0F)) * 0.282F;
        float f19 = Mth.cos(f7 + (float) Math.PI) * 0.2F;
        float f20 = Mth.sin(f7 + (float) Math.PI) * 0.2F;
        float f21 = Mth.cos(f7 + 0.0F) * 0.2F;
        float f22 = Mth.sin(f7 + 0.0F) * 0.2F;
        float f23 = Mth.cos(f7 + (float) (Math.PI / 2)) * 0.2F;
        float f24 = Mth.sin(f7 + (float) (Math.PI / 2)) * 0.2F;
        float f25 = Mth.cos(f7 + (float) (Math.PI * 3.0 / 2.0)) * 0.2F;
        float f26 = Mth.sin(f7 + (float) (Math.PI * 3.0 / 2.0)) * 0.2F;
        float f29 = -1.0F + f2;
        float f30 = f4 * 2.5F + f29;
        PoseStack.Pose pose = poseStack.last();
        vertex(consumer, pose, f19, f4, f20, j, k, l, 0.4999F, f30);
        vertex(consumer, pose, f19, 0.0F, f20, j, k, l, 0.4999F, f29);
        vertex(consumer, pose, f21, 0.0F, f22, j, k, l, 0.0F, f29);
        vertex(consumer, pose, f21, f4, f22, j, k, l, 0.0F, f30);
        vertex(consumer, pose, f23, f4, f24, j, k, l, 0.4999F, f30);
        vertex(consumer, pose, f23, 0.0F, f24, j, k, l, 0.4999F, f29);
        vertex(consumer, pose, f25, 0.0F, f26, j, k, l, 0.0F, f29);
        vertex(consumer, pose, f25, f4, f26, j, k, l, 0.0F, f30);
        float f31 = tickCount % 2 == 0 ? 0.5F : 0.0F;
        vertex(consumer, pose, f11, f4, f12, j, k, l, 0.5F, f31 + 0.5F);
        vertex(consumer, pose, f13, f4, f14, j, k, l, 1.0F, f31 + 0.5F);
        vertex(consumer, pose, f17, f4, f18, j, k, l, 1.0F, f31);
        vertex(consumer, pose, f15, f4, f16, j, k, l, 0.5F, f31);
    }

    private static void vertex(VertexConsumer consumer, PoseStack.Pose pose, float x, float y, float z, int red, int green,
                               int blue, float u, float v) {
        consumer.addVertex(pose, x, y, z).setColor(red, green, blue, 255).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(15728880).setNormal(pose, 0.0F, 1.0F, 0.0F);
    }

    /** The caster's camera position when he is this client's first-person camera, else null. */
    @Nullable
    private static Vec3 selfFirstPersonEye(int caster) {
        Minecraft mc = Minecraft.getInstance();
        Entity camera = mc.getCameraEntity();
        return camera != null && camera.getId() == caster && mc.options.getCameraType().isFirstPerson()
                ? mc.gameRenderer.getMainCamera().getPosition() : null;
    }

    /**
     * SonicBoom.tick's line: one sprite a block from the start, on past the target by seven blocks (to the range's end
     * when nothing was hit); none nearer than SONIC_NEAR to {@code eye} (the caster's own first-person eye, or null).
     */
    static void sonicBoom(ClientLevel level, MorphAbilityPayload.Effect effect, @Nullable Vec3 eye) {
        for (Vec3 point : seen(sonicPoints(effect.from(), effect.to(), effect.targetEntityId() >= 0), eye)) {
            level.addParticle(ParticleTypes.SONIC_BOOM, point.x, point.y, point.z, 0.0, 0.0, 0.0);
        }
    }

    /** The points no nearer than SONIC_NEAR to {@code eye} (all of them when it is null). */
    static java.util.List<Vec3> seen(java.util.List<Vec3> points, @Nullable Vec3 eye) {
        return eye == null ? points : points.stream().filter(point -> point.distanceTo(eye) >= SONIC_NEAR).toList();
    }

    static java.util.List<Vec3> sonicPoints(Vec3 from, Vec3 to, boolean hit) {
        Vec3 span = to.subtract(from);
        java.util.List<Vec3> points = new java.util.ArrayList<>();
        if (span.lengthSqr() < 1.0E-8) {
            return points;
        }
        Vec3 dir = span.normalize();
        int count = Mth.floor(span.length()) + (hit ? 7 : 1);
        for (int j = 1; j < count; j++) {
            points.add(from.add(dir.scale(j)));
        }
        return points;
    }

    /** Squid.spawnInk for the caster: out of his back (where a squid's tail would be), glowing for a glow squid. */
    static void ink(ClientLevel level, MorphAbilityPayload.Effect effect) {
        Entity caster = level.getEntity(effect.casterEntityId());
        float yaw = caster == null ? 0.0F : caster.getYRot();
        float pitch = caster == null ? -90.0F : caster.getXRot();
        ParticleOptions particle = MorphClientState.type(caster) == EntityType.GLOW_SQUID
                ? ParticleTypes.GLOW_SQUID_INK : ParticleTypes.SQUID_INK;
        RandomSource random = level.random;
        Vec3 start = inkStart(effect.from(), yaw, pitch);
        for (int i = 0; i < INK_PARTICLES; i++) {
            Vec3 v = inkVelocity(random, yaw, pitch);
            level.addParticle(particle, start.x, start.y, start.z, v.x, v.y, v.z);
        }
    }

    /** Squid.spawnInk's start: a block down its body from its feet, half a block up; from the body's centre here. */
    static Vec3 inkStart(Vec3 centre, float yaw, float pitch) {
        return rotate(new Vec3(0.0, -1.0, 0.0), yaw, pitch).add(centre).add(0.0, 0.1, 0.0);
    }

    /** One ink particle's velocity (Squid.spawnInk, scaled by the packet's speed 0.1 as the client does). */
    static Vec3 inkVelocity(RandomSource random, float yaw, float pitch) {
        Vec3 out = rotate(new Vec3(random.nextFloat() * 0.6 - 0.3, -1.0, random.nextFloat() * 0.6 - 0.3), yaw, pitch);
        return out.scale(0.3 + random.nextFloat() * 2.0F).scale(0.1);
    }

    /**
     * Squid.rotateVector for a body that faces where the player looks: its "down" (the tail) is the back of his view,
     * so the body's pitch is -90 - the view's.
     */
    static Vec3 rotate(Vec3 vector, float yaw, float pitch) {
        return vector.xRot((-90.0F - pitch) * Mth.DEG_TO_RAD).yRot(-yaw * Mth.DEG_TO_RAD);
    }

    static void forget(Entity entity) {
        BEAMS.remove(entity.getId());
    }

    static void clear() {
        BEAMS.clear();
    }

    static int beams() {
        return BEAMS.size();
    }
}
