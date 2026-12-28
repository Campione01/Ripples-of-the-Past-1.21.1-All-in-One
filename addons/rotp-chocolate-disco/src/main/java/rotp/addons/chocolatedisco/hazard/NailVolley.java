package rotp.addons.chocolatedisco.hazard;

import static rotp.addons.chocolatedisco.hazard.HazardOverwrites.DIRECTION;
import static rotp.addons.chocolatedisco.hazard.HazardOverwrites.LIVE_NAILS;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.OverwriteLifecycle;
import rotp.core.api.overwrite.OverwriteProvider.ApplyResult;
import rotp.core.api.overwrite.Receipt;
import rotp.core.api.overwrite.Refusal;
import rotp.core.api.overwrite.Refusal.Code;
import rotp.core.api.overwrite.RestoreContext;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.overwrite.WriteRequest;

/** One release in native launch order. A second burst at the same point has a different membership. */
record NailVolley(UUID id, List<UUID> members) {
    CompoundTag save() {
        var tag = new CompoundTag();
        tag.putUUID("volley", id);
        for (int i = 0; i < members.size(); i++) tag.putUUID("nail" + i, members.get(i));
        return tag;
    }

    @Nullable
    static NailVolley load(CompoundTag tag) {
        if (!tag.hasUUID("volley")) return null;
        var members = new ArrayList<UUID>(3);
        for (int i = 0; i < 3; i++) {
            if (!tag.hasUUID("nail" + i)) return null;
            var member = tag.getUUID("nail" + i);
            if (members.contains(member)) return null;
            members.add(member);
        }
        return new NailVolley(tag.getUUID("volley"), List.copyOf(members));
    }

    static CompoundTag vector(Vec3 value) {
        var tag = new CompoundTag();
        tag.putDouble("x", value.x);
        tag.putDouble("y", value.y);
        tag.putDouble("z", value.z);
        return tag;
    }

    static Vec3 vector(CompoundTag tag) {
        return new Vec3(tag.getDouble("x"), tag.getDouble("y"), tag.getDouble("z"));
    }

    static WritePlan plan(WriteRequest request, CompoundTag data) {
        var level = request.level();
        if (request.route() != WriteRequest.Route.CROSSHAIR || !(request.target() instanceof SubjectRef.Entity ref)
                || !(request.parameters().inputs().get("destination") instanceof WriteRequest.Related point)
                || !(point.subject() instanceof SubjectRef.Area destination) || destination.field().isPresent()
                || !ref.dimension().equals(destination.dimension())) return new Refusal(Code.WRONG_TARGET);
        if (!(level.getEntity(ref.entityId()) instanceof IronNail selected) || selected.volley() == null) {
            return new Refusal(Code.TARGET_LOST);
        }
        var volley = selected.volley();
        if (volley.members.size() != 3 || !volley.members.contains(ref.entityId())) return new Refusal(Code.TARGET_LOST);
        var pos = destination.origin();
        if (!level.isInWorldBounds(pos) || !level.getWorldBorder().isWithinBounds(pos) || !level.hasChunkAt(pos)) {
            return new Refusal(Code.POSITION_UNSAFE);
        }
        double radius = Math.min(8, request.tier().number("radius", 8));
        if (radius <= 0) return new Refusal(Code.LIMIT_REACHED);
        var participants = new ArrayList<WritePlan.Participant>(3);
        var velocities = new ListTag();
        for (var id : volley.members) {
            if (!(level.getEntity(id) instanceof IronNail nail) || !volley.equals(nail.volley())
                    || !nail.isAlive() || nail.tickCount > nail.ticksLifespan()) return new Refusal(Code.TARGET_LOST);
            if (nail.distanceToSqr(request.writer()) > radius * radius) return new Refusal(Code.OUT_OF_REACH);
            Vec3 direction = Vec3.atCenterOf(pos).subtract(nail.position()).normalize();
            Vec3 before = nail.getDeltaMovement();
            if (direction.lengthSqr() == 0 || !(before.lengthSqr() > 0) || !Double.isFinite(before.lengthSqr())) {
                return new Refusal(Code.POSITION_UNSAFE);
            }
            var row = new CompoundTag();
            row.put("before", vector(before));
            row.put("after", vector(direction.scale(before.length())));
            velocities.add(row);
            var subject = new SubjectRef.Entity(SubjectRef.Kind.PROJECTILE, ref.dimension(), id);
            participants.add(new WritePlan.Participant(subject, DIRECTION, volley.id + "/" + nail.generation(),
                    OptionalLong.empty()));
        }
        data.put("burst", volley.save());
        data.put("velocities", velocities);
        return HazardOverwrites.ready(request, 0, participants, data);
    }

