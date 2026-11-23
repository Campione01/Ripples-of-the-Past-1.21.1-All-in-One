package rotp.core.subsystems.fate;

import rotp.core.api.fate.FateLedger;
import rotp.core.api.history.event.HistorySessionClosedEvent;
import rotp.core.api.history.event.WorldRewindEvent;
import rotp.core.core.JojoMod;

import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.level.ExplosionKnockbackEvent;
import net.neoforged.neoforge.event.entity.living.LivingConversionEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.living.LivingEquipmentChangeEvent;
import net.neoforged.neoforge.event.entity.living.LivingHealEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.StatAwardEvent;
import net.neoforged.neoforge.event.VanillaGameEvent;
import net.neoforged.neoforge.event.entity.player.AnvilRepairEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEnchantItemEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

/**
 * What the fate ledgers hear from the game. Every handler of a game event reads one static flag first and returns
 * while no ledger records and none comes due. The tick's end is driven by the world-history service's handler, so
 * that nodes come due before that tick's rewinds.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class FateEvents {
	private FateEvents() {}

	@SubscribeEvent
	public static void onServerAboutToStart(ServerAboutToStartEvent event) {
		FateRuntime.serverStarting(event.getServer());
	}

	@SubscribeEvent
	public static void onServerStopping(ServerStoppingEvent event) {
		FateRuntime runtime = FateRuntime.current();
		if (runtime != null && runtime.server == event.getServer()) {
			runtime.serverStopping();
		}
	}

	@SubscribeEvent
	public static void onServerStopped(ServerStoppedEvent event) {
		FateRuntime.serverStopped(event.getServer());
	}

	@SubscribeEvent
	public static void onWorldRewound(WorldRewindEvent.Post event) {
		FateRuntime runtime = FateRuntime.current();
		if (runtime != null && !runtime.recordings.isEmpty()) {
			runtime.landed(event.getSession());
		}
	}

	@SubscribeEvent
	public static void onSessionClosed(HistorySessionClosedEvent event) {
		FateRuntime runtime = FateRuntime.current();
		if (runtime != null && !runtime.recordings.isEmpty()) {
			runtime.sessionClosed(event.getSession());
		}
	}

	// ---- lasting nodes: an attack awaited by a dodge or a carried result. A dodge is decided at the hit's start, before
	// any listener hears of it (LivingEntityMixin); the rest at the priorities named here, so that the order with the
	// listeners of other mods is fixed by priority and never by the order in which they were registered.

	// last, and only a join nobody cancelled: a shot that is never added binds no dodge (the tick's end checks it is there)
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onJoined(EntityJoinLevelEvent event) {
		FateRuntime runtime = FateRuntime.guardedFor(event.getEntity());
		if (runtime != null && !event.loadedFromDisk()) {
			runtime.evasions.joined(event.getEntity(), runtime.now());
		}
	}

	@SubscribeEvent
	public static void onLeft(EntityLeaveLevelEvent event) {
		FateRuntime runtime = FateRuntime.guardedFor(event.getEntity());
		if (runtime != null) {
			runtime.evasions.left(event.getEntity());
		}
		// a cloud is forgotten when it goes, here alone, whether or not a fate still awaits (R3-10)
		if (!event.getLevel().isClientSide()) {
			AttackInstances.left(event.getEntity());
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onImpact(ProjectileImpactEvent event) {
		FateRuntime runtime = FateRuntime.guardedFor(event.getProjectile());
		if (runtime != null && event.getRayTraceResult() instanceof EntityHitResult hit
				&& runtime.evasions.passesThrough(event.getProjectile(), hit.getEntity(), runtime.now())) {
			event.setCanceled(true);
		}
	}

	// LOW: after the counters that zero a blow (C-Moon's at HIGH) and after the core's own Resolve reduction (LOW too, and
	// registered before this class, as in the room whose health it replays), before the LOWEST listeners that act on the
	// outcome (Bites the Dust's hold), which see the fated amount. An add-on's LOW listener (Diver Down, The Fool) is
	// registered after the core and runs after it: what it lessens is respected, and the carry is delivered only if the
	// outcome at Post is the fated one (R3-06).
	@SubscribeEvent(priority = EventPriority.LOW)
	public static void onDamagePre(LivingDamageEvent.Pre event) {
		FateRuntime runtime = FateRuntime.guardedFor(event.getEntity());
		if (runtime != null && !FateRuntime.applying && !FateLedger.isFate(event.getSource())) {
			runtime.carried.propose(event.getEntity(), event.getContainer(), runtime.now());
		}
	}

	// HIGHEST: the blow's outcome is known before anything reads it
	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onDamagePost(LivingDamageEvent.Post event) {
		FateRuntime runtime = FateRuntime.guardedFor(event.getEntity());
		if (runtime != null) {
			runtime.carried.confirm(event.getEntity(), event.getNewDamage(), false);
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onBlastPush(ExplosionKnockbackEvent event) {
		FateRuntime runtime = FateRuntime.guardedFor(event.getAffectedEntity());
		if (runtime != null && !runtime.carried.delivering()
				&& runtime.evasions.evadesBlast(event.getAffectedEntity(), event.getExplosion(), runtime.now())) {
			event.setKnockbackVelocity(Vec3.ZERO);
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onEffectApplicable(MobEffectEvent.Applicable event) {
		FateRuntime runtime = FateRuntime.guardedFor(event.getEntity());
		if (runtime != null && !FateRuntime.applying && !runtime.carried.delivering()
				&& runtime.evasions.evadesEffect(event.getEntity(), event.getEffectInstance(), event.getEffectSource(), runtime.now())) {
			event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
		}
	}

	// Added is only posted for an effect that is applied; LOWEST, so it is what every listener let through
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onEffectGiven(MobEffectEvent.Added event) {
		FateRuntime runtime = FateRuntime.guardedFor(event.getEntity());
		if (runtime != null && !FateRuntime.applying && !runtime.carried.delivering()) {
			runtime.carried.afflicted(event.getEntity(), event.getEffectInstance(), event.getOldEffectInstance(),
					event.getEffectSource(), runtime.now());
		}
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onDamaged(LivingDamageEvent.Post event) {
		if (FateRuntime.recording) {
			FateRecorder.damaged(event);
		}
	}

	// last, and only a death that stands: a death somebody cancelled (Bites the Dust holds its own) did not happen
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onDeath(LivingDeathEvent event) {
		if (FateRuntime.recording || FateRuntime.running) {
			FateRecorder.died(event);
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onDrops(LivingDropsEvent event) {
		if (FateRuntime.recording || FateRuntime.running) {
			FateRecorder.dropped(event);
		}
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onHealed(LivingHealEvent event) {
		if (FateRuntime.recording) {
			FateRecorder.healed(event);
		}
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onEffectAdded(MobEffectEvent.Added event) {
		if (FateRuntime.recording) {
			FateRecorder.effectAdded(event);
		}
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onEffectRemoved(MobEffectEvent.Remove event) {
		if (FateRuntime.recording) {
			FateRecorder.effectRemoved(event);
		}
	}

	@SubscribeEvent
	public static void onConverted(LivingConversionEvent.Post event) {
		if (FateRuntime.recording) {
			FateRecorder.converted(event);
		}
	}

	@SubscribeEvent
	public static void onEquipmentChanged(LivingEquipmentChangeEvent event) {
		if (FateRuntime.recording) {
			FateRecorder.equipmentChanged(event);
		}
	}

	@SubscribeEvent
	public static void onFinishedUsing(LivingEntityUseItemEvent.Finish event) {
		if (FateRuntime.recording) {
			FateRecorder.finishedUsing(event);
		}
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onTossed(ItemTossEvent event) {
		if (FateRuntime.recording) {
			FateRecorder.tossed(event);
		}
	}

	// last, and only a use nobody cancelled: the place as it stands before the use
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onUsedBlock(PlayerInteractEvent.RightClickBlock event) {
		if (FateRuntime.recording) {
			FateRecorder.usedBlock(event);
		}
	}

	@SubscribeEvent(receiveCanceled = true)
	public static void onBlockGameEvent(VanillaGameEvent event) {
		if (FateRuntime.recording && (event.getVanillaEvent().equals(GameEvent.EAT)
				|| event.getVanillaEvent().equals(GameEvent.BLOCK_CHANGE))) {
			FateRecorder.blockGameEvent(event);
		}
	}

	@SubscribeEvent
	public static void onMenuOpened(PlayerContainerEvent.Open event) {
		if (FateRuntime.recording) {
			FateRecorder.menuOpened(event);
		}
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onAnvilTaken(AnvilRepairEvent event) {
		if (FateRuntime.recording) {
			FateRecorder.anvilTaken(event);
		}
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onEnchanted(PlayerEnchantItemEvent event) {
		if (FateRuntime.recording) {
			FateRecorder.enchanted(event);
		}
	}

	// the enchant has happened whether or not somebody keeps the stat from being counted
	@SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
	public static void onStatAwarded(StatAwardEvent event) {
		if (FateRuntime.recording) {
			FateRecorder.statAwarded(event);
		}
	}
}
