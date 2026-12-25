package rotp.core.core;

import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.world.damagesource.DamageSource;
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

	// Server thread only. What each blow found, kept by the blow: one dealt while another lands has its own.
	private static final Map<DamageContainer, Before> BEFORE_BLOW = new WeakHashMap<>();

	private SaintCorpseRescue() {}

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
		// The void and the command, told by their own types: the tag that keeps the totem out of them is on the hits of
		// Gold Experience Requiem as well.
		if (source.is(DamageTypes.FELL_OUT_OF_WORLD) || source.is(DamageTypes.GENERIC_KILL)
				|| LivingRevivalBlockers.isBlocked(dead, LivingRevivalKind.LETHAL_DAMAGE_RESCUE)
				|| !SaintCorpseHolders.dropOnePart(dead)) {
			return false;
		}
		event.setCanceled(true);
		Before before = dead.damageContainers.isEmpty() ? null : BEFORE_BLOW.get(dead.damageContainers.peek());
		if (before != null && before.health() > 0.0F) {
			dead.setHealth(before.health());
			dead.setAbsorptionAmount(before.absorption());
		}
		else {
			// killed without a blow
			dead.setHealth(dead.getMaxHealth() / 2.0F);
		}
		// Not JojoModUtil.onLivingResurrect, which takes a player's experience.
		if (dead.deathTime > 0) {
			dead.deathTime = 0;
			PacketDistributor.sendToPlayersTrackingEntityAndSelf(dead, new TrResetDeathTimePacket(dead.getId()));
		}
		return true;
	}
}
