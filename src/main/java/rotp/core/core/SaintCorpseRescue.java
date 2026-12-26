package rotp.core.core;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.BooleanSupplier;

import javax.annotation.Nullable;

import net.minecraft.core.Holder;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.core.api.entity.LivingRevivalBlockers;
import rotp.core.api.entity.LivingRevivalKind;
import rotp.core.api.stand.SaintCorpseHolders;
import rotp.core.api.stand.StandSlots;
import rotp.core.network.s2c.TrResetDeathTimePacket;

/**
 * A Stand user who has the whole Saint's Corpse loses one part of it instead of dying (owner, R775): the part falls, and
 * the blow has not been. {@link EventHandler#onLivingDeath} asks here, after what else would keep the body alive and before
 * the death reaches its Stand and its soul, which no listener of an add-on could do.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class SaintCorpseRescue {
	private record Before(float health, float absorption) {}

	private record Spared(int serverTick, Holder<DamageType> type, @Nullable UUID dealer, Before before) {}

	// Server thread only. What each blow found, kept by the blow: one dealt while another lands has its own.
	private static final Map<DamageContainer, Before> BEFORE_BLOW = new WeakHashMap<>();
	// Server thread only. The death each body was last kept from.
	private static final Map<LivingEntity, Spared> LAST_SPARED = new WeakHashMap<>();

	private SaintCorpseRescue() {}

	/** Check immediately after a synchronous hit whether this body spent a part during it. */
	@org.jetbrains.annotations.ApiStatus.Internal
	public static BooleanSupplier watchRescue(LivingEntity body) {
		Spared before = LAST_SPARED.get(body);
		return () -> LAST_SPARED.get(body) != before;
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void noteHealthBeforeBlow(LivingDamageEvent.Pre event) {
		LivingEntity struck = event.getEntity();
		if (!struck.level().isClientSide() && StandSlots.holdsAnyStand(struck)) {
			BEFORE_BLOW.put(event.getContainer(), new Before(struck.getHealth(), struck.getAbsorptionAmount()));
		}
	}

	/** Cancels the death for one part of the corpse. On false they die. */
	static boolean keepsAlive(LivingDeathEvent event) {
		LivingEntity dead = event.getEntity();
		DamageSource source = event.getSource();
		if (isVoidOrCommand(source) || LivingRevivalBlockers.isBlocked(dead, LivingRevivalKind.LETHAL_DAMAGE_RESCUE)) {
			return false;
		}
		Before before = beforeSameDeath(dead, source);
		if (before == null) {
			if (!SaintCorpseHolders.dropOnePart(dead)) {
				return false;
			}
			before = beforeBlow(dead);
			LAST_SPARED.put(dead, new Spared(dead.getServer().getTickCount(), source.typeHolder(), dealer(source), before));
		}
		event.setCanceled(true);
		dead.setHealth(before.health());
		dead.setAbsorptionAmount(before.absorption());
		// Not JojoModUtil.onLivingResurrect, which takes a player's experience.
		if (dead.deathTime > 0) {
			dead.deathTime = 0;
			PacketDistributor.sendToPlayersTrackingEntityAndSelf(dead, new TrResetDeathTimePacket(dead.getId()));
		}
		return true;
	}

	// Told by their own types: the tag that keeps the totem out of them is on the hits of Gold Experience Requiem as well.
	private static boolean isVoidOrCommand(DamageSource source) {
		return (source.is(DamageTypes.FELL_OUT_OF_WORLD) || source.is(DamageTypes.GENERIC_KILL))
				&& !SaintCorpseHolders.isAttack(source);
	}

	// What has to kill deals its blow and then calls the death itself for whoever is left alive: one death, one part.
	@Nullable
	private static Before beforeSameDeath(LivingEntity dead, DamageSource source) {
		Spared spared = LAST_SPARED.get(dead);
		return spared != null && dead.damageContainers.isEmpty() && spared.serverTick() == dead.getServer().getTickCount()
				&& spared.type().equals(source.typeHolder()) && Objects.equals(spared.dealer(), dealer(source))
						? spared.before() : null;
	}

	private static Before beforeBlow(LivingEntity dead) {
		Before before = dead.damageContainers.isEmpty() ? null : BEFORE_BLOW.get(dead.damageContainers.peek());
		// half where nothing struck them
		return before != null && before.health() > 0.0F ? before
				: new Before(dead.getMaxHealth() / 2.0F, dead.getAbsorptionAmount());
	}

	@Nullable
	private static UUID dealer(DamageSource source) {
		return source.getEntity() == null ? null : source.getEntity().getUUID();
	}
}
