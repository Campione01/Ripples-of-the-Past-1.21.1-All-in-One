package rotp.core.subsystems.mobcontrol;

import java.util.List;
import java.util.Optional;

import javax.annotation.Nullable;

import rotp.core.api.creature.ControlBand;
import rotp.core.api.creature.ControlSlot;
import rotp.core.api.creature.CreatureTraits;
import rotp.core.api.creature.LookDirective;
import rotp.core.api.creature.MoveDirective;
import rotp.core.api.creature.TargetDirective;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.behavior.BlockPosTracker;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.behavior.PositionTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.phys.Vec3;

/**
 * Directives for mobs a brain drives (axolotl, goat, frog, camel, sniffer, hoglin...), whose brain ignores goals: after
 * the mob's tick the directive in charge is written into the memories the brain acts on (WALK_TARGET, LOOK_TARGET,
 * ATTACK_TARGET), so the brain's next tick follows it; a stroll or a look the brain picked in between is overwritten
 * before anything acts on it. While an ORDER-band move lives, panic, long jumps and rams are held back. A memory is
 * cleared on release only if it still holds what was written.
 */
final class BrainDirectiveAdapter {
	static final int HELD_COOLDOWN_TICKS = 40;
	private static final List<MemoryModuleType<?>> PANIC_MEMORIES = List.of(MemoryModuleType.IS_PANICKING,
			MemoryModuleType.HURT_BY, MemoryModuleType.HURT_BY_ENTITY, MemoryModuleType.AVOID_TARGET);

	private BrainDirectiveAdapter() {}

	/** What the adapter last wrote, to clear only its own. */
	static final class Writes {
		@Nullable WalkTarget walk;
		@Nullable PositionTracker look;
		@Nullable LivingEntity attack;

		boolean any() {
			return walk != null || look != null || attack != null;
		}
	}

	static void afterTick(Mob mob, MobControlState state) {
		Writes writes = state.brainWrites;
		if (!writes.any() && !state.hasLiveRequests()) {
			return;
		}
		if (!CreatureTraits.hasAll(state.traits(), CreatureTraits.BRAIN)) {
			return;
		}
		Brain<?> brain = mob.getBrain();
		writeMove(mob, brain, state.winner(ControlSlot.MOVE), writes);
		writeLook(brain, state.winner(ControlSlot.LOOK), writes);
		writeAttack(brain, state.winner(ControlSlot.TARGET), writes);
	}

	private static void writeMove(Mob mob, Brain<?> brain, @Nullable MobControlState.Request request, Writes writes) {
		if (!brain.checkMemory(MemoryModuleType.WALK_TARGET, MemoryStatus.REGISTERED)) {
			return;
		}
		MoveDirective move = request != null ? (MoveDirective) request.directive() : null;
		Vec3 anchor = move != null ? move.anchor() : null;
		if (anchor == null) {
			if (writes.walk != null) {
				eraseIfHeld(brain, MemoryModuleType.WALK_TARGET, writes.walk);
				writes.walk = null;
			}
			return;
		}
		if (request.band() == ControlBand.ORDER || request.band() == ControlBand.LEASE) {
			for (MemoryModuleType<?> memory : PANIC_MEMORIES) {
				if (brain.checkMemory(memory, MemoryStatus.VALUE_PRESENT)) {
					brain.eraseMemory(memory);
				}
			}
			holdCooldown(brain, MemoryModuleType.LONG_JUMP_COOLDOWN_TICKS);
			holdCooldown(brain, MemoryModuleType.RAM_COOLDOWN_TICKS);
		}
		int closeEnough = Math.max(0, (int) Math.floor(move.near()));
		Optional<WalkTarget> current = brain.getMemory(MemoryModuleType.WALK_TARGET);
		if (current.isPresent() && current.get() == writes.walk
				&& current.get().getCloseEnoughDist() == closeEnough
				&& current.get().getTarget().currentPosition().distanceToSqr(anchor) <= 1.0D) {
			return;
		}
		Entity followed = move.entity();
		WalkTarget walk = followed != null
				? new WalkTarget(new EntityTracker(followed, false), (float) move.speed(), closeEnough)
				: new WalkTarget(anchor, (float) move.speed(), closeEnough);
		brain.setMemory(MemoryModuleType.WALK_TARGET, walk);
		writes.walk = walk;
	}

