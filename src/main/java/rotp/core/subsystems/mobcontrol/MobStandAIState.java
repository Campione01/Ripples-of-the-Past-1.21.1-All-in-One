package rotp.core.subsystems.mobcontrol;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.api.creature.MobStandAI;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

/** A mob's settings for its Stand AI (MobStandAI), by owner key, and the move or tactic that holds its turn. Not saved. */
@ApiStatus.Internal
public final class MobStandAIState {
	final Map<ResourceLocation, MobStandAI.Use> uses = new LinkedHashMap<>();
	final Map<ResourceLocation, MobStandAI.Combat> combats = new LinkedHashMap<>();
	final Map<ResourceLocation, Function<Mob, LivingEntity>> targets = new LinkedHashMap<>();
	final Map<ResourceLocation, MobStandAI.CombatMove> moves = new LinkedHashMap<>();
	// what claimed the turn last, asked whether it still runs
	@Nullable private Predicate<Mob> busy;

	@Nullable
	public static MobStandAIState existing(Mob mob) {
		MobControlState state = MobControlState.existing(mob);
		return state != null ? state.standAI : null;
	}

	public static MobStandAIState get(Mob mob) {
		return MobControlState.get(mob).standAI;
	}

	public Map<ResourceLocation, MobStandAI.Use> uses() {
		return uses;
	}

	public Map<ResourceLocation, MobStandAI.Combat> combats() {
		return combats;
	}

	public Map<ResourceLocation, Function<Mob, LivingEntity>> targets() {
		return targets;
	}

	public Map<ResourceLocation, MobStandAI.CombatMove> moves() {
		return moves;
	}

	public void claimedBy(@Nullable Predicate<Mob> busy) {
		this.busy = busy;
	}

	/** Whether what took the turn still runs; forgets it once it does not. */
	public boolean busy(Mob mob) {
		if (busy != null && !busy.test(mob)) {
			busy = null;
		}
		return busy != null;
	}

	public void clear(ResourceLocation owner) {
		uses.remove(owner);
		combats.remove(owner);
		targets.remove(owner);
		moves.remove(owner);
	}
}
