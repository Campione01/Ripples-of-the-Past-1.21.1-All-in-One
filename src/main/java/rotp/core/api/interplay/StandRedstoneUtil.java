package rotp.core.api.interplay;

import java.util.Set;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.BasePressurePlateBlock;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.TargetBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.TripWireHookBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import rotp.core.api.simulation.EntitySimulations;
import rotp.core.customobjects.entity_projectile.ModdedProjectileEntity;
import rotp.core.customobjects.entity_projectile.OwnerBoundProjectileEntity;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTarget;

/**
 * Device interactions adapted from Next Album 0.1.13 (1.16), via the Sex Pistols port's RevolverRedstone.
 * The reach interaction also follows Roundabout's TWAndSPSharedPowers design.
 */
public final class StandRedstoneUtil {
	private StandRedstoneUtil() {}

	public static boolean isPassThroughDevice(BlockState state) {
		Block block = state.getBlock();
		return block instanceof LeverBlock || block instanceof ButtonBlock
				|| block instanceof BasePressurePlateBlock || block instanceof TripWireHookBlock;
	}

	public static boolean isHitDevice(BlockState state) {
		Block block = state.getBlock();
		return block instanceof DoorBlock || block instanceof TrapDoorBlock || block instanceof FenceGateBlock
				|| block instanceof NoteBlock || block instanceof BellBlock || block instanceof TargetBlock;
	}

	@Nullable
	public static ServerPlayer resolvePlayer(@Nullable Entity owner) {
		if (owner instanceof ServerPlayer player) return player;
		return owner instanceof StandEntity stand && stand.getUser() instanceof ServerPlayer user ? user : null;
	}

	private static boolean enabled(ServerLevel level, @Nullable ServerPlayer player) {
		return player != null && player.level() == level && player.isAlive() && !player.isSpectator()
				&& !EntitySimulations.isSimulated(player) && InterplayConfig.enabled("stand_redstone");
	}

	/** Only the already resolved punch target is eligible. No second aim check through a wall. */
	public static boolean punch(ServerLevel level, StandEntity stand, ActionTarget target) {
		ServerPlayer player = resolvePlayer(stand);
		BlockPos pos = target.getBlockPos();
		if (!enabled(level, player) || EntitySimulations.isSimulated(stand) || !level.isLoaded(pos)) return false;
		BlockState state = level.getBlockState(pos);
		if (!eligible(state) || !level.mayInteract(player, pos)) return false;
		BlockHitResult hit = new BlockHitResult(target.getClipPos().orElseGet(pos::getCenter), target.getFace(), pos, false);
		// A second punch during a button's pulse leaves the button in place. A panel a hand cannot open is struck.
		return activate(level, hit, state, player, null, null) || !isPanel(state);
	}

	private static boolean eligible(BlockState state) {
		return isPassThroughDevice(state) || isHitDevice(state);
	}

	// Doors and trapdoors decide themselves whether a hand opens them: iron does not, wood and copper do.
	private static boolean isPanel(BlockState state) {
		return state.getBlock() instanceof DoorBlock || state.getBlock() instanceof TrapDoorBlock;
	}

	/**
	 * Scan just the segment the server accepted, ending at the first impact. Collisionless devices can lie
	 * in the final fraction before a wall. The impact itself is dispatched separately, including OUTLINE hits.
	 * A tether traces from its owner and supplies its own outline hit, not a free flight from its tip.
	 */
	public static boolean trace(ServerLevel level, ModdedProjectileEntity shot, HitResult result, Set<BlockPos> activated) {
		ServerPlayer player = resolvePlayer(shot.getOwner());
		if (!enabled(level, player) || EntitySimulations.isSimulated(shot)) return false;
		BlockHitResult hit = result.getType() == HitResult.Type.BLOCK ? (BlockHitResult) result : null;
		if (!(shot instanceof OwnerBoundProjectileEntity)) {
			scan(level, shot.position(), result.getLocation(), player, activated, hit != null ? hit.getBlockPos() : null);
		}
		if (hit == null) return false;
		BlockPos pos = hit.getBlockPos();
		if (!level.isLoaded(pos)) return false;
		BlockState state = level.getBlockState(pos);
		if (!eligible(state) || !level.mayInteract(player, pos)) return false;
		if (activated.add(pos.immutable()) && !activate(level, hit, state, player, shot, null) && isPanel(state)) {
			activated.remove(pos);
			return false;
		}
		return true;
	}

