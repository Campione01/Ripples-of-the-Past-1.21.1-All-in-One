package rotp.addons.sbrextras.overwrite;

import java.util.Map;
import java.util.Optional;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.PathfinderMob;
import rotp.addons.sbrextras.ExtrasConfig.Feature;
import rotp.addons.sbrextras.camp.CampEvents;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.OperationSchema;
import rotp.core.api.overwrite.Receipt;
import rotp.core.api.overwrite.Refusal;
import rotp.core.api.overwrite.RestoreContext;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.overwrite.WriteRequest;

final class CampHome extends ExtrasProvider {
    private static final String ANCHOR = CampEvents.HOME + ".origin";
    private static final String RECORD = CampEvents.HOME + ".write";

    CampHome() {
        super("camp_home", Feature.CAMP, OperationSchema.Kind.STATE, Map.of("", new OperationSchema.Mode(
                Set.of(SubjectRef.Kind.AREA), OperationSchema.Intent.NEUTRAL, OperationSchema.SelfAccess.DIRECT,
                Optional.empty(), Set.of(), Map.of("resident", new OperationSchema.Field(
                        OperationSchema.InputKind.SUBJECT, true, Optional.empty(), Set.of())))));
    }

    @Override
    protected WritePlan preview(WriteRequest request) {
        var related = (WriteRequest.Related) request.parameters().inputs().get("resident");
        if (!(related.subject() instanceof SubjectRef.Entity ref) || ref.kind() != SubjectRef.Kind.MOB
                || !ref.dimension().equals(request.target().dimension())
                || !(request.level().getEntity(ref.entityId()) instanceof PathfinderMob mob)
                || !mob.isAlive() || !mob.getTags().contains(CampEvents.RESIDENT)) {
            return new Refusal(Refusal.Code.WRONG_TARGET);
        }
        CompoundTag data = mob.getPersistentData();
        if (!data.contains(CampEvents.HOME)) return new Refusal(Refusal.Code.TARGET_LOST);
        long home = data.getLong(CampEvents.HOME);
        long anchor = data.contains(ANCHOR) ? data.getLong(ANCHOR) : home;
        BlockPos point = ((SubjectRef.Area) request.target()).origin();
        if (BlockPos.of(anchor).distSqr(point) > 12 * 12) return new Refusal(Refusal.Code.OUT_OF_REACH);

        CompoundTag tag = new CompoundTag();
        tag.putLong("anchor", anchor);
        tag.putLong("home", home);
        tag.putLong("center", mob.getRestrictCenter().asLong());
        tag.putInt("radius", (int) mob.getRestrictRadius());
        tag.putLong("point", point.asLong());
        if (data.hasUUID(RECORD)) tag.putUUID("previous", data.getUUID(RECORD));
        return ready(request, tag, participant(ref, "camp_home", tag.toString()));
    }

    @Override
    protected ApplyResult commit(ApplyContext context, WritePlan.Ready plan) {
        CompoundTag tag = plan.nativePlan();
        var ref = (SubjectRef.Entity) plan.participants().getFirst().subject();
        var mob = (PathfinderMob) context.request().level().getEntity(ref.entityId());
        var data = mob.getPersistentData();
        data.putLong(ANCHOR, tag.getLong("anchor"));
        data.putLong(CampEvents.HOME, tag.getLong("point"));
        data.putUUID(RECORD, context.recordId());
        mob.restrictTo(BlockPos.of(tag.getLong("point")), 12);
        return new Receipt(1, tag);
    }

    @Override
    protected RestoreOutcome undo(RestoreContext context, CompoundTag tag) {
        var ref = (SubjectRef.Entity) context.participants().getFirst().subject();
        var level = level(context, ref);
        if (level == null || !(level.getEntity(ref.entityId()) instanceof PathfinderMob mob)) {
            return RestoreOutcome.UNAVAILABLE;
        }
        if (!mob.isAlive() || !mob.getTags().contains(CampEvents.RESIDENT)) return RestoreOutcome.FINISHED;
        var data = mob.getPersistentData();
        if (!data.hasUUID(RECORD) || !data.getUUID(RECORD).equals(context.recordId())
                || data.getLong(CampEvents.HOME) != tag.getLong("point")
                || mob.getRestrictCenter().asLong() != tag.getLong("point") || mob.getRestrictRadius() != 12) {
            return RestoreOutcome.SUPERSEDED;
        }
        data.putLong(CampEvents.HOME, tag.getLong("home"));
        if (tag.hasUUID("previous")) {
            data.putUUID(RECORD, tag.getUUID("previous"));
        } else {
            data.remove(RECORD);
            data.remove(ANCHOR);
        }
        mob.restrictTo(BlockPos.of(tag.getLong("center")), tag.getInt("radius"));
        return RestoreOutcome.RESTORED;
    }
}
