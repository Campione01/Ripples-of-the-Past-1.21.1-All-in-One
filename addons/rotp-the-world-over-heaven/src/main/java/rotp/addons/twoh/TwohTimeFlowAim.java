package rotp.addons.twoh;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.net.TimeFlowAimPayloads.Reply;
import rotp.addons.twoh.net.TimeFlowAimPayloads.Request;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.timeflow.TwohTimeFlow;
import rotp.addons.twoh.timeflow.TwohTimeFlow.Selection;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;

/** Shows where an area time flow would land while he looks for its place, and writes it at the block he clicks. */
public final class TwohTimeFlowAim {
    private TwohTimeFlowAim() {}

    static void receive(Player sender, Request request) {
        if (!(sender instanceof ServerPlayer player)) return;
        boolean admitted = request.nonce() == null ? TwohOverwriteSession.acceptRequest(player)
                : TwohOverwriteSession.acceptRequest(player, request.nonce());
        if (!admitted) return;
        Reply reply = aim(player, request);
        if (player.connection.hasChannel(Reply.TYPE)) PacketDistributor.sendToPlayer(player, reply);
    }

    static Reply aim(ServerPlayer player, Request request) {
        var spec = TwohOverwriteRuntime.state(player).aimedFlow;
        var dimension = player.serverLevel().dimension();
        if (spec == null) {
            return new Reply(request, Code.WRONG_TARGET, dimension.location(), null, 0, 0, 0);
        }
        BlockPos hit = hit(eye(player));
        if (hit == null) {
            return new Reply(request, Code.OUT_OF_REACH, dimension.location(), null, spec.radiusChunks(), spec.multiplier(), 0);
        }
        var aimed = new Selection(spec, dimension, new ChunkPos(hit), TwohTimeFlow.session(player, spec), hit);
        var quote = TwohTimeFlow.quote(player, aimed);
        if (request.write() && quote.code() == Code.OK) TwohOverwriteCharges.speak(player, aimed);
        return new Reply(request, quote.code(), dimension.location(), quote.code() == Code.OK ? hit : null,
                spec.radiusChunks(), spec.multiplier(), quote.souls());
    }

    /** Where he looks from. While his Stand is away he looks himself: it comes with the press. */
    private static Entity eye(ServerPlayer player) {
        var stand = TwohOverwriteRuntime.standFor(player);
        return stand != null && !stand.isRemoved() && stand.level() == player.level() && stand.isManuallyControlled()
                ? stand : player;
    }

    private static @Nullable BlockPos hit(Entity eye) {
        var start = eye.getEyePosition();
        var end = start.add(eye.getViewVector(1).scale(TwohRaycast.POSITION_RANGE));
        var result = TwohRaycast.loadedBlocks(eye.level()).clip(
                new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, eye));
        return result.getType() == HitResult.Type.BLOCK ? result.getBlockPos().immutable() : null;
    }

    public static boolean reaches(ServerPlayer player, Selection selected) {
        BlockPos hit = selected.aimedAt();
        var level = player.serverLevel();
        return hit != null && selected.spec().scope() == Scope.AREA
                && new ChunkPos(hit).equals(selected.center()) && level.isInWorldBounds(hit)
                && level.getWorldBorder().isWithinBounds(hit) && level.hasChunkAt(hit)
                && new AABB(hit).distanceToSqr(eye(player).getEyePosition())
                        <= TwohRaycast.POSITION_RANGE * TwohRaycast.POSITION_RANGE;
    }
}
