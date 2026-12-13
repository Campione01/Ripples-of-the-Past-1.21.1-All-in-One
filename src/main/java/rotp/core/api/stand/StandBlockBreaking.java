package rotp.core.api.stand;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import org.jetbrains.annotations.ApiStatus;
import rotp.core.JojoModConfig;
import rotp.core.core.JojoMod;
import rotp.core.customobjects.entity_projectile.DamagingEntity;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.ServerBlockDestroyTracker;

/** Block damage follows the physical user, including a self-shrink that preserves Stand stats. */
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class StandBlockBreaking {
	private StandBlockBreaking() {}

	/** The harvest tier stays available even when Creative or the configured floor makes hits instant. */
	public static boolean usesPhysicalSize(StandEntity stand) {
		LivingEntity user = stand.getUser();
		if (user == null) return false;
		var config = JojoModConfig.getCommonConfigInstance(user.level().isClientSide()).standBodyScale;
		return config.enableBodyScale.get() && config.smallBodyBlockBreaking.get()
				&& StandUserSize.physicalScale(user, StandUserSize.body(user)) < 1;
	}

	/** Multiply a move's existing fractional damage by this once. */
	public static float factor(@Nullable LivingEntity actor) {
		LivingEntity user = actor instanceof StandEntity stand ? stand.getUser() : actor;
		if (user == null) return 1;
		var config = JojoModConfig.getCommonConfigInstance(user.level().isClientSide()).standBodyScale;
		if (!config.enableBodyScale.get() || !config.smallBodyBlockBreaking.get()) return 1;
		return factor(user, StandUserSize.physicalScale(user, StandUserSize.body(user)), config);
	}

	@ApiStatus.Internal
	public static float factor(LivingEntity user, float physical, JojoModConfig.BodyScale config) {
		if (physical >= 1 || user instanceof Player player && (player.isCreative() || player.getAbilities().instabuild)) return 1;
		return Math.max(physical, config.smallBodyMinBreakFactor.get().floatValue());
	}

	/** Call after the move's permission and material checks. Only a completed hit may destroy or drop the block. */
	public static boolean hit(Level level, BlockPos pos, @Nullable LivingEntity actor) {
		float damage = factor(actor);
		return damage >= 1 || level instanceof ServerLevel server && hit(server, pos, actor, damage);
	}

	private static boolean hit(ServerLevel level, BlockPos pos, LivingEntity actor, float damage) {
		BlockState state = level.getBlockState(pos);
		return !state.isAir() && ServerBlockDestroyTracker.addStandHit(level, actor, pos.immutable(), state, damage);
	}

	private static final ThreadLocal<Blast> NEXT_BLAST = new ThreadLocal<>();

	/** Credit a vanilla explosion with an indirect or absent source to the Stand move that called it. */
	public static void blast(@Nullable LivingEntity actor, Runnable detonation) {
		blast(actor, null, detonation);
	}

	/** Leave the direct impact to the move when it and its blast hit the same block. */
	public static void blast(@Nullable LivingEntity actor, @Nullable BlockPos alreadyHit, Runnable detonation) {
		Blast previous = NEXT_BLAST.get();
		NEXT_BLAST.set(new Blast(actor, alreadyHit));
		try {
			detonation.run();
		}
		finally {
			if (previous == null) NEXT_BLAST.remove();
			else NEXT_BLAST.set(previous);
		}
	}

	/** A delayed Stand hazard can identify its owner in ExplosionEvent.Detonate. */
	public static void attribute(Explosion explosion, @Nullable LivingEntity actor) {
		if (actor != null) ((BlastAccess) explosion).jojo_ripples$standBlast(new Blast(actor, null));
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onExplosionStart(ExplosionEvent.Start event) {
		Blast blast = NEXT_BLAST.get();
		if (blast != null) {
			NEXT_BLAST.remove();
			((BlastAccess) event.getExplosion()).jojo_ripples$standBlast(blast);
		}
	}

	@ApiStatus.Internal
	public interface BlastAccess {
		void jojo_ripples$standBlast(Blast blast);
	}

	@ApiStatus.Internal
	public record Blast(@Nullable LivingEntity actor, @Nullable BlockPos alreadyHit) {}

	/** Runs on the final vanilla list, after protection events and before drops or particles. */
	@ApiStatus.Internal
	public static void filterExplosion(Explosion explosion, @Nullable Blast blast) {
		if (!(explosion.level instanceof ServerLevel level) || explosion.getToBlow().isEmpty()
				|| explosion.getBlockInteraction() != Explosion.BlockInteraction.DESTROY
				&& explosion.getBlockInteraction() != Explosion.BlockInteraction.DESTROY_WITH_DECAY) return;
		Entity source = explosion.getDirectSourceEntity();
		LivingEntity actor = blast != null ? blast.actor() : source instanceof StandEntity stand ? stand
				: source instanceof DamagingEntity shot && shot.immunityPowerClass() == PowerClass.STAND ? shot.getOwner() : null;
		float damage = factor(actor);
		if (damage < 1) {
			explosion.getToBlow().removeIf(pos -> blast != null && pos.equals(blast.alreadyHit())
					|| !hit(level, pos, actor, damage));
		}
	}
}