	private static void writeLook(Brain<?> brain, @Nullable MobControlState.Request request, Writes writes) {
		if (!brain.checkMemory(MemoryModuleType.LOOK_TARGET, MemoryStatus.REGISTERED)) {
			return;
		}
		LookDirective look = request != null ? (LookDirective) request.directive() : null;
		if (look == null || look.point() == null) {
			if (writes.look != null) {
				eraseIfHeld(brain, MemoryModuleType.LOOK_TARGET, writes.look);
				writes.look = null;
			}
			return;
		}
		Optional<PositionTracker> current = brain.getMemory(MemoryModuleType.LOOK_TARGET);
		if (current.isPresent() && current.get() == writes.look) {
			return;
		}
		Entity entity = look.entity();
		PositionTracker tracker = entity != null ? new EntityTracker(entity, true)
				: new BlockPosTracker(BlockPos.containing(look.point()));
		brain.setMemory(MemoryModuleType.LOOK_TARGET, tracker);
		writes.look = tracker;
	}

	private static void writeAttack(Brain<?> brain, @Nullable MobControlState.Request request, Writes writes) {
		if (!brain.checkMemory(MemoryModuleType.ATTACK_TARGET, MemoryStatus.REGISTERED)) {
			return;
		}
		LivingEntity target = request != null ? ((TargetDirective) request.directive()).target() : null;
		if (target == null) {
			if (writes.attack != null) {
				eraseIfHeld(brain, MemoryModuleType.ATTACK_TARGET, writes.attack);
				writes.attack = null;
			}
			return;
		}
		Optional<LivingEntity> current = brain.getMemory(MemoryModuleType.ATTACK_TARGET);
		if (current.isPresent() && current.get() == target) {
			writes.attack = target;
			return;
		}
		brain.setMemory(MemoryModuleType.ATTACK_TARGET, target);
		writes.attack = target;
	}

	/** The Defensive and Aggressive stances' target, for a brain mob. */
	static void holdAttackTarget(Mob mob, MobControlState state, @Nullable LivingEntity target) {
		Brain<?> brain = mob.getBrain();
		if (!CreatureTraits.hasAll(state.traits(), CreatureTraits.BRAIN)
				|| !brain.checkMemory(MemoryModuleType.ATTACK_TARGET, MemoryStatus.REGISTERED)) {
			return;
		}
		if (target != null) {
			if (!brain.isMemoryValue(MemoryModuleType.ATTACK_TARGET, target)) {
				brain.setMemory(MemoryModuleType.ATTACK_TARGET, target);
			}
		}
	}

	static void releaseAttackTarget(Mob mob, @Nullable LivingEntity target) {
		Brain<?> brain = mob.getBrain();
		if (target != null && brain.checkMemory(MemoryModuleType.ATTACK_TARGET, MemoryStatus.REGISTERED)) {
			eraseIfHeld(brain, MemoryModuleType.ATTACK_TARGET, target);
		}
	}

	private static void holdCooldown(Brain<?> brain, MemoryModuleType<Integer> cooldown) {
		if (brain.checkMemory(cooldown, MemoryStatus.REGISTERED)) {
			Optional<Integer> left = brain.getMemory(cooldown);
			if (left.isEmpty() || left.get() < HELD_COOLDOWN_TICKS) {
				brain.setMemory(cooldown, HELD_COOLDOWN_TICKS);
			}
		}
	}

	private static <U> void eraseIfHeld(Brain<?> brain, MemoryModuleType<U> memory, Object written) {
		Optional<U> current = brain.getMemory(memory);
		if (current.isPresent() && current.get() == written) {
			brain.eraseMemory(memory);
		}
	}
}
