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
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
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

	// ---- lasting nodes: an attack awaited by an evasion or a carried result. First, so that nothing answers a blow that
	// fate takes away (a reflex erase, a counter).

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onJoined(EntityJoinLevelEvent event) {
		FateRuntime runtime = guarded();
		if (runtime != null && !event.getLevel().isClientSide() && !event.loadedFromDisk()) {
			runtime.evasions.joined(event.getEntity(), runtime.now());
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onImpact(ProjectileImpactEvent event) {
		FateRuntime runtime = guarded();
		if (runtime != null && !event.getProjectile().level().isClientSide()
				&& event.getRayTraceResult() instanceof EntityHitResult hit
				&& runtime.evasions.passesThrough(event.getProjectile(), hit.getEntity(), runtime.now())) {
			event.setCanceled(true);
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onIncomingDamage(LivingIncomingDamageEvent event) {
		FateRuntime runtime = guarded();
		if (runtime != null && !FateRuntime.applying && !FateLedger.isFate(event.getSource())
				&& runtime.evasions.evades(event.getEntity(), event.getSource(), runtime.now())) {
			event.setCanceled(true);
		}
	}

	// last: the blow that carries a result takes health as fate says, whatever else changed it
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onDamagePre(LivingDamageEvent.Pre event) {
		FateRuntime runtime = guarded();
		if (runtime != null && !FateRuntime.applying && !FateLedger.isFate(event.getSource())) {
			event.setNewDamage(runtime.carried.landing(event.getEntity(), event.getSource(), event.getNewDamage(), runtime.now()));
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onBlastPush(ExplosionKnockbackEvent event) {
		FateRuntime runtime = guarded();
		if (runtime != null && runtime.evasions.evadesBlast(event.getAffectedEntity(), event.getExplosion(), runtime.now())) {
			event.setKnockbackVelocity(Vec3.ZERO);
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onEffectApplicable(MobEffectEvent.Applicable event) {
		FateRuntime runtime = guarded();
		if (runtime != null && !FateRuntime.applying
				&& runtime.evasions.evadesEffect(event.getEntity(), event.getEffectSource(), runtime.now())) {
			event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
		}
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onEffectGiven(MobEffectEvent.Added event) {
		FateRuntime runtime = guarded();
		if (runtime != null && !FateRuntime.applying) {
			runtime.carried.afflicted(event.getEntity(), event.getEffectSource(), runtime.now());
		}
	}

	// the runtime while a lasting node waits, on the server
	@javax.annotation.Nullable
	private static FateRuntime guarded() {
		return FateRuntime.guarding ? FateRuntime.current() : null;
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
