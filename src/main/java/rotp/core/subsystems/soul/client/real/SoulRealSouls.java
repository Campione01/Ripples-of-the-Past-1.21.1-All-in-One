package rotp.core.subsystems.soul.client.real;

import java.util.List;
import java.util.Map;

import rotp.core.client.util.functions.ClientUtil;
import rotp.core.subsystems.soul.SoulAscensionLook;
import rotp.core.subsystems.soul.SoulAscensionLook.Mode;
import rotp.core.subsystems.soul.SoulAscensionLook.Site;
import rotp.core.subsystems.soul.SoulDescentLook;
import rotp.core.subsystems.soul.SoulEntity;
import rotp.core.subsystems.soul.SoulRealLook;
import rotp.core.subsystems.soul.client.SoulAscensionFx;
import rotp.core.subsystems.soul.client.SoulDescentClient;
import rotp.core.subsystems.soul.client.SoulDescentFx;
import rotp.core.subsystems.soul.descent.SoulDescentViews;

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
 * The souls the realistic pass may draw, found in the client's level at frame start (golden ascensions and descents),
 * and each one's values for the shaders at the frame's end (SoulRealLook.pack). Client thread only.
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
					(float) site.cloudHeight(), soulY, soulY + middle, middle, seed, own ? shot.ownView() : shot);
		}
	}

	/**
	 * A golden descent onto its body; {@code own} when the camera is the body (its player's view), drawn without the
	 * soul's glow and the strands round it. Timed as the pixel look times it (SoulDescentClient), so that the forms it
	 * draws and these clouds keep step.
	 */
	record Descent(LivingEntity body, SoulDescentViews.View view, boolean own, float seed) implements Volume {
		Descent(LivingEntity body, SoulDescentViews.View view, boolean own) {
			this(body, view, own, SoulRealLook.seed(body.getUUID()));
		}

		@Override
		public Object key() {
			return body;
		}

		@Override
		public void pack(float[] out, int base, Vec3 camera, DeltaTracker timer) {
			float partialTick = timer.getGameTimeDeltaPartialTick(false);
			float tick = view.tick(SoulDescentViews.clock(), partialTick);
			Site site = SoulDescentFx.site(body);
			double x = Mth.lerp(partialTick, body.xo, body.getX());
			double y = Mth.lerp(partialTick, body.yo, body.getY());
			double z = Mth.lerp(partialTick, body.zo, body.getZ());
			float middle = body.getBbHeight() * 0.5F;
			float soulY = (float) SoulDescentLook.soulHeight(tick, view.ticks(), site.cloudHeight());
			SoulRealLook.Shot shot = SoulRealLook.descent(tick, view.ticks(), site.night());
			SoulRealLook.pack(out, base, (float) (x - camera.x), (float) (y - camera.y), (float) (z - camera.z),
					(float) site.cloudHeight(), soulY, soulY + middle, middle, seed, own ? shot.ownView() : shot);
		}
	}

	/**
	 * The souls in reach of the camera this frame, each of which may take the realistic look under an open sky: with
	 * {@code ascensions} (the player's own setting) every soul still rising that the player can see, and every descent the
	 * player can see whose look is the realistic one (SoulDescentClient).
	 */
	static void gather(Minecraft minecraft, DeltaTracker timer, boolean ascensions,
			List<SoulRealClaims.Candidate<Volume>> out) {
		ClientLevel level = minecraft.level;
		if (level == null) {
			return;
		}
		Vec3 camera = minecraft.gameRenderer.getMainCamera().getPosition();
		Entity cameraEntity = minecraft.getCameraEntity();
		boolean firstPerson = minecraft.options.getCameraType().isFirstPerson();
		if (ascensions) {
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
				out.add(new SoulRealClaims.Candidate<>(new Ascension(soul, own), soul.position().distanceTo(camera),
						openSky, own));
			}
		}
		float partialTick = timer.getGameTimeDeltaPartialTick(false);
		for (Map.Entry<Integer, SoulDescentViews.View> entry : SoulDescentViews.views().entrySet()) {
			SoulDescentViews.View view = entry.getValue();
			if (!(level.getEntity(entry.getKey()) instanceof LivingEntity body) || body.isRemoved()
					|| minecraft.player != null && body.isInvisibleTo(minecraft.player)
					|| SoulDescentLook.over(view.tick(SoulDescentViews.clock(), partialTick), view.ticks())
					|| !SoulDescentClient.realistic(view)) {
				continue;
			}
			boolean own = body == cameraEntity && firstPerson;
			boolean openSky = SoulDescentFx.site(body).mode() == Mode.OPEN_SKY;
			out.add(new SoulRealClaims.Candidate<>(new Descent(body, view, own), body.position().distanceTo(camera),
					openSky, own));
		}
	}
}
