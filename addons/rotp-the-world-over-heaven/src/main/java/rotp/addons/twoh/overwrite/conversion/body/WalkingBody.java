package rotp.addons.twoh.overwrite.conversion.body;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import rotp.addons.twoh.overwrite.conversion.WholeBlock;
import rotp.addons.twoh.overwrite.conversion.WholeBlock.Part;

/**
 * One being that walks about as a block, for as long as it is loaded. When it stands still it settles: then the world has the
 * block, and this only knows where. Both sides.
 */
public final class WalkingBody {
    /** How much later than the server a player may see it, there and back. */
    private static final int REMEMBERED_TICKS = 40;
    /** How long a client may take to draw the chunk anew in which its block has come to stand. */
    private static final int DRAWN_AFTER_TICKS = 5;
    // How far a settled being may be from the middle of the floor of its cell, in blocks. What holds it can be lower than a whole block.
    private static final double ASIDE = 0.05;
    private static final double ABOVE = 0.05;
    private static final double BELOW = 0.25;

    final LivingEntity being;
    final BodyRest rest = new BodyRest();
    final BodyChest chest;
    private WalkingForm form;
    private boolean solid;
    /** Whether things lie in its block, as {@link BodyChest#holds} says. */
    private boolean box;
    /** To which side its block stands; null until it has come to stand anyhow. */
    @Nullable private Direction front;
    private List<Part> parts;
    private List<BlockPos> cells;
    private int ticksInWorld;
    /** Where it was at the end of the last ticks, the newest first. */
    private final Deque<Vec3> trail = new ArrayDeque<>();
    /** Who has stood on it, and may have left it since. */
    final Set<Entity> riders = new HashSet<>();
    /** Who is mining it, and how much of it he has done, 1 = all. */
    final Map<ServerPlayer, Float> miners = new LinkedHashMap<>();
    /** Its end has been shown and heard already. */
    boolean brokenAloud;
    int ticksToNextFire;

    WalkingBody(LivingEntity being, WalkingForm form) {
        this.being = being;
        chest = new BodyChest(being);
        take(form);
        if (form.settled() == null) front = null;
        remember();
    }

    /** It is the same block, and has settled, has gone on, or has changed in its cell. */
    void take(WalkingForm now) {
        form = now;
        solid = BodyShape.isSolid(now.block());
        box = BodyChest.holds(now.block());
        front = BodyShape.front(now.block());
        parts = WholeBlock.parts(BlockPos.ZERO, now.block());
        cells = now.cells();
    }

    private void turn() {
        if (settled() != null) return;
        Direction side = BodyShape.side(front, being);
        if (side == front) return;
        front = side;
        parts = WholeBlock.parts(BlockPos.ZERO, BodyShape.turned(form.block(), side));
    }

    public LivingEntity being() {
        return being;
    }

    WalkingForm form() {
        return form;
    }

    /** The world has shown its end and let it be heard. */
    public void heardBreaking() {
        brokenAloud = true;
    }

    /** Whether a being at this place has not left this cell. */
    public static boolean isAt(BlockPos cell, double x, double y, double z) {
        return Math.abs(x - cell.getX() - 0.5) <= ASIDE && Math.abs(z - cell.getZ() - 0.5) <= ASIDE
                && y <= cell.getY() + ABOVE && y >= cell.getY() - BELOW;
    }

    /** The cell its block stands in as a real one, while the being is still there; null while it walks. */
    @Nullable
    BlockPos settled() {
        BlockPos cell = form.settled();
        return cell != null && isAt(cell, being.getX(), being.getY(), being.getZ()) ? cell : null;
    }

    /** Whether a part of its settled block belongs into this cell. */
    public boolean isSettledIn(BlockPos cell) {
        return cells.contains(cell);
    }

    /** Whether its settled block stands in all of its cells. */
    public boolean isWhole() {
        Level level = being.level();
        for (BlockPos cell : cells) {
            if (!level.getBlockState(cell).is(form.block().getBlock())) return false;
        }
        return !cells.isEmpty();
    }