    static ApplyResult apply(ApplyContext context, CompoundTag data) {
        var volley = load(data.getCompound("burst"));
        if (volley == null || context.expiresAt().isPresent()) return new Refusal(Code.CONFLICT);
        var active = context.request().server().overworld().getData(LIVE_NAILS);
        UUID record = context.recordId();
        if (active.contains(record.toString())) return new Refusal(Code.ALREADY_EXISTS);
        var shots = new ArrayList<IronNail>(3);
        var pending = new CompoundTag();
        for (var id : volley.members) {
            if (!(context.request().level().getEntity(id) instanceof IronNail nail)
                    || !volley.equals(nail.volley()) || !nail.isAlive()) return new Refusal(Code.TARGET_LOST);
            shots.add(nail);
            pending.putBoolean(id.toString(), true);
        }
        var velocities = data.getList("velocities", Tag.TAG_COMPOUND);
        var receipt = new Receipt(1, data);
        try {
            for (int i = 0; i < shots.size(); i++) {
                shots.get(i).turn(record, vector(velocities.getCompound(i).getCompound("after")));
            }
            active.put(record.toString(), pending);
            return receipt;
        } catch (RuntimeException failure) {
            for (var nail : shots.reversed()) nail.undoTurn(record);
            throw failure;
        }
    }

    // Called only on destructive removal. An unloaded nail keeps its slot until it actually returns.
    static void spent(ServerLevel level, UUID nail, Set<UUID> records) {
        var active = level.getServer().overworld().getExistingDataOrNull(LIVE_NAILS);
        if (active == null) return;
        for (var record : List.copyOf(records)) {
            String key = record.toString();
            var pending = active.getCompound(key);
            if (!pending.contains(nail.toString())) continue;
            pending.remove(nail.toString());
            if (pending.isEmpty()) {
                active.remove(key);
                OverwriteLifecycle.complete(level.getServer(), HazardOverwrites.HANDLER, record);
            }
        }
    }

    static RestoreOutcome process(ServerLevel level, RestoreContext context, CompoundTag data, boolean undo) {
        var volley = load(data.getCompound("burst"));
        if (volley == null || context.participants().size() != 3 || context.expiresAt().isPresent()
                || data.getList("velocities", Tag.TAG_COMPOUND).size() != 3) return RestoreOutcome.CONFLICT;
        UUID record = context.recordId();
        var active = context.server().overworld().getExistingDataOrNull(LIVE_NAILS);
        if (active == null || !active.contains(record.toString())) return RestoreOutcome.FINISHED;
        var pending = active.getCompound(record.toString());
        var survivors = new ArrayList<IronNail>(3);
        boolean owned = false;
        for (int i = 0; i < 3; i++) {
            var id = volley.members.get(i);
            var participant = context.participants().get(i);
            var expected = new SubjectRef.Entity(SubjectRef.Kind.PROJECTILE, level.dimension().location(), id);
            if (!expected.equals(participant.subject()) || !DIRECTION.equals(participant.conflictKey())
                    || !participant.generation().startsWith(volley.id + "/")) return RestoreOutcome.CONFLICT;
            if (!pending.contains(id.toString())) continue;
            var entity = level.getEntity(id);
            if (entity == null) return RestoreOutcome.UNAVAILABLE;
            if (!(entity instanceof IronNail nail) || !volley.equals(nail.volley())) {
                return RestoreOutcome.CONFLICT;
            }
            if (nail.isAlive()) {
                owned |= nail.owns(record);
                survivors.add(nail);
            }
        }
        if (!undo && owned) return RestoreOutcome.ACTIVE;
        for (var nail : survivors) nail.undoTurn(record);
        active.remove(record.toString());
        if (survivors.isEmpty()) return RestoreOutcome.FINISHED;
        return owned ? RestoreOutcome.RESTORED : RestoreOutcome.SUPERSEDED;
    }
}
