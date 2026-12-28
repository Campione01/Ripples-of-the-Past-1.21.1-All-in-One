package rotp.core.api.sinner;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import javax.annotation.Nullable;

import rotp.core.api.sinner.SinnerQuotas.Kind;
import rotp.core.core.JojoMod;
import rotp.core.powersystem.standpower.StandUtil;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class SinnerVessels {
	private static final Comparator<Vessel> ORDER = Comparator.comparingInt(Vessel::priority).reversed()
			.thenComparing(vessel -> vessel.id().toString());
	private static volatile List<Vessel> vessels = List.of();

	private SinnerVessels() {}

	@FunctionalInterface
	public interface VesselFinder {
		ItemStack find(Player killer, LivingEntity victim);
	}

	private record Vessel(ResourceLocation id, int priority, VesselFinder finder) {}

	/** Finders return the actual held stack, or ItemStack.EMPTY to pass. */
	public static synchronized void register(ResourceLocation id, int priority, VesselFinder finder) {
		Objects.requireNonNull(id);
		Objects.requireNonNull(finder);
		if (vessels.stream().anyMatch(vessel -> vessel.id().equals(id))) {
			throw new IllegalArgumentException("Duplicate sinner vessel " + id);
		}
		List<Vessel> updated = new ArrayList<>(vessels);
		updated.add(new Vessel(id, priority, finder));
		updated.sort(ORDER);
		vessels = List.copyOf(updated);
	}

	@Nullable
	public static Player responsiblePlayer(DamageSource source) {
		if (source.getDirectEntity() instanceof Projectile projectile) {
			Player owner = playerOrStandUser(projectile.getOwner());
			if (owner != null) {
				return owner;
			}
		}
		return playerOrStandUser(source.getEntity());
	}

	@Nullable
	private static Player playerOrStandUser(@Nullable Entity entity) {
		if (entity instanceof LivingEntity living && StandUtil.getStandUser(living) instanceof Player player) {
			return player;
		}
		return null;
	}

	/**
	 * The vessel that the death listener would credit this kill to, found as it finds it but without crediting: empty
	 * when no vessel would take the soul (no player responsible, not a sinner, no vessel found, or the vessel found is
	 * done or full for the victim's kind).
	 */
	public static Optional<ResourceLocation> harvestingVessel(LivingEntity victim, DamageSource source) {
		if (victim.level().isClientSide() || !victim.getType().is(SinnerQuotas.SINNERS)) {
			return Optional.empty();
		}
		Kind kind = SinnerQuotas.kindOf(victim.getType()).orElse(null);
		Player killer = responsiblePlayer(source);
		if (killer == null || kind == null) {
			return Optional.empty();
		}
		for (Vessel vessel : vessels) {
			ItemStack stack = vessel.finder().find(killer, victim);
			if (!stack.isEmpty()) {
				SinnerSoulLedger.Result result = SinnerSoulLedger.preview(stack, victim);
				return result == SinnerSoulLedger.Result.CREDITED_KIND || result == SinnerSoulLedger.Result.CREDITED_WILDCARD
						? Optional.of(vessel.id()) : Optional.empty();
			}
		}
		return Optional.empty();
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onLivingDeath(LivingDeathEvent event) {
		LivingEntity victim = event.getEntity();
		if (victim.level().isClientSide() || !victim.getType().is(SinnerQuotas.SINNERS)) {
			return;
		}
		Kind kind = SinnerQuotas.kindOf(victim.getType()).orElse(null);
		Player killer = responsiblePlayer(event.getSource());
		if (killer == null || kind == null) {
			return;
		}
		for (Vessel vessel : vessels) {
			ItemStack stack = vessel.finder().find(killer, victim);
			if (!stack.isEmpty()) {
				SinnerSoulLedger.Result result = SinnerSoulLedger.credit(stack, victim);
				NeoForge.EVENT_BUS.post(new SinnerSoulCreditedEvent(killer, victim, stack, kind, result));
				return;
			}
		}
	}
}
