package rotp.core.api.interplay;

import java.util.Map;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.CandleCakeBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;
import rotp.core.api.stand.StandBlockBreaking;
import rotp.core.api.world.FinishedChunks;
import rotp.core.impl.stands.crazydiamond.CrazyDRestoreTerrainAbility;
import rotp.core.util.functions.JojoModUtil;

/**
 * Server-side block contacts. Pass a living user, Stand or its projectile. Only ordinary water
 * should use WATER. Fire lighting follows the interaction in Roundabout's PowersMagiciansRed.
 */
public final class ElementBlocks {
	private ElementBlocks() {}

	// All contacts in a dimension share both limits. The blocks that projectiles strike have limits of their own: a shot that
	// is spent on its block must not find them used up by what others sweep over in the same tick.
	private static final Map<ServerLevel, Budget> SWEPT = new WeakHashMap<>();
	private static final Map<ServerLevel, Budget> STRUCK = new WeakHashMap<>();
	private static final int MAX_VISITS = 4096;
	private static final int MAX_CHANGES = 256;

	private static final class Budget {
		long tick = Long.MIN_VALUE;
		int visits, changes;

		boolean available(long now) {
			if (tick != now) {
				tick = now;
				visits = changes = 0;
			}
			return visits < MAX_VISITS && changes < MAX_CHANGES;
		}

		boolean isSpent(long now) {
			return tick == now && (visits >= MAX_VISITS || changes >= MAX_CHANGES);
		}
	}

	/** Apply liquid water to one block. Pass the responsible user, Stand, projectile or other source entity. */
	public static boolean applyWater(Level level, BlockPos pos, Entity source) {
		return apply(level, pos, Element.WATER, source, 0) != 0;
	}

	/**
	 * The one block a projectile has struck. For whatever goes over several blocks, a blast of the projectile among it, use
	 * {@link #apply}: it is counted apart.
	 *
	 * @return whether the block changed; always false on the client
	 */
	public static boolean strike(Level level, BlockPos pos, Element element, Projectile projectile) {
		return apply(level, pos, element, projectile, 0, STRUCK) != 0;
	}

	/**
	 * Whether {@link #apply} does nothing more in this level this tick, since others have swept over as much as may be. Only
	 * the server's thread applies anything, so off it the answer is yes.
	 */
	public static boolean isSweptOut(ServerLevel level) {
		if (!level.getServer().isSameThread()) return true;
		Budget budget = SWEPT.get(level);
		return budget != null && budget.isSpent(level.getGameTime());
	}

	/** Radius zero contacts just the supplied position. Larger spheres visit the center first. */
	public static int apply(Level level, BlockPos pos, Element element, Entity source, int radius) {
		return apply(level, pos, element, source, radius, SWEPT);
	}

	private static int apply(Level level, BlockPos pos, Element element, Entity source, int radius, Map<ServerLevel, Budget> budgets) {
		if (!(level instanceof ServerLevel server) || radius < 0 || source == null || source.level() != server
				|| element != Element.FIRE && element != Element.COLD && element != Element.WATER) return 0;
		Entity owner = source instanceof Projectile projectile ? projectile.getOwner() : source;
		LivingEntity actor = owner instanceof LivingEntity living ? living : null;
		if (actor != null && actor.level() != server) return 0;
		return apply(server, pos, element, source, actor, radius, budgets);
	}

	/** For the old, ownerless MRFlameEntity entry point. Never lights or primes anything. */
	public static boolean meltIceAndSnow(Level level, BlockState state, BlockPos pos) {
		return level instanceof ServerLevel server && melts(state) && FinishedChunks.isReady(server, pos)
				&& server.getBlockState(pos) == state && apply(server, pos, Element.FIRE, null, null, 0, SWEPT) == 1;
	}

	/** Test material before the ordinary projectile destruction or adjacent-fire path, even on a veto. */
	public static boolean isFireTarget(BlockState state) {
		return isLightable(state) || state.is(Blocks.TNT) || melts(state);
	}

	private static boolean isLightable(BlockState state) {
		return state.getBlock() instanceof CampfireBlock || state.getBlock() instanceof CandleBlock
				|| state.getBlock() instanceof CandleCakeBlock;
	}

	private static boolean melts(BlockState state) {
		return state.is(Blocks.SNOW) || state.is(Blocks.SNOW_BLOCK) || state.is(Blocks.POWDER_SNOW)
				|| state.is(Blocks.ICE) || state.is(Blocks.PACKED_ICE) || state.is(Blocks.BLUE_ICE)
				|| state.is(Blocks.FROSTED_ICE) || state.is(ElementTags.MELTS_BY_FIRE);
	}

	private static int apply(ServerLevel level, BlockPos center, Element element, @Nullable Entity source,
			@Nullable LivingEntity actor, int radius, Map<ServerLevel, Budget> budgets) {
		if (!level.getServer().isSameThread() || !level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)
				|| !JojoModUtil.breakingBlocksEnabled(level, actor)) return 0;
		Budget budget = budgets.computeIfAbsent(level, ignored -> new Budget());
		long tick = level.getGameTime();
		if (!budget.available(tick) || source != null && !EventHooks.canEntityGrief(level, source)) return 0;
		if (radius == 0) return contact(level, center, element, actor, source, budget) ? 1 : 0;

