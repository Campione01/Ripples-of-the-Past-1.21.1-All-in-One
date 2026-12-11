package rotp.addons.twoh.realm.mixin;

import java.util.Queue;
import java.util.function.BooleanSupplier;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.twoh.realm.RealmChunkUnloadBudget;

@Mixin(ChunkMap.class)
public abstract class RealmChunkMapMixin implements RealmChunkUnloadBudget {
    @Unique private static final int twoh$TRANSFER_UNLOAD_TICKS = 80;
    @Unique private static final long twoh$UNLOAD_BUDGET_NANOS = 6_000_000;
    // ChunkMap prioritizes draining a queue above this size to protect against a growing backlog.
    @Unique private static final int twoh$VANILLA_BACKLOG_LIMIT = 2000;

    @Shadow @Final private ServerLevel level;
    @Unique private int twoh$budgetUntil;
    @Unique private long twoh$unloadDeadline;
    @Unique private boolean twoh$budgetActive;
    @Unique private boolean twoh$budgetCurrentPass;
    @Unique private boolean twoh$passOpen;
    @Unique private int twoh$passLeft;

    @Override
    public void twoh$spreadTransferUnloads() {
        twoh$budgetUntil = level.getServer().getTickCount() + twoh$TRANSFER_UNLOAD_TICKS;
        twoh$budgetActive = true;
    }

    @WrapOperation(method = "tick(Ljava/util/function/BooleanSupplier;)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ChunkMap;processUnloads(Ljava/util/function/BooleanSupplier;)V"))
    private void twoh$budgetTickUnloads(ChunkMap map, BooleanSupplier haveTime, Operation<Void> unload) {
        if (twoh$budgetActive && level.getServer().getTickCount() - twoh$budgetUntil >= 0) {
            twoh$budgetActive = false;
        }
        twoh$unloadDeadline = 0;
        twoh$budgetCurrentPass = twoh$budgetActive && level.getServer().isRunning() && !level.getServer().isStopped();
        try {
            unload.call(map, haveTime);
        } finally {
            twoh$budgetCurrentPass = false;
        }
    }

    @Inject(method = "processUnloads", at = @At("HEAD"))
    private void twoh$openUnloadPass(BooleanSupplier haveTime, CallbackInfo callback) {
        twoh$passOpen = false;
    }

    @WrapOperation(method = "processUnloads", at = @At(value = "INVOKE",
            target = "Ljava/util/Queue;poll()Ljava/lang/Object;"))
    private Object twoh$spreadUnloadSaves(Queue<?> queue, Operation<Object> next) {
        if (!twoh$passOpen) {
            twoh$passOpen = true;
            twoh$passLeft = queue.size();
        }
        // An unload task whose chunk is still referenced queues itself again. A pass that never runs out of time
        // (a game test server does not wait for the next tick) would poll those copies for ever while the main
        // thread that releases the references cannot run, so each pass polls only what was queued when it began.
        if (twoh$passLeft <= 0) return null;
        twoh$passLeft--;
        if (!twoh$budgetCurrentPass) return next.call(queue);
        long now = System.nanoTime();
        if (twoh$unloadDeadline == 0) {
            twoh$unloadDeadline = now + twoh$UNLOAD_BUDGET_NANOS;
        } else if (now - twoh$unloadDeadline >= 0 && queue.size() <= twoh$VANILLA_BACKLOG_LIMIT) {
            // A null poll ends this pass; the original tasks remain queued for the next tick.
            return null;
        }
        return next.call(queue);
    }
}
