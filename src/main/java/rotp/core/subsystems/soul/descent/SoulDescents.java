package rotp.core.subsystems.soul.descent;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.api.soul.SoulDescent;
import rotp.core.core.JojoMod;
import rotp.core.network.s2c.SoulDescentPayload;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.soul.SoulEntity;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityInvulnerabilityCheckEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The server's side of SoulDescent: the bodies whose souls are coming down, each held where it began until it lands.
 * Nothing is written to the body or saved: the hold is these listeners, so a body that leaves its level, dies or outlives
 * the server is simply forgotten. Mobs skip their ticks (no AI, motion or gravity); players, whose motion their client
 * drives, are put back where they began; damage, knockback, targeting, and a player's attacks, item use and interactions
 * are refused. Server thread only; clients learn of it through SoulDescentPayload (SoulDescentViews).
 */
@ApiStatus.Internal
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class SoulDescents {
	// mobs this close that hold the body as their target let go of it
	private static final double TARGET_RANGE = 32.0D;
	private static final double HELD_SLACK_SQR = 1.0E-4D;

	private static final Map<LivingEntity, Descent> DESCENTS = new IdentityHashMap<>();

	private static final class Descent {
		final ResourceLocation source;
		final int ticks;
		final Vec3 anchor;
		int elapsed;

		Descent(ResourceLocation source, int ticks, Vec3 anchor) {
			this.source = source;
			this.ticks = ticks;
			this.anchor = anchor;
		}
	}

	private SoulDescents() {}

	public static boolean begin(LivingEntity body, ResourceLocation source, int ticks) {
		if (!(body.level() instanceof ServerLevel level) || body.isRemoved() || !body.isAlive() || DESCENTS.containsKey(body)) {
			return false;
		}
		int length = Mth.clamp(ticks, SoulDescent.MIN_TICKS, SoulDescent.MAX_TICKS);
		Descent descent = new Descent(source, length, body.position());
		DESCENTS.put(body, descent);
		SoulEntity.endLetGoOf(body);
		body.stopRiding();
		// stopped, not released: a drawn bow would shoot
		if (body.isUsingItem()) {
			body.stopUsingItem();
		}
		body.setDeltaMovement(Vec3.ZERO);
		releaseTargets(level, body);
		send(body, descent);
		return true;
	}

	public static boolean isDescending(Entity entity) {
		if (entity == null) {
			return false;
		}
		if (entity.level().isClientSide()) {
			return SoulDescentViews.isDescending(entity);
		}
		return !DESCENTS.isEmpty() && entity instanceof LivingEntity living && DESCENTS.containsKey(living);
	}

	public static int ticksLeft(Entity entity) {
		Descent descent = entity instanceof LivingEntity living && !entity.level().isClientSide() ? DESCENTS.get(living) : null;
		return descent != null ? descent.ticks - descent.elapsed : 0;
	}

	/** Lands the body now: released, and its clients shown it under the flash. */
	public static boolean land(LivingEntity body) {
		if (body.level().isClientSide()) {
			return false;
		}
		Descent descent = DESCENTS.remove(body);
		if (descent == null) {
			return false;
		}
		landed(body, descent);
		return true;
	}

	private static void landed(LivingEntity body, Descent descent) {
		if (!body.isRemoved()) {
			PacketDistributor.sendToPlayersTrackingEntityAndSelf(body,
					SoulDescentPayload.landing(body.getId(), descent.source, descent.ticks));
		}
	}

	private static void send(LivingEntity body, Descent descent) {
		PacketDistributor.sendToPlayersTrackingEntityAndSelf(body,
				new SoulDescentPayload(body.getId(), descent.source, descent.ticks, descent.elapsed));
	}

	@SubscribeEvent
	public static void onServerTick(ServerTickEvent.Post event) {
		if (DESCENTS.isEmpty()) {
			return;
		}
		// a mob letting go of its target can call out to listeners that land or begin descents: each body's own descent
		// is taken from before the loop, and passed over once it is no longer the body's
		List<Map.Entry<LivingEntity, Descent>> held = new ArrayList<>(DESCENTS.size());
		DESCENTS.forEach((body, descent) -> held.add(Map.entry(body, descent)));
		List<Map.Entry<LivingEntity, Descent>> landing = new ArrayList<>();
		for (Map.Entry<LivingEntity, Descent> entry : held) {
			LivingEntity body = entry.getKey();
			Descent descent = entry.getValue();
			if (DESCENTS.get(body) != descent) {
				continue;
			}
			if (body.isRemoved()) {
				DESCENTS.remove(body);
				continue;
			}
			if (!body.isAlive()) {
				landing.add(entry);
				continue;
			}
			hold(body, descent);
			if (++descent.elapsed >= descent.ticks) {
				landing.add(entry);
				continue;
			}
			if (body.level() instanceof ServerLevel level) {
				releaseTargets(level, body);
			}
		}
		for (Map.Entry<LivingEntity, Descent> entry : landing) {
			if (DESCENTS.remove(entry.getKey(), entry.getValue())) {
				landed(entry.getKey(), entry.getValue());
			}
		}
	}

	private static void hold(LivingEntity body, Descent descent) {
		body.setDeltaMovement(Vec3.ZERO);
		body.fallDistance = 0.0F;
		if (body.position().distanceToSqr(descent.anchor) <= HELD_SLACK_SQR) {
			return;
		}
		if (body instanceof ServerPlayer player) {
			player.connection.teleport(descent.anchor.x, descent.anchor.y, descent.anchor.z, player.getYRot(), player.getXRot());
		}
		else {
			body.setPos(descent.anchor);
		}
	}

	private static void releaseTargets(ServerLevel level, LivingEntity body) {
		for (Mob mob : level.getEntitiesOfClass(Mob.class, body.getBoundingBox().inflate(TARGET_RANGE),
				mob -> mob != body && holdsAsTarget(mob, body))) {
			if (mob.getTarget() == body) {
				mob.setTarget(null);
			}
			Brain<?> brain = mob.getBrain();
			if (brain.hasMemoryValue(MemoryModuleType.ATTACK_TARGET)
					&& brain.getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null) == body) {
				brain.eraseMemory(MemoryModuleType.ATTACK_TARGET);
			}
		}
	}

	private static boolean holdsAsTarget(Mob mob, LivingEntity body) {
		if (mob.getTarget() == body) {
			return true;
		}
		Brain<?> brain = mob.getBrain();
		return brain.hasMemoryValue(MemoryModuleType.ATTACK_TARGET)
				&& brain.getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null) == body;
	}

	// a held mob skips its whole tick: no AI, no motion, no gravity
	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onEntityTick(EntityTickEvent.Pre event) {
		Entity entity = event.getEntity();
		if (!entity.level().isClientSide() && !DESCENTS.isEmpty() && !(entity instanceof Player)
				&& entity instanceof LivingEntity living && DESCENTS.containsKey(living)) {
			event.setCanceled(true);
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onInvulnerabilityCheck(EntityInvulnerabilityCheckEvent event) {
		if (!bypasses(event.getSource()) && isDescending(event.getEntity())) {
			event.setInvulnerable(true);
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onIncomingDamage(LivingIncomingDamageEvent event) {
		if (event.getEntity().level().isClientSide() || DESCENTS.isEmpty()) {
			return;
		}
		DamageSource source = event.getSource();
		if (!bypasses(source) && isDescending(event.getEntity()) || isDescending(attacker(source.getEntity()))) {
			event.setCanceled(true);
		}
	}

	private static Entity attacker(Entity entity) {
		return entity instanceof StandEntity stand && stand.getUser() != null ? stand.getUser() : entity;
	}

	private static boolean bypasses(DamageSource source) {
		return source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onKnockBack(LivingKnockBackEvent event) {
		if (isDescending(event.getEntity())) {
			event.setCanceled(true);
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onChangeTarget(LivingChangeTargetEvent event) {
		LivingEntity target = event.getNewAboutToBeSetTarget();
		if (target != null && isDescending(target)) {
			event.setCanceled(true);
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onAttack(AttackEntityEvent event) {
		if (isDescending(event.getEntity()) || isDescending(event.getTarget())) {
			event.setCanceled(true);
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onInteractEntity(PlayerInteractEvent.EntityInteract event) {
		if (isDescending(event.getEntity()) || isDescending(event.getTarget())) {
			event.setCancellationResult(InteractionResult.FAIL);
			event.setCanceled(true);
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onInteractEntityAt(PlayerInteractEvent.EntityInteractSpecific event) {
		if (isDescending(event.getEntity()) || isDescending(event.getTarget())) {
			event.setCancellationResult(InteractionResult.FAIL);
			event.setCanceled(true);
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onUseBlock(PlayerInteractEvent.RightClickBlock event) {
		if (isDescending(event.getEntity())) {
			event.setCancellationResult(InteractionResult.FAIL);
			event.setCanceled(true);
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onUseItem(PlayerInteractEvent.RightClickItem event) {
		if (isDescending(event.getEntity())) {
			event.setCancellationResult(InteractionResult.FAIL);
			event.setCanceled(true);
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onHitBlock(PlayerInteractEvent.LeftClickBlock event) {
		if (isDescending(event.getEntity())) {
			event.setCanceled(true);
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onStartUsing(LivingEntityUseItemEvent.Start event) {
		if (isDescending(event.getEntity())) {
			event.setCanceled(true);
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onBreak(BlockEvent.BreakEvent event) {
		if (isDescending(event.getPlayer())) {
			event.setCanceled(true);
		}
	}

	// a death the body does not survive lands it, so that its clients show the body that dies
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onDeath(LivingDeathEvent event) {
		if (!event.isCanceled() && !event.getEntity().level().isClientSide()) {
			land(event.getEntity());
		}
	}

	// chunk unload, logout (PlayerList.remove takes the player out of its level), change of dimension, removal:
	// forgotten, never left held
	@SubscribeEvent
	public static void onLeaveLevel(EntityLeaveLevelEvent event) {
		if (!event.getLevel().isClientSide() && event.getEntity() instanceof LivingEntity living) {
			Descent descent = DESCENTS.remove(living);
			// a player still connected (to another dimension) is told, as its client holds it until the landing
			if (descent != null && living instanceof ServerPlayer player && !player.hasDisconnected()) {
				PacketDistributor.sendToPlayer(player, SoulDescentPayload.landing(player.getId(), descent.source, descent.ticks));
			}
		}
	}

	@SubscribeEvent
	public static void onStartTracking(PlayerEvent.StartTracking event) {
		if (event.getTarget() instanceof LivingEntity body && event.getEntity() instanceof ServerPlayer player) {
			Descent descent = DESCENTS.get(body);
			if (descent != null) {
				PacketDistributor.sendToPlayer(player,
						new SoulDescentPayload(body.getId(), descent.source, descent.ticks, descent.elapsed));
			}
		}
	}

	@SubscribeEvent
	public static void onServerStopping(ServerStoppingEvent event) {
		DESCENTS.clear();
	}

	/** Bodies descending on the server now, for tests. */
	public static int descending() {
		return DESCENTS.size();
	}
}
