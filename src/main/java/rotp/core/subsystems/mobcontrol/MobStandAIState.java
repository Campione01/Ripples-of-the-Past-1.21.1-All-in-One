package rotp.core.subsystems.mobcontrol;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.api.creature.MobStandAI;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

/** A mob's settings for its Stand AI (MobStandAI), by setter key. Not saved. */
@ApiStatus.Internal
public final class MobStandAIState {
	final Map<ResourceLocation, MobStandAI.Use> uses = new LinkedHashMap<>();
	final Map<ResourceLocation, MobStandAI.Combat> combats = new LinkedHashMap<>();
	final Map<ResourceLocation, TargetSupplier> targets = new LinkedHashMap<>();

	public record TargetSupplier(Function<Mob, LivingEntity> select, boolean useNativeFallback) {}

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

	public Map<ResourceLocation, TargetSupplier> targets() {
		return targets;
	}

	public void clear(ResourceLocation owner) {
		uses.remove(owner);
		combats.remove(owner);
		targets.remove(owner);
	}
}
