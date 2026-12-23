package rotp.core.subsystems.playersteering;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PointedDripstoneBlock;
import net.minecraft.world.level.block.Portal;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DripstoneThickness;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Whether a step leads a body that somebody else walks into harm: down a fall it does not survive or onto a stalagmite that
 * hurts it, into lava, fire or anything else that hurts to touch, through a portal into another world, or, for a mind that
 * minds it, into water too deep to stand in. Where the body is in it already, no step is worse. Reads the level and changes
 * nothing; either side.
 */
public final class HarmfulSteps {
	private static final double SAMPLE_BLOCKS = 0.25D;
	/** So that a push from outside at the very edge does not carry it over. */
	private static final double SPARE_BLOCKS = 0.1D;
	private static final double JUMP_HEIGHT_BLOCKS = 1.25D;
	private static final double WALKING_JUMP_BLOCKS = 2.7D;
	private static final double RUNNING_JUMP_BLOCKS = 4.5D;
	private static final float WALKING_SPEED = 0.1F;
	private static final float RUNNING_SPEED = 0.13F;
	/** Looking for the ground ends here, however much health the body has. */
	private static final double DEEPEST_LOOK_BLOCKS = 64.0D;
	private static final double AT_REST_BLOCKS_PER_TICK = 0.03D;
	private static final double SKIN_BLOCKS = 1.0E-3D;
	private static final double SOLE_BLOCKS = 0.05D;
	/** A stalagmite makes a fall count this much deeper, and hurt this many times as much (PointedDripstoneBlock.fallOn). */
	private static final double STALAGMITE_EXTRA_BLOCKS = 2.0D;
	private static final double STALAGMITE_HURT_FACTOR = 2.0D;

	private final Player body;
	private final Level level;
	private final boolean avoidsWater;
	private final double survivedFallBlocks;
	/** From here on down, what it has fallen already taken off; below 0 once every landing hurts. */
	private final double harmlessFallBlocks;
	private final boolean hurtsHere;
	private final boolean fallsHere;

	private HarmfulSteps(Player body, AABB standing, boolean avoidsWater) {
		this.body = body;
		this.level = body.level();
		this.avoidsWater = avoidsWater && !body.isInWater();
		this.survivedFallBlocks = survivedFall(body);
		this.harmlessFallBlocks = body.getAttributeValue(Attributes.SAFE_FALL_DISTANCE) - body.fallDistance;
		this.hurtsHere = touchesHarm(standing);
		this.fallsHere = comesDown(standing) == Landing.DEADLY;
	}

	private enum Landing { SAFE, DEADLY, HURTS, LAVA, DEEP_WATER }

	/** What the body does on its way. */
	public enum Gait { STEP, JUMP, RUNNING_JUMP }

	/**
	 * @param way where it walks, seen from above; the length does not matter. Without one, a jump goes where the body is
	 *            moving already
	 */
	public static boolean isHarmful(Player body, Vec3 way, Gait gait, boolean avoidsWater) {
		if (body.isPassenger() || body.noPhysics || body.isFallFlying()) {
			return false;
		}
		Vec3 moving = body.getDeltaMovement();
		Vec3 going = way.horizontalDistanceSqr() == 0.0D && gait != Gait.STEP
				&& moving.horizontalDistance() > AT_REST_BLOCKS_PER_TICK ? moving : way;
		if (going.horizontalDistanceSqr() == 0.0D) {
			return false;
		}
		AABB standing = body.getBoundingBox().deflate(SKIN_BLOCKS, 0.0D, SKIN_BLOCKS).move(0.0D, SKIN_BLOCKS, 0.0D);
		return new HarmfulSteps(body, standing, avoidsWater)
				.isHarmful(standing, new Vec3(going.x, 0.0D, going.z).normalize(), body.onGround() ? gait : Gait.STEP);
	}

