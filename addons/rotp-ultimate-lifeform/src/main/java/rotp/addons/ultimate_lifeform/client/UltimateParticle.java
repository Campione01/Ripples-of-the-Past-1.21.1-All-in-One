package rotp.addons.ultimate_lifeform.client;

import javax.annotation.Nullable;

import rotp.addons.ultimate_lifeform.UltimateLifeformAddon;
import rotp.addons.ultimate_lifeform.action.UltimateLifeformAcceptance.ClientReceipt;
import rotp.addons.ultimate_lifeform.client.UltimateLifeformDownstreamSubmissions.RegisteredSubmission;
import rotp.addons.ultimate_lifeform.entity.SendoRingOptions;
import rotp.addons.ultimate_lifeform.entity.UltimateAreaEffectEntity;
import rotp.addons.ultimate_lifeform.entity.UltimateParticleEmissionEvidence;
import rotp.addons.ultimate_lifeform.entity.UltimateParticleEmissionEvidence.DownstreamPointTicket;
import rotp.addons.ultimate_lifeform.entity.UltimateParticleEmissionEvidence.EmissionBatch;
import rotp.addons.ultimate_lifeform.entity.UltimateParticleEmissionEvidence.PendingAttempt;
import rotp.core.impl.powers.hamon.client.particle.HamonAuraParticle;
import rotp.core.impl.powers.hamon.client.particle.HamonSparkParticle;
import rotp.core.impl.powers.pillarman.client.particles.LightGlintParticle;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

/** The add-on's own particles, each drawn as 1.16 ClientInit registered it, and each records that it was drawn. */
public final class UltimateParticle {
    private UltimateParticle() {}

    static Particle create(
            ClientReceipt receipt,
            ClientLevel level,
            double x,
            double y,
            double z,
            double xd,
            double yd,
            double zd,
            SpriteSet sprites) {
        return switch (receipt) {
            case RAINBOW_SPARK_PARTICLE -> new Spark(level, x, y, z, xd, yd, zd, sprites);
            case HAMON_BREATH_PARTICLE -> new Glint(level, x, y, z, xd, yd, zd, sprites);
            default -> new Aura(level, x, y, z, xd, yd, zd, sprites);
        };
    }

    private static void recordDrawn(ClientReceipt receipt, double x, double y, double z) {
        UltimateLifeformClientAcceptance.recordGlobalVisual(
                receipt,
                receipt.name().toLowerCase(java.util.Locale.ROOT),
                x,
                y,
                z);
    }

    // 1.16 UltimateHamonSparkParticle, the core's Hamon spark with the rainbow's sprites
    private static final class Spark extends HamonSparkParticle {
        private Spark(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, SpriteSet sprites) {
            super(level, x, y, z, xd, yd, zd);
            pickSprite(sprites);
            setColor(1.0F, 1.0F, 1.0F);
        }

        @Override
        public void render(VertexConsumer vertices, Camera camera, float partialTick) {
            super.render(vertices, camera, partialTick);
            recordDrawn(ClientReceipt.RAINBOW_SPARK_PARTICLE, x, y, z);
        }
    }

    private static final class Glint extends LightGlintParticle {
        private Glint(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, SpriteSet sprites) {
            super(level, x, y, z, xd, yd, zd, sprites);
        }

        @Override
        public void render(VertexConsumer vertices, Camera camera, float partialTick) {
            super.render(vertices, camera, partialTick);
            recordDrawn(ClientReceipt.HAMON_BREATH_PARTICLE, x, y, z);
        }
    }

    private static final class Aura extends HamonAuraParticle {
        private Aura(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, SpriteSet sprites) {
            super(level, x, y, z, xd, yd, zd, sprites);
        }

        @Override
        public void render(VertexConsumer vertices, Camera camera, float partialTick) {
            super.render(vertices, camera, partialTick);
            recordDrawn(ClientReceipt.HAMON_AURA_PARTICLE, x, y, z);
        }
    }

    /** Rainbow sparks of another size, for an emitter this client runs; the registered type finds their provider. */
    static final class ScaledSpark extends SimpleParticleType {
        private final float scale;

        ScaledSpark(float scale) {
            super(UltimateLifeformAddon.RAINBOW_SPARK.get().getOverrideLimiter());
            this.scale = scale;
        }

        @Override
        public SimpleParticleType getType() {
            return UltimateLifeformAddon.RAINBOW_SPARK.get();
        }
    }

    @Nullable
    static synchronized ParticleBatchProof claimDownstreamBatch(
            UltimateAreaEffectEntity entity,
            ClientReceipt receipt,
            EmissionBatch batch) {
        if (entity == null
                || receipt != areaEmissionReceipt(entity)
                || batch == null
                || batch.count() <= 0
                || batch.points().size() != batch.count()
                || !expectedResource(receipt).equals(batch.resource())) {
            UltimateLifeformDownstreamSubmissions.discardParticleBatch(
                    batch);
            return null;
        }
        RegisteredSubmission registration =
                UltimateLifeformDownstreamSubmissions
                        .combineParticleBatch(entity, receipt, batch);
        if (registration == null) {
            return null;
        }
        return new ParticleBatchProof(
                entity,
                receipt,
                batch,
                registration);
    }

