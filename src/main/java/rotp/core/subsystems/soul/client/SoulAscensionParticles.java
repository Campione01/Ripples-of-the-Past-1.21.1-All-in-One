package rotp.core.subsystems.soul.client;

import java.util.Map;
import java.util.WeakHashMap;

import rotp.core.core.JojoMod;
import rotp.core.init.ModParticles;
import rotp.core.subsystems.soul.SoulAscensionLook;
import rotp.core.subsystems.soul.SoulAscensionLook.Lod;
import rotp.core.subsystems.soul.SoulAscensionLook.Mode;
import rotp.core.subsystems.soul.SoulAscensionLook.Site;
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
 * The small gold motes around an ascending soul and the cloud wisps its crown sheds, in place of 1.16's soul fire.
 * Emitted on the client thread as the soul ticks and counted there (SoulParticleBudget): at most
 * {@link SoulAscensionLook#SOUL_PARTICLE_CAP} per soul and {@link SoulAscensionLook#GLOBAL_PARTICLE_CAP} in all.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class SoulAscensionParticles {
	private static final SoulParticleBudget ALL = new SoulParticleBudget(SoulAscensionLook.GLOBAL_PARTICLE_CAP);
	private static final Map<SoulEntity, Budgets> BUDGETS = new WeakHashMap<>();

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
		boolean ownView = minecraft.getCameraEntity() == soul && !minecraft.gameRenderer.getMainCamera().isDetached();
		Vec3 eye = minecraft.gameRenderer.getMainCamera().getPosition();
		Lod lod = ownView ? Lod.NEAR : Lod.of(eye.distanceTo(soul.position()));
		float age = SoulAscensionLook.age(soul.getInitialLifeSpan(), lifeLeft, 0.0F);
		boolean resolveUp = SoulAscensionLook.isResolveUp(lifeLeft);
		long now = soul.level().getGameTime();
		Budgets budgets = BUDGETS.computeIfAbsent(soul, ignored -> new Budgets());
		RandomSource random = soul.getRandom();
		if (SoulAscensionLook.emitsMote(soul.tickCount, resolveUp, lod) && budgets.motes().hasRoom(now)
				&& take(budgets, now, SoulAscensionLook.MOTE_LIFETIME)) {
			budgets.motes().add(now, SoulAscensionLook.MOTE_LIFETIME);
			float angle = random.nextFloat() * Mth.TWO_PI;
			// seen from the soul itself the motes keep out of the face
			double radius = ownView ? 1.2D + random.nextDouble() * 1.2D : random.nextDouble() * 0.6D;
			double height = ownView ? soul.getEyeHeight() - 0.8D + random.nextDouble() * 1.6D
					: random.nextDouble() * 1.8D;
			soul.level().addParticle(ModParticles.SOUL_MOTE.get(),
					soul.getX() + Mth.cos(angle) * radius, soul.getY() + height, soul.getZ() + Mth.sin(angle) * radius,
					(random.nextDouble() - 0.5D) * 0.01D, 0.01D + random.nextDouble() * 0.02D,
					(random.nextDouble() - 0.5D) * 0.01D);
		}
		float fade = SoulAscensionLook.cloudFade(age, lifeLeft);
		if (SoulAscensionLook.emitsPuff(soul.tickCount, fade, lod) && take(budgets, now, SoulAscensionLook.PUFF_LIFETIME)) {
			Site site = SoulAscensionFx.site(soul);
			float scale = SoulAscensionLook.cloudScale(age);
			double radius = (site.mode() == Mode.LOW_CEILING ? 0.9D : 2.9D) * scale + 0.4D;
			float angle = random.nextFloat() * Mth.TWO_PI;
			double outX = Mth.cos(angle);
			double outZ = Mth.sin(angle);
			soul.level().addParticle(ModParticles.SOUL_PUFF.get(),
					soul.getX() + outX * radius, soul.getAnchorY() + site.cloudHeight() - 0.3D, soul.getZ() + outZ * radius,
					outX * 0.015D, -0.006D, outZ * 0.015D);
		}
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
