package rotp.addons.tusk.client.particle;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;

/** A golden punch burst; the x speed above 1 scales it, up to 2 (0.8.0 GoldImpactParticle). */
public final class GoldImpactParticle extends TextureSheetParticle {
    private final SpriteSet sprites;

    private GoldImpactParticle(ClientLevel level, double x, double y, double z, SpriteSet sprites) {
        super(level, x, y, z, 0.0, 0.0, 0.0);
        this.sprites = sprites;
        lifetime = 6;
        quadSize = 0.46F;
        setColor(1.0F, 1.0F, 0.2F);
        setSpriteFromAge(sprites);
    }

    @Override
    public void tick() {
        xo = x;
        yo = y;
        zo = z;
        if (age++ >= lifetime) {
            remove();
        } else {
            setSpriteFromAge(sprites);
        }
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    public static final class Provider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;

        public Provider(SpriteSet sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
                double dx, double dy, double dz) {
            GoldImpactParticle particle = new GoldImpactParticle(level, x, y, z, sprites);
            if (dx > 1.0) {
                particle.quadSize *= (float) Math.min(2.0, dx);
            }
            return particle;
        }
    }
}
