package rotp.core.subsystems.soul.client;

import java.util.Map;
import java.util.WeakHashMap;

import rotp.core.client.ClientTimeStopHandler;
import rotp.core.core.JojoMod;
import rotp.core.init.ModParticles;
import rotp.core.subsystems.soul.SoulAscensionLook;
import rotp.core.subsystems.soul.SoulAscensionLook.Lod;
import rotp.core.subsystems.soul.SoulAscensionLook.Mode;
import rotp.core.subsystems.soul.SoulAscensionLook.Site;
import rotp.core.subsystems.soul.SoulAscensionMotion;
import rotp.core.subsystems.soul.SoulAscensionMotion.CrownFrame;
import rotp.core.subsystems.soul.SoulEntity;
import rotp.core.subsystems.soul.SoulParticleBudget;

import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/**
 * The small gold motes rising round an ascending soul and in its light, and the grains of gold mist its clouds shed, in
 * place of 1.16's soul fire. Emitted on the client thread as the soul ticks and counted there (SoulParticleBudget): at
 * most {@link SoulAscensionLook#SOUL_PARTICLE_CAP} per soul and {@link SoulAscensionLook#GLOBAL_PARTICLE_CAP} in all.
 * None while time stands still: the particles then neither age nor join, so the count would run ahead of them.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class SoulAscensionParticles {
	private static final SoulParticleBudget ALL = new SoulParticleBudget(SoulAscensionLook.GLOBAL_PARTICLE_CAP);
	private static final Map<SoulEntity, Budgets> BUDGETS = new WeakHashMap<>();
	private static final double MOTE_RISE = 0.048D;
	private static final double DUST_RISE = 0.012D;

	private SoulAscensionParticles() {}

	private record Budgets(SoulParticleBudget particles, SoulParticleBudget motes) {
		Budgets() {
			this(new SoulParticleBudget(SoulAscensionLook.SOUL_PARTICLE_CAP),
					new SoulParticleBudget(SoulAscensionLook.SOUL_MOTE_CAP));
		}
	}

	@SubscribeEvent
	public static void onEntityTick(EntityTickEvent.Post event) {
		if (!(event.getEntity() instanceof SoulEntity soul) || !soul.level().isClientSide() || soul.isRemoved()) {
			return;
		}
		int lifeLeft = soul.lifeSpanLeft(true);
		if (lifeLeft <= 0) {
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player != null && soul.isInvisibleTo(minecraft.player)) {
			return;
		}
		if (ClientTimeStopHandler.shouldFreezeVisualTick()) {
			return;
		}
		boolean ownView = minecraft.getCameraEntity() == soul && !minecraft.gameRenderer.getMainCamera().isDetached();
		Vec3 eye = minecraft.gameRenderer.getMainCamera().getPosition();
		Lod lod = ownView ? Lod.NEAR : Lod.of(eye.distanceTo(soul.position()));
		float age = SoulAscensionLook.age(soul.getInitialLifeSpan(), lifeLeft, 0.0F);
		boolean resolveUp = SoulAscensionLook.isResolveUp(lifeLeft);
		long now = soul.level().getGameTime();
		Budgets budgets = BUDGETS.computeIfAbsent(soul, ignored -> new Budgets());
		RandomSource random = soul.getRandom();
		Site site = SoulAscensionFx.site(soul);
		CrownFrame crown = SoulAscensionMotion.crown(soul.getAscendYaw(), soul.getSlant(), site.cloudHeight(),
				soul.getSpan()).moved(soul.getAnchor());
		if (SoulAscensionLook.emitsMote(soul.tickCount, resolveUp, lod) && budgets.motes().hasRoom(now)
				&& take(budgets, now, SoulAscensionLook.MOTE_LIFETIME)) {
			budgets.motes().add(now, SoulAscensionLook.MOTE_LIFETIME);
			float angle = random.nextFloat() * Mth.TWO_PI;
			Vec3 toCrown = crown.middle().subtract(soul.position());
			double above = toCrown.length();
			Vec3 from = soul.position();
			double radius;
			double height;
			if (ownView) {
				// seen from the soul itself the motes keep out of the face
				radius = 1.2D + random.nextDouble() * 1.2D;
				height = soul.getEyeHeight() - 0.8D + random.nextDouble() * 1.6D;
			}
			else if (random.nextInt(3) == 0 && above > 4.0D) {
				// in the light's way down from the clouds
				radius = random.nextDouble() * 0.5D;
				height = 0.0D;
				from = from.add(toCrown.scale((2.0D + random.nextDouble() * (above - 3.5D)) / above));
			}
			else {
				radius = 0.4D + random.nextDouble() * 0.9D;
				height = random.nextDouble() * 1.8D;
			}
			soul.level().addParticle(ModParticles.SOUL_MOTE.get(),
					from.x + Mth.cos(angle) * radius, from.y + height, from.z + Mth.sin(angle) * radius,
					(random.nextDouble() - 0.5D) * 0.004D, MOTE_RISE, (random.nextDouble() - 0.5D) * 0.004D);
		}
		float domeFade = SoulAscensionLook.domeFade(age, lifeLeft);
		boolean dissolving = lifeLeft <= SoulAscensionLook.DISSOLVE_TICKS;
		int dust = SoulAscensionLook.dustThisTick(soul.tickCount, domeFade, dissolving, lod);
		for (int i = 0; i < dust && take(budgets, now, SoulAscensionLook.DUST_LIFETIME); i++) {
			float scale = SoulAscensionLook.domeScale(age, lifeLeft);
			boolean low = site.mode() == Mode.LOW_CEILING;
			Vec3 at;
			Vec3 outward;
			if (!low && lod == Lod.NEAR && random.nextInt(3) == 0
					&& SoulAscensionLook.curtainFade(age, lifeLeft) > 0.3F) {
				// off a curtain's rim
				double side = random.nextBoolean() ? 1.0D : -1.0D;
				double height = site.cloudHeight() * (0.3D + random.nextDouble() * 0.4D);
				at = soul.getAnchor().add(SoulAscensionMotion.beside(height, side * (2.6D + random.nextDouble() * 1.2D),
						soul.getAscendYaw(), soul.getSlant(), soul.getSpan()));
				outward = crown.side().scale(side);
			}
			else {
				// off the dome's rim
				float angle = random.nextFloat() * Mth.TWO_PI;
				double radius = (low ? 1.0D + random.nextDouble() * 0.4D : 3.6D + random.nextDouble() * 0.9D) * scale;
				at = crown.at(Mth.cos(angle) * radius, random.nextDouble() - 0.6D, Mth.sin(angle) * radius);
				outward = crown.out().scale(Mth.cos(angle)).add(crown.side().scale(Mth.sin(angle)));
			}
			soul.level().addParticle(ModParticles.SOUL_PUFF.get(), at.x, at.y, at.z,
					outward.x * 0.012D, DUST_RISE, outward.z * 0.012D);
		}
	}

	/** Room for one particle of {@code lifetime} ticks in the budget all souls share, which soul descents spend too. */
	static boolean takeShared(long now, int lifetime) {
		if (!ALL.hasRoom(now)) {
			return false;
		}
		ALL.add(now, lifetime);
		return true;
	}

	private static boolean take(Budgets budgets, long now, int lifetime) {
		if (!budgets.particles().hasRoom(now) || !ALL.hasRoom(now)) {
			return false;
		}
		budgets.particles().add(now, lifetime);
		ALL.add(now, lifetime);
		return true;
	}
}
