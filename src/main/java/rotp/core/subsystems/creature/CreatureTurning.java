package rotp.core.subsystems.creature;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.ApiStatus;

import com.google.common.collect.MapMaker;

import rotp.core.api.creature.CreatureTurnedEvent;
import rotp.core.api.stand.AppearedStands;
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

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingConversionEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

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
	/** Only between convertTo and its Post, by the new body. Some callers send no Post at all. */
	private static final Map<Mob, UUID> BEFORE_POST = new IdentityHashMap<>();

	private CreatureTurning() {}

	/** The game has tried to add the new body. The old one may already be gone if both share an id. */
	public static void convertedTo(Mob from, Mob into) {
		if (!(from.level() instanceof ServerLevel)) {
			return;
		}
		if (!from.getUUID().equals(into.getUUID())) {
			BEFORE_POST.put(into, from.getUUID());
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
			BEFORE_POST.remove(event.getOutcome());
			turn(event.getEntity(), event.getOutcome());
		}
	}

	@SubscribeEvent
	public static void endTick(ServerTickEvent.Post event) {
		BEFORE_POST.clear();
	}

	// a turning that is played again in the last tick comes after its end
	@SubscribeEvent
	public static void onServerStopped(ServerStoppedEvent event) {
		BEFORE_POST.clear();
	}

	/**
	 * Transformation powder loads the former body's data over the result of convertTo before Post. Reading even an
	 * empty power would register another one for ticks and tracking. Leave the live power in place, including when
	 * the handover was refused or the new body came with a Stand of its own.
	 */
	public static CompoundTag dataForTurnedBody(Mob body, CompoundTag data) {
		// world generation loads creatures on threads of its own
		if (!(body.level() instanceof ServerLevel level) || !level.getServer().isSameThread()) {
			return data;
		}
		UUID former = BEFORE_POST.get(body);
		if (former == null || !data.hasUUID("UUID") || !former.equals(data.getUUID("UUID"))) {
			return data;
		}
		BEFORE_POST.remove(body);
		CompoundTag loaded = data.copy();
		String power = NeoForgeRegistries.ATTACHMENT_TYPES.getKey(ModDataAttachmentTypes.STAND_POWER.get()).toString();
		loaded.getCompound(Entity.ATTACHMENTS_NBT_KEY).remove(power);
		// The birth stamp, the Stand record and any natural draw on joining belong to this body, the add-ons' (rotp_…) too.
		CompoundTag own = body.getPersistentData();
		CompoundTag persistent = loaded.getCompound("NeoForgeData");
		if (persistent.contains(AppearedStands.UNMET_KEY)) {
			persistent.putString(AppearedStands.UNMET_KEY, "");
		}
		for (String key : own.getAllKeys()) {
			if (key.startsWith(JojoMod.MOD_ID + ":") || key.startsWith("rotp_")) {
				persistent.put(key, own.get(key).copy());
			}
		}
		loaded.put("NeoForgeData", persistent);
		return loaded;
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
			// Recording the new id must not make the old body give way to itself. The turn tells of its appearance.
			if (theStand != null && AppearedStands.isUnmet(former)) {
				AppearedStands.givePlaceBack(former, theStand.getStandId());
			}
			CreatureStands.sync(former);
			CreatureStands.sync(body);
		}
	}

	/** Kinds that are Stands or things themselves, and those whose own Stand is the only one they can have. */
	private static boolean mayHaveAStand(LivingEntity body) {
		return !(body instanceof StandEntity) && !(body instanceof ArmorStand) && !StandUniqueness.isFixedStandMob(body);
	}
}