		int r = radius;
		int changed = 0;
		for (BlockPos pos : BlockPos.withinManhattan(center, r, r, r)) {
			if (!budget.available(tick)) break;
			if (pos.distSqr(center) <= (double) r * r && contact(level, pos, element, actor, source, budget)) changed++;
		}
		return changed;
	}

	private static boolean contact(ServerLevel level, BlockPos cursor, Element element,
			@Nullable LivingEntity actor, @Nullable Entity source, Budget budget) {
		budget.visits++;
		if (level.isOutsideBuildHeight(cursor) || !FinishedChunks.isReady(level, cursor)) return false;
		BlockState before = level.getBlockState(cursor);
		if (before.isAir()) return false;
		if (source != null) {
			Projectile shot = source instanceof Projectile projectile ? projectile : null;
			ElementContactEvent.post(level, cursor, before, actor != null ? actor : source, element,
					shot == null ? ElementContactEvent.Kind.WAVE : ElementContactEvent.Kind.PROJECTILE, shot);
		}
		boolean prime = element == Element.FIRE && before.is(Blocks.TNT);
		BlockState after = result(level, cursor, before, element);
		if (after == null || after == before || before.hasBlockEntity() && before.getBlock() != after.getBlock()) return false;
		BlockPos pos = cursor.immutable();
		if (!FinishedChunks.isReadyWithNeighbours(level, pos)
				|| actor != null && !JojoModUtil.canEntityDestroy(level, pos, before, actor)) return false;
		boolean freezing = element == Element.COLD && after.is(Blocks.FROSTED_ICE);
		if (freezing && (!after.canSurvive(level, pos) || !level.isUnobstructed(after, pos, CollisionContext.empty())
				|| EventHooks.onBlockPlace(actor, BlockSnapshot.create(level.dimension(), level, pos), Direction.UP))) return false;
		if (level.getBlockState(pos) != before || !StandBlockBreaking.hit(level, pos, actor)
				|| budget.changes >= MAX_CHANGES) return false;
		budget.changes++;
		if (prime) {
			// TntEntityMixin records the primed entity for Crazy Diamond. A second, empty record
			// would lose that link and duplicate TNT when the block is restored.
			before.onCaughtFire(level, pos, Direction.UP, actor);
			return level.getBlockState(pos).isAir() || level.getBlockState(pos) == before && level.removeBlock(pos, false);
		}
		if (!level.setBlockAndUpdate(pos, after)) return false;
		CrazyDRestoreTerrainAbility.rememberElementChange(level, pos, before, after);
		if (freezing) {
			level.scheduleTick(pos, Blocks.FROSTED_ICE, Mth.nextInt(actor != null ? actor.getRandom() : level.random, 20, 40));
		}
		else if (after.is(Blocks.WATER)) {
			level.neighborChanged(pos, Blocks.WATER, pos);
		}
		return true;
	}

	@Nullable
	private static BlockState result(ServerLevel level, BlockPos pos, BlockState state, Element element) {
		if (element == Element.FIRE) {
			if (state.is(Blocks.TNT)) {
				return InterplayConfig.enabled("fire_prime_tnt") ? Blocks.AIR.defaultBlockState() : null;
			}
			if (isLightable(state)) {
				return InterplayConfig.enabled("fire_light") && (CampfireBlock.canLight(state)
						|| CandleBlock.canLight(state) || CandleCakeBlock.canLight(state))
						? state.setValue(BlockStateProperties.LIT, true) : null;
			}
			if (melts(state) && InterplayConfig.enabled("fire_melt")) {
				return level.dimensionType().ultraWarm() || !state.isCollisionShapeFullBlock(level, pos)
						? state.getFluidState().createLegacyBlock() : Blocks.WATER.defaultBlockState();
			}
			return null;
		}
		if (state.is(BlockTags.FIRE) || state.getBlock() instanceof BaseFireBlock || isLightable(state)) {
			if (!InterplayConfig.enabled(element == Element.COLD ? "cold_douse" : "water_douse")) return null;
			return isLightable(state) ? state.setValue(BlockStateProperties.LIT, false) : Blocks.AIR.defaultBlockState();
		}
		if (element == Element.COLD) {
			return state.is(Blocks.WATER) && state.getValue(LiquidBlock.LEVEL) == 0 && InterplayConfig.enabled("cold_freeze")
					? Blocks.FROSTED_ICE.defaultBlockState() : null;
		}
		if (state.is(Blocks.SPONGE) && InterplayConfig.enabled("water_soak")) return Blocks.WET_SPONGE.defaultBlockState();
		if (state.is(Blocks.FARMLAND) && InterplayConfig.enabled("water_hydrate")) return state.setValue(FarmBlock.MOISTURE, 7);
		if (state.is(Blocks.CAULDRON) && InterplayConfig.enabled("water_fill")) {
			return Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 1);
		}
		return null;
	}
}
