package rotp.addons.heyya;

import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import rotp.core.api.overwrite.OperationSchema;
import rotp.core.api.overwrite.Refusal;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.overwrite.WriteRequest;

final class FortuneField extends LuckWrites {
    private static final String FIELD = "fortune_field";

    FortuneField() {
        super(FIELD, Set.of(SubjectRef.Kind.AREA), Map.of("bounty", OperationSchema.Intent.BENEFICIAL,
                "neutralize", OperationSchema.Intent.HOSTILE));
    }

    @Override WritePlan prepare(WriteRequest r, LivingEntity target) {
        if (r.route() != WriteRequest.Route.WORLD && r.route() != WriteRequest.Route.DOMAIN) {
            return new Refusal(Refusal.Code.WRONG_TARGET);
        }
        var area = (SubjectRef.Area) r.target();
        var tag = new CompoundTag();
        tag.putString("Channel", FIELD);
        tag.putString("Dimension", area.dimension().toString());
        tag.putLong("Origin", area.origin().asLong());
        tag.putDouble("Radius", r.tier().number("radius", r.tier().unrestricted() ? 12 : 8));
        long ticks = (long) r.tier().number("duration_ticks", r.tier().unrestricted() ? 3600 : 1200);
        var prior = active(r.level(), area.origin().getCenter());
        return ready(r, ticks, generation(prior), tag);
    }

    private static CompoundTag active(ServerLevel level, Vec3 at) {
        return top(level.getServer(), FIELD, level.dimension().location().toString(),
                row -> BlockPos.of(row.getLong("Origin")).closerToCenterThan(at, row.getDouble("Radius")));
    }

    static int bonus(ServerLevel level, Vec3 at) {
        var row = active(level, at);
        return row == null ? 0 : row.getString("Mode").equals("bounty") ? 1 : -1;
    }
}