	/** A projectile with its own trajectory (including Sex Pistols' special shots) supplies its own segments. */
	public static void activateAlongPath(ServerLevel level, Vec3 start, Vec3 end, ServerPlayer owner, Set<BlockPos> activated) {
		if (enabled(level, owner)) scan(level, start, end, owner, activated, null);
	}

	private static void scan(ServerLevel level, Vec3 start, Vec3 end, ServerPlayer owner,
			Set<BlockPos> activated, @Nullable BlockPos impact) {
		if (start.distanceToSqr(end) <= 1.0E-8D) return;
		// Traverse the occupied cells in flight order, without scanning a large diagonal bounding box.
		BlockGetter.traverseBlocks(start, end, level, (world, cursor) -> {
			if (!world.isLoaded(cursor)) return Boolean.FALSE;
			if (cursor.equals(impact) || activated.contains(cursor)) return null;
			BlockState state = world.getBlockState(cursor);
			if (isPassThroughDevice(state) && segmentTouches(world, start, end, cursor, state)
					&& world.mayInteract(owner, cursor)) {
				BlockPos pos = cursor.immutable();
				Vec3 from = start.subtract(pos.getCenter());
				Direction face = Direction.getNearest(from.x, from.y, from.z);
				if (activate(world, new BlockHitResult(pos.getCenter(), face, pos, false), state, owner, null, null)) {
					activated.add(pos);
				}
			}
			return null;
		}, world -> Boolean.FALSE);
	}

	/** Retains the revolver's directional panel rule and the actual hit location for target blocks. */
	public static boolean tryActivate(ServerLevel level, BlockHitResult hit, @Nullable ServerPlayer owner,
			@Nullable Projectile shot, @Nullable Vec3 panelReference) {
		BlockPos pos = hit.getBlockPos();
		if (!enabled(level, owner) || EntitySimulations.isSimulated(shot) || !level.isLoaded(pos)
				|| !level.mayInteract(owner, pos)) return false;
		return activate(level, hit, level.getBlockState(pos), owner, shot, panelReference);
	}

