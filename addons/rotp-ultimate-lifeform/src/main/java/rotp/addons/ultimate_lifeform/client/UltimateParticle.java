package rotp.addons.ultimate_lifeform.client;

import rotp.addons.ultimate_lifeform.UltimateLifeformAddon;
import rotp.addons.ultimate_lifeform.action.UltimateLifeformAcceptance.ClientReceipt;
import rotp.core.impl.powers.hamon.client.particle.HamonAuraParticle;
import rotp.core.impl.powers.hamon.client.particle.HamonSparkParticle;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.particles.SimpleParticleType;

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
        return receipt == ClientReceipt.RAINBOW_SPARK_PARTICLE
                ? new Spark(level, x, y, z, xd, yd, zd, sprites)
                : new Aura(level, x, y, z, xd, yd, zd, sprites);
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
            // a spark of another size keeps its registered type
            ClientReceipt receipt =
                    type.getType() == UltimateLifeformAddon.RAINBOW_SPARK.get()
                            ? ClientReceipt.RAINBOW_SPARK_PARTICLE
                            : ClientReceipt.HAMON_AURA_PARTICLE;
            Particle particle = create(
                    receipt,
                    level,
                    x,
                    y,
                    z,
                    xd,
                    yd,
                    zd,
                    sprites);
            float scale = HamonSparkParticle.scaleOf(type);
            return scale != 1.0F ? particle.scale(scale) : particle;
        }
    }
}
