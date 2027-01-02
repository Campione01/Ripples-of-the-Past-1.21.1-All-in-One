package rotp.addons.oasis.ground;

import java.util.function.BooleanSupplier;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.attachment.IAttachmentHolder;
import net.neoforged.neoforge.attachment.IAttachmentSerializer;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.OasisSpec;

/**
 * What the soft ground is to one body: nothing at all to its wearer while he dives and to whoever is held down, a floor half a
 * body deeper to everybody else. The server keeps one for each body it lets in; the client of a player keeps his own.
 *
 * <p>It is saved with the body. Whoever is loaded with one was in the ground when the world went, and is brought up.</p>
 */
public final class Sunken {
    /** How the ground gives way. */
    public enum Way { DIVER, WAIST, HELD }

    /** WAIST: how far down it takes a body. */
    public enum Depth {
        /** The wearer's own side in his domain: a little, and they walk and jump as ever. */
        OWN_SIDE,
        WAIST,
        /** Until the eyes are just under. */
        OVER_HEAD;

        /** In blocks below the surface, for the body as it stands now. */
        public double blocks(LivingEntity body) {
            return switch (this) {
                case OWN_SIDE -> OasisSpec.DOMAIN_OWN_SIDE_BLOCKS;
                case WAIST -> Math.min(OasisSpec.SINK_MAX_BLOCKS, body.getBbHeight() * OasisSpec.SINK_SHARE_OF_HEIGHT);
                case OVER_HEAD -> body.getEyeHeight() + OasisSpec.DOMAIN_UNDER_BLOCKS;
            };
        }
    }

    private static final double EPSILON = 2.0E-3;

    final LivingEntity body;
    Way way = Way.WAIST;
    HardLand land = HardLand.NONE;
    /** WAIST: whether the ground still takes the body down; else it is coming up. */
    boolean down = true;
    Depth limit = Depth.WAIST;
    /** Server, WAIST: whose ground it is. */
    @Nullable LivingEntity by;
    /** WAIST: the top of the ground round the body, and how low its feet may come. NaN where nothing gives way. */
    private double surfaceY = Double.NaN;
    private double floorY = Double.NaN;
    /** The last place where the body stood outside the ground. */
    @Nullable Vec3 lastFree;
    int risingTicks;
    /** DIVER: it is his domain he dives in, and he carries no round with him. */
    boolean inDomain;
    /** Loaded or rewound: the body carried the soft ground itself. */
    boolean wasDiver;
    /** HELD: whether whoever holds the body still does. */
    @Nullable BooleanSupplier holder;
    /** HELD: where the body goes when it is let go below that; null if any free place will do. */
    @Nullable Vec3 home;
    /** HELD: where the feet are taken, and how fast. */
    Vec3 heldTo;
    double heldBlocksPerTick = Double.MAX_VALUE;
    /** Which protected land the player's client knows of, and as of which change of it. */
    @Nullable HardLand toldLand;
    int toldChanges;

    private Vec3 askedAt = Vec3.ZERO;
    private double askedHeight = -1;
    private long askedTick = Long.MIN_VALUE;
    private boolean insideThen;

    public Sunken(LivingEntity body) {
        this.body = body;
        this.heldTo = body.position();
    }

    @Nullable
    public static Sunken find(LivingEntity body) {
        return body.hasData(OasisAddon.SUNKEN) ? body.getData(OasisAddon.SUNKEN) : null;
    }

    public Way way() {
        return way;
    }

    public boolean goesDown() {
        return down;
    }

    public HardLand land() {
        return land;
    }

    /** Whether any part of the body is in soft ground now. Asked for every block of a step, so the last answer is kept. */
    public boolean isInside() {
        long tick = body.level().getGameTime();
        if (tick != askedTick || askedHeight != body.getBbHeight() || !askedAt.equals(body.position())) {
            insideThen = SoftGround.touches(body.level(), body.getBoundingBox(), land);
            askedAt = body.position();
            askedHeight = body.getBbHeight();
            askedTick = tick;
        }
        return insideThen;
    }

    /** The wearer goes down by sneaking and stays in the ground until he has swum out of it. */
    public boolean dives() {
        return way == Way.DIVER && (body.isShiftKeyDown() || isInside());
    }

    /** How deep the feet are below the surface; 0 on it, in the air and for a diver. */
    public double depth() {
        return way != Way.WAIST || Double.isNaN(surfaceY) ? 0 : Math.max(0, surfaceY - body.getY());
    }

    /** Whether it sticks: it walks slowly and cannot jump. */
    public boolean sticks() {
        return depth() > 0 && limit != Depth.OWN_SIDE;
    }

    /** Whether it has nothing but ground before its eyes and its mouth. Not for a diver, nor for whoever a hand holds. */
    public boolean eyesUnder() {
        return way == Way.WAIST && !Double.isNaN(surfaceY) && body.getEyeY() < surfaceY;
    }

    // Whoever is deeper than the ground takes him now is still in it, and has to find its surface above him. In a cave below it
    // he is not.
    private double reach() {
        double taken = limit.blocks(body);
        double deep = depth();
        return deep > taken && isInside() ? deep : taken;
    }

