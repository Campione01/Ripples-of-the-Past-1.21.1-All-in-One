package rotp.core.api.stand;

import java.util.function.Predicate;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.pattern.BlockInWorld;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityInvulnerabilityCheckEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import rotp.core.JojoModConfig;
import rotp.core.JojoModConfig.BodyScale;
import rotp.core.JojoModLivingVariables;
import rotp.core.core.JojoMod;
import rotp.core.customobjects.entity_projectile.DamagingEntity;
import rotp.core.init.ModEntityAttributes;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.ServerBlockDestroyTracker;
import rotp.core.util.functions.JojoModUtil;

/** Physical size turns on the rule. The user's current Stand stats decide strength and speed. */
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class StandBlockBreaking {
	private static final TagKey<Block> FULL = blockTag("full");
	private static final TagKey<Block> HALF = blockTag("half");
	private static final TagKey<Block> DECORATION = blockTag("decoration");

	private StandBlockBreaking() {}

	private static TagKey<Block> blockTag(String name) {
		return TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("rotp", "small_body/" + name));
	}

	private static StandStatRank required(BodyScale config, Level level, BlockPos pos, BlockState state) {
		if (state.is(FULL)) return config.smallBodyFullBlockRank.get();
		if (state.is(HALF)) return config.smallBodyHalfBlockRank.get();
		if (state.is(DECORATION)) return config.smallBodyDecorationRank.get();
		// a double slab fills its block
		if (state.is(BlockTags.SLABS)
				&& state.getOptionalValue(BlockStateProperties.SLAB_TYPE).orElse(null) != SlabType.DOUBLE) {
			return config.smallBodyHalfBlockRank.get();
		}
		if (state.getCollisionShape(level, pos).isEmpty()) return config.smallBodyDecorationRank.get();

		double volume = 0;
		// VoxelShape splits its occupied volume into non-overlapping boxes, including each stair step.
		for (var box : state.getShape(level, pos).toAabbs()) {
			volume += box.getXsize() * box.getYsize() * box.getZsize();
		}
		if (volume <= 0.25) return config.smallBodyDecorationRank.get();
		return volume < 0.75 ? config.smallBodyHalfBlockRank.get() : config.smallBodyFullBlockRank.get();
	}

	private static boolean applies(@Nullable LivingEntity user) {
		if (user == null || user instanceof Player player && (player.isCreative() || player.getAbilities().instabuild)) return false;
		var config = JojoModConfig.getCommonConfigInstance(user.level().isClientSide()).standBodyScale;
		return config.enableBodyScale.get() && config.smallBodyBlockBreaking.get()
				&& StandUserSize.physicalScale(user, StandUserSize.body(user)) < 1;
	}

	public static boolean usesPhysicalSize(StandEntity stand) {
		return applies(stand.getUser());
	}

	private record Mining(LivingEntity user, BodyScale config, int power, float speed) {
		boolean allows(Level level, BlockPos pos, BlockState state) {
			if (power >= required(config, level, pos, state).index()) return true;
			if (user instanceof ServerPlayer player) {
				var data = JojoModLivingVariables.get(player);
				long now = Util.getMillis();
				if (now >= data.nextSmallBodyBreakHintMillis) {
					data.nextSmallBodyBreakHintMillis = now + 3000;
					player.displayClientMessage(Component.translatable("jojo_ripples.message.too_small_to_break"), true);
				}
			}
			return false;
		}

		boolean hit(Level level, BlockPos pos, LivingEntity actor) {
			BlockState state = level.getBlockState(pos);
			if (state.isAir() || !allows(level, pos, state)) return false;
			return speed >= 1 || level instanceof ServerLevel server
					&& ServerBlockDestroyTracker.addStandHit(server, actor, pos.immutable(), state, speed);
		}
	}

	@Nullable
	private static Mining mining(@Nullable LivingEntity actor) {
		LivingEntity user = actor instanceof StandEntity stand ? stand.getUser() : actor;
		if (!applies(user)) return null;
		BodyScale config = JojoModConfig.getCommonConfigInstance(user.level().isClientSide()).standBodyScale;
		StandPower power = actor instanceof StandEntity stand ? stand.getUserPower() : StandPower.get(user);
		double strength, speed;
		float scale = StandUserSize.blockBreakingStatScale(user);
		if (power != null && power.hasPower()) {
			// The user's synced attributes hold the ordinary Stand's unscaled stats even when recalled.
			if (power.getSlot() == 0) {
				strength = user.getAttributeValue(ModEntityAttributes.STAND_STRENGTH);
				speed = user.getAttributeValue(ModEntityAttributes.STAND_SPEED);
			}
			else {
				var stats = power.getPowerType().getStandStats();
				float development = power.getStatsDevelopment();
				strength = stats.power(development);
				speed = stats.speed(development);
			}
		}
		else {
			strength = config.smallBodyHumanBaselinePower.get();
			speed = config.smallBodyHumanBaselineSpeed.get();
		}
		int full = StandStatRank.index(speed);
		int current = StandStatRank.index(speed * scale);
		float ratio = current == full ? 1 : (float) Math.min(1, config.breakSpeed(current) / config.breakSpeed(full));
		return new Mining(user, config, StandStatRank.index(strength * scale), ratio);
	}

	/**
	 * Server side, whatever the user's size: whether the hands of a Stand may break this block, or take it away. In Adventure
	 * mode they are held to what the user's own hands may, so only a block that the item in the Stand's main hand can break
	 * there. The Stand of a mob, or without a user, is not held back. The game rule and protected places are asked elsewhere
	 * ({@link JojoModUtil#canEntityDestroy}).
	 */
	public static boolean handsMayBreak(StandEntity stand, BlockPos pos) {
		return !(stand.getUser() instanceof Player user) || JojoModUtil.mayBuildConsiderPossessing(user)
				|| stand.getMainHandItem().canBreakBlockInAdventureMode(new BlockInWorld(stand.level(), pos, false));
	}

	/** As vanilla has it for a player's own blow: in Adventure mode a Stand and the blast of its fist leave an armour stand whole. */
	@SubscribeEvent
	public static void spareArmourStands(EntityInvulnerabilityCheckEvent event) {
		if (event.getEntity() instanceof ArmorStand && event.getSource().getDirectEntity() instanceof StandEntity stand
				&& stand.getUser() instanceof Player user && !JojoModUtil.mayBuildConsiderPossessing(user)) {
			event.setInvulnerable(true);
		}
	}

	/** Moves with their own progress tracker must check the block first, then weight each hit once. */
	public static boolean canBreak(Level level, BlockPos pos, @Nullable LivingEntity actor) {
		Mining mining = mining(actor);
		return mining == null || mining.allows(level, pos, level.getBlockState(pos));
	}

	public static float factor(@Nullable LivingEntity actor) {
		Mining mining = mining(actor);
		return mining == null ? 1 : mining.speed;
	}

	/** @deprecated The current Stand stat scale determines the speed ratio. */
	@Deprecated
	@ApiStatus.Internal
	public static float factor(LivingEntity user, float physical, BodyScale config) {
		return physical < 1 && config.smallBodyBlockBreaking.get() ? factor(user) : 1;
	}

	/** After normal permissions and material checks, only a completed hit can destroy or drop the block. */
	public static boolean hit(Level level, BlockPos pos, @Nullable LivingEntity actor) {
		Mining mining = mining(actor);
		return mining == null || mining.hit(level, pos, actor);
	}

	/** One set of ranks for the whole shock wave. */
	@ApiStatus.Internal
	public static Predicate<BlockPos> areaHits(ServerLevel level, @Nullable LivingEntity actor) {
		Mining mining = mining(actor);
		return mining == null ? pos -> true : pos -> mining.hit(level, pos, actor);
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onBreakSpeed(PlayerEvent.BreakSpeed event) {
		Player player = event.getEntity();
		Mining mining = mining(player);
		if (mining == null) return;
		BlockPos pos = event.getPosition().orElse(player.blockPosition());
		if (!mining.allows(player.level(), pos, event.getState())) {
			event.setCanceled(true);
			return;
		}
		event.setNewSpeed(event.getNewSpeed() * mining.speed);
	}

	@SubscribeEvent
	public static void onBreak(BlockEvent.BreakEvent event) {
		Player player = event.getPlayer();
		Mining mining = mining(player);
		if (mining != null && !mining.allows(player.level(), event.getPos(), event.getState())) {
			event.setCanceled(true);
		}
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
		Mining mining = mining(actor);
		if (mining != null) {
			// vanilla lights its fire in the air positions of the list
			explosion.getToBlow().removeIf(pos -> blast != null && pos.equals(blast.alreadyHit())
					|| !level.getBlockState(pos).isAir() && !mining.hit(level, pos, actor));
		}
	}
}
