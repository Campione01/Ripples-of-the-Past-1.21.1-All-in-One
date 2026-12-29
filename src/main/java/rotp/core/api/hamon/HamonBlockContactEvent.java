package rotp.core.api.hamon;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;

import javax.annotation.Nullable;

import rotp.core.api.interplay.Element;
import rotp.core.api.interplay.ElementContactEvent;
import rotp.core.api.interplay.InterplayDataRules;
import rotp.core.api.simulation.EntitySimulations;
import rotp.core.api.world.FinishedChunks;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Server-side notification on the game bus when Hamon reaches a registered block.
 * Register the block during common setup and filter by its state in the listener.
 * A barrage reports each punch and a Sendo wave reports each cell once per wave.
 */
public final class HamonBlockContactEvent extends Event {
	public enum Kind { PUNCH, WAVE, PROJECTILE, INFUSION }

	// The value records a separate opt-in to plant infusion.
	private static final Map<Block, BooleanSupplier> BLOCKS = new ConcurrentHashMap<>();

	public static void register(Block block) {
		BLOCKS.putIfAbsent(block, () -> false);
	}

	/** Also allow the plant and organism infusion abilities to charge this block. */
	public static void registerLivingPlant(Block block, BooleanSupplier acceptsInfusion) {
		BLOCKS.put(block, acceptsInfusion);
	}

	public static boolean isLivingPlant(Block block) {
		BooleanSupplier accepts = BLOCKS.get(block);
		return accepts != null && accepts.getAsBoolean();
	}

	public static boolean hasRegistrations() {
		return !BLOCKS.isEmpty() || InterplayDataRules.hasHamonContacts();
	}

	public static boolean isRegistered(BlockState state) {
		return BLOCKS.containsKey(state.getBlock()) || InterplayDataRules.acceptsHamon(state.getBlock());
	}

	public static void post(Level level, BlockPos pos, LivingEntity user, Kind kind) {
		if (level instanceof ServerLevel server && hasRegistrations() && FinishedChunks.isReady(server, pos)) {
			post(server, pos, server.getBlockState(pos), user, kind);
		}
	}

	public static void post(ServerLevel level, BlockPos pos, BlockState state, LivingEntity user, Kind kind) {
		post(level, pos, state, user, kind, null);
	}

	/** For impacts and swept contacts with blocks that have no collision shape. */
	public static void postProjectile(ServerLevel level, BlockPos pos, BlockState state, LivingEntity user, Projectile projectile) {
		post(level, pos, state, user, Kind.PROJECTILE, projectile);
	}

	private static void post(ServerLevel level, BlockPos pos, BlockState state, LivingEntity user, Kind kind,
			@Nullable Projectile projectile) {
		if (isRegistered(state) && !state.isAir() && !EntitySimulations.isSimulated(user) && !EntitySimulations.isSimulated(projectile)) {
			// A data pack can request a new block without opting legacy listeners into it.
			if (BLOCKS.containsKey(state.getBlock())) {
				NeoForge.EVENT_BUS.post(new HamonBlockContactEvent(level, pos, state, user, kind, projectile));
			}
			ElementContactEvent.post(level, pos, state, user, Element.HAMON,
					ElementContactEvent.Kind.valueOf(kind.name()), projectile);
		}
	}

	private final ServerLevel level;
	private final BlockPos pos;
	private final BlockState state;
	private final LivingEntity user;
	private final Kind kind;
	@Nullable private final Projectile projectile;

	public HamonBlockContactEvent(ServerLevel level, BlockPos pos, BlockState state, LivingEntity user, Kind kind) {
		this(level, pos, state, user, kind, null);
	}

	private HamonBlockContactEvent(ServerLevel level, BlockPos pos, BlockState state, LivingEntity user, Kind kind,
			@Nullable Projectile projectile) {
		this.level = level;
		this.pos = pos.immutable();
		this.state = state;
		this.user = user;
		this.kind = kind;
		this.projectile = projectile;
	}

	public ServerLevel getLevel() { return level; }
	public BlockPos getPos() { return pos; }
	public BlockState getState() { return state; }
	public LivingEntity getUser() { return user; }
	public Kind getKind() { return kind; }
	@Nullable public Projectile getProjectile() { return projectile; }
}
