package rotp.addons.chocolatedisco;

import java.util.List;
import java.util.OptionalLong;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import rotp.core.api.entity.BossLikeEntities;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.Receipt;
import rotp.core.api.overwrite.Refusal;
import rotp.core.api.overwrite.Refusal.Code;
import rotp.core.api.overwrite.RestoreContext;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.overwrite.WriteRequest;
import rotp.core.api.world.FinishedChunks;

/** The peak grant moves one marked mob between cells of the same active grid. */
final class GridTransfer {
    private static final String LAST = "rotp_chocolatedisco:transfer";
    private static final int COOLDOWN = 15 * 20;

    private GridTransfer() {}

    static boolean ground(ServerLevel level, BlockPos pos) {
        return level.isInWorldBounds(pos) && level.getWorldBorder().isWithinBounds(pos)
                && FinishedChunks.areReadyForCollision(level, pos, pos)
                && !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
    }

    static Vec3 surface(ServerLevel level, BlockPos pos) {
        return Vec3.atBottomCenterOf(pos).add(0, level.getBlockState(pos).getCollisionShape(level, pos)
                .max(Direction.Axis.Y), 0);
    }

    private static boolean safe(ServerLevel level, Mob mob, Vec3 point) {
        var box = mob.getBoundingBox().move(point.subtract(mob.position()));
        BlockPos min = BlockPos.containing(box.minX, box.minY, box.minZ);
        BlockPos max = BlockPos.containing(box.maxX, box.maxY, box.maxZ);
        return level.isInWorldBounds(min) && level.isInWorldBounds(max)
                && FinishedChunks.areReadyForCollision(level, min, max)
                && level.getWorldBorder().isWithinBounds(box) && level.noCollision(mob, box);
    }

    // The top of an open trapdoor or a ladder lies outside a narrow body. Something has to be under its feet.
    private static boolean supported(ServerLevel level, Mob mob, Vec3 point) {
        var box = mob.getBoundingBox().move(point.subtract(mob.position()));
        return !level.noCollision(mob, box.move(0, -1.0E-3, 0));
    }

    // A teleport carries riders along without their own clearance check, and a rider snaps back to its mount.
    private static boolean riding(Mob mob) {
        return mob.isPassenger() || mob.isVehicle();
    }

    @Nullable
    static Refusal prepare(WriteRequest request, LivingEntity owner, List<WritePlan.Participant> group, CompoundTag data) {
        if (!request.tier().unrestricted() && !request.tier().gates().getOrDefault("transfer", false)) {
            return new Refusal(Code.COMPLETE_REQUIRED);
        }
        long cooldown = owner.getExistingData(ChocolateDiscoAddon.NEXT_TRANSFER).orElse(0L);
        if (cooldown > request.gameTime()) return new Refusal(Code.LIMIT_REACHED);
        ServerLevel level = request.level();
        var related = (WriteRequest.Related) request.parameters().inputs().get("mob");
        if (!(related.subject() instanceof SubjectRef.Entity body) || body.kind() != SubjectRef.Kind.MOB
                || !body.dimension().equals(level.dimension().location())
                || !(level.getEntity(body.entityId()) instanceof Mob mob) || !mob.isAlive()
                || BossLikeEntities.is(mob) || riding(mob)) return new Refusal(Code.WRONG_TARGET);
        var grid = DiscoView.grid(owner);
        BlockPos dest = BlockPos.of(data.getLong("Destination"));
        int source = grid.cellAt(mob.blockPosition());
        int target = grid.cellAt(dest);
        if (source < 0 || target < 0 || source == target || grid.suppressed()) return new Refusal(Code.WRONG_TARGET);
        Vec3 point = surface(level, dest);
        if (!safe(level, mob, point) || !supported(level, mob, point)) return new Refusal(Code.POSITION_UNSAFE);
        data.putUUID("Mob", mob.getUUID());
        data.putLong("PreviousCooldown", cooldown);
        data.putDouble("X", mob.getX());
        data.putDouble("Y", mob.getY());
        data.putDouble("Z", mob.getZ());
        data.putDouble("ExitY", point.y);
        data.putInt("Source", source);
        data.putInt("Target", target);
        group.add(new WritePlan.Participant(body, GridProvider.id("grid/move"),
                mob.getUUID() + "/" + mob.blockPosition().asLong(), OptionalLong.empty()));
        return null;
    }

    static Receipt apply(ApplyContext context, CompoundTag data) {
        ServerLevel level = context.request().level();
        var owner = (LivingEntity) level.getEntity(data.getList("Grids", Tag.TAG_COMPOUND).getCompound(0).getUUID("User"));
        var mob = (Mob) level.getEntity(data.getUUID("Mob"));
        BlockPos dest = BlockPos.of(data.getLong("Destination"));
        move(mob, surface(level, dest));
        mob.getPersistentData().putUUID(LAST, context.recordId());
        owner.setData(ChocolateDiscoAddon.NEXT_TRANSFER, context.gameTime() + COOLDOWN);
        DiscoView.grid(owner).flash(data.getInt("Source"), data.getInt("Target"));
        return new Receipt(1, data);
    }

    private static void move(Mob mob, Vec3 point) {
        mob.getNavigation().stop();
        mob.teleportTo(point.x, point.y, point.z);
    }

    static RestoreOutcome resolve(ServerLevel level, RestoreContext context, CompoundTag data, boolean undo) {
        if (!(level.getEntity(data.getUUID("Mob")) instanceof Mob mob)) return RestoreOutcome.UNAVAILABLE;
        if (!mob.isAlive() || !mob.getPersistentData().hasUUID(LAST)) return RestoreOutcome.FINISHED;
        BlockPos dest = BlockPos.of(data.getLong("Destination"));
        if (!context.recordId().equals(mob.getPersistentData().getUUID(LAST))
                || !mob.blockPosition().equals(BlockPos.containing(dest.getX(), data.getDouble("ExitY"), dest.getZ()))) {
            return RestoreOutcome.SUPERSEDED;
        }
        if (!undo) return RestoreOutcome.ACTIVE;
        var old = new Vec3(data.getDouble("X"), data.getDouble("Y"), data.getDouble("Z"));
        if (!level.hasChunkAt(BlockPos.containing(old))) return RestoreOutcome.UNAVAILABLE;
        if (riding(mob) || !safe(level, mob, old)) return RestoreOutcome.CONFLICT;
        move(mob, old);
        mob.getPersistentData().remove(LAST);
        if (context.reason() == RestoreContext.Reason.CLEANUP) {
            var owner = level.getEntity(data.getList("Grids", Tag.TAG_COMPOUND).getCompound(0).getUUID("User"));
            if (owner != null && owner.getExistingData(ChocolateDiscoAddon.NEXT_TRANSFER).orElse(0L)
                    == context.createdAt() + COOLDOWN) {
                owner.setData(ChocolateDiscoAddon.NEXT_TRANSFER, data.getLong("PreviousCooldown"));
            }
        }
        return RestoreOutcome.RESTORED;
    }
}
