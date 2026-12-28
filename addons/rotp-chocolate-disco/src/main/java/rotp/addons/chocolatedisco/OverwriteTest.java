package rotp.addons.chocolatedisco;

import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.OverwriteProvider;
import rotp.core.api.overwrite.OverwriteProviders;
import rotp.core.api.overwrite.Receipt;
import rotp.core.api.overwrite.RestoreContext;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.TierView;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.overwrite.WriteRequest;

/** Direct ABI fixture. The server has no TWOH host and spends no souls. */
public final class OverwriteTest {
    private OverwriteTest() {}

    public static ServerPlayer writer(GameTestHelper test) {
        UUID id = UUID.randomUUID();
        ServerLevel level = test.getLevel();
        ServerPlayer player = new FakePlayer(level, new GameProfile(id, "cd" + id.toString().substring(0, 8)));
        player.moveTo(test.absoluteVec(new Vec3(6.5, 2, 6.5)), 0, 0);
        level.addNewPlayer(player);
        return player;
    }

    public static SubjectRef.Entity subject(SubjectRef.Kind kind, Entity entity) {
        return new SubjectRef.Entity(kind, entity.level().dimension().location(), entity.getUUID());
    }

    public static SubjectRef.Area point(ServerLevel level, BlockPos pos) {
        return new SubjectRef.Area(level.dimension().location(), pos, Optional.empty());
    }

    public static TierView base() {
        return new TierView(Set.of(), Map.of(), Map.of("transfer", false), false);
    }

    public static WriteRequest request(ServerPlayer writer, String handler, String op, SubjectRef target,
            String option, double magnitude, Map<String, WriteRequest.Input> inputs, TierView tier, WriteRequest.Route route) {
        var params = new WriteRequest.Parameters(magnitude, option, "", false, inputs);
        Entity marked = target instanceof SubjectRef.Entity body ? writer.serverLevel().getEntity(body.entityId()) : null;
        var evidence = new WriteRequest.Evidence(
                route == WriteRequest.Route.MARK || route == WriteRequest.Route.DOMAIN
                        ? Optional.of(marked == null ? writer.getUUID() : marked.getUUID()) : Optional.empty(),
                route == WriteRequest.Route.CONTACT ? Optional.of(marked == null ? writer.position() : marked.position()) : Optional.empty(),
                route == WriteRequest.Route.DOMAIN ? Optional.of(UUID.randomUUID()) : Optional.empty(),
                Optional.empty());
        return new WriteRequest(writer.serverLevel(), writer, writer.serverLevel().getServer().overworld().getGameTime(),
                id("sbr/" + op), id(handler), target, route, params, tier, evidence);
    }

    static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(ChocolateDiscoAddon.MOD_ID, path);
    }

    public static OverwriteProvider provider(String handler) {
        return OverwriteProviders.find(id(handler)).orElseThrow().provider();
    }

    public static WritePlan.Ready ready(WriteRequest request) {
        var plan = provider(request.handlerId().getPath()).plan(request);
        if (plan instanceof WritePlan.Ready ready) return ready;
        throw new AssertionError(request.operationId() + " plan refused: " + plan);
    }

    public static Applied apply(WriteRequest request) {
        WritePlan.Ready ready = ready(request);
        var expiry = ready.durationTicks() == 0 ? OptionalLong.empty()
                : OptionalLong.of(request.gameTime() + ready.durationTicks());
        var context = new ApplyContext(request, UUID.randomUUID(), request.gameTime(), expiry,
                request.evidence().realmSession());
        var result = provider(request.handlerId().getPath()).apply(context, ready);
        if (!(result instanceof Receipt receipt)) throw new AssertionError(request.operationId() + " apply refused: " + result);
        var restore = new RestoreContext(request.server(), context.recordId(), request.writer().getUUID(),
                request.operationId(), request.handlerId(), ready.effective(), ready.participants(), ready.dependency(),
                context.gameTime(), expiry, context.realmSession(), context.gameTime(), Optional.of(request.writer()),
                RestoreContext.Reason.MANUAL);
        return new Applied(context, receipt, restore);
    }

    public record Applied(ApplyContext context, Receipt receipt, RestoreContext restoreContext) {
        public RestoreOutcome restore() {
            return provider(restoreContext.handlerId().getPath()).restore(restoreContext, receipt);
        }
    }
}