    /** Whether the world has its block and does everything a block does. The bearer's own client never has it. */
    public boolean isInWorld() {
        return settled() != null && isWhole();
    }

    /** Whether whoever leans against it may still have to give way to its block. Each side finds that out for those it moves. */
    boolean hasJustSettled() {
        return ticksInWorld <= 1 && isInWorld();
    }

    /** Whether the world has had its block long enough for a client to draw it there. Client side. */
    public boolean isDrawnByWorld() {
        return ticksInWorld > DRAWN_AFTER_TICKS && isInWorld();
    }

    /** Its block as it stands now, the front to where the being looks. */
    public BlockState block() {
        return parts.getFirst().state();
    }

    /** All of that block, a door with its upper half, by the cells counted from the one at its feet. */
    public List<Part> parts() {
        return parts;
    }

    boolean isBox() {
        return box;
    }

    boolean isThere() {
        return being.isAlive() && !being.isRemoved() && !being.isSpectator();
    }

    /** Whether others stand on it and run against it now. On a settled one they stand as on any block. */
    public boolean holdsOthersUp() {
        return solid && isThere() && !isInWorld();
    }

    /** Whether this entity is within its cell of the world and does not get out of that, because its block is solid. */
    public boolean encloses(Entity entity) {
        return solid && isInWorld() && fills().intersects(entity.getBoundingBox());
    }

    AABB box() {
        return being.getBoundingBox();
    }

    /** What its settled block takes up in each of its cells. */
    List<AABB> boxesInWorld() {
        Level level = being.level();
        return cells.stream().map(cell -> level.getBlockState(cell).getCollisionShape(level, cell).move(cell.getX(), cell.getY(), cell.getZ()))
                .filter(shape -> !shape.isEmpty()).map(VoxelShape::bounds).toList();
    }

    /** The middle of the floor of its block. A settled one stands on that of its cell, its being perhaps on something a little lower. */
    public Vec3 feet(float partialTick) {
        BlockPos cell = settled();
        return cell == null ? being.getPosition(partialTick) : Vec3.atBottomCenterOf(cell);
    }

    /** From where its top is counted for those who stand on it: a block of the world is as high as that is. */
    Vec3 footing() {
        return isInWorld() ? Vec3.atBottomCenterOf(form.settled()) : being.position();
    }

    /** The whole cell it fills, wherever between the cells of the world that is. */
    AABB fills() {
        Vec3 feet = feet(1);
        return new AABB(feet.x - 0.5, feet.y, feet.z - 0.5, feet.x + 0.5, feet.y + 1, feet.z + 0.5);
    }

    /** The cell of the world most of it is in: where its block is asked about the world, and where lies what it leaves. */
    public BlockPos cell() {
        return cell(being);
    }

    /** The same for one that only looks like a block. */
    public static BlockPos cell(Entity being) {
        return BlockPos.containing(being.getX(), being.getY() + 0.5, being.getZ());
    }

    void remember() {
        trail.addFirst(being.position());
        if (trail.size() > REMEMBERED_TICKS) trail.removeLast();
        ticksInWorld = isInWorld() ? ticksInWorld + 1 : 0;
        turn();
    }

    /** Whether somebody with these feet stood on it at some time in the last ticks. */
    boolean carriedLately(AABB feet, double slack) {
        AABB box = box();
        return passedLately(new AABB(box.minX, box.maxY, box.minZ, box.maxX, box.maxY, box.maxZ),
                new AABB(feet.minX, feet.minY, feet.minZ, feet.maxX, feet.minY, feet.maxZ), slack);
    }

    /** Whether it was beside or in this box at some time in the last ticks. */
    boolean touchedLately(AABB box, double slack) {
        return passedLately(box(), box, slack);
    }

    /** Between two ticks it was everywhere on its way. */
    private boolean passedLately(AABB part, AABB other, double slack) {
        Vec3 now = being.position();
        AABB later = part;
        for (Vec3 at : trail) {
            AABB earlier = part.move(at.subtract(now));
            if (earlier.minmax(later).inflate(slack).intersects(other)) return true;
            later = earlier;
        }
        return false;
    }
}
