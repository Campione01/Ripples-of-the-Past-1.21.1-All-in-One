package rotp.core.subsystems.creature;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.api.creature.Bond;
import rotp.core.api.creature.CommanderProfile;
import rotp.core.api.creature.CreatureBackpacks;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.CreatureDisguise;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.CreaturePanels;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.creature.OrderEndReason;
import rotp.core.api.creature.OwnerCombatMemory;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.core.JojoMod;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.mobcontrol.MobControlState;
import rotp.core.subsystems.mobcontrol.MobControlTicks;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.AnimalTameEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * The server's hooks of the creature layer: the orders', directives' and followers' tick, friendly fire, combat memory,
 * the follower panel's click and the backpack's drop.
 */
@ApiStatus.Internal
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class CreatureEvents {
	private static final int PRUNE_INTERVAL = 1200;

	private CreatureEvents() {}

	@SubscribeEvent
	public static void onMobTicked(EntityTickEvent.Post event) {
		if (!(event.getEntity() instanceof Mob mob) || !(mob.level() instanceof ServerLevel level) || mob.isRemoved()) {
			return;
		}
		OrderEngine.tick(mob);
		CreatureHiding.tick(mob);
		FollowerRoutines.tick(mob);
		MobControlState state = MobControlState.existing(mob);
		if (state == null && (mob.tickCount + mob.getId()) % CreatureMarks.REFRESH_INTERVAL != 0) {
			return;
		}
		if (state == null) {
			state = MobControlState.get(mob);
		}
		MobControlTicks.afterTick(mob, state);
		CreatureMarks.afterTick(mob, state);
		if (state.squadOwner != null && !CreatureBonds.isBondedTo(mob, state.squadOwner)) {
			CreatureSquadOrders.removeUnavailable(mob, level);
		}
	}

	// its owner's click opens a follower's panel (CreaturePanels: sneak + empty hand, or an add-on's opener)
	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void openFollowerPanel(PlayerInteractEvent.EntityInteract event) {
		if (event.getHand() != InteractionHand.MAIN_HAND || !(event.getEntity() instanceof ServerPlayer player)
				|| !(event.getTarget() instanceof Mob creature)
				|| !rotp.core.api.creature.LifeformCopies.isCopy(creature)
					&& !CreaturePanels.opensOnClick(creature, player.isShiftKeyDown(), player.getMainHandItem().isEmpty())) {
			return;
		}
		if (CreaturePanels.open(player, creature)) {
			event.setCanceled(true);
			event.setCancellationResult(InteractionResult.SUCCESS);
		}
	}

	// what a follower carries falls where it dies (a death another handler cancels never comes here)
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void dropBackpack(LivingDeathEvent event) {
		if (event.getEntity() instanceof Mob mob && !mob.level().isClientSide() && !rotp.core.api.creature.LifeformCopies.isCopy(mob)) {
			CreatureBackpacks.dropAll(mob);
		}
	}

	@SubscribeEvent
	public static void onMobJoin(EntityJoinLevelEvent event) {
		if (event.getEntity() instanceof Mob mob && event.getLevel() instanceof ServerLevel) {
			MobControlTicks.onJoin(mob);
		}
	}

	@SubscribeEvent
	public static void onMobLeave(EntityLeaveLevelEvent event) {
		if (event.getEntity() instanceof Mob mob && event.getLevel() instanceof ServerLevel level) {
			CreatureSquadOrders.removeUnavailable(mob, level);
		}
	}

	/**
	 * The last guard of friend and foe: a bonded creature about to take its owner or a friend as its target keeps the
	 * target it had (when that one is no friend), or takes none, and its target goals stop (as 1.16's loseTarget did).
	 */
	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onChangeTarget(LivingChangeTargetEvent event) {
		if (!(event.getEntity() instanceof Mob mob) || mob.level().isClientSide()) {
			return;
		}
		LivingEntity next = event.getNewAboutToBeSetTarget();
		if (next == null) {
			return;
		}
		Bond bond = CreatureBonds.bondOf(mob);
		if (bond == null || !CreatureBonds.relationUnder(bond, mob, next).isFriendly()) {
			return;
		}
		LivingEntity current = mob.getTarget();
		boolean keepCurrent = current != null && current != next && current.isAlive()
				&& !CreatureBonds.relationUnder(bond, mob, current).isFriendly();
		if (keepCurrent || event.getTargetType() == LivingChangeTargetEvent.LivingTargetType.BEHAVIOR_TARGET) {
			event.setCanceled(true);
			return;
		}
		event.setNewAboutToBeSetTarget(null);
		for (WrappedGoal goal : mob.targetSelector.getAvailableGoals()) {
			if (goal.isRunning() && !MobControlState.isCoreGoal(goal.getGoal())) {
				goal.stop();
			}
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void guardFriends(LivingIncomingDamageEvent event) {
		LivingEntity target = event.getEntity();
		if (target.level().isClientSide()) {
			return;
		}
		if (CreatureDisguise.isDisguised(target) && !event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			event.setCanceled(true);
			return;
		}
		LivingEntity origin = CreatureBonds.attackOrigin(event.getSource());
		if (origin != null && origin != target && CreatureBonds.isFriendlyFire(origin, target)) {
			event.setCanceled(true);
			return;
		}
		// a Stand-only mob's Stand hurts none it may not strike (MobStandAI#mayStandStrike), whatever its blow (UF4-CG-D07)
		StandEntity stand = standBehind(event.getSource());
		if (stand != null && stand.isAimedByMobAI() && stand.getUser() instanceof Mob mob && mob != target
				&& !MobStandAI.mayStandStrike(mob, target)) {
			event.setCanceled(true);
		}
	}

	// the Stand that dealt a hit itself or shot what dealt it
	@Nullable
	private static StandEntity standBehind(DamageSource source) {
		if (source.getDirectEntity() instanceof StandEntity stand) {
			return stand;
		}
		Entity entity = source.getEntity() != null ? source.getEntity() : source.getDirectEntity();
		for (int depth = 0; depth < 4 && entity instanceof Projectile projectile; depth++) {
			Entity owner = projectile.getOwner();
			if (owner == null || owner == entity) {
				break;
			}
			entity = owner;
		}
		return entity instanceof StandEntity stand ? stand : null;
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void rememberFights(LivingIncomingDamageEvent event) {
		LivingEntity victim = event.getEntity();
		if (!(victim.level() instanceof ServerLevel level)) {
			return;
		}
		LivingEntity origin = CreatureBonds.attackOrigin(event.getSource());
		if (origin == null || origin == victim) {
			return;
		}
		long now = level.getGameTime();
		if (canOwn(victim)) {
			OwnerCombatMemory.recordAttack(victim.getUUID(), origin.getUUID(), victim.getUUID(), now);
		}
		Bond bond = CreatureBonds.bondOf(victim);
		if (bond != null) {
			OwnerCombatMemory.recordAttack(bond.owner(), origin.getUUID(), victim.getUUID(), now);
		}
		if (canOwn(origin)) {
			OwnerCombatMemory.markFight(origin.getUUID(), victim.getUUID(), now);
		}
	}

	// once the damage pipeline settled a blow (hurt cooldown, blocking, armor, effects, every handler): one that took
	// health or absorption, the only kind that lets a creature fight back a protected one (CreatureBonds#isProtectedCreature);
	// first, so an add-on's answer to the same blow already sees it
	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void rememberLandedHits(LivingDamageEvent.Post event) {
		LivingEntity victim = event.getEntity();
		if (!(victim.level() instanceof ServerLevel level) || event.getNewDamage() <= 0.0F
				&& event.getReduction(DamageContainer.Reduction.ABSORPTION) <= 0.0F) {
			return;
		}
		LivingEntity origin = CreatureBonds.attackOrigin(event.getSource());
		if (origin == null || origin == victim) {
			return;
		}
		long now = level.getGameTime();
		if (canOwn(victim)) {
			OwnerCombatMemory.recordLandedAttack(victim.getUUID(), origin.getUUID(), victim.getUUID(), now);
		}
		Bond bond = CreatureBonds.bondOf(victim);
		if (bond != null) {
			OwnerCombatMemory.recordLandedAttack(bond.owner(), origin.getUUID(), victim.getUUID(), now);
		}
	}

	/**
	 * A Stand nullification ends, on the creatures in its range, the orders their issuer's Stand keeps up (a profile that
	 * pays with the Stand), the caster's own excepted (owner Q7, decision 2).
	 */
	@SubscribeEvent
	public static void onStandNullified(StandNullificationEvent.Others event) {
		for (Mob mob : event.getLevel().getEntitiesOfClass(Mob.class, event.getRegion(),
				mob -> !event.isContact() || event.getContactBodies().contains(mob))) {
			if (event.sparesHelp() && !(mob instanceof Enemy)) continue;
			CreatureOrderState orders = CreatureOrderState.existing(mob);
			if (orders != null && !orders.isEmpty()) {
				orders.stopAll(OrderEndReason.NULLIFIED,
						order -> !event.isCaster(order.issuer()) && keptUpByStand(order));
			}
		}
	}

	private static boolean keptUpByStand(ActiveOrder order) {
		CommanderProfile profile = CreatureOrders.profile(order.profile());
		return profile != null && profile.stamina() == CommanderProfile.StaminaPayer.STAND;
	}

	// his client keeps a copy of his birth orders: every profile's, none included, so another world's do not linger
	@SubscribeEvent
	public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			CreatureOwnerNames.remember(player);
			for (CommanderProfile profile : CreatureOrders.profiles()) {
				OrderEngine.sendBirthPreset(player, profile.id());
			}
		}
	}

	@SubscribeEvent
	public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			CreatureSquadOrders.clear(player, player.serverLevel().getServer().getLevel(event.getFrom()), true);
		}
	}

	@SubscribeEvent
	public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			CreatureSquadOrders.clear(player, player.serverLevel(), false);
		}
	}

	@SubscribeEvent
	public static void onTame(AnimalTameEvent event) {
		CreatureBonds.invalidate(event.getAnimal());
	}

	@SubscribeEvent
	public static void onServerTick(ServerTickEvent.Post event) {
		if (event.getServer().getTickCount() % PRUNE_INTERVAL == 0) {
			OwnerCombatMemory.prune(event.getServer().overworld().getGameTime());
		}
	}

	@SubscribeEvent
	public static void onServerStopped(ServerStoppedEvent event) {
		OwnerCombatMemory.clear();
	}

	// players, and mobs with a Stand, may own creatures
	private static boolean canOwn(LivingEntity entity) {
		return entity instanceof Player || entity instanceof Mob mob && MobControlTicks.hasStand(mob);
	}
}