	private static boolean activate(ServerLevel level, BlockHitResult hit, BlockState state, ServerPlayer owner,
			@Nullable Projectile shot, @Nullable Vec3 panelReference) {
		BlockPos pos = hit.getBlockPos();
		Block block = state.getBlock();
		if (block instanceof DoorBlock || block instanceof TrapDoorBlock || block instanceof FenceGateBlock) {
			if (!state.hasProperty(BlockStateProperties.OPEN)) return false;
			if (panelReference != null) {
				Vec3 current = shapeCenter(level, pos, state);
				Vec3 flipped = shapeCenter(level, pos, state.cycle(BlockStateProperties.OPEN));
				if (flipped.distanceToSqr(panelReference) + 1.0E-6D >= current.distanceToSqr(panelReference)) return false;
			}
			// The block enforces hand use (iron stays shut) and emits its own OPEN or CLOSE event.
			return state.useWithoutItem(level, owner, hit).consumesAction();
		}
		// Vanilla sends the game event itself. A null player lets the shooter hear the click too.
		if (block instanceof LeverBlock lever) {
			lever.pull(state, level, pos, null);
			return true;
		}
		if (block instanceof ButtonBlock button) {
			if (state.getValue(BlockStateProperties.POWERED)) return false;
			button.press(state, level, pos, null);
			return true;
		}
		if (block instanceof BasePressurePlateBlock || block instanceof TripWireHookBlock) {
			// A weighted plate carries a strength instead: one press weighs as one entity on it.
			boolean weighted = state.hasProperty(BlockStateProperties.POWER);
			if (weighted ? state.getValue(BlockStateProperties.POWER) > 0
					: !state.hasProperty(BlockStateProperties.POWERED) || state.getValue(BlockStateProperties.POWERED)) {
				return false;
			}
			level.setBlock(pos, weighted ? state.setValue(BlockStateProperties.POWER, 1)
					: state.setValue(BlockStateProperties.POWERED, true), Block.UPDATE_ALL);
			level.updateNeighborsAt(pos, block);
			// as vanilla: a plate powers the block under it, a hook the block it hangs on
			level.updateNeighborsAt(block instanceof TripWireHookBlock
					? pos.relative(state.getValue(TripWireHookBlock.FACING).getOpposite()) : pos.below(), block);
			level.scheduleTick(pos, block, block instanceof TripWireHookBlock || weighted ? 10 : 20);
			level.playSound(null, pos, SoundEvents.STONE_PRESSURE_PLATE_CLICK_ON, SoundSource.BLOCKS, 0.3F, 0.6F);
			level.gameEvent(owner, GameEvent.BLOCK_ACTIVATE, pos);
			return true;
		}
		if (block instanceof TargetBlock) {
			if (shot != null) {
				// Preserve vanilla strength, timing and statistics. Projectile.onHit emits PROJECTILE_LAND.
				state.onProjectileHit(level, state, hit, shot);
			}
			else if (!level.getBlockTicks().hasScheduledTick(pos, block)) {
				Vec3 offset = hit.getLocation().subtract(pos.getCenter());
				double distance = switch (hit.getDirection().getAxis()) {
					case X -> Math.max(Math.abs(offset.y), Math.abs(offset.z));
					case Y -> Math.max(Math.abs(offset.x), Math.abs(offset.z));
					case Z -> Math.max(Math.abs(offset.x), Math.abs(offset.y));
				};
				int power = Mth.clamp(Mth.ceil(15.0 * (1.0 - distance * 2.0)), 1, 15);
				level.setBlock(pos, state.setValue(BlockStateProperties.POWER, power), Block.UPDATE_ALL);
				level.scheduleTick(pos, block, 8);
				level.gameEvent(owner, GameEvent.BLOCK_ACTIVATE, pos);
			}
			return true;
		}
		return ringOrPlay(level, pos, owner, hit.getDirection());
	}

	/** Shared with wall impacts. Each caller applies its own interaction switch. */
	public static boolean ringOrPlay(ServerLevel level, BlockPos pos, @Nullable Entity source, Direction face) {
		if (!level.isLoaded(pos) || EntitySimulations.isSimulated(source)) return false;
		Block block = level.getBlockState(pos).getBlock();
		if (block instanceof BellBlock bell) return bell.attemptToRing(source, level, pos, face);
		if (block instanceof NoteBlock) {
			level.blockEvent(pos, block, 0, 0);
			level.gameEvent(source, GameEvent.NOTE_BLOCK_PLAY, pos);
			return true;
		}
		return false;
	}

	private static Vec3 shapeCenter(ServerLevel level, BlockPos pos, BlockState state) {
		VoxelShape shape = state.getCollisionShape(level, pos);
		if (shape.isEmpty()) shape = state.getShape(level, pos);
		return shape.isEmpty() ? pos.getCenter() : shape.bounds().move(pos).getCenter();
	}

	private static boolean segmentTouches(ServerLevel level, Vec3 start, Vec3 end, BlockPos pos, BlockState state) {
		VoxelShape outline = state.getShape(level, pos);
		if (!outline.isEmpty() && outline.clip(start, end, pos) != null) return true;
		AABB bounds = outline.isEmpty() ? new AABB(pos) : outline.bounds().move(pos);
		return bounds.contains(start) || bounds.contains(end) || outline.isEmpty() && bounds.clip(start, end).isPresent();
	}
}
