package rotp.core.subsystems.creature;

import java.util.List;
import java.util.Map;

import org.jetbrains.annotations.ApiStatus;

import com.google.common.collect.MapMaker;

import rotp.core.api.creature.CreatureTurnedEvent;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.EventHandler;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.effect.StandEffectInstance;
import rotp.core.powersystem.standpower.effect.StandEffectsTarget;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.uniqueness.CreatureStands;
import rotp.core.subsystems.uniqueness.StandUniqueness;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingConversionEvent;

/**
 * A creature that turns into another kind keeps its Stand: it is handed over, never copied. All ways come together here,
 * the game's own {@link Mob#convertTo} right before it takes the old body out, and the event for whoever makes the new
 * body by hand. Server thread.
 */
@ApiStatus.Internal
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class CreatureTurning {
	/** By the old body, what it turned into last. By identity, as weak keys are: an id is given again. */
	private static final Map<LivingEntity, LivingEntity> TOLD = new MapMaker().weakKeys().weakValues().makeMap();

	private CreatureTurning() {}

	/** The game has made another creature of this one and is about to take the old body out of the level. */
	public static void convertedTo(Mob from, Mob into) {
		if (!(from.level() instanceof ServerLevel)) {
			return;
		}
		if (into.isAddedToLevel()) {
			turn(from, into);
		}
		else {
			// its level refused the new body, and nothing goes on; the event that may follow does not know that
			TOLD.put(from, into);
		}
	}

	// first: whoever hears of it finds the Stand with the new body
	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onConverted(LivingConversionEvent.Post event) {
		if (event.getEntity().level() instanceof ServerLevel) {
			turn(event.getEntity(), event.getOutcome());
		}
	}

	private static void turn(LivingEntity from, LivingEntity into) {
		if (from == into || TOLD.put(from, into) == into) {
			return;
		}
		if (!(from instanceof Player) && !(into instanceof Player)) {
			handStandOver(from, into);
			// a copy: each of them takes itself off the list
			for (StandEffectInstance effect : List.copyOf(StandEffectsTarget.getEffectsReadOnly(from).toList())) {
				effect.onTargetTurned(into);
			}
		}
		NeoForge.EVENT_BUS.post(new CreatureTurnedEvent(from, into));
	}

	private static void handStandOver(LivingEntity from, LivingEntity into) {
		StandPower stand = from.getExistingData(ModDataAttachmentTypes.STAND_POWER.get()).orElse(null);
		if (stand == null || !stand.hasAnythingToHandOver() || !mayHaveAStand(into)) {
			return;
		}
		StandPower theirs = into.getData(ModDataAttachmentTypes.STAND_POWER.get());
		if (theirs.getStandInstance().isPresent()) {
			return;
		}
		// the disc last: it is taken back only for a Stand that does go on
		StandInstance theStand = stand.getStandInstance().orElse(null);
		if (theStand != null && (StandPowerTransitions.isTurningRefused(theirs, theStand)
				|| !EventHandler.takeDeathDiscBack(from))) {
			return;
		}
		stand.handOver(theirs);
		if (from instanceof Mob former && into instanceof Mob body) {
			CreatureStands.sync(former);
			CreatureStands.sync(body);
		}
	}

	/** Kinds that are Stands or things themselves, and those whose own Stand is the only one they can have. */
	private static boolean mayHaveAStand(LivingEntity body) {
		return !(body instanceof StandEntity) && !(body instanceof ArmorStand) && !StandUniqueness.isFixedStandMob(body);
	}
}