	private boolean isHarmful(AABB standing, Vec3 ahead, Gait gait) {
		boolean leaps = gait != Gait.STEP;
		double reach = SPARE_BLOCKS + (leaps ? Math.max(leap(body, gait), slide(body)) : slide(body));
		double[] rises = leaps ? new double[] { JUMP_HEIGHT_BLOCKS, 0.0D } : new double[] { 0.0D, body.maxUpStep() };
		double climbed = 0.0D;
		for (double blocks = 0.0D; blocks < reach;) {
			blocks = Math.min(blocks + SAMPLE_BLOCKS, reach);
			AABB straight = standing.move(ahead.x * blocks, climbed, ahead.z * blocks);
			AABB there = null;
			for (double rise : rises) {
				if (level.noCollision(body, straight.move(0.0D, rise, 0.0D))) {
					there = straight.move(0.0D, rise, 0.0D);
					climbed += leaps ? 0.0D : rise;
					break;
				}
			}
			if (there == null) {
				return !hurtsHere && touchesHarm(straight);
			}
			if (!hurtsHere && touchesHarm(there) || isBad(comesDown(there))) {
				return true;
			}
		}
		return false;
	}

	private boolean isBad(Landing landing) {
		return switch (landing) {
			case SAFE -> false;
			case DEADLY -> !fallsHere;
			case HURTS -> !hurtsHere;
			case LAVA -> !body.isInLava();
			case DEEP_WATER -> avoidsWater;
		};
	}

	/** How far the body still gets when it takes this step and then lets go of the keys. */
	private static double slide(Player body) {
		double speed = body.getDeltaMovement().horizontalDistance();
		if (!body.onGround()) {
			return (speed + 0.026D) / (1.0D - 0.91D);
		}
		BlockPos ground = body.getOnPos();
		double grip = body.level().getBlockState(ground).getFriction(body.level(), ground, body);
		double push = body.getSpeed() * 0.216D / (grip * grip * grip);
		return (speed + push) / (1.0D - grip * 0.91D);
	}

	private static double leap(Player body, Gait gait) {
		float haste = Math.max(1.0F, body.getSpeed() / (body.isSprinting() ? RUNNING_SPEED : WALKING_SPEED));
		return haste * (gait == Gait.RUNNING_JUMP ? RUNNING_JUMP_BLOCKS : WALKING_JUMP_BLOCKS);
	}

	/** The deepest fall it lives through, counted as {@code LivingEntity.calculateFallDamage} does, armour left out. */
	private static double survivedFall(Player body) {
		double hurtPerBlock = body.getAttributeValue(Attributes.FALL_DAMAGE_MULTIPLIER);
		if (body.getAbilities().mayfly || hurtPerBlock <= 0.0D || body.getType().is(EntityTypeTags.FALL_DAMAGE_IMMUNE)
				|| body.hasEffect(MobEffects.SLOW_FALLING) || body.hasEffect(MobEffects.LEVITATION)) {
			return Double.POSITIVE_INFINITY;
		}
		double spareHealth = Math.max(0.0D, Math.ceil(body.getHealth() + body.getAbsorptionAmount()) - 1.0D);
		return Math.max(0.0D, body.getAttributeValue(Attributes.SAFE_FALL_DISTANCE) + spareHealth / hurtPerBlock - body.fallDistance);
	}

