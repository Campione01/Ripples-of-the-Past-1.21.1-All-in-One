package rotp.addons.purplehaze.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.DragonBreathParticle;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.particles.ParticleTypes;
import rotp.addons.purplehaze.particle.PurpleHazeVirusParticleOptions;
import rotp.core.client.entityrender.stand.StandVisualContext;
import rotp.core.client.rendertype.AlphaVertexConsumer;

/** Vanilla dragon breath with the same per-viewer visibility and opacity as its virus speck. */
final class PurpleHazeBreathParticle extends Particle {
    private final PurpleHazeVirusParticleOptions owner;
    private final Particle breath;

    private PurpleHazeBreathParticle(ClientLevel level, double x, double y, double z,
            PurpleHazeVirusParticleOptions owner, Particle breath) {
        super(level, x, y, z);
        this.owner = owner;
        this.breath = breath;
    }

    @Override
    public void tick() {
        breath.tick();
        setBoundingBox(breath.getBoundingBox());
        if (!breath.isAlive()) {
            remove();
        }
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    @Override
    public void render(VertexConsumer vertices, Camera camera, float partialTick) {
        StandVisualContext context = PurpleHazeVisuals.fromControllerId(
                level, owner.controllerId(), owner.ownerUuid(), partialTick);
        if (PurpleHazeVisuals.canRender(context)) {
            breath.render(new AlphaVertexConsumer(vertices, context.effectiveAlpha()), camera, partialTick);
        }
    }

    static final class Provider implements ParticleProvider<PurpleHazeVirusParticleOptions> {
        private final DragonBreathParticle.Provider vanilla;

        Provider(SpriteSet sprites) {
            vanilla = new DragonBreathParticle.Provider(sprites);
        }

        @Override
        public Particle createParticle(PurpleHazeVirusParticleOptions options, ClientLevel level,
                double x, double y, double z, double xSpeed, double ySpeed, double zSpeed) {
            Particle breath = vanilla.createParticle(ParticleTypes.DRAGON_BREATH, level,
                    x, y, z, xSpeed, ySpeed, zSpeed);
            return new PurpleHazeBreathParticle(level, x, y, z, options, breath);
        }
    }
}
