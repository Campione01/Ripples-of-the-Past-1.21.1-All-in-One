package rotp.addons.rokakaka;

import java.util.function.Supplier;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;

/** One texel per world pixel (8 px sprites, quad half-size 0.25), lit by the world, opaque cut-out pixels. */
final class RokakakaParticleRender {
    private RokakakaParticleRender() {}

    /** gravity, friction, lifetime and its random extra, collision, frames by age (else one frame at random) */
    private record Motion(float gravity, float friction, int life, int extra, boolean physics, boolean byAge) {}

    static void register(RegisterParticleProvidersEvent event) {
        add(event, RokakakaParticles.STONE_FLAKE, new Motion(0.6F, 0.96F, 18, 8, true, false));
        add(event, RokakakaParticles.STONE_SHARD, new Motion(1.0F, 0.96F, 20, 12, true, false));
        add(event, RokakakaParticles.CONTACT_EDDY, new Motion(0.0F, 1.0F, 9, 0, false, true));
        add(event, RokakakaParticles.PAIRING_EDDY, new Motion(-0.05F, 0.9F, 16, 0, false, true));
        add(event, RokakakaParticles.FUSION_BURST, new Motion(-0.3F, 0.9F, 20, 4, false, true));
        add(event, RokakakaParticles.DISEASE_FLAKE, new Motion(0.15F, 0.9F, 36, 12, true, false));
        add(event, RokakakaParticles.OLIVE_FLAKE, new Motion(0.12F, 0.92F, 50, 20, true, false));
        add(event, RokakakaParticles.SAP_DROP, new Motion(0.5F, 0.98F, 24, 0, true, false));
        add(event, RokakakaParticles.HEAL_MOTE, new Motion(-0.15F, 0.9F, 6, 3, false, false));
    }

    private static void add(RegisterParticleProvidersEvent event, Supplier<SimpleParticleType> type, Motion motion) {
        event.registerSpriteSet(type.get(), sprites -> (options, level, x, y, z, xd, yd, zd) ->
                new Pixel(level, x, y, z, xd, yd, zd, sprites, motion));
    }

    private static final class Pixel extends TextureSheetParticle {
        private final SpriteSet sprites;
        private final boolean byAge;

        Pixel(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, SpriteSet sprites,
              Motion motion) {
            super(level, x, y, z);
            this.sprites = sprites;
            this.byAge = motion.byAge();
            // the plain constructor adds no random push, so the sender's velocity is the whole motion
            this.xd = xd;
            this.yd = yd;
            this.zd = zd;
            this.quadSize = 0.25F;
            this.gravity = motion.gravity();
            this.friction = motion.friction();
            this.hasPhysics = motion.physics();
            this.lifetime = motion.life() + (motion.extra() > 0 ? random.nextInt(motion.extra() + 1) : 0);
            if (byAge) setSpriteFromAge(sprites);
            else pickSprite(sprites);
        }

        @Override
        public void tick() {
            super.tick();
            if (byAge && !removed) setSpriteFromAge(sprites);
        }

        @Override
        public ParticleRenderType getRenderType() {
            return ParticleRenderType.PARTICLE_SHEET_OPAQUE;
        }
    }
}
