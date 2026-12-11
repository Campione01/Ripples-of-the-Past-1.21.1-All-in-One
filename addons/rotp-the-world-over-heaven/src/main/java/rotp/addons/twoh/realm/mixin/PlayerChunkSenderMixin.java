package rotp.addons.twoh.realm.mixin;

import java.util.ArrayList;
import java.util.List;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.PlayerChunkSender;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.twoh.realm.RealmArrivalChunks.ChunkSender;

@Mixin(PlayerChunkSender.class)
public abstract class PlayerChunkSenderMixin implements ChunkSender {
    @Shadow @Final private LongSet pendingChunks;
    @Shadow private float batchQuota;
    @Shadow public abstract void markChunkPendingToSend(LevelChunk chunk);
    @Unique private Arrival twoh$arrival;

    @Override
    public void twoh$prioritizeArrival(Arrival arrival) {
        twoh$arrival = arrival;
    }

    @Override
    public void twoh$cancelArrival(Arrival arrival) {
        if (twoh$arrival == arrival) twoh$arrival = null;
    }

    @Inject(method = "sendNextChunks", at = @At("HEAD"))
    private void twoh$restoreArrivalHead(ServerPlayer player, CallbackInfo ci) {
        Arrival arrival = twoh$arrival;
        ServerLevel level = player.serverLevel();
        if (arrival == null || !arrival.inDestination(player, level) || !arrival.inView()) return;
        var remaining = arrival.remaining();
        if (remaining.isEmpty()) return;
        long key = remaining.getFirst().toLong();
        // An empty vanilla queue skips its collector. Restore an unsent head only once it is sendable.
        if (!pendingChunks.contains(key)) {
            LevelChunk chunk = level.getChunkSource().chunkMap.getChunkToSend(key);
            if (chunk != null) markChunkPendingToSend(chunk);
        }
    }

    @WrapOperation(method = "sendNextChunks", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/server/network/PlayerChunkSender;collectChunksToSend(Lnet/minecraft/server/level/ChunkMap;Lnet/minecraft/world/level/ChunkPos;)Ljava/util/List;"))
    private List<LevelChunk> twoh$collectArrival(PlayerChunkSender sender, ChunkMap map, ChunkPos center,
            Operation<List<LevelChunk>> original, @Local(argsOnly = true) ServerPlayer player) {
        Arrival arrival = twoh$arrival;
        if (arrival == null || !arrival.inDestination(player, player.serverLevel()) || !arrival.inView()) {
            return original.call(sender, map, center);
        }
        var remaining = arrival.remaining();
        if (remaining.isEmpty()) return original.call(sender, map, center);
        int quota = Mth.floor(batchQuota);
        List<LevelChunk> chunks = new ArrayList<>(Math.min(quota, remaining.size()));
        for (ChunkPos position : remaining) {
            if (chunks.size() >= quota) break;
            long key = position.toLong();
            LevelChunk chunk = map.getChunkToSend(key);
            if (chunk == null) break;
            // A missing pending entry does not prove that the chunk was ever dispatched.
            pendingChunks.remove(key);
            chunks.add(chunk);
        }
        return chunks;
    }

    @Inject(method = "sendChunk", at = @At(value = "INVOKE", target =
            "Lnet/neoforged/neoforge/event/EventHooks;fireChunkSent(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/level/chunk/LevelChunk;Lnet/minecraft/server/level/ServerLevel;)V"))
    private static void twoh$observeArrivalChunk(ServerGamePacketListenerImpl listener, ServerLevel level,
            LevelChunk chunk, CallbackInfo ci) {
        // The chunk/light packet was dispatched. Record before a ChunkWatchEvent listener can forget it.
        ((ChunkSender) listener.chunkSender).twoh$observeNativeChunk(listener.player, level, chunk.getPos());
    }

    @Override
    public void twoh$observeNativeChunk(ServerPlayer player, ServerLevel level, ChunkPos pos) {
        Arrival arrival = twoh$arrival;
        if (arrival != null && arrival.inDestination(player, level)) arrival.observe(pos);
    }

    @Inject(method = "sendNextChunks", at = @At("RETURN"))
    private void twoh$afterArrivalBatch(ServerPlayer player, CallbackInfo ci) {
        Arrival arrival = twoh$arrival;
        if (arrival != null && arrival.inDestination(player, player.serverLevel())) {
            // Vanilla has sent the native batch terminator before any chunk can count as ready.
            arrival.confirmBatch();
        }
    }

    @Inject(method = "dropChunk", at = @At("RETURN"))
    private void twoh$forgetArrivalChunk(ServerPlayer player, ChunkPos pos, CallbackInfo ci) {
        Arrival arrival = twoh$arrival;
        if (arrival != null && arrival.inDestination(player, player.serverLevel())) {
            arrival.forget(pos);
        }
    }
}
