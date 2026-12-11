package rotp.addons.tusk.client.particle;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;
import rotp.addons.tusk.client.fx.PixelFx;

/** The golden-spin trail puff with the redrawn trail frames; its fade steps in quarters (0.8.0). */
public final class SteelSpinTrailParticle extends TextureSheetParticle {
    private final SpriteSet sprites;
    private final float startSize;

    private SteelSpinTrailParticle(ClientLevel level, double x, double y, double z, SpriteSet sprites) {
        super(level, x, y, z, 0.0, 0.0, 0.0);
        this.sprites = sprites;
        xd = yd = zd = 0.0;
        gravity = 0.0F;
        hasPhysics = false;
        rCol = gCol = bCol = 1.0F;
        alpha = 0.82F;
        startSize = 0.11F + random.nextFloat() * 0.07F;
        quadSize = startSize;
        pickSprite(sprites);
        lifetime = 14 + random.nextInt(10);
        setSize(0.01F, 0.01F);
    }

    @Override
    public void tick() {
        super.tick();
        if (!removed) {
            float p = (age + 1.0F) / lifetime;
            alpha = PixelFx.stepAlpha(0.82F * (1.0F - p) * (1.0F - p));
            quadSize = startSize * (0.65F + p * 3.1333332F);
            if (age % 3 == 0) {
                setSpriteFromAge(sprites);
            }
        }
    }

    @Override
    public int getLightColor(float partial) {
        return 0xF000F0;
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
            return new SteelSpinTrailParticle(level, x, y, z, sprites);
        }
    }
}
