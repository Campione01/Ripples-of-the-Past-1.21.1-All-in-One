package rotp.core.client.particle.type;

import rotp.core.subsystems.soul.SoulAscensionLook;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.particles.SimpleParticleType;

/**
 * The golden ascension's pixel particles: a small mote of light rising round the soul, or a few grains of gold mist shed
 * by its clouds.
 * Each lives a fixed time, which SoulParticleBudget counts on, and holds no state but its own, as AsyncParticles may
 * tick it on a worker thread.
 */
public class SoulGoldParticle extends TextureSheetParticle {
	private final SpriteSet sprites;

	protected SoulGoldParticle(ClientLevel level, double x, double y, double z, double xSpeed, double ySpeed, double zSpeed,
			SpriteSet sprites, int lifetime, float size, float friction) {
		super(level, x, y, z);
		this.sprites = sprites;
		this.xd = xSpeed;
		this.yd = ySpeed;
		this.zd = zSpeed;
		this.lifetime = lifetime;
		this.quadSize = size;
		this.gravity = 0.0F;
		this.friction = friction;
		this.hasPhysics = false;
		setSpriteFromAge(sprites);
	}

	@Override
	public void tick() {
		super.tick();
		if (!removed) {
			setSpriteFromAge(sprites);
		}
	}

	@Override
	public ParticleRenderType getRenderType() {
		return ParticleRenderType.PARTICLE_SHEET_OPAQUE;
	}

	@Override
	public int getLightColor(float partialTick) {
		return LightTexture.FULL_BRIGHT;
	}

	public static class MoteFactory implements ParticleProvider<SimpleParticleType> {
		private final SpriteSet sprites;

		public MoteFactory(SpriteSet sprites) {
			this.sprites = sprites;
		}

		@Override
		public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
				double xSpeed, double ySpeed, double zSpeed) {
			return new SoulGoldParticle(level, x, y, z, xSpeed, ySpeed, zSpeed, sprites,
					SoulAscensionLook.MOTE_LIFETIME, 0.25F, 1.0F);
		}
	}

	public static class PuffFactory implements ParticleProvider<SimpleParticleType> {
		private final SpriteSet sprites;

		public PuffFactory(SpriteSet sprites) {
			this.sprites = sprites;
		}

		@Override
		public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
				double xSpeed, double ySpeed, double zSpeed) {
			return new SoulGoldParticle(level, x, y, z, xSpeed, ySpeed, zSpeed, sprites,
					SoulAscensionLook.DUST_LIFETIME, 0.35F, 0.98F);
		}
	}
}