    /**
     * One tick of sinking or rising, for whoever moves the body: the server for a creature, his own client for a player.
     *
     * @param depth where to, in blocks below the surface
     */
    public void settle(double depth) {
        findSurface(reach());
        if (Double.isNaN(surfaceY)) {
            return;
        }
        double now = depth();
        double allowed = now < depth ? Math.min(depth, now + OasisSpec.SINK_BLOCKS_PER_TICK)
                : Math.max(depth, now - OasisSpec.RISE_BLOCKS_PER_TICK);
        floorY = surfaceY - allowed;
        double lift = floorY - body.getY();
        if (lift > 0) {
            AABB lifted = body.getBoundingBox().move(0, lift, 0);
            if (body.level().noCollision(body, lifted)) {
                body.setPos(body.getX(), floorY, body.getZ());
            }
        }
    }

    /** Server, for a player: his client sinks him, and the server never holds him higher than that. */
    void followClient() {
        double reach = reach();
        findSurface(reach);
        if (!Double.isNaN(surfaceY)) {
            floorY = surfaceY - reach - OasisSpec.SINK_BLOCKS_PER_TICK;
        }
    }

    /** One tick of being held, for whoever moves the body, before it moves: anew each time, so no fall gathers in it. */
    void pull() {
        Vec3 way = heldTo.subtract(body.position());
        double length = way.length();
        body.setDeltaMovement(length > heldBlocksPerTick ? way.scale(heldBlocksPerTick / length) : way);
        body.resetFallDistance();
    }

    private void findSurface(double reach) {
        double before = surfaceY;
        surfaceY = SoftGround.surface(body.level(), body.getBoundingBox(), reach + OasisSpec.SINK_BLOCKS_PER_TICK, land);
        if (Double.isNaN(surfaceY)) {
            // Something hard carries him from here on. He keeps the depth he has, or he would be stuck in it.
            boolean stillIn = !Double.isNaN(before) && before > body.getY() + EPSILON && isInside();
            surfaceY = stillIn ? before : Double.NaN;
            floorY = stillIn ? Math.min(floorY, body.getY()) : Double.NaN;
        }
    }

    /** What this body feels of a block. */
    public VoxelShape feel(BlockState state, BlockGetter level, BlockPos pos, VoxelShape own) {
        if (way == Way.WAIST) {
            if (Double.isNaN(floorY) || pos.getY() + own.max(Direction.Axis.Y) > surfaceY + EPSILON) {
                return own;
            }
            double kept = floorY - pos.getY();
            if (kept >= own.max(Direction.Axis.Y) || !SoftGround.isSoft(level, pos, state, land)) {
                return own;
            }
            double least = own.min(Direction.Axis.Y) + SoftGround.UNDERSIDE_BLOCKS;
            if (kept < least && !restsOnMore(level, pos, own)) {
                if (least >= own.max(Direction.Axis.Y)) {
                    return own;
                }
                kept = least;
            }
            return kept <= 0 ? Shapes.empty() : Shapes.join(own, Shapes.box(0, 0, 0, 1, Math.min(kept, 1), 1), BooleanOp.AND);
        }
        return (way == Way.HELD || dives()) && SoftGround.isSoft(level, pos, state, land) ? Shapes.empty() : own;
    }

    // Whether the ground goes on below this block without a gap. If not, it is a floor, and nobody sinks through a floor.
    private static boolean restsOnMore(BlockGetter level, BlockPos pos, VoxelShape own) {
        if (own.min(Direction.Axis.Y) > EPSILON) {
            return false;
        }
        BlockPos below = pos.below();
        // A post under a floor is no ground.
        return Block.isFaceFull(level.getBlockState(below).getCollisionShape(level, below), Direction.UP);
    }

    /** Saved are the fact, whether it was the wearer in the round he carries with him, and where the body last stood free. */
    public static final class Serializer implements IAttachmentSerializer<CompoundTag, Sunken> {
        private static final String DIVER = "Diver";
        private static final String FREE_X = "FreeX";
        private static final String FREE_Y = "FreeY";
        private static final String FREE_Z = "FreeZ";

        @Override
        public CompoundTag write(Sunken sunken, HolderLookup.Provider registries) {
            CompoundTag tag = new CompoundTag();
            tag.putBoolean(DIVER, sunken.way == Way.DIVER && !sunken.inDomain);
            if (sunken.lastFree != null) {
                tag.putDouble(FREE_X, sunken.lastFree.x);
                tag.putDouble(FREE_Y, sunken.lastFree.y);
                tag.putDouble(FREE_Z, sunken.lastFree.z);
            }
            return tag;
        }

        @Override
        public Sunken read(IAttachmentHolder holder, CompoundTag tag, HolderLookup.Provider registries) {
            Sunken sunken = new Sunken((LivingEntity) holder);
            sunken.down = false;
            sunken.wasDiver = tag.getBoolean(DIVER);
            if (tag.contains(FREE_X)) {
                sunken.lastFree = new Vec3(tag.getDouble(FREE_X), tag.getDouble(FREE_Y), tag.getDouble(FREE_Z));
            }
            return sunken;
        }
    }
}
