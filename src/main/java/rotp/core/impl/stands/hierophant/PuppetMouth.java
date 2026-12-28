package rotp.core.impl.stands.hierophant;

import org.joml.Vector3f;

import rotp.core.powersystem.standpower.StandUtil;

import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Where Hierophant Green goes into a body and comes out of it. */
public final class PuppetMouth {
	private static final DustParticleOptions GLEAM = new DustParticleOptions(new Vector3f(0.30F, 0.95F, 0.55F), 0.7F);
	private static final int GLEAM_COUNT = 3;
	private static final double GLEAM_SPREAD_BLOCKS = 0.05D;
	/** The mouth is this share of the eye height below the eyes. */
	private static final double BELOW_EYES = 0.08D;
	private static final double BEFORE_FACE_BLOCKS = 0.1D;

	private PuppetMouth() {}

	/** Just before the face, in blocks; both sides. */
	public static Vec3 of(LivingEntity body, float partialTick) {
		return body.getEyePosition(partialTick)
				.add(body.getViewVector(partialTick).scale(body.getBbWidth() / 2.0F + BEFORE_FACE_BLOCKS))
				.subtract(0.0D, body.getEyeHeight() * BELOW_EYES, 0.0D);
	}

	/** Those who can see Stands see something green in there as the body strikes; not the one who looks out of it. Server. */
	static void gleam(LivingEntity body, LivingEntity user) {
		if (body.level() instanceof ServerLevel level) {
			Vec3 mouth = of(body, 1.0F);
			for (ServerPlayer player : level.players()) {
				if (player != user && StandUtil.entityCanSeeStands(player)) {
					level.sendParticles(player, GLEAM, false, mouth.x, mouth.y, mouth.z, GLEAM_COUNT,
							GLEAM_SPREAD_BLOCKS, GLEAM_SPREAD_BLOCKS, GLEAM_SPREAD_BLOCKS, 0.0D);
				}
			}
		}
	}
}
