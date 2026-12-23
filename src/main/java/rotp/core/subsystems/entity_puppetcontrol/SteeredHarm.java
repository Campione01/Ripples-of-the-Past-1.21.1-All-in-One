package rotp.core.subsystems.entity_puppetcontrol;

import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.api.creature.CreatureBonds;
import rotp.core.core.JojoMod;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.subsystems.entity_puppetcontrol.mob.SteeredMob;
import rotp.core.subsystems.entity_puppetcontrol.player.SteeredPlayer;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;

/**
 * Whom a body may hurt while somebody steers it: nobody its guide may not hurt with their own hands. The one who fought is
 * still the body, so whoever is hurt turns on it. Server thread.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class SteeredHarm {
	/** On what a steered body let fly: whose doing it is, also when it hits after the body is its own again. */
	private static final String STEERED_KEY = JojoMod.MOD_ID + ":steered";
	private static final String GUIDE_KEY = "guide";
	private static final String SHOOTER_KEY = "shooter";
	private static final int LONGEST_OWNER_CHAIN = 4;

	private SteeredHarm() {}

	public static boolean mayHarm(LivingEntity guide, LivingEntity victim) {
		LivingEntity being = StandUtil.getStandUser(victim);
		if (being == guide) {
			return false;
		}
		if (being instanceof Player other) {
			return !(guide instanceof Player player) || player.canHarmPlayer(other);
		}
		return !(being instanceof Mob creature)
				|| !CreatureBonds.isBondedTo(creature, guide.getUUID())
						&& !(guide instanceof ServerPlayer player && isOfSomebodyTheyMayNotFight(player, creature));
	}

	/**
	 * Another player's creature is a way to hurt them: where they may not be fought it is left alone, also while they are away.
	 */
	public static boolean isOfSomebodyTheyMayNotFight(ServerPlayer player, Mob creature) {
		UUID owner = CreatureBonds.ownerOf(creature);
		if (owner == null || owner.equals(player.getUUID())) {
			return false;
		}
		LivingEntity ownerBeing = CreatureBonds.ownerEntity(player.serverLevel(), owner);
		// one on their death screen is no living being, but still on the server's list
		Player ownerPlayer = ownerBeing instanceof Player somebody ? somebody : player.server.getPlayerList().getPlayer(owner);
		if (ownerPlayer != null) {
			return !player.canHarmPlayer(ownerPlayer);
		}
		return ownerBeing == null && !player.server.isPvpAllowed();
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void spareWhomTheGuideMayNotHurt(LivingIncomingDamageEvent event) {
		LivingEntity victim = event.getEntity();
		if (!(victim.level() instanceof ServerLevel level)) {
			return;
		}
		Entity by = event.getSource().getEntity();
		Entity with = event.getSource().getDirectEntity();
		// the shot first: it may be somebody's doing although the one who let it fly is their own again
		LivingEntity guide = guideBehind(level, with);
		if (guide == null) {
			guide = guideBehind(level, by);
		}
		// an explosion set off beside one's own body, and what a steered body does to itself, stay real
		if (guide != null && victim != by && victim != with && !mayHarm(guide, victim)
				&& !(victim == guide && event.getSource().is(DamageTypeTags.IS_EXPLOSION))) {
			event.setCanceled(true);
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void sparePoisonLikewise(MobEffectEvent.Applicable event) {
		LivingEntity victim = event.getEntity();
		if (victim.level() instanceof ServerLevel level && event.getEffectSource() != null
				&& event.getEffectSource() != victim
				&& event.getEffectInstance().getEffect().value().getCategory() == MobEffectCategory.HARMFUL) {
			LivingEntity guide = guideBehind(level, event.getEffectSource());
			if (guide != null && !mayHarm(guide, victim)) {
				event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
			}
		}
	}

	@SubscribeEvent
	public static void rememberWhoseDoingItIs(EntityJoinLevelEvent event) {
		Entity shot = event.getEntity();
		if (event.getLevel().isClientSide() || event.loadedFromDisk()
				|| !(shot instanceof TraceableEntity traceable) || shot instanceof ItemEntity) {
			return;
		}
		Entity shooter = traceable.getOwner();
		LivingEntity guide = shooter != null ? guideOf(shooter) : null;
		if (guide != null) {
			CompoundTag steered = new CompoundTag();
			steered.putUUID(GUIDE_KEY, guide.getUUID());
			steered.putUUID(SHOOTER_KEY, shooter.getUUID());
			shot.getPersistentData().put(STEERED_KEY, steered);
		}
	}

	/** Who steers the body behind a blow, a shot, a cloud or a summoned helper; null when nobody does. */
	@Nullable
	private static LivingEntity guideBehind(ServerLevel level, @Nullable Entity cause) {
		Entity entity = cause;
		for (int depth = 0; entity != null && depth < LONGEST_OWNER_CHAIN; depth++) {
			LivingEntity guide = guideOf(entity);
			if (guide != null) {
				return guide;
			}
			if (!(entity instanceof TraceableEntity shot)) {
				return null;
			}
			Entity owner = shot.getOwner();
			guide = rememberedGuide(level, entity, owner);
			if (guide != null) {
				return guide;
			}
			entity = owner;
		}
		return null;
	}

	/** Who makes this body do what it does right now. */
	@Nullable
	private static LivingEntity guideOf(Entity body) {
		SteeredMob creature = SteeredMob.of(body);
		if (creature != null) {
			return creature.guide();
		}
		SteeredPlayer player = SteeredPlayer.of(body);
		return player != null && player.isActing() ? player.guide() : null;
	}

	// once somebody else sent it back, it is theirs
	@Nullable
	private static LivingEntity rememberedGuide(ServerLevel level, Entity shot, @Nullable Entity owner) {
		if (!shot.getPersistentData().contains(STEERED_KEY, Tag.TAG_COMPOUND)) {
			return null;
		}
		CompoundTag steered = shot.getPersistentData().getCompound(STEERED_KEY);
		return owner == null || owner.getUUID().equals(steered.getUUID(SHOOTER_KEY))
				? level.getServer().getPlayerList().getPlayer(steered.getUUID(GUIDE_KEY)) : null;
	}
}
