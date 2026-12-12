package rotp.core.impl.powers.hamon.client.particle;

import rotp.core.init.ModParticles;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.CritParticle;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.SimpleParticleType;

public class HamonSparkParticle extends CritParticle {

	public HamonSparkParticle(ClientLevel level, double x, double y, double z,
			double xDDDDD, double yd, double zd) {
		super(level, x, y, z, xDDDDD, yd, zd);
	}

	@Override
	public void tick() {
		super.tick();
		rCol = 1;
		gCol = 1;
		bCol = 1;
	}

	@Override
	protected int getLightColor(float partialTick) {
		return 0xF000F0;
	}


	// TrackingEmitter keeps the options for every tick. Keep the registered type for provider lookup,
	// and carry the attacker's scale on the client only, independently of spark count and sound.
	public static ParticleOptions scaled(ParticleOptions particle, float scale) {
		if (scale != 1.0F && particle instanceof SimpleParticleType type
				&& (type == ModParticles.HAMON_SPARK.get() || type == ModParticles.HAMON_SPARK_BLUE.get()
						|| type == ModParticles.HAMON_SPARK_RED.get() || type == ModParticles.HAMON_SPARK_YELLOW.get()
						|| type == ModParticles.HAMON_SPARK_SILVER.get())) {
			return new ScaledSparkOptions(type, scale);
		}
		return particle;
	}

	private static final class ScaledSparkOptions extends SimpleParticleType {
		private final SimpleParticleType type;
		private final float scale;

		private ScaledSparkOptions(SimpleParticleType type, float scale) {
			super(type.getOverrideLimiter());
			this.type = type;
			this.scale = scale;
		}

		@Override
		public SimpleParticleType getType() {
			return type;
		}
	}

	public static class HamonParticleFactory extends CritParticle.Provider {
		private final SpriteSet sprite;

		public HamonParticleFactory(SpriteSet sprite) {
			super(sprite);
			this.sprite = sprite;
		}

		@Override
		public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z, double xd, double yd, double zd) {
			HamonSparkParticle particle = new HamonSparkParticle(level, x, y, z, xd, yd, zd);
			if (type instanceof ScaledSparkOptions scaled) {
				particle.scale(scaled.scale);
			}
			particle.pickSprite(sprite);
			particle.setColor(1, 1, 1);
			return particle;
		}
	}
}