    private static ClientReceipt areaEmissionReceipt(
            UltimateAreaEffectEntity entity) {
        return entity.isSendo()
                ? ClientReceipt.SENDO_WAVE_PARTICLE_EMISSION
                : entity.isTurquoise()
                        ? ClientReceipt
                                .TURQUOISE_SPHERE_PARTICLE_EMISSION
                        : ClientReceipt
                                .HAMON_BLOCK_CHARGE_PARTICLE_EMISSION;
    }

    private static String expectedResource(ClientReceipt receipt) {
        return receipt == ClientReceipt.SENDO_WAVE_PARTICLE_EMISSION
                ? UltimateLifeformAddon.id("rainbow_sendo").toString()
                : UltimateLifeformAddon.id("rainbow_spark").toString();
    }

    private static void recordDownstreamSubmission(
            SimpleParticleType type,
            ClientLevel level,
            double x,
            double y,
            double z,
            double velocityX,
            double velocityY,
            double velocityZ) {
        ResourceLocation resource = BuiltInRegistries.PARTICLE_TYPE
                .getKey(type);
        if (resource == null) {
            return;
        }
        PendingAttempt pending = UltimateParticleEmissionEvidence.pending(
                level,
                resource.toString(),
                level.getGameTime(),
                x,
                y,
                z,
                velocityX,
                velocityY,
                velocityZ);
        if (pending == null) {
            return;
        }
        DownstreamPointTicket ticket =
                UltimateLifeformDownstreamSubmissions
                        .registerParticlePoint(
                                pending.entity(),
                                level,
                                pending.sequence(),
                                pending.resource(),
                                pending.clientGameTime(),
                                pending.x(),
                                pending.y(),
                                pending.z(),
                                pending.velocityX(),
                                pending.velocityY(),
                                pending.velocityZ());
        boolean acknowledged = pending.acknowledge(
                ticket,
                () -> UltimateLifeformDownstreamSubmissions
                        .discardParticlePoint(ticket));
        if (!acknowledged) {
            UltimateLifeformDownstreamSubmissions
                    .discardParticlePoint(ticket);
        }
    }

    public static final class Provider
            implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;

        public Provider(SpriteSet sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(
                SimpleParticleType type,
                ClientLevel level,
                double x,
                double y,
                double z,
                double xd,
                double yd,
                double zd) {
            Particle particle;
            if (type.getType() == UltimateLifeformAddon.RAINBOW_SENDO.get()) {
                particle = new UltimateSendoParticle(
                        level,
                        x,
                        y,
                        z,
                        xd,
                        yd,
                        zd,
                        sprites,
                        type instanceof SendoRingOptions ring
                                ? ring.axis()
                                : null);
            }
            else {
                ClientReceipt receipt = type
                                == UltimateLifeformAddon
                                        .HAMON_BREATH_AURA_RAINBOW.get()
                        ? ClientReceipt.HAMON_BREATH_PARTICLE
                        : type.getType() == UltimateLifeformAddon
                                .RAINBOW_SPARK.get()
                                ? ClientReceipt.RAINBOW_SPARK_PARTICLE
                                : ClientReceipt.HAMON_AURA_PARTICLE;
                particle = create(
                        receipt,
                        level,
                        x,
                        y,
                        z,
                        xd,
                        yd,
                        zd,
                        sprites);
                if (type instanceof ScaledSpark spark) {
                    particle.scale(spark.scale);
                }
            }
            recordDownstreamSubmission(
                    type.getType(),
                    level,
                    x,
                    y,
                    z,
                    xd,
                    yd,
                    zd);
            return particle;
        }
    }

    static final class ParticleBatchProof {
        private final UltimateAreaEffectEntity entity;
        private final ClientReceipt receipt;
        private final EmissionBatch batch;
        private final RegisteredSubmission registration;
        private boolean claimed;

        private ParticleBatchProof(
                UltimateAreaEffectEntity entity,
                ClientReceipt receipt,
                EmissionBatch batch,
                RegisteredSubmission registration) {
            this.entity = entity;
            this.receipt = receipt;
            this.batch = batch;
            this.registration = registration;
        }

        synchronized boolean claim() {
            if (claimed) {
                return false;
            }
            claimed = true;
            return true;
        }

        UltimateAreaEffectEntity entity() {
            return entity;
        }

        ClientReceipt receipt() {
            return receipt;
        }

        EmissionBatch batch() {
            return batch;
        }

        RegisteredSubmission registration() {
            return registration;
        }
    }
}
