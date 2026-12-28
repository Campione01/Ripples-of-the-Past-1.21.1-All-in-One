package rotp.addons.heyya;

import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.OverwriteProvider;
import rotp.core.api.overwrite.OverwriteProviders;
import rotp.core.api.overwrite.RestoreContext;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.TierView;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.overwrite.WriteRequest;

final class WriteFixture {
    static WriteRequest request(ServerPlayer writer, String path, String mode, LivingEntity target) {
        var kind = target == writer ? SubjectRef.Kind.SELF
                : target instanceof ServerPlayer ? SubjectRef.Kind.PLAYER : SubjectRef.Kind.MOB;
        var ref = new SubjectRef.Entity(kind, target.level().dimension().location(), target.getUUID());
        return request(writer, path, mode, ref, target == writer ? WriteRequest.Route.SELF : WriteRequest.Route.CONTACT,
                new TierView(Set.of(), Map.of(), Map.of(), false));
    }

    static WriteRequest request(ServerPlayer writer, String path, String mode, SubjectRef target,
            WriteRequest.Route route, TierView tier) {
        return new WriteRequest(writer.serverLevel(), writer, writer.level().getGameTime(),
                HeyYaMod.id("sbr/" + path), HeyYaMod.id(path), target, route,
                new WriteRequest.Parameters(0, mode, "", false, Map.of()), tier, WriteRequest.Evidence.NONE);
    }

    static OverwriteProvider provider(String path) {
        return OverwriteProviders.snapshot().find(HeyYaMod.id(path)).orElseThrow().provider();
    }

    static ApplyContext apply(WriteRequest request, WritePlan.Ready ready) {
        long now = request.gameTime();
        return new ApplyContext(request, UUID.randomUUID(), now, ready.durationTicks() == 0
                ? OptionalLong.empty() : OptionalLong.of(now + ready.durationTicks()), Optional.empty());
    }

    static RestoreContext undo(ApplyContext ctx, WritePlan.Ready ready) {
        var r = ctx.request();
        return new RestoreContext(r.server(), ctx.recordId(), r.writer().getUUID(), r.operationId(), r.handlerId(),
                ready.effective(), ready.participants(), ready.dependency(), ctx.gameTime(), ctx.expiresAt(),
                ctx.realmSession(), r.level().getGameTime(), Optional.of(r.writer()), RestoreContext.Reason.MANUAL);
    }

    private WriteFixture() {}
}
