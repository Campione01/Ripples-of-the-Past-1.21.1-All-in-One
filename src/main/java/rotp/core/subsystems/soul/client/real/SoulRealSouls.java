package rotp.core.subsystems.soul.client.real;

import java.util.List;

import rotp.core.client.util.functions.ClientUtil;
import rotp.core.subsystems.soul.SoulAscensionLook;
import rotp.core.subsystems.soul.SoulAscensionLook.Mode;
import rotp.core.subsystems.soul.SoulAscensionLook.Site;
import rotp.core.subsystems.soul.SoulEntity;
import rotp.core.subsystems.soul.SoulRealLook;
import rotp.core.subsystems.soul.client.SoulAscensionFx;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * The souls the realistic pass may draw, found in the client's level at frame start, and each one's values for the
 * shaders at the frame's end (SoulRealLook.pack). Client thread only.
 */
@OnlyIn(Dist.CLIENT)
final class SoulRealSouls {
	private SoulRealSouls() {}

	/** A soul the pass draws: what the pixel look asks about, its seed, and its values at the frame's end. */
	interface Volume {
		Object key();

		float seed();

		/** Its values into {@code out} from {@code base}, positions relative to {@code camera}. */
		void pack(float[] out, int base, Vec3 camera, DeltaTracker timer);
	}

	/**
	 * A golden ascension; {@code own} when the camera is the soul (the dying player's view), drawn without its glow and
	 * the strands round it.
	 */
	record Ascension(SoulEntity soul, boolean own, float seed) implements Volume {
		Ascension(SoulEntity soul, boolean own) {
			this(soul, own, SoulRealLook.seed(soul.getUUID()));
		}

		@Override
		public Object key() {
			return soul;
		}

		@Override
		public void pack(float[] out, int base, Vec3 camera, DeltaTracker timer) {
			float partialTick = ClientUtil.partialTick(timer, soul);
			int lifeLeft = soul.lifeSpanLeft(true);
			float left = SoulAscensionLook.left(lifeLeft, partialTick);
			float age = SoulAscensionLook.age(soul.getInitialLifeSpan(), lifeLeft, partialTick);
			Site site = SoulAscensionFx.site(soul);
			double x = Mth.lerp(partialTick, soul.xo, soul.getX());
			double y = Mth.lerp(partialTick, soul.yo, soul.getY());
			double z = Mth.lerp(partialTick, soul.zo, soul.getZ());
			double anchor = soul.getAnchorY();
			LivingEntity origin = soul.getOriginEntity();
			float middle = origin != null ? origin.getBbHeight() * 0.5F : 0.9F;
			float soulY = (float) (y - anchor);
			SoulRealLook.Shot shot = SoulRealLook.ascension(age, left, site.night());
			SoulRealLook.pack(out, base, (float) (x - camera.x), (float) (anchor - camera.y), (float) (z - camera.z),
					(float) site.cloudHeight(), soulY, soulY + middle, seed, own ? shot.ownView() : shot);
		}
	}

	/**
	 * The souls in reach of the camera this frame: every soul still rising that the player can see, which may take the
	 * realistic look under an open sky.
	 */
	static void gather(Minecraft minecraft, DeltaTracker timer, List<SoulRealClaims.Candidate<Volume>> out) {
		ClientLevel level = minecraft.level;
		if (level == null) {
			return;
		}
		Vec3 camera = minecraft.gameRenderer.getMainCamera().getPosition();
		Entity cameraEntity = minecraft.getCameraEntity();
		boolean firstPerson = minecraft.options.getCameraType().isFirstPerson();
		for (Entity entity : level.entitiesForRendering()) {
			if (!(entity instanceof SoulEntity soul) || soul.isRemoved()
					|| minecraft.player != null && soul.isInvisibleTo(minecraft.player)) {
				continue;
			}
			if (SoulAscensionLook.left(soul.lifeSpanLeft(true), ClientUtil.partialTick(timer, soul)) <= 0.0F) {
				continue;
			}
			boolean own = soul == cameraEntity && firstPerson;
			boolean openSky = SoulAscensionFx.site(soul).mode() == Mode.OPEN_SKY;
			out.add(new SoulRealClaims.Candidate<>(new Ascension(soul, own), soul.position().distanceTo(camera), openSky,
					own));
		}
	}
}
