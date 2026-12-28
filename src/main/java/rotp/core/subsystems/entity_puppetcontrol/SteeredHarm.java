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
import net.minecraft.world.entity.projectile.Projectile;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;

/**
 * Whom a body may hurt while somebody steers it: nobody its guide may not hurt with their own hands, and a player's body never
 * itself. The one who fought is still the body, so whoever is hurt turns on it. Server thread.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class SteeredHarm {
	/** On what a steered body let fly: whose doing it is, also when it hits after the body is its own again. */
	private static final String STEERED_KEY = JojoMod.MOD_ID + ":steered";
	private static final String GUIDE_KEY = "guide";
	private static final String SHOOTER_KEY = "shooter";
	private static final int LONGEST_OWNER_CHAIN = 4;

	/** A shot of a steered body that hits in this moment: some of what it does names only who shot it, not the shot. */
	private record Hit(UUID shooterId, UUID guideId, long gameTime) {}

	@Nullable private static Hit lastHit;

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
		// an explosion the guide sets off beside their own body stays real
		if (guide != null && isSpared(guide, victim, victim == by || victim == with)
				&& !(victim == guide && event.getSource().is(DamageTypeTags.IS_EXPLOSION))) {
			event.setCanceled(true);
		}
	}

	/** A creature's own weapons still turn on it; a player is not hurt with what somebody else does with their hands. */
	private static boolean isSpared(LivingEntity guide, LivingEntity victim, boolean byItself) {
		return byItself ? victim instanceof Player : !mayHarm(guide, victim);
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void sparePoisonLikewise(MobEffectEvent.Applicable event) {
		LivingEntity victim = event.getEntity();
		Entity source = event.getEffectSource();
		if (victim.level() instanceof ServerLevel level && source != null
				&& event.getEffectInstance().getEffect().value().getCategory() == MobEffectCategory.HARMFUL) {
			LivingEntity guide = guideBehind(level, source);
			boolean byItself = source == victim || source instanceof TraceableEntity shot && shot.getOwner() == victim;
			if (guide != null && isSpared(guide, victim, byItself)) {
				event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
			}
		}
	}

	/** The hit follows at once, before anything else can. */
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void rememberWhatHitsNow(ProjectileImpactEvent event) {
		Projectile shot = event.getProjectile();
		if (shot.level() instanceof ServerLevel level) {
			Entity shooter = shot.getOwner();
			LivingEntity guide = rememberedGuide(level, shot, shooter);
			lastHit = guide != null && shooter != null ? new Hit(shooter.getUUID(), guide.getUUID(), level.getGameTime()) : null;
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

	/** Who makes this body do what it does right now, or made it let fly what hits in this moment. */
	@Nullable
	private static LivingEntity guideOf(Entity body) {
		SteeredMob creature = SteeredMob.of(body);
		if (creature != null) {
			return creature.guide();
		}
		SteeredPlayer player = SteeredPlayer.of(body);
		if (player != null && player.isActing()) {
			return player.guide();
		}
		return lastHit != null && lastHit.shooterId().equals(body.getUUID()) && body.level() instanceof ServerLevel level
				&& lastHit.gameTime() == level.getGameTime() ? guideWith(lastHit.guideId(), level) : null;
	}

	// once somebody else sent it back, it is theirs
	@Nullable
	private static LivingEntity rememberedGuide(ServerLevel level, Entity shot, @Nullable Entity owner) {
		if (!shot.getPersistentData().contains(STEERED_KEY, Tag.TAG_COMPOUND)) {
			return null;
		}
		CompoundTag steered = shot.getPersistentData().getCompound(STEERED_KEY);
		return owner == null || owner.getUUID().equals(steered.getUUID(SHOOTER_KEY))
				? guideWith(steered.getUUID(GUIDE_KEY), level) : null;
	}

	/** Also one in another world or on their death screen; null when they have left the server. */
	@Nullable
	private static LivingEntity guideWith(UUID id, ServerLevel level) {
		LivingEntity guide = CreatureBonds.ownerEntity(level, id);
		return guide != null ? guide : level.getServer().getPlayerList().getPlayer(id);
	}
}