	/** What the body meets first when it comes down from there. */
	private Landing comesDown(AABB there) {
		double look = Math.min(survivedFallBlocks, DEEPEST_LOOK_BLOCKS);
		double ground = Double.NEGATIVE_INFINITY;
		VoxelShape carrying = null;
		for (VoxelShape shape : level.getBlockCollisions(body,
				new AABB(there.minX, there.minY - look, there.minZ, there.maxX, there.minY, there.maxZ))) {
			double top = Math.min(shape.max(Direction.Axis.Y), there.minY);
			if (top > ground) {
				ground = top;
				carrying = shape;
			}
		}
		int lowest = Mth.floor(Math.max(ground, there.minY - look));
		for (int y = Mth.floor(there.minY); y >= lowest; y--) {
			for (BlockPos pos : BlockPos.betweenClosed(Mth.floor(there.minX), y, Mth.floor(there.minZ),
					Mth.floor(there.maxX), y, Mth.floor(there.maxZ))) {
				FluidState fluid = level.getFluidState(pos);
				if (fluid.is(FluidTags.LAVA)) {
					return Landing.LAVA;
				}
				if (fluid.is(FluidTags.WATER)) {
					return y + fluid.getHeight(level, pos) - ground > body.getEyeHeight() ? Landing.DEEP_WATER : Landing.SAFE;
				}
			}
		}
		if (ground == Double.NEGATIVE_INFINITY) {
			return survivedFallBlocks == Double.POSITIVE_INFINITY && !isOverTheVoid(there) ? Landing.SAFE : Landing.DEADLY;
		}
		if (touchesHarm(there.move(0.0D, ground + SKIN_BLOCKS - there.minY, 0.0D))) {
			return Landing.HURTS;
		}
		return isStalagmite(carrying) ? onStalagmite(there.minY - ground) : Landing.SAFE;
	}

	private boolean isStalagmite(@Nullable VoxelShape carrying) {
		BlockState state = carrying != null ? level.getBlockState(BlockPos.containing(carrying.bounds().getCenter())) : null;
		return state != null && state.getBlock() instanceof PointedDripstoneBlock
				&& state.getValue(PointedDripstoneBlock.TIP_DIRECTION) == Direction.UP
				&& state.getValue(PointedDripstoneBlock.THICKNESS) == DripstoneThickness.TIP;
	}

	private Landing onStalagmite(double fallBlocks) {
		double unhurtBlocks = harmlessFallBlocks - STALAGMITE_EXTRA_BLOCKS;
		if (survivedFallBlocks == Double.POSITIVE_INFINITY || fallBlocks <= unhurtBlocks) {
			return Landing.SAFE;
		}
		double hurtingBlocks = (survivedFallBlocks - harmlessFallBlocks) / STALAGMITE_HURT_FACTOR;
		return fallBlocks > unhurtBlocks + hurtingBlocks ? Landing.DEADLY : Landing.HURTS;
	}

	/** No block in any column under the body: however lightly it falls, it ends below the world. */
	private boolean isOverTheVoid(AABB there) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int x = Mth.floor(there.minX); x <= Mth.floor(there.maxX); x++) {
			for (int z = Mth.floor(there.minZ); z <= Mth.floor(there.maxZ); z++) {
				// the highest block of the column may hang above the body
				int highest = Math.min(level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1, Mth.floor(there.minY));
				for (int y = highest; y >= level.getMinBuildHeight(); y--) {
					if (Heightmap.Types.MOTION_BLOCKING.isOpaque().test(level.getBlockState(pos.set(x, y, z)))) {
						return false;
					}
				}
			}
		}
		return true;
	}

	private boolean touchesHarm(AABB box) {
		for (BlockPos pos : BlockPos.betweenClosed(Mth.floor(box.minX), Mth.floor(box.minY - SOLE_BLOCKS), Mth.floor(box.minZ),
				Mth.floor(box.maxX), Mth.floor(box.maxY), Mth.floor(box.maxZ))) {
			if (hurts(pos, level.getBlockState(pos))) {
				return true;
			}
		}
		return false;
	}

	private boolean hurts(BlockPos pos, BlockState state) {
		if (state.isAir()) {
			return false;
		}
		// what a block of a mod says of itself, and those vanilla names one by one
		PathType said = state.getBlockPathType(level, pos, null);
		return state.getBlock() instanceof Portal
				|| said == PathType.LAVA || said == PathType.DAMAGE_FIRE || said == PathType.DAMAGE_OTHER
				|| said == PathType.DAMAGE_CAUTIOUS || state.getFluidState().is(FluidTags.LAVA)
				|| WalkNodeEvaluator.isBurningBlock(state) || state.is(Blocks.CACTUS)
				|| state.is(Blocks.SWEET_BERRY_BUSH) || state.is(Blocks.WITHER_ROSE);
	}
}
