package rotp.core.subsystems.outside;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityInvulnerabilityCheckEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import rotp.core.api.power.OutsideForces;
import rotp.core.api.stand.SaintCorpseHolders;
import rotp.core.core.JojoMod;

/**
 * Kills that are no blow: the kill command's damage, health set to nothing and a death called by hand. In a command its
 * sender counts, else whose code does it: our own mods end lives by these ways too, and go on doing so. The void, hunger, a
 * fall and every weapon with a damage type of its own are not asked here.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class OutsideKills {
	private OutsideKills() {}

	// Before the damage events: no sound, no flash, no wear.
	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onInvulnerabilityCheck(EntityInvulnerabilityCheckEvent event) {
		if (event.getEntity() instanceof ServerPlayer player && keepsOff(player, event.getSource())) {
			event.setInvulnerable(true);
		}
	}

	// A Stand answers the kill command's damage without that check, and what it takes its user takes.
	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onIncomingDamage(LivingIncomingDamageEvent event) {
		if (!(event.getEntity() instanceof ServerPlayer)) {
			ServerPlayer user = OutsideForces.playerBehind(event.getEntity());
			if (user != null && keepsOff(user, event.getSource())) {
				event.setCanceled(true);
			}
		}
	}

	private static boolean keepsOff(ServerPlayer player, DamageSource source) {
		if (OutsideCommands.strikesFromOutside(player)) {
			return keep(player);
		}
		return source.is(DamageTypes.GENERIC_KILL) && !SaintCorpseHolders.isAttack(source) && !OutsideCommands.isOwn(player)
				&& isForeignAct(player);
	}

	/** @param health what a body's health is about to be set to. Within a blow it is the blow's own. */
	public static boolean keepsHealth(LivingEntity body, float health) {
		return health <= 0.0F && body instanceof ServerPlayer player && isByHand(player) && player.getHealth() > 0.0F
				&& (OutsideCommands.strikesFromOutside(player) ? keep(player) : !OutsideCommands.isOwn(player) && isForeignAct(player));
	}

	// Before every rescue: this is no death to be saved from.
	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onDeath(LivingDeathEvent event) {
		if (event.getEntity() instanceof ServerPlayer player && isByHand(player) && player.getHealth() > 0.0F
				&& (OutsideCommands.strikesFromOutside(player) ? keep(player)
						: !OutsideCommands.isOwn(player) && isForeignAct(player))) {
			event.setCanceled(true);
		}
	}

	/** A harmful effect that a command of another mod gives without having named its target. */
	public static boolean keepsEffect(LivingEntity body, MobEffectInstance effect) {
		return body instanceof ServerPlayer player && effect.getEffect().value().getCategory() == MobEffectCategory.HARMFUL
				&& OutsideCommands.strikesFromOutside(player) && keep(player);
	}

	private static boolean isByHand(ServerPlayer player) {
		return player.damageContainers.isEmpty();
	}

	// The shelter is asked before the stack is walked.
	private static boolean isForeignAct(ServerPlayer player) {
		return OutsideForces.shelterOf(player) != null && ForeignCode.calls() && keep(player);
	}

	/** @return whether they are sheltered at all; it is shown then */
	private static boolean keep(ServerPlayer player) {
		if (OutsideForces.shelterOf(player) == null) {
			return false;
		}
		OutsideForces.kept(player);
		return true;
	}
}
